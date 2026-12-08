package com.example.drumpad

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One drum/cymbal on the kit. cx, cy, r are in the kit's reference space (REF_W x REF_H). */
data class Pad(
    val id: Int,                 // also the index in DrumViewModel.pads and DrumViewModel.params
    val label: String,
    val type: PadType,
    val cx: Float,
    val cy: Float,
    val r: Float,
    val color: Color,            // cymbal band / drum rim color
    val isCymbal: Boolean,
    val head: Color = Color(0xFF6B6459),
    val z: Int = id,             // draw order (lower is drawn first / underneath)
    val shown: String = label,   // text painted on the pad
    val rimId: Int = -1,         // pad id fired when the outer rim of this pad is hit (-1 = none)
    val hidden: Boolean = false, // true = no drawing / no own touch area (rim zones of another pad)
    val enabled: Boolean = true  // false = removed from the kit (can be restored)
)

/** Look and default size used when a pad of this type is added to the kit. */
class PadStyle(val label: String, val color: Color, val isCymbal: Boolean, val head: Color, val r: Float)

object DrumKit {
    const val REF_W = 2400f
    const val REF_H = 925f

    // Factory kit. List order == draw order (later pads are drawn on top).
    val defaults: List<Pad> = listOf(
        Pad(0, "CRASH", PadType.CRASH, 450f, 230f, 220f, Color(0xFFEF6C3A), true),
        Pad(1, "SPLASH", PadType.SPLASH, 920f, 160f, 150f, Color(0xFFB5C23A), true),
        Pad(2, "CRASH 2", PadType.CRASH2, 1500f, 190f, 175f, Color(0xFFE5484D), true),
        Pad(3, "RIDE", PadType.RIDE, 1990f, 235f, 230f, Color(0xFFF2A91F), true),
        Pad(4, "TOM", PadType.TOM, 1200f, 225f, 150f, Color(0xFF14B8A6), false, Color(0xFF5E584F)),
        Pad(5, "LOW SNARE", PadType.LOW_SNARE, 825f, 420f, 155f, Color(0xFFB8C0CC), false, Color(0xFFB9BBC0), rimId = 14),
        Pad(6, "OPEN HH", PadType.OPEN_HAT, 1620f, 430f, 170f, Color(0xFFD2691E), true),
        Pad(7, "CLOSED HH", PadType.CLOSED_HAT, 2070f, 560f, 165f, Color(0xFF8B5CF6), true),
        Pad(8, "SNARE", PadType.SNARE, 1200f, 575f, 205f, Color(0xFFD81F3A), false, rimId = 13),
        Pad(9, "FLOOR", PadType.FLOOR_TOM, 230f, 735f, 180f, Color(0xFF3B82F6), false),
        Pad(10, "KICK", PadType.KICK, 800f, 780f, 145f, Color(0xFF22C55E), false, Color(0xFF2A2D33)),
        // Second kick (right) and second open hi-hat (right, under the closed hat). Appended so
        // saved settings for the original pads keep their ids.
        Pad(11, "KICK 2", PadType.KICK, 1600f, 780f, 145f, Color(0xFF16A34A), false, Color(0xFF2A2D33), shown = "KICK"),
        Pad(12, "OPEN HH 2", PadType.OPEN_HAT, 2110f, 785f, 140f, Color(0xFFD2691E), true, z = 6, shown = "OPEN HH"),
        // Rim zones (outer ring of a drum). Same position as their drum; drawn by the drum itself.
        Pad(13, "SNARE RIM", PadType.SNARE_RIM, 1200f, 575f, 205f, Color(0xFFD81F3A), false, hidden = true),
        Pad(14, "LOW SNARE RIM", PadType.LOW_SNARE_RIM, 825f, 420f, 155f, Color(0xFFB8C0CC), false, hidden = true),
        // Tom set (left side of the kit). Appended so saved settings for existing pads keep their ids.
        Pad(15, "HIGH TOM", PadType.TOM_HIGH, 165f, 405f, 95f, Color(0xFFF472B6), false, Color(0xFF5E584F)),
        Pad(16, "MID TOM", PadType.TOM_MID, 575f, 540f, 105f, Color(0xFF38BDF8), false, Color(0xFF5E584F)),
        Pad(17, "LOW TOM", PadType.TOM_LOW, 525f, 755f, 105f, Color(0xFFC084FC), false, Color(0xFF5E584F))
    )

    /** Touches beyond this fraction of a drum's radius (the rim and tension ring) hit its rim zone. */
    const val RIM_START = 0.84f

    val DEFAULT_COUNT: Int = defaults.size
    const val MAX_PADS = 40
    const val MIN_R = 60f
    const val MAX_R = 320f

    /** Pad types offered by "Add pad" (rim types are created automatically with their snare). */
    val addable = listOf(
        PadType.KICK, PadType.SNARE, PadType.LOW_SNARE,
        PadType.TOM, PadType.TOM_HIGH, PadType.TOM_MID, PadType.TOM_LOW, PadType.FLOOR_TOM,
        PadType.CLOSED_HAT, PadType.OPEN_HAT,
        PadType.CRASH, PadType.CRASH2, PadType.SPLASH, PadType.RIDE
    )

    fun styleFor(type: PadType): PadStyle {
        val dark = Color(0xFF5E584F)
        val std = Color(0xFF6B6459)
        return when (type) {
            PadType.KICK -> PadStyle("KICK", Color(0xFF22C55E), false, Color(0xFF2A2D33), 145f)
            PadType.SNARE -> PadStyle("SNARE", Color(0xFFD81F3A), false, std, 190f)
            PadType.LOW_SNARE -> PadStyle("LOW SNARE", Color(0xFFB8C0CC), false, Color(0xFFB9BBC0), 150f)
            PadType.SNARE_RIM -> PadStyle("SNARE RIM", Color(0xFFD81F3A), false, std, 190f)
            PadType.LOW_SNARE_RIM -> PadStyle("LOW SNARE RIM", Color(0xFFB8C0CC), false, std, 150f)
            PadType.CLOSED_HAT -> PadStyle("CLOSED HH", Color(0xFF8B5CF6), true, std, 160f)
            PadType.OPEN_HAT -> PadStyle("OPEN HH", Color(0xFFD2691E), true, std, 160f)
            PadType.CRASH -> PadStyle("CRASH", Color(0xFFEF6C3A), true, std, 190f)
            PadType.CRASH2 -> PadStyle("CRASH 2", Color(0xFFE5484D), true, std, 175f)
            PadType.SPLASH -> PadStyle("SPLASH", Color(0xFFB5C23A), true, std, 140f)
            PadType.RIDE -> PadStyle("RIDE", Color(0xFFF2A91F), true, std, 200f)
            PadType.TOM -> PadStyle("TOM", Color(0xFF14B8A6), false, dark, 140f)
            PadType.FLOOR_TOM -> PadStyle("FLOOR", Color(0xFF3B82F6), false, std, 180f)
            PadType.TOM_HIGH -> PadStyle("HIGH TOM", Color(0xFFF472B6), false, dark, 100f)
            PadType.TOM_MID -> PadStyle("MID TOM", Color(0xFF38BDF8), false, dark, 105f)
            PadType.TOM_LOW -> PadStyle("LOW TOM", Color(0xFFC084FC), false, dark, 105f)
        }
    }
}

class DrumViewModel(app: Application) : AndroidViewModel(app) {

    private val appCtx: Application = app
    private val engine = DrumEngine()
    private val midi = MidiOut(app)
    private val prefs = app.getSharedPreferences("drum_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Every pad on (or removed from) the kit. Index == pad id, so this list only ever grows at the end. */
    val pads = mutableStateListOf<Pad>()

    /** Message for the layout editor (e.g. "too many pads"). */
    var layoutStatus by mutableStateOf("")
        private set

    /** Current sound settings, indexed by pad id. */
    val params = mutableStateListOf<SoundParams>()

    /** File name of the WAV loaded on each pad (null = built-in synth sound). */
    val customNames = mutableStateListOf<String?>()

    /** Status / error text for the WAV loader. */
    var wavStatus by mutableStateOf("")
        private set

    /** Decoded user samples (mono, 44.1 kHz), by pad id. */
    private val samples = ConcurrentHashMap<Int, ShortArray>()

    /** Mixer volume per pad (0..1), indexed by pad id. Applied live, no sound re-render. */
    val gains = mutableStateListOf<Float>()

    /** Master volume (0..1). */
    var master by mutableStateOf(1f)
        private set

    /** Emits a pad id every time a pad sounds (touch, playback or preview) so the UI can flash it. */
    val hits = MutableSharedFlow<Int>(extraBufferCapacity = 64)

    var isRecording by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    private val recorded = mutableListOf<Pair<Long, Int>>()
    private var recordStart = 0L
    private var playJob: Job? = null

    init {
        midi.connect()
        buildPads()
        pads.forEach { gains.add(prefs.getFloat("pad${it.id}_gain", 1f)) }
        master = prefs.getFloat("master_gain", 1f)
        gains.forEachIndexed { i, g -> engine.setGain(i, g) }
        engine.setMaster(master)
        pads.forEach { params.add(loadParams(it)) }
        pads.forEach {
            val name = prefs.getString("pad${it.id}_wav", null)
            customNames.add(if (name != null && sampleFile(it.id).exists()) name else null)
        }
        val snapshot = params.toList()
        val customSnapshot = customNames.toList()
        val padSnapshot = pads.toList()
        scope.launch {
            padSnapshot.forEach {
                if (customSnapshot[it.id] != null) {
                    try { samples[it.id] = readSample(it.id) } catch (e: Exception) { }
                }
                engine.setSound(it.id, renderPad(it.id, snapshot[it.id], it.type))
            }
        }
    }

    // ---------- playing ----------

    /** Called on finger-down. */
    fun hit(id: Int) {
        fire(id)
        if (isRecording) recorded.add((SystemClock.elapsedRealtime() - recordStart) to id)
    }

    private fun fire(id: Int) {
        val pad = pads.getOrNull(id) ?: return
        if (pad.type == PadType.CLOSED_HAT) pads.forEach { if (it.type == PadType.OPEN_HAT) engine.stop(it.id) } // hi-hat choke
        engine.trigger(id)
        val vel = (gains[id] * master * 127f).roundToInt().coerceIn(0, 127)
        if (vel > 0) midi.hit(pad.type, vel) // mixer volume also scales MIDI velocity
        hits.tryEmit(id)
    }

    /** Plays a pad without recording it (used by the mixer). */
    fun preview(id: Int) = fire(id)

    // ---------- mixer ----------

    fun setGain(id: Int, v: Float) {
        val g = v.coerceIn(0f, 1f)
        gains[id] = g
        engine.setGain(id, g)
    }

    fun changeMaster(v: Float) {
        master = v.coerceIn(0f, 1f)
        engine.setMaster(master)
    }

    fun saveMixer() {
        val e = prefs.edit()
        gains.forEachIndexed { i, g -> e.putFloat("pad${i}_gain", g) }
        e.putFloat("master_gain", master).apply()
    }

    fun resetMixer() {
        pads.forEach { setGain(it.id, 1f) }
        changeMaster(1f)
        saveMixer()
    }

    // ---------- customizing ----------

    /** Live slider update (no audio rebuild yet). */
    fun setParams(id: Int, p: SoundParams) {
        params[id] = p
    }

    /** Rebuilds the pad's sound from its current params, saves it and plays a preview. */
    fun commit(id: Int, preview: Boolean = true) {
        val p = params[id]
        saveParams(id, p)
        scope.launch {
            engine.setSound(id, renderPad(id, p))
            if (preview) fire(id)
        }
    }

    fun applyPreset(id: Int, p: SoundParams) {
        params[id] = p.copy(decay = p.decay.coerceIn(0.3f, 2f), pitchSemitones = p.pitchSemitones.coerceIn(-12f, 12f))
        commit(id)
    }

    fun resetPad(id: Int) {
        removeWav(id)
        params[id] = SoundParams.defaultFor(pads[id].type)
        commit(id)
    }

    fun resetAll() {
        pads.forEach {
            removeWav(it.id)
            params[it.id] = SoundParams.defaultFor(it.type)
            commit(it.id, preview = false)
        }
    }

    // ---------- kit layout (move / resize / remove / add) ----------

    /** Pad is really on the kit. A rim zone counts as active when the drum it belongs to is. */
    fun isActive(p: Pad): Boolean =
        if (p.hidden) pads.firstOrNull { it.rimId == p.id }?.enabled == true else p.enabled

    /** Drag: moves a pad by (dx, dy) in kit units. */
    fun movePad(id: Int, dx: Float, dy: Float) {
        val p = pads.getOrNull(id) ?: return
        pads[id] = p.copy(cx = p.cx + dx, cy = p.cy + dy).clamped()
    }

    fun resizePad(id: Int, r: Float) {
        val p = pads.getOrNull(id) ?: return
        pads[id] = p.copy(r = r.coerceIn(DrumKit.MIN_R, DrumKit.MAX_R)).clamped()
    }

    private fun Pad.clamped(): Pad {
        val m = r * 0.4f
        return copy(cx = cx.coerceIn(m, DrumKit.REF_W - m), cy = cy.coerceIn(m, DrumKit.REF_H - m))
    }

    /** Saves position / size / on-off of one pad. Call when a drag, pinch or slider ends. */
    fun saveLayout(id: Int) {
        val p = pads.getOrNull(id) ?: return
        val k = "pad${id}_"
        prefs.edit()
            .putFloat(k + "cx", p.cx).putFloat(k + "cy", p.cy).putFloat(k + "r", p.r)
            .putBoolean(k + "on", p.enabled)
            .apply()
    }

    fun removePad(id: Int) {
        val p = pads.getOrNull(id) ?: return
        pads[id] = p.copy(enabled = false)
        engine.stop(id)
        if (p.rimId >= 0) engine.stop(p.rimId)
        saveLayout(id)
    }

    fun restorePad(id: Int) {
        val p = pads.getOrNull(id) ?: return
        pads[id] = p.copy(enabled = true).clamped()
        layoutStatus = ""
        saveLayout(id)
    }

    /** Adds a brand-new pad of this type in the emptiest spot. Returns its id, or -1 if the kit is full. */
    fun addPad(type: PadType): Int {
        val rimType = when (type) {
            PadType.SNARE -> PadType.SNARE_RIM
            PadType.LOW_SNARE -> PadType.LOW_SNARE_RIM
            else -> null
        }
        if (pads.size + (if (rimType != null) 2 else 1) > DrumKit.MAX_PADS) {
            layoutStatus = "The kit is full (max ${DrumKit.MAX_PADS} pads)."
            return -1
        }
        layoutStatus = ""
        val st = DrumKit.styleFor(type)
        val (x, y, r) = findSpot(st.r)
        val label = uniqueLabel(st.label)
        val rimId = if (rimType != null) createPad(rimType, "$label RIM", st.color, x, y, r, hidden = true, rimId = -1) else -1
        return createPad(type, label, st.color, x, y, r, hidden = false, rimId = rimId)
    }

    private fun uniqueLabel(base: String): String {
        if (pads.none { it.label == base }) return base
        var n = 2
        while (pads.any { it.label == "$base $n" }) n++
        return "$base $n"
    }

    /** Emptiest free spot (closest to the middle) for a pad of radius r; shrinks the pad if the kit is crowded. */
    private fun findSpot(r0: Float): Triple<Float, Float, Float> {
        val live = pads.filter { !it.hidden && it.enabled }
        var r = r0.coerceIn(DrumKit.MIN_R, DrumKit.MAX_R)
        for (attempt in 0 until 5) {
            var bx = -1f
            var by = -1f
            var best = Float.MAX_VALUE
            var y = r
            while (y <= DrumKit.REF_H - r) {
                var x = r
                while (x <= DrumKit.REF_W - r) {
                    if (live.all { hypot(x - it.cx, y - it.cy) >= r + it.r + 6f }) {
                        val score = hypot(x - DrumKit.REF_W / 2f, y - DrumKit.REF_H / 2f)
                        if (score < best) { best = score; bx = x; by = y }
                    }
                    x += 25f
                }
                y += 25f
            }
            if (bx >= 0f) return Triple(bx, by, r)
            r = (r * 0.8f).coerceAtLeast(DrumKit.MIN_R)
        }
        return Triple(DrumKit.REF_W / 2f, DrumKit.REF_H / 2f, r)
    }

    private fun createPad(
        type: PadType, label: String, color: Color,
        cx: Float, cy: Float, r: Float, hidden: Boolean, rimId: Int
    ): Int {
        val id = pads.size
        clearPadPrefs(id)
        val st = DrumKit.styleFor(type)
        pads.add(Pad(id, label, type, cx, cy, r, color, st.isCymbal, st.head, hidden = hidden, rimId = rimId))
        gains.add(1f)
        val p = SoundParams.defaultFor(type)
        params.add(p)
        customNames.add(null)
        engine.setGain(id, 1f)
        val k = "pad${id}_"
        prefs.edit()
            .putString(k + "type", type.name).putString(k + "label", label)
            .putInt(k + "color", color.toArgb()).putInt(k + "rim", rimId).putBoolean(k + "hidden", hidden)
            .putFloat(k + "cx", cx).putFloat(k + "cy", cy).putFloat(k + "r", r).putBoolean(k + "on", true)
            .putInt("extra_count", id + 1 - DrumKit.DEFAULT_COUNT)
            .apply()
        scope.launch { engine.setSound(id, renderPad(id, p)) }
        return id
    }

    /** Back to the factory kit: default positions and sizes, every factory pad on, added pads deleted. */
    fun resetLayout() {
        layoutStatus = ""
        while (pads.size > DrumKit.DEFAULT_COUNT) {
            val id = pads.size - 1
            engine.remove(id)
            samples.remove(id)
            try { sampleFile(id).delete() } catch (e: Exception) { }
            pads.removeAt(id)
            gains.removeAt(id)
            params.removeAt(id)
            customNames.removeAt(id)
            clearPadPrefs(id)
        }
        val e = prefs.edit()
        e.putInt("extra_count", 0)
        DrumKit.defaults.forEach {
            pads[it.id] = it
            val k = "pad${it.id}_"
            e.remove(k + "cx").remove(k + "cy").remove(k + "r").remove(k + "on")
        }
        e.apply()
    }

    private fun clearPadPrefs(id: Int) {
        val prefix = "pad${id}_"
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { e.remove(it) }
        e.apply()
    }

    private fun withSavedLayout(p: Pad): Pad {
        val k = "pad${p.id}_"
        return p.copy(
            cx = prefs.getFloat(k + "cx", p.cx),
            cy = prefs.getFloat(k + "cy", p.cy),
            r = prefs.getFloat(k + "r", p.r),
            enabled = prefs.getBoolean(k + "on", p.enabled)
        )
    }

    /** Factory pads (with any saved layout) followed by the pads the user added. */
    private fun buildPads() {
        DrumKit.defaults.forEach { pads.add(withSavedLayout(it)) }
        val extra = prefs.getInt("extra_count", 0)
        for (n in 0 until extra) {
            val id = DrumKit.DEFAULT_COUNT + n
            val k = "pad${id}_"
            val type = try { PadType.valueOf(prefs.getString(k + "type", "") ?: "") } catch (e: Exception) { null } ?: break
            val st = DrumKit.styleFor(type)
            val base = Pad(
                id = id,
                label = prefs.getString(k + "label", st.label) ?: st.label,
                type = type,
                cx = DrumKit.REF_W / 2f, cy = DrumKit.REF_H / 2f, r = st.r,
                color = Color(prefs.getInt(k + "color", st.color.toArgb())),
                isCymbal = st.isCymbal, head = st.head,
                rimId = prefs.getInt(k + "rim", -1),
                hidden = prefs.getBoolean(k + "hidden", false)
            )
            pads.add(withSavedLayout(base))
        }
    }

    // ---------- custom WAV sounds ----------

    private fun renderPad(id: Int, p: SoundParams, type: PadType? = null): ShortArray {
        val sample = samples[id]
        return if (sample != null) DrumSynth.renderSample(sample, p)
        else DrumSynth.render(type ?: pads[id].type, p)
    }

    /** Loads a .wav picked by the user onto a pad. */
    fun loadWav(id: Int, uri: Uri) {
        wavStatus = "Loading..."
        scope.launch {
            try {
                val bytes = appCtx.contentResolver.openInputStream(uri)?.use { readLimited(it) }
                    ?: throw IllegalArgumentException("Can't open that file")
                val pcm = WavLoader.decode(bytes)
                writeSample(id, pcm)
                val name = queryName(uri) ?: "sample.wav"
                samples[id] = pcm
                val p = params[id].copy(pitchSemitones = 0f, decay = 1f, tone = 0.5f)
                prefs.edit().putString("pad${id}_wav", name).apply()
                withContext(Dispatchers.Main) {
                    params[id] = p
                    customNames[id] = name
                    wavStatus = "Loaded $name"
                }
                saveParams(id, p)
                engine.setSound(id, renderPad(id, p))
                fire(id)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { wavStatus = e.message ?: "Couldn't load that file" }
            }
        }
    }

    /** Goes back to the built-in synth sound for this pad. */
    fun clearWav(id: Int) {
        removeWav(id)
        wavStatus = ""
        commit(id)
    }

    private fun removeWav(id: Int) {
        samples.remove(id)
        customNames[id] = null
        prefs.edit().remove("pad${id}_wav").apply()
        try { sampleFile(id).delete() } catch (e: Exception) { }
    }

    private fun sampleFile(id: Int): File = File(File(appCtx.filesDir, "wav").apply { mkdirs() }, "pad$id.pcm")

    private fun writeSample(id: Int, pcm: ShortArray) {
        val buf = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.asShortBuffer().put(pcm)
        sampleFile(id).writeBytes(buf.array())
    }

    private fun readSample(id: Int): ShortArray {
        val bytes = sampleFile(id).readBytes()
        val out = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    private fun readLimited(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_FILE_BYTES) throw IllegalArgumentException("File too big (max 40 MB)")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun queryName(uri: Uri): String? = try {
        appCtx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) { null }

    private companion object {
        const val MAX_FILE_BYTES = 40 * 1024 * 1024
    }

    // ---------- record / play ----------

    fun toggleRecord() {
        if (isRecording) {
            isRecording = false
        } else {
            playJob?.cancel()
            recorded.clear()
            recordStart = SystemClock.elapsedRealtime()
            isRecording = true
        }
    }

    fun togglePlay() {
        if (isPlaying) {
            playJob?.cancel()
            isPlaying = false
            return
        }
        isRecording = false
        val events = recorded.toList()
        if (events.isEmpty()) return
        isPlaying = true
        playJob = scope.launch {
            try {
                val start = SystemClock.elapsedRealtime()
                for ((t, id) in events) {
                    val wait = t - (SystemClock.elapsedRealtime() - start)
                    if (wait > 0) delay(wait)
                    fire(id)
                }
            } finally {
                isPlaying = false
            }
        }
    }

    // ---------- persistence ----------

    private fun loadParams(pad: Pad): SoundParams {
        val d = SoundParams.defaultFor(pad.type)
        val k = "pad${pad.id}_"
        return SoundParams(
            pitchSemitones = prefs.getFloat(k + "pitch", d.pitchSemitones),
            decay = prefs.getFloat(k + "decay", d.decay),
            tone = prefs.getFloat(k + "tone", d.tone),
            mix = prefs.getFloat(k + "mix", d.mix),
            volume = prefs.getFloat(k + "vol", d.volume)
        )
    }

    private fun saveParams(id: Int, p: SoundParams) {
        val k = "pad${id}_"
        prefs.edit()
            .putFloat(k + "pitch", p.pitchSemitones)
            .putFloat(k + "decay", p.decay)
            .putFloat(k + "tone", p.tone)
            .putFloat(k + "mix", p.mix)
            .putFloat(k + "vol", p.volume)
            .apply()
    }

    /** Runs when the activity is finished for good: stop work and release every AudioTrack. */
    override fun onCleared() {
        playJob?.cancel()
        scope.cancel()
        engine.release()
        midi.close()
        super.onCleared()
    }
}
