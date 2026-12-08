package com.example.drumpad

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {

    private val vm: DrumViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (CrashViewer.setup(this)) return
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Full-screen immersive
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                DrumApp(vm)
            }
        }
    }
    // AudioTracks are released in DrumViewModel.onCleared(), which runs when the app is closed for good.
}

// ------------------------------------------------------------------ screen

@Composable
fun DrumApp(vm: DrumViewModel) {
    var panelOpen by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var confirmReset by remember { mutableStateOf(false) }
    var mixerOpen by remember { mutableStateOf(false) }
    var layoutOpen by remember { mutableStateOf(false) }
    var editSel by remember { mutableIntStateOf(8) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        TopBar(
            vm = vm,
            layoutOpen = layoutOpen,
            onMenu = { panelOpen = !panelOpen; if (panelOpen) { mixerOpen = false; layoutOpen = false } },
            onMixer = { mixerOpen = !mixerOpen; if (mixerOpen) { panelOpen = false; layoutOpen = false } },
            onLayout = { layoutOpen = !layoutOpen; if (layoutOpen) { panelOpen = false; mixerOpen = false } },
            onReset = { confirmReset = true }
        )
        KitArea(
            vm = vm,
            panelOpen = panelOpen,
            selected = selected.coerceIn(0, vm.pads.lastIndex),
            onSelect = { selected = it },
            onClose = { panelOpen = false },
            layoutOpen = layoutOpen,
            editSelected = editSel.coerceIn(0, vm.pads.lastIndex),
            onEditSelect = { editSel = it },
            onLayoutClose = { layoutOpen = false },
            mixerOpen = mixerOpen,
            onMixerClose = { mixerOpen = false },
            onPadHit = { id -> if (panelOpen) selected = id },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset all sounds?") },
            text = { Text("Every pad goes back to its default synthesized sound.") },
            confirmButton = {
                TextButton(onClick = { vm.resetAll(); confirmReset = false }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun KitArea(
    vm: DrumViewModel,
    panelOpen: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
    layoutOpen: Boolean,
    editSelected: Int,
    onEditSelect: (Int) -> Unit,
    onLayoutClose: () -> Unit,
    mixerOpen: Boolean,
    onMixerClose: () -> Unit,
    onPadHit: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier) {
        DrumKitView(
            vm = vm,
            onPadHit = onPadHit,
            editMode = layoutOpen,
            editSelected = editSelected,
            onEditSelect = onEditSelect,
            // While editing, the kit shrinks to the left of the panel so every pad stays reachable.
            modifier = Modifier.fillMaxSize().padding(end = if (layoutOpen) LayoutPanelWidth else 0.dp)
        )
        AnimatedVisibility(
            visible = panelOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            CustomizePanel(
                vm = vm,
                selected = selected,
                onSelect = onSelect,
                onClose = onClose
            )
        }
        AnimatedVisibility(
            visible = layoutOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            LayoutPanel(
                vm = vm,
                selected = editSelected,
                onSelect = onEditSelect,
                onClose = onLayoutClose
            )
        }
        AnimatedVisibility(
            visible = mixerOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            MixerPanel(vm = vm, onClose = onMixerClose)
        }
    }
}

private val LayoutPanelWidth = 300.dp
private val Sky = Color(0xFF38BDF8)
private val Ember = Color(0xFFFF7A3D)
private val Cream = Color(0xFFF3EBDD)
private val Ink = Color(0xFF0B0E14)
private val PanelBg = Color(0xF2111620)
private val Muted = Color(0xFF9AA3B2)

/** Pocket Drums logo mark: a drum head seen from above, with a sound burst in the middle. */
@Composable
fun LogoMark(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        // tile
        drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFF1B2130), Color(0xFF0A0D13))),
            cornerRadius = CornerRadius(r * 0.46f)
        )
        // rim
        drawCircle(
            Brush.sweepGradient(listOf(Color(0xFFFFB27A), Ember, Color(0xFFD9481C), Ember, Color(0xFFFFB27A)), center = c),
            r * 0.70f, c
        )
        // head
        drawCircle(Brush.radialGradient(listOf(Cream, Color(0xFFCFC5B2)), center = c, radius = r * 0.6f), r * 0.58f, c)
        drawCircle(Color(0xFF1A1F2B), r * 0.46f, c)
        // lugs
        for (i in 0 until 8) {
            val a = i * PI / 4.0 + PI / 8.0
            drawCircle(
                Cream, r * 0.028f,
                Offset(c.x + (cos(a) * r * 0.64f).toFloat(), c.y + (sin(a) * r * 0.64f).toFloat())
            )
        }
        // sound bars
        val heights = floatArrayOf(0.16f, 0.30f, 0.42f, 0.30f, 0.16f)
        val bw = r * 0.07f
        val gap = r * 0.115f
        heights.forEachIndexed { i, h ->
            val x = c.x + (i - 2) * gap
            val hh = r * h
            drawRoundRect(
                if (i == 2) Ember else Cream,
                topLeft = Offset(x - bw / 2f, c.y - hh / 2f),
                size = Size(bw, hh),
                cornerRadius = CornerRadius(bw / 2f)
            )
        }
    }
}

@Composable
private fun BarButton(
    label: String,
    color: Color,
    active: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Row(
        Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (active) color.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (active) color else Color.White.copy(alpha = 0.10f), RoundedCornerShape(19.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        icon()
        Text(label, color = if (active) color else Color(0xFFE5E7EB), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TopBar(
    vm: DrumViewModel,
    layoutOpen: Boolean,
    onMenu: () -> Unit,
    onMixer: () -> Unit,
    onLayout: () -> Unit,
    onReset: () -> Unit
) {
    val recording = vm.isRecording
    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = InfiniteRepeatableSpec(tween(650), RepeatMode.Reverse),
        label = "recPulse"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF131824), Color(0xFF080B12))))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LogoMark(38.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Row {
                Text("POCKET", color = Cream, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text(" DRUMS", color = Ember, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
            }
            Text("synth drum kit", color = Muted, fontSize = 10.sp)
        }
        Spacer(Modifier.width(12.dp))

        BarButton("Sounds", Ember, onClick = onMenu) {
            Icon(Icons.Default.Menu, contentDescription = "Customize sounds", tint = Cream, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        BarButton("Mixer", Color(0xFF22C55E), onClick = onMixer) {
            Canvas(Modifier.size(18.dp)) {
                val w = size.width
                for (i in 0 until 3) {
                    val x = w * (0.2f + 0.3f * i)
                    drawLine(Color(0xFF22C55E), Offset(x, size.height * 0.1f), Offset(x, size.height * 0.9f),
                        strokeWidth = 2.5f, cap = StrokeCap.Round)
                    drawCircle(Cream, w * 0.1f, Offset(x, size.height * (0.7f - 0.2f * i)))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        BarButton("Layout", Sky, active = layoutOpen, onClick = onLayout) {
            Canvas(Modifier.size(18.dp)) {
                val c = center
                val a = size.minDimension * 0.42f
                drawLine(Sky, Offset(c.x - a, c.y), Offset(c.x + a, c.y), strokeWidth = 2.5f, cap = StrokeCap.Round)
                drawLine(Sky, Offset(c.x, c.y - a), Offset(c.x, c.y + a), strokeWidth = 2.5f, cap = StrokeCap.Round)
                drawCircle(Cream, size.minDimension * 0.12f, c)
            }
        }
        Spacer(Modifier.weight(1f))

        IconButton(onClick = onReset) {
            Icon(Icons.Default.Refresh, contentDescription = "Reset all sounds", tint = Color(0xFFF59E0B))
        }
        Spacer(Modifier.width(4.dp))
        BarButton(
            if (vm.isPlaying) "Playing" else "Play",
            Color(0xFF3B82F6), active = vm.isPlaying, onClick = { vm.togglePlay() }
        ) {
            Icon(
                Icons.Default.PlayArrow, contentDescription = "Play recording",
                tint = if (vm.isPlaying) Color(0xFF3B82F6) else Color(0xFF93C5FD),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        BarButton(
            if (recording) "Stop" else "Rec",
            Color(0xFFEF4444), active = recording, onClick = { vm.toggleRecord() }
        ) {
            Canvas(Modifier.size(14.dp)) {
                if (recording) {
                    drawRoundRect(Color(0xFFEF4444).copy(alpha = pulse), cornerRadius = CornerRadius(size.minDimension * 0.18f))
                } else {
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF8A8A), Color(0xFFB91C1C))))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ kit + multi-touch

/** Index of the pad under [pos] (smallest distance to a centre wins), or -1. Optionally returns the 0..1 distance. */
private fun pickPad(pads: List<Pad>, pos: Offset, s: Float, offX: Float, offY: Float, outDist: FloatArray? = null): Int {
    var best = -1
    var bestD = 1f
    for (pad in pads) {
        if (pad.hidden || !pad.enabled) continue
        val dx = pos.x - (offX + pad.cx * s)
        val dy = pos.y - (offY + pad.cy * s)
        val d = sqrt(dx * dx + dy * dy) / (pad.r * s)
        if (d <= bestD) { bestD = d; best = pad.id }
    }
    if (outDist != null) outDist[0] = bestD
    return best
}

@Composable
private fun DrumKitView(
    vm: DrumViewModel,
    onPadHit: (Int) -> Unit,
    editMode: Boolean,
    editSelected: Int,
    onEditSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val flashes = remember { HashMap<Int, Animatable<Float, AnimationVector1D>>() }
    fun flashOf(id: Int) = flashes.getOrPut(id) { Animatable(0f) }
    val onHit by rememberUpdatedState(onPadHit)
    val onSelect by rememberUpdatedState(onEditSelect)
    val density = LocalDensity.current

    // Flash/scale animation for every sound that plays (touch, playback, preview)
    LaunchedEffect(vm) {
        vm.hits.collect { id ->
            launch {
                val f = flashOf(id)
                f.snapTo(1f)
                f.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            }
        }
    }

    BoxWithConstraints(modifier) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val s = min(wPx / DrumKit.REF_W, hPx / DrumKit.REF_H)
        val offX = (wPx - DrumKit.REF_W * s) / 2f
        val offY = (hPx - DrumKit.REF_H * s) / 2f

        // Stage: dark backdrop with a soft spotlight, then the mat
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF10141D), Color(0xFF07090E))))
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x40FF7A3D), Color.Transparent),
                    center = Offset(size.width / 2f, size.height * 0.45f),
                    radius = size.width * 0.5f
                )
            )
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFF1A1F29), Color(0xFF0F1218))),
                topLeft = Offset(offX + 110f * s, offY),
                size = Size(2150f * s, DrumKit.REF_H * s),
                cornerRadius = CornerRadius(60f * s)
            )
            drawRoundRect(
                Color.White.copy(alpha = 0.06f),
                topLeft = Offset(offX + 110f * s, offY),
                size = Size(2150f * s, DrumKit.REF_H * s),
                cornerRadius = CornerRadius(60f * s),
                style = Stroke(2f)
            )
        }

        // Pads
        vm.pads.filter { !it.hidden && it.enabled }.sortedBy { it.z }.forEach { pad ->
            key(pad.id) {
                PadView(
                    pad = pad,
                    flash = flashOf(pad.id),
                    rimFlash = if (pad.rimId >= 0) flashOf(pad.rimId) else null,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (offX + (pad.cx - pad.r) * s).roundToInt(),
                                (offY + (pad.cy - pad.r) * s).roundToInt()
                            )
                        }
                        .size(with(density) { (pad.r * 2f * s).toDp() })
                )
            }
        }

        // Layout editor: outline every pad, highlight the selected one
        if (editMode) {
            Canvas(Modifier.fillMaxSize()) {
                vm.pads.forEach { pad ->
                    if (pad.hidden || !pad.enabled) return@forEach
                    val c = Offset(offX + pad.cx * s, offY + pad.cy * s)
                    if (pad.id == editSelected) {
                        drawCircle(Sky.copy(alpha = 0.16f), pad.r * s, c)
                        drawCircle(Sky, pad.r * s, c, style = Stroke(width = 5f))
                    } else {
                        drawCircle(
                            Color.White.copy(alpha = 0.40f), pad.r * s, c,
                            style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                        )
                    }
                }
            }
        }

        // Touch layer: ONE pointer handler for the whole kit.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(s, offX, offY, editMode) {
                    if (editMode) {
                        // Edit: touch a pad to select it, drag to move it, pinch with two fingers to resize it.
                        awaitEachGesture {
                            val first = awaitFirstDown(requireUnconsumed = false)
                            first.consume()
                            val id = pickPad(vm.pads, first.position, s, offX, offY)
                            if (id < 0) return@awaitEachGesture
                            onSelect(id)
                            do {
                                val event = awaitPointerEvent()
                                val down = event.changes.filter { it.pressed }
                                if (down.size >= 2) {
                                    val a = down[0]
                                    val b = down[1]
                                    val prev = (a.previousPosition - b.previousPosition).getDistance()
                                    val cur = (a.position - b.position).getDistance()
                                    if (prev > 8f && cur > 0f) vm.resizePad(id, vm.pads[id].r * (cur / prev))
                                } else if (down.size == 1) {
                                    val c = down[0]
                                    val delta = c.position - c.previousPosition
                                    if (delta != Offset.Zero) vm.movePad(id, delta.x / s, delta.y / s)
                                }
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            vm.saveLayout(id)
                        }
                    } else {
                        // Play: a pad fires on finger DOWN, and every additional finger that lands
                        // while others are held fires too. The outer ring of a drum fires its rim sound.
                        fun fire(pos: Offset) {
                            val dist = FloatArray(1)
                            var id = pickPad(vm.pads, pos, s, offX, offY, dist)
                            if (id >= 0) {
                                val hit = vm.pads[id]
                                if (hit.rimId >= 0 && dist[0] >= DrumKit.RIM_START) id = hit.rimId
                                vm.hit(id)
                                onHit(id)
                            }
                        }

                        awaitEachGesture {
                            val first = awaitFirstDown(requireUnconsumed = false)
                            first.consume()
                            val active = hashSetOf(first.id)
                            fire(first.position)
                            do {
                                val event = awaitPointerEvent()
                                for (c in event.changes) {
                                    if (c.changedToDown() && active.add(c.id)) {
                                        fire(c.position)
                                        c.consume()
                                    } else if (c.changedToUp()) {
                                        active.remove(c.id)
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                }
        )
    }
}

// ------------------------------------------------------------------ pad drawing

@Composable
private fun PadView(
    pad: Pad,
    flash: Animatable<Float, AnimationVector1D>,
    rimFlash: Animatable<Float, AnimationVector1D>?,
    modifier: Modifier
) {
    val paint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    Canvas(
        modifier.graphicsLayer {
            val k = 1f - 0.08f * flash.value
            scaleX = k
            scaleY = k
        }
    ) {
        val r = size.minDimension / 2f
        val c = center
        if (pad.isCymbal) drawCymbal(c, r, pad.color) else drawDrum(c, r, pad.color, pad.head)

        paint.textSize = r * 0.2f
        paint.color = if (pad.isCymbal) 0xCC2B1608.toInt() else 0xFFFFFFFF.toInt()
        drawIntoCanvas {
            it.nativeCanvas.drawText(pad.shown, c.x, c.y + r * 0.6f, paint)
        }

        val f = flash.value
        if (f > 0f) drawCircle(Color.White.copy(alpha = 0.55f * f), r, c)

        // Rim hit: light up only the outer ring
        val rf = rimFlash?.value ?: 0f
        if (rf > 0f) {
            val inner = r * DrumKit.RIM_START
            drawCircle(
                Color.White.copy(alpha = 0.8f * rf), (r + inner) / 2f, c,
                style = Stroke(width = r - inner)
            )
        }
    }
}

private fun DrawScope.drawCymbal(c: Offset, r: Float, accent: Color) {
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFFE2B0), Color(0xFFE2A25A), Color(0xFFB8702F)),
            center = c, radius = r
        ), r, c
    )
    drawCircle(accent.copy(alpha = 0.75f), r * 0.88f, c, style = Stroke(width = r * 0.22f))
    for (i in 1..9) {
        drawCircle(
            Color.Black.copy(alpha = if (i % 2 == 0) 0.10f else 0.05f),
            r * i / 10f, c, style = Stroke(width = r * 0.012f)
        )
    }
    drawCircle(
        Brush.sweepGradient(
            listOf(
                Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0f),
                Color.Black.copy(alpha = 0.18f), Color.White.copy(alpha = 0f)
            ),
            center = c
        ), r, c
    )
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFFFF1D6), Color(0xFFD99A52)), center = c, radius = r * 0.3f),
        r * 0.3f, c
    )
    drawCircle(Color(0x33000000), r * 0.3f, c, style = Stroke(r * 0.015f))
    drawCircle(Color(0xFF3A3A3A), r * 0.07f, c)
    drawCircle(Color(0xFFBDBDBD), r * 0.04f, c)
    drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.99f, c, style = Stroke(r * 0.02f))
}

private fun DrawScope.drawDrum(c: Offset, r: Float, rim: Color, head: Color) {
    drawCircle(Color(0xFF14161B), r, c)
    drawCircle(rim, r * 0.93f, c, style = Stroke(width = r * 0.11f))
    drawCircle(
        Brush.sweepGradient(
            listOf(Color(0xFFEAEAEA), Color(0xFF8A8F98), Color(0xFFEAEAEA), Color(0xFF8A8F98), Color(0xFFEAEAEA)),
            center = c
        ), r * 0.84f, c, style = Stroke(width = r * 0.05f)
    )
    drawCircle(
        Brush.radialGradient(
            listOf(lerp(head, Color.White, 0.25f), head, lerp(head, Color.Black, 0.35f)),
            center = c, radius = r * 0.8f
        ), r * 0.80f, c
    )
    drawCircle(Color.Black.copy(alpha = 0.28f), r * 0.45f, c)
    for (i in 0 until 8) {
        val a = i * PI / 4.0
        drawCircle(
            Color(0xFFCFCFCF), r * 0.025f,
            Offset(c.x + (cos(a) * r * 0.93f).toFloat(), c.y + (sin(a) * r * 0.93f).toFloat())
        )
    }
}

// ------------------------------------------------------------------ layout editor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayoutPanel(
    vm: DrumViewModel,
    selected: Int,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit
) {
    var addOpen by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val onKit = vm.pads.filter { !it.hidden && it.enabled }
    val removed = vm.pads.filter { !it.hidden && !it.enabled }
    val pad = vm.pads.getOrNull(selected)?.takeIf { !it.hidden && it.enabled }

    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .width(LayoutPanelWidth)
            .pointerInput(Unit) { detectTapGestures { } }, // swallow touches
        color = PanelBg,
        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Edit layout", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "Drag a pad to move it. Pinch it with two fingers, or use the slider, to resize.",
                        fontSize = 12.sp, color = Muted
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                onKit.forEach { pd ->
                    FilterChip(
                        selected = pd.id == selected,
                        onClick = { onSelect(pd.id) },
                        label = { Text(pd.label, fontSize = 12.sp) }
                    )
                }
            }

            if (pad != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(pad.color))
                    Text(pad.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                ParamSlider(
                    label = "Size", valueText = "${pad.r.roundToInt()}",
                    value = pad.r, range = DrumKit.MIN_R..DrumKit.MAX_R,
                    onChange = { vm.resizePad(pad.id, it) },
                    onDone = { vm.saveLayout(pad.id) }
                )
                OutlinedButton(onClick = {
                    vm.removePad(pad.id)
                    onSelect(vm.pads.firstOrNull { !it.hidden && it.enabled }?.id ?: 0)
                }) { Text("Remove this pad") }
            } else {
                Text("Tap a pad on the kit to select it.", fontSize = 13.sp, color = Muted)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Sky, contentColor = Ink),
                    onClick = { addOpen = true }
                ) { Text("Add pad") }
                OutlinedButton(onClick = { confirmReset = true }) { Text("Reset layout") }
            }
            if (vm.layoutStatus.isNotEmpty()) {
                Text(vm.layoutStatus, fontSize = 12.sp, color = Color(0xFFF59E0B))
            }
            Text("Changes are saved automatically.", fontSize = 11.sp, color = Muted)
            Button(
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Ember, contentColor = Ink),
                onClick = onClose
            ) { Text("Done") }
        }
    }

    if (addOpen) {
        AlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text("Add a pad") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (removed.isNotEmpty()) {
                        Text("Removed pads", fontSize = 12.sp, color = Muted)
                        removed.forEach { pd ->
                            TextButton(onClick = {
                                vm.restorePad(pd.id)
                                onSelect(pd.id)
                                addOpen = false
                            }) { Text("Restore ${pd.label}") }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("New pad", fontSize = 12.sp, color = Muted)
                    DrumKit.addable.forEach { type ->
                        TextButton(onClick = {
                            val id = vm.addPad(type)
                            if (id >= 0) onSelect(id)
                            addOpen = false
                        }) { Text(DrumKit.styleFor(type).label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addOpen = false }) { Text("Cancel") } }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset the layout?") },
            text = { Text("Every pad goes back to its original position and size, removed pads come back, and pads you added are deleted. Sounds stay as they are.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetLayout()
                    onSelect(8)
                    confirmReset = false
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel") }
            }
        )
    }
}

// ------------------------------------------------------------------ customize menu

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomizePanel(
    vm: DrumViewModel,
    selected: Int,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit
) {
    val pad = vm.pads[selected]
    val p = vm.params[selected]
    val defaults = SoundParams.defaultFor(pad.type)
    val wavName = vm.customNames[selected]
    var pickFor by remember { mutableIntStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadWav(pickFor, uri)
    }

    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .width(380.dp)
            .pointerInput(Unit) { detectTapGestures { } }, // swallow touches so pads underneath don't fire
        color = PanelBg,
        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Customize sounds", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Tap a pad on the kit or pick one below", fontSize = 12.sp, color = Color(0xFF9AA3B2))
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vm.pads.filter { vm.isActive(it) }.forEach { pd ->
                    FilterChip(
                        selected = pd.id == selected,
                        onClick = { onSelect(pd.id); vm.hit(pd.id) },
                        label = { Text(pd.label, fontSize = 12.sp) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(pad.color))
                Text(pad.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }

            // Custom WAV sound
            Text(
                if (wavName != null) "Sound: WAV  $wavName" else "Sound: built-in synth",
                fontSize = 12.sp, color = Color(0xFF9AA3B2), maxLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Ember, contentColor = Ink), onClick = {
                    pickFor = selected
                    picker.launch(arrayOf("audio/*", "application/octet-stream"))
                }) { Text("Load WAV") }
                if (wavName != null) {
                    OutlinedButton(onClick = { vm.clearWav(selected) }) { Text("Use synth") }
                }
            }
            if (vm.wavStatus.isNotEmpty()) {
                Text(vm.wavStatus, fontSize = 12.sp, color = Color(0xFFF59E0B))
            }

            // Quick presets
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetChip("Default") { vm.applyPreset(selected, defaults) }
                PresetChip("Deep") {
                    vm.applyPreset(selected, defaults.copy(
                        pitchSemitones = defaults.pitchSemitones - 4f, decay = defaults.decay * 1.2f, tone = 0.3f))
                }
                PresetChip("Tight") {
                    vm.applyPreset(selected, defaults.copy(decay = defaults.decay * 0.6f, tone = 0.65f))
                }
                PresetChip("Bright") {
                    vm.applyPreset(selected, defaults.copy(pitchSemitones = defaults.pitchSemitones + 2f, tone = 0.9f))
                }
                PresetChip("Long") {
                    vm.applyPreset(selected, defaults.copy(decay = defaults.decay * 1.7f))
                }
            }

            ParamSlider(
                label = "Pitch", valueText = "%+.1f st".format(p.pitchSemitones),
                value = p.pitchSemitones, range = -12f..12f,
                onChange = { vm.setParams(selected, p.copy(pitchSemitones = it)) },
                onDone = { vm.commit(selected) }
            )
            ParamSlider(
                label = "Decay / length", valueText = "x%.2f".format(p.decay),
                value = p.decay, range = 0.3f..2f,
                onChange = { vm.setParams(selected, p.copy(decay = it)) },
                onDone = { vm.commit(selected) }
            )
            ParamSlider(
                label = "Tone (dark to bright)", valueText = "${(p.tone * 100).roundToInt()}%",
                value = p.tone, range = 0f..1f,
                onChange = { vm.setParams(selected, p.copy(tone = it)) },
                onDone = { vm.commit(selected) }
            )
            if (wavName == null) ParamSlider(
                label = pad.type.mixLabel, valueText = "${(p.mix * 100).roundToInt()}%",
                value = p.mix, range = 0f..1f,
                onChange = { vm.setParams(selected, p.copy(mix = it)) },
                onDone = { vm.commit(selected) }
            )
            ParamSlider(
                label = "Volume", valueText = "${(p.volume * 100).roundToInt()}%",
                value = p.volume, range = 0f..1f,
                onChange = { vm.setParams(selected, p.copy(volume = it)) },
                onDone = { vm.commit(selected) }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Ember, contentColor = Ink), onClick = { vm.hit(selected) }) { Text("Test") }
                OutlinedButton(onClick = { vm.resetPad(selected) }) { Text("Reset this pad") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetChip(name: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(name, fontSize = 12.sp) })
}

@Composable
private fun ParamSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit
) {
    Column {
        Row {
            Text(label, color = Color(0xFFD1D5DB), fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Color(0xFF9AA3B2), fontSize = 13.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            onValueChangeFinished = onDone,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Ember, activeTrackColor = Ember, inactiveTrackColor = Color(0xFF2A3040)
            )
        )
    }
}

// ------------------------------------------------------------------ mixer (volume knobs)

@Composable
private fun MixerPanel(vm: DrumViewModel, onClose: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures { } }, // swallow touches so pads underneath don't fire
        color = PanelBg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mixer", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Drag a knob up / down. Tap it to hear the pad.", fontSize = 11.sp, color = Color(0xFF9AA3B2))
                }
                TextButton(onClick = { vm.resetMixer() }) { Text("Reset") }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close mixer", tint = Color.White)
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Knob(
                    label = "MASTER", value = vm.master, color = Color.White,
                    onChange = { vm.changeMaster(it) },
                    onDone = { vm.saveMixer() },
                    onTap = null
                )
                vm.pads.filter { vm.isActive(it) }.forEach { pad ->
                    Knob(
                        label = pad.label, value = vm.gains[pad.id], color = pad.color,
                        onChange = { vm.setGain(pad.id, it) },
                        onDone = { vm.saveMixer() },
                        onTap = { vm.preview(pad.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun Knob(
    label: String,
    value: Float,
    color: Color,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    onTap: (() -> Unit)?
) {
    val v by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val tap by rememberUpdatedState(onTap)

    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(58.dp)
                .pointerInput(Unit) { detectTapGestures { tap?.invoke() } }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { done() },
                        onDragCancel = { done() }
                    ) { c, dy ->
                        c.consume()
                        change((v - dy / 250f).coerceIn(0f, 1f))
                    }
                }
        ) {
            val stroke = size.minDimension * 0.13f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val tl = Offset(stroke / 2f, stroke / 2f)
            drawArc(
                Color(0xFF2A3040), 135f, 270f, false,
                topLeft = tl, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
            )
            if (value > 0.005f) {
                drawArc(
                    color, 135f, 270f * value, false,
                    topLeft = tl, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            val body = size.minDimension * 0.30f
            drawCircle(Color(0xFF1B2030), body)
            drawCircle(Color(0xFF3A4156), body, style = Stroke(2f))
            val a = Math.toRadians((135f + 270f * value).toDouble())
            val c = center
            drawLine(
                Color.White,
                Offset(c.x + (cos(a) * body * 0.3).toFloat(), c.y + (sin(a) * body * 0.3).toFloat()),
                Offset(c.x + (cos(a) * body * 0.92).toFloat(), c.y + (sin(a) * body * 0.92).toFloat()),
                strokeWidth = 4f, cap = StrokeCap.Round
            )
        }
        Text("${(value * 100).roundToInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = color, fontSize = 10.sp, maxLines = 1, fontWeight = FontWeight.Bold)
    }
}
