# Product

<!-- impeccable:product-schema 1 -->

> **Provenance note.** This record was inferred from the original request and the direction
> settled in `PLAN.md`; the user explicitly opted out of a design interview round. Every
> inference is marked **[inferred]**. Facts stated by the user are unmarked.

## Platform

android

## Stack

**Delegated.** The user fixed the two halves — "the engine is in Rust" and "it has to be an
Android app" — and left the framework to me. Chosen: a Rust `cdylib` engine reached over JNI,
with a Kotlin + Jetpack Compose app on the Android edge. No FFmpeg: Android's own hardware
decoders handle the formats phones actually record (H.264, HEVC, VP9).

## Users

**[inferred]** One person, on their own phone, who has just recorded or downloaded a clip and
wants stills out of it without opening an editor. The job is narrow and immediate: turn moving
pictures into a set of usable photographs.

**[inferred]** The user is not a professional colourist or an editor. They will not read a
manual, will not set a codec, and will not care that the work happens in two passes over the
file. What they will care about is that the photos look right, that they land in the gallery
where they expect, and that the app does not take forever.

## Product Purpose

Pick a video, choose how often to sample it, and get every sampled frame as a separate photo
in the phone's gallery.

Success means: the user picks a video, drags one number, taps one button, and later finds a
folder of full-resolution photographs named so that each one's timecode is obvious.

## Positioning

**[inferred]** The mechanism that a neighbouring app cannot truthfully copy: the app samples
against the video's *real* frame timestamps rather than blind-seeking to a wall-clock position.
Every frame in the file is enumerated without decoding, each interval mark is matched to the
frame genuinely nearest to it, and only then is the video decoded once, end to end.

Two consequences follow, and both are user-visible:

- The interval is honoured as a sampling of the film's own cadence. A 0.2 s interval on a
  30 fps video lands on 0.2 s intervals; on a 10 fps video it lands on the closest frame the
  film actually has, and it says so.
- The output is original resolution and original colour, never a re-encode of a scaled proxy.

## Operating Context

**[inferred]** One-handed, in a dim room, immediately after filming. The phone is probably
still in the other hand.

**[inferred]** The photographs are the point; the app is a means. It should feel like a
darkroom tool, not like a photo-sharing product.

## Capabilities and Constraints

Confirmed:

- Output is individual JPEG files written to the system gallery through MediaStore, grouped
  into a per-video album under `Pictures/Frame Grabber/`.
- Original resolution is preserved; JPEG quality 90.
- The sample interval is user-controlled (the example given was every 0.2 s). The engine
  accepts 100 ms to 60 s and caps a single run at 10,000 photographs.
- Output filenames carry both the capture order and the source timecode, e.g.
  `frame_00042_00m00s200.jpg`.
- The engine is Rust; the Android framework edge is Kotlin.
- `minSdk 29` (Android 10), so every write goes through scoped storage and no legacy path is
  needed.
- Shipping ABIs: `arm64-v8a`, `armeabi-v7a`, `x86_64`.

**[inferred]** Rotated phone video must come out upright. Phone cameras store portrait video
as landscape frames plus a rotation hint, so the engine turns the frame before encoding.

## Brand Commitments

- The product is called **Frame Grabber**.
- **[inferred]** The interface must be high-craft and must not read as generic AI app design:
  no stock card grids, no eyebrow labels, no emoji standing in for an icon system, no
  decorative gradients.
- **[inferred]** Monospace is reserved for measurements — timecodes, counts, dimensions — and
  is never used as costume.

## Evidence on Hand

None. There are no testimonials, customers, benchmarks, usage figures, or marketing claims,
and none may be invented. The only content the product ever shows is the user's own video and
the frames it produces.

## Product Principles

1. **The photograph is the product.** Every pixel of attention goes to the frame the user is
   looking at; the chrome is quiet.
2. **Measurements are exact.** Counts, intervals and timecodes are shown as numbers, in a
   typeface made for lining up, not approximated for charm.
3. **The original survives.** The output is the video's own pixels at its own resolution,
   turned upright, not a compressed copy of a copy.
4. **One decision at a time.** The screen asks for a video, then an interval, then lets the
   work run. Nothing else competes for attention.
5. **Say what happened.** When a run finishes, the app states how many photographs were
   written and where. When something fails, it names the problem and the way out.

## Accessibility & Inclusion

**[inferred]** Material 3's baseline: 48 dp minimum touch targets, semantic labels for every
control, a dark theme that is designed rather than inverted, and the system font-size setting
honoured. The dark ground is not a style choice alone — a tool used in dim rooms should not
blast white light at the user, and a bright screen ruins the appraisal of a photograph on the
same screen.
