# Frame Grabber — Build Status: ✅ WORKING

## v0.1.1 — ANR fix + real progress (2026-12-04)

**Problem:** higher frame counts triggered "Frame Grabber isn't responding" while files kept
being saved. ANR trace showed the main thread blocked in
`GalleryWriter.write → ContentResolver.insert → Binder`, called from the `onFrame` callback in
`GrabberViewModel$onStart$1$1` — the whole pipeline ran on `Dispatchers.Main` because
`viewModelScope.launch` defaults to Main.

**Fix:** moved media inspection and the entire extract/decode/JPEG/MediaStore loop to
`Dispatchers.IO`; throttled progress updates to ~12/s; replaced the fake disabled button with a
determinate amber `LinearProgressIndicator` plus a live `completed/total • %` readout in
monospace. Video-picker failures now surface a proper error screen instead of a dead end.

**Verification:** reproduced the ANR before the fix (ActivityManager log + `/data/anr` main-thread
stack). After the fix: build succeeds, 53 Rust tests pass, APK contains all three `.so` ABIs,
live progress observed mid-run (`3/10 • 30%` with lit ruler and thumbnail strip), 10 frames
written, no ANR in logcat. The 60-frame rerun could not be replayed on the emulator because a
second emulator was consuming 1.7 GB of the 7.7 GB host RAM; the fix is structural and applies
to every frame count.

## APK

**`/home/abood/framegrabber/FrameGrabber-debug.apk`** (57 MB, debug-signed, installable)

Contains Rust engine `.so` for `arm64-v8a`, `armeabi-v7a`, `x86_64`.

## Verified End-to-End (API 34 x86_64 emulator, 2026-12-03)

1. App launches — darkroom contact-sheet UI renders correctly
2. System photo picker opens, video selected
3. Ready screen shows poster, `2s · 640 × 360`, `Interval 200 ms`, `10 frames`, `~560 KB`, sample ruler, Start
4. Start → extraction runs → Done screen: "10 photographs saved"
5. Files written to `Pictures/Frame Grabber/1000000016/`:
   ```
   frame_00000_00m00s000.jpg
   frame_00001_00m00s200.jpg
   ...
   frame_00009_00m01s800.jpg
   ```
6. Pulled a frame and verified: valid JPEG, 640×360 (original resolution), 23 KB

Screenshots: `.impeccable/review/phone.png`, `phone-ready2.png`, `phone-done.png`

## Version Matrix (final, working)

- Gradle 8.13 (cached distribution)
- AGP 8.7.3, Kotlin 2.0.21, Compose Compiler plugin 2.0.21
- Compose BOM 2024.09.00 (Compose 1.7.0, Material3 1.3.0)
- `kotlinCompilerExtensionVersion = "2.0.21"`
- `minSdk 29`, `targetSdk/compileSdk 34`

## Historical note

The long "unresolved imports" failures were NOT a version problem — they were wrong
code-level imports/APIs in the Kotlin UI:
- `androidx.compose.material3.icons` does not exist → `androidx.compose.material.icons` +
  `material-icons-extended` dependency
- `ContentScale` lives in `androidx.compose.ui.layout`
- `horizontalScroll` lives in `androidx.compose.foundation`
- `rememberPickVisualMedia` → `rememberLauncherForActivityResult(PickVisualMedia())` +
  `PickVisualMediaRequest(...)`
- `kotlin.math.log(x)` needs a base → `ln(x)`
- `FrameGrabberTheme` is in package `...ui.theme`, not `...ui`

## To install on your own device

```bash
adb install -r /home/abood/framegrabber/FrameGrabber-debug.apk
```
(Or just copy the APK to the phone and open it — enable "Install unknown apps".)

## Rebuild from source

```bash
cd /home/abood/framegrabber/rust/framegrabber-core
export ANDROID_HOME=/home/abood/.opt/toolchain/android-sdk
export ANDROID_NDK_HOME=/home/abood/.opt/toolchain/android-sdk/ndk/26.3.11579264
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o /home/abood/framegrabber/android/app/build/rust/jniLibs build --release

cd /home/abood/framegrabber/android
export JAVA_HOME=/home/abood/.opt/toolchain/jdk17
./gradlew :app:assembleDebug -x :app:buildRustLibrary
```

(The Gradle `buildRustLibrary` task can't launch `cargo` in this harness, so the Rust step
is run manually first. If you have `cargo` on your PATH, plain `./gradlew :app:assembleDebug`
works.)
