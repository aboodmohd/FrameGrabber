# Surface Brief: Frame Grabber Main Screen

## Scope

Primary surface: the single screen where the user picks a video, sets the sampling interval,
and runs the extraction.

## Visitor Mode

Operate — the visitor came to get a job done.

## Audience, Job, Action

One person, their phone, a clip they just recorded or downloaded. The job: turn moving pictures
into a set of usable photographs.

Action: pick video → set interval → run → find photos in gallery.

## Chosen Direction (Assigned: Candidate 6 of 7 Grounded)

**Seed:** `seed:91b4cfd8190ebd36`

**Grounded candidate 6:** A **darkroom contact sheet under a safelight** — the artifact a
photographer actually uses to review a roll of film.

### THESIS

The screen is a contact sheet in progress. The video preview is the strip of negatives; the
sample ruler is the photographer's grease pencil marking every frame that will become a print.
The amber accent is the safelight — the only colour allowed where the work happens. The world
lends type (monospace for measurements), palette (amber on warm near-black), density (tight
contact sheet, generous shell), and one signature move (the sample ruler lights left-to-right
as frames land). It refuses the category default of a card grid with decorative gradients.

### OWN-WORLD

- **Palette:** Warm near-black ground (`#0E0D0B`), tonal surfaces (`#171512`, `#1E1B16`,
  `#272219`), paper white (`#F4EEE3`) for the one thing that matters — the photograph. Amber
  (`#F2A03D`) as the single committed accent, used for the active state of the primary action,
  the live ticks on the sample ruler, and the capture counter. Sage (`#9DBA92`) for the
  finished state; Rust (`#E8734F`) for failure.
- **Type:** Material 3 type scale for UI text; `MeasurementStyle` (monospace, tabular figures)
  for timecodes, intervals, counts, dimensions. No display face, no tracking below -0.02em.
- **Density:** The shell (top app bar, interval control) breathes — 24 dp vertical rhythm.
  The contact sheet area is tight: frames touch like film perforations, 2 dp gaps.
- **Motion:** One authored moment — the sample ruler. A frame lands, its tick fills amber,
  the strip of captured thumbnails advances one cell. Everything else is standard Material
  motion (fade-through, shared-axis). Reduced-motion honoured as instant cut.
- **Components:** Material 3 components only — top app bar, slider, filled tonal button,
  progress indicator, snackbars. No custom chrome.

### STORY

The visitor opens the app and sees a dark lightbox. One action in the top bar: Pick video.
After picking, the video's first frame appears with its name and duration underneath. A single
slider sets the interval; its value reads in monospace (0.2 s). The sample ruler underneath
shows faint perforation marks — one per photograph that will be produced. The amber Start
button is the only coloured thing. Tap it: the ruler lights left-to-right, the counter ticks,
a rolling strip of captured thumbnails appears along the bottom. When the last frame lands,
the button turns sage, the snackbar says "300 photographs in Pictures/Frame Grabber/Clip Name",
and the button reads "Open gallery". The job is done.

### FIRST VIEWPORT

Top app bar: "Frame Grabber" in titleLarge, Pick Video action on the right.

Center: Video preview area — 16:9, dark surface, first frame or placeholder. Under it, two
lines: video name (bodyMedium), duration + dimensions (labelSmall, monospace).

Interval control row: "Interval" label (labelMedium), slider (100 ms – 60 s, log scale),
value in `MeasurementStyle` (e.g. "0.2 s").

Sample ruler: full-width strip of perforation marks — one tick per output frame, amber fill
grows left-to-right as frames land. Perforation pattern: pairs of small circles at 4 dp
centers, 12 dp apart, repeated.

Capture strip (initially hidden): horizontal scrolling row of 96 dp square thumbnails, newest
on the right, 8 dp gap. Appears when the first frame lands.

Primary button: Full-width, tonal filled, amber when ready, sage when finished, rust on
error. Label: "Start" → "Capturing 12/300" → "Open gallery". 56 dp height, 48 dp minimum
touch target met.

### FORM

Grounded candidate 6. Seed reference: `seed:91b4cfd8190ebd36`.

### FINISH

Unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict,
DESIGN.md, and every shipping raster carrying its provenance.

## Challenger Verdicts

| # | Source ID | Verdict | Raise (discipline kept) |
|---|-----------|---------|-------------------------|
| 1 | signals-instruments-split-flap-concourse | Declined | Row-wise cascade as the signature move — the sample ruler updates per-frame, not per-screen |
| 2 | design-annual-s-plate-section | Declined | Registration furniture as chrome — perforation marks on the ruler are functional, not decorative |
| 3 | notation-diagram-systems-orienteering-map | Declined | Fixed metric scale beneath the work — the contact sheet is the work, not a map of it |
| 4 | wayfinding-cartography-signage-midnight-transit-diagram | Declined | Burning line as selection — the active frame on the ruler is a filled tick, not a coloured line |
| 5 | pop-culture-shelf-character-goods-catalog | Declined | Ranked grid of cells — the strip of thumbnails is chronological, not ranked |
| 6 | brand-identity-canon-saville-catalog-sleeve | Competitive (holds product clarity) | Coded strip as label — the interval value reads as a monospace code, not a friendly number; active item decoded to full colour — the current frame on the ruler is the only amber thing |

## Unresolved Decisions

- None. The direction is fully specified for the first surface.