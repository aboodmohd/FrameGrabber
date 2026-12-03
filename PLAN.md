# Frame Grabber — implementation plan

## Product
Android app: pick a video, choose a sampling interval (e.g. every 0.2 s), and the app writes
every sampled frame to the phone gallery as a JPEG. Rust owns the media engine; Kotlin owns the
Android framework edge.

## Architecture (decided)
- **Rust core** (`rust/framegrabber-core`): sampling plan, frame selection, YUV420→RGB conversion,
  JPEG encoding, file naming, file writing. Pure, host-testable, `cdylib` for Android via JNI.
- **Kotlin edge** (`android/app`): `MediaExtractor` (sample timestamps + metadata), `MediaCodec`
  (hardware decode), photo picker, MediaStore writes, Compose UI.
- **No FFmpeg.** Android's own decoders handle H.264/HEVC/VP9 — the formats phones record.

### Frame selection algorithm (Rust, pure function)
1. `MediaExtractor` yields every sample's presentation timestamp without decoding (cheap).
2. Rust maps each target timestamp (`i * interval`) to the nearest available sample PTS.
3. The decoder walks frames once; frames whose PTS is in the selected set are encoded to JPEG.
   One decode pass, no seeking, hardware accelerated.

## Modules
```
framegrabber/
├── rust/framegrabber-core/     # Rust engine + unit tests
├── android/                    # Gradle + Compose app
└── PLAN.md
```

## Rust core API
| Module | Public surface |
|---|---|
| `sampling` | `SamplingPlan::new(duration_us, interval_ms) -> Result<Self>`, `.targets()`, `.count()` |
| `selection` | `select_frames(sample_pts: &[u64], targets: &[u64]) -> Vec<Selection>` |
| `yuv` | `YuvPlanes`, `YuvLayout`, `yuv420_to_rgb8(width, height, &planes) -> Vec<u8>` |
| `jpeg` | `encode_jpeg(rgb, width, height, quality) -> Result<Vec<u8>>` |
| `naming` | `frame_file_name(index, pts_us) -> String` (`frame_00042_00m00s200.jpg`) |
| `writer` | `write_frame(dir, name, bytes) -> Result<FrameFile>` |

## Build targets
- Rust: `arm64-v8a`, `armeabi-v7a`, `x86_64` via `cargo-ndk` → `jniLibs/`.
- Android: Gradle 8.13, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.09.00, compileSdk 34, minSdk 24.

## Design direction (Operate, native Android)
Visual world: the **photographic contact sheet** — the artifact a photographer actually uses to
review frames. Amber safelight accent on a dark warm-neutral ground (used in dim rooms, one-handed).
Timecode and counters are monospace because they are measurements, not costume.
The signature moment: a **sample ruler** under the video preview — one mark per output frame, lit
left-to-right as frames land, over a strip of film perforations.
Material 3 is the rulebook: top app bar, tonal surfaces, 48 dp targets, edge-to-edge, no card grid.

## Verification
1. `cargo test` — Rust unit tests (sampling, selection, YUV, naming, JPEG round-trip).
2. `cargo clippy -- -D warnings`, `cargo fmt --check`.
3. `./gradlew :app:assembleDebug` — APK builds.
4. Install on emulator, screenshot, exercise pick → interval → extract.
5. Cross-check extracted frame count and timestamps against `ffprobe` on the same source video.
