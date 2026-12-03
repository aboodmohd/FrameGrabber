# Frame Grabber

Pick a video, choose a sampling interval, and save every sampled frame to your phone's gallery
as a full-resolution JPEG. No FFmpeg, no cloud, no re-encode of a scaled proxy.

![Frame Grabber](docs/screenshot.png)

## What it does

- Reads the video with Android's `MediaExtractor` and `MediaCodec` (hardware decode —
  H.264, HEVC, VP9, whatever the phone can play).
- Enumerates every frame's timestamp **without decoding**, then picks the frame genuinely
  nearest each interval mark. A 0.2 s interval on a 30 fps video lands on 0.2 s intervals;
  on a 10 fps video it lands on the closest frame the film actually has.
- Decodes once, end to end, and writes only the selected frames — never seeks.
- Writes JPEGs at original resolution, quality 90, into
  `Pictures/Frame Grabber/<video name>/`. Filenames carry the timecode:
  `frame_00042_00m00s200.jpg`.
- Turns portrait video upright before encoding.

The UI is a photographic contact sheet under a safelight: dark warm-neutral ground, one amber
accent, monospace reserved for measurements. The signature moment is the **sample ruler** under
the preview — one mark per output photo, lit left to right as frames land.

## Download

Grab the debug APK from the [Releases page](https://github.com/aboodmohd/FrameGrabber/releases),
or build it yourself below. It supports `arm64-v8a`, `armeabi-v7a`, and `x86_64`.

## Architecture

| Layer | Language | Responsibility |
|---|---|---|
| `rust/framegrabber-core` | Rust | Sampling plan, frame selection, YUV420→RGB, JPEG encoding, rotation, file naming, JNI bridge |
| `android/app` | Kotlin | Jetpack Compose UI, ViewModel, picker, media pipeline, MediaStore writes |
| JNI declaration | Java | `RustBridge.java` — declares the native methods |

Rust is pure and host-testable; Android owns the framework edge. The two are joined by six JNI
functions (`nativePlanTargets`, `nativeSelectFrames`, `nativeEncodeFrame`, `nativeFrameFileName`,
`nativeEstimateBytes`, `nativeVersion`).

## Build from source

Requirements: Android SDK (API 34 + NDK 26.3), Rust with `cargo-ndk`, JDK 17, Gradle 8.13.

```bash
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/26.3.11579264
export JAVA_HOME=/path/to/jdk17

# 1. Cross-compile the Rust engine for all ABIs
cd rust/framegrabber-core
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o ../../android/app/build/rust/jniLibs build --release

# 2. Build the APK
cd ../../android
./gradlew :app:assembleDebug
```

`app-debug.apk` lands in `android/app/build/outputs/apk/debug/`.
(The Gradle `buildRustLibrary` task does step 1 automatically when `cargo` is on your `PATH`.)

## Verify

```bash
cd rust/framegrabber-core
cargo test                          # 45 tests
cargo clippy --all-targets -- -D warnings
cargo fmt --check
```

The Android flow was verified on an API 34 emulator: a 2 s 640×360 test video produced 10
JPEGs at exactly 200 ms intervals, each at original resolution.

## Project layout

```
rust/framegrabber-core/    # Rust engine + tests + JNI bridge
android/app/src/main/java/ # Kotlin app
docs/                      # screenshot
PLAN.md, PRODUCT.md        # plan and product record
.impeccable/surfaces/      # design direction contract
```
