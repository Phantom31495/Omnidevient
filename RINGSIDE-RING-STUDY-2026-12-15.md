# Ringside ring — study + house adoption (2026-12-15)

His order (live call 22:13–22:14 CST): fix our ring button's color
scheme — "I cannot read the text" — and learn the ring from the
launcher he was on: Ringside Launcher, current HOME holder
[verified 2026-12-15 22:06, cmd role].

## What Ringside is (firsthand, APK on-phone)
- `com.ringside.launcher` v2.16.2 (117), minSdk 32, targetSdk 36,
  installed 2026-12-14. Base APK 64 MB + arm64/xxhdpi splits.
- Compose app, obfuscated; the ring is drawn with custom AGSL
  shaders (shader source strings in dex), not stock widgets.
- Declares accessibility + notification-listener services,
  Shizuku API permission, mic, calendar, usage stats, READ_LOGS.
  (Slot-map material; not this note's subject.)

## How its ring works (mechanism, from dex/shader evidence)
- **Hoops, not segments:** app icons run along concentric circular
  bands ("ringHoops", `ringGapDp` spacing, `hubSizeDp` centre hub).
  A generated band texture is "unwrapped and bent onto each
  circle" — pattern repeats evenly around the ring.
- **Hub at centre, rings at screen edge:** circles meet the screen
  edge so often only half the ring shows; the hub art is designed
  to read cut in half. Readability is designed for partial view.
- **Glass bevel shader:** quarter-circle bevel, rim light on the
  light-facing edge, refraction/magnification through the rim,
  milk/sheen — the ring reads as a physical rounded lip with a
  bright rim against whatever is behind it. The edge contrast
  comes from the rim highlight + darkened rim shading
  (`rgb * (1 - 0.38*rim)`), not from flat color.
- **Icons carry identity, labels support:** full-color app icons
  on the band are the primary readable element; no tiny text is
  load-bearing. Nothing important is rendered small and dim.

## The lesson for our ring
Ringside never asks small dim text to do the work: big glyphs,
bright rim against a darkened ground, designed to read at a
glance and even half-off-screen. Our Sense radial did the
opposite: white labels on 168-alpha mid-tone segments over
arbitrary apps, shrinking to 8px, and the pill dimmed to 0.38
alpha during calls/typing (~3.2:1) — exactly when he looks at it.

## Fix applied in source (2026-12-15, SenseRadialView.kt only)
Already landed by the sibling fix lane; verified in source by
this lane, values read firsthand:
- `DIM_ALPHA` 0.38 → 0.72 (pill stays legible while dimmed).
- Segment ground: 168-alpha mid-tone → 238-alpha, darkened 0.28.
  White-label contrast, worst case (over a white app behind),
  Spaces palette: inner 7.5:1, middle 7.8:1, outer 9.2:1 —
  WCAG AAA. (Computed 2026-12-15 from Themes.kt tokens.)
- Labels bold + dark halo (shadow layer), size band*0.26 → 0.32,
  shrink floor 8px → 12px; centre label maxR*0.085 → 0.105 bold,
  floor 13px; pill glow stroke 5 → 7px. Haptics unchanged.
- Build lane: include as-is, do not revert (see
  BUNDLE-NEXT-BUILD.md). No competing build from this lane.

## Adopted into house design (Nexus/Omni ring standard)
1. Ring ground near-opaque and darkened; text white bold + halo;
   ≥7:1 worst-case over any background, computed not eyeballed.
2. No label below 12px; centre verdict label is the big readable
   element (Ringside's hub lesson).
3. Bright rim stroke carries edge contrast against any app.
4. Dim states floor at 0.72 alpha — quiet, never unreadable.
5. Future Nexus ring face: hoops-of-icons option studied here;
   icon-first, text supporting, half-off-edge safe.

## Proof status
- Before: `~/workspace/your_files/screen-now/screen-now.png`
  (2026-12-15 22:12, low-contrast Sense pill on his screen).
- After: owed at install — pill + radial screenshots in
  `design/shots/` per BUNDLE-NEXT-BUILD ship sequence. Source
  fix is NOT claimed as on-device proof.

## BEHAVIOUR parity (his correction 22:16: "work the way it works")
Extracted firsthand from Ringside v2.16.2 APK (jadx + its tour
strings; mechanism only, no code copied). Full spec was
/tmp/ringside-behavior.md (extraction lane). Ringside ring =
persistent edge half-ring, 6/10/14 slots, hub 40dp. Two models:
(A) drag-turn 1:1 with finger angle, fling decay 4.62/s into
spring settle, snap slot-centre to thumb, release does NOT
launch, tap icon launches; (B) Finger Control: hold hub, slide
without lifting, release launches, slide far inward cancels.
Slot ticks velocity-scaled (faster=weaker, floor 0.4x, 45ms
rate limit). Double-tap hub collapses. Rotation persists.

Implemented in ours 2026-12-15 (SenseRadialView + SenseGeometry
pure math, headless tests green, RadialView compiles vs
android-35): hold-open = Finger Control (slide, release
launches, centre release cancels); tap-open = drag-turn + tap
(grabbed ring turns 1:1, fling travel v/4.62, snap slot-centre
to thumb angle, release after turn settles never launches, tap
segment launches, double-tap centre collapses, single centre
tap stays open); velocity-scaled slot ticks 14ms/45ms limit;
per-ring rotation persists across opens; ACTION_CANCEL never
fires (was: fired).

### Checklist Ringside vs ours (graded, function-parity law)
| Behaviour | Grade | Proof |
|---|---|---|
| Drag-turn 1:1 angular, grabbed ring only | PARTIAL | code+compile; on-device owed |
| Fling decay 4.62/s + snap-to-slot | PARTIAL | math tests green; spring ζ/k approximated by decelerate tween, not true spring |
| Release after turn ≠ launch; tap launches | PARTIAL | code; on-device owed |
| Finger Control hold-slide-release launches | PARTIAL | code; pointing-stick gain/cursor NOT adopted (direct steering instead) |
| Cancel: centre release / system cancel | PARTIAL | code; inward-distance hysteresis not adopted |
| Slot ticks velocity-scaled, 45ms limit | PARTIAL | formula exact, tests green; tick sound absent, motor feel unproven |
| Double-tap hub collapse | PARTIAL | centre double-tap; single centre tap stays open (Ringside: all-apps) |
| Rotation persists per ring | PARTIAL | in-view across opens; not persisted across process death (Ringside: persisted) |
| Persistent edge half-ring, 6/10/14 slots | MISSING | ours is popup 340dp 4/≤8/5 — Nexus face work, not this slice |
| Collapse materials 560–900ms stagger | DESIGN-ONLY→MISSING | ours 220/150ms decelerate; deliberate (popup speed) |
| Long-press icon edit / reorder / pinch | MISSING | not adopted |
Nothing EXACT until on-device proof at install. Feel items
(tick strength on S24 motor, his Ringside config vs defaults)
UNKNOWN — observation needs his launcher screen, staged not
taken during call.
