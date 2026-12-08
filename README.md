# Pocket Drums

Logo: `app/src/main/res/drawable/ic_launcher_foreground.xml` (app icon) and `logo.svg` (standalone). In-app mark: `LogoMark` in MainActivity.kt.

Synthesized drum pad app (Kotlin, Jetpack Compose). No audio files, every sound is generated in code.

## Build an installable APK

**Option A: Android Studio (easiest)**
1. File > Open > select this folder, wait for Gradle sync.
2. Build > Build Bundle(s) / APK(s) > Build APK(s).
3. APK: `app/build/outputs/apk/debug/app-debug.apk`

**Option B: command line** (JDK 17 + Android SDK installed)
```
./gradlew assembleDebug
```

**Option C: no setup, GitHub Actions**
Push this folder to a GitHub repo. The workflow in `.github/workflows/build-apk.yml`
builds it; download `PocketDrums-debug-apk` from the run's Artifacts.

## Install on your phone
Copy `app-debug.apk` to the phone, open it, and allow "install unknown apps" when asked.
(The debug APK is signed automatically, so it installs as is.)

## Use as a MIDI controller (FL Studio)
1. Plug the phone into the PC by USB.
2. On the phone, set USB mode to **MIDI** (notification "Charging via USB").
3. FL Studio: Options > MIDI Settings > Input > select the Android device > Enable.
4. Load FPC (or any drum plugin). Pads send General MIDI notes on channel 10:
   Kick 36, Snare 38, Low Snare 40, Floor 41, Closed HH 42, Tom 48, Open HH 46, Crash 49, Ride 51, Splash 55, Crash 2 57.
   The second kick (right) also sends 36 and the second open hi-hat (right) also sends 46.

## Edit the kit layout
Tap **LAYOUT** in the top bar. The kit shrinks to make room for the editor panel and every pad gets an outline.
- **Move:** touch a pad and drag it.
- **Resize:** pinch a pad with two fingers, or use the Size slider.
- **Remove:** select a pad and tap *Remove this pad* (it can be brought back from *Add pad > Restore*).
- **Add:** *Add pad* creates a new pad of any type (kick, snares, toms, hats, cymbals) in the emptiest spot.
  Added snares get their own rim zone too. Up to 40 pads.
- **Reset layout:** back to the factory kit (added pads are deleted, sounds are kept).
Everything is saved automatically. Pads are silent while the editor is open. Added pads send the General MIDI
note for their type (same notes as the factory pads) and appear in the Sounds and Mixer menus.

## Mixer (volume knobs)
Tap **MIXER** in the top bar. There is one knob per drum/cymbal plus a MASTER knob.
Drag a knob up/down to change its volume live; tap it to hear the pad. Levels are saved,
and they also scale the MIDI velocity sent to FL Studio.

## Custom WAV sounds
Open the sound menu (the menu icon), pick a pad, and tap **Load WAV**. Any PCM/float .wav works
(8/16/24/32-bit, mono or stereo, any sample rate; the first 8 seconds are used). The sound is
copied into the app, so it stays after you delete the original file. Pitch, Decay (shortens),
Tone and Volume still work on the loaded sound. **Use synth** (or Reset) goes back to the built-in sound.
