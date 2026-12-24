# How the shot is worked out

The table is 2540 by 1270 mm and each ball has a radius of 28.6 mm.

## Contact point
To send a ball towards a pocket, the white ball must touch it from directly behind that line.
Its centre at contact (the "ghost ball") is two radii back from the object ball:

    G = B - 2r * unit(P - B)

`B` is the object ball and `P` the pocket. The aim line runs from the white ball to `G`.

## Which shots count
For every ball and every pocket, a shot is kept only if:

- the ball can enter the pocket at that angle (within 50 degrees at corners, 60 at the middle);
- the contact point is on the table;
- the cut angle is 75 degrees or less;
- neither the white ball nor the object ball hits another ball on the way.

## Bank shots
The pocket is mirrored across a cushion and the ball is aimed at that reflection. The bounce must
land on cushion, away from the pocket mouths, and the returning ball must miss the white ball.

## White ball after contact
With no spin, the white ball leaves at right angles to the object ball's line. It travels further
the thinner the cut. If that path reaches a pocket, the shot is flagged as a scratch risk.

## Ranking
Lower is easier: cut angle counts most, then total distance, with penalties for a bank and for a
scratch risk.

## Table and ball detection (`FrameDetector`)
Both Kotlin and Swift engines include a zero-dependency detector operating on downscaled ARGB
frames (~480 px wide):

1. **Felt color estimation:** Samples the central 56% of the frame, bins saturated pixels by HSV
   hue, and picks the dominant hue as the table felt (handles blue, red, green, and teal tables
   plus subtle gradients/watermarks).
2. **Table bounds:** Counts felt pixels per row and column, keeping the longest contiguous spans
   and checking the aspect ratio (`1.45`–`2.55`). Result is stored as normalized `TableBounds`
   (`0..1`).
3. **Ball blobs:** Inside the felt (inset slightly from pocket mouths), marks pixels that differ
   strongly from the felt color, runs 4-connected component clustering, and filters by expected ball
   area, bounding box size, and fill ratio.
4. **Cue ball selection:** Picks the brightest low-saturation blob (`whiteFraction >= 0.25`,
   `meanV >= 0.65`) as the cue ball; remaining blobs become object balls (up to 15).
5. **Coordinate mapping:** Projects detected centers into `2540 × 1270` mm for `ShotSolver`, then
   projects computed paths back through `TableBounds.toNormalized` to align the overlay over the
   screen or screenshot.

## Live analysis modes
- **Android (`OverlayService`):** Captures frames at ~7 FPS via `MediaProjection`, runs
  `FrameDetector` + `ShotSolver` off the main thread, applies mild hysteresis smoothing so the
  auto-selected best shot does not flicker on near-ties, and renders a non-touchable
  (`FLAG_NOT_TOUCHABLE`) overlay aligned via `TableBounds`.
- **iOS (`LiveCameraView`):** Captures live frames from `AVCaptureSession` (`360 px` wide
  downsampled BGRA buffer), runs `FrameDetector` + `ShotSolver` on a background queue with the
  same hysteresis smoothing, and draws the adjustable-opacity guide directly over the live camera
  preview.
- **OS sandbox constraint:** Neither Android nor iOS permits reading another app's pixels silently
  without OS-level user consent (`MediaProjection` / `ReplayKit`).

## Two copies of the engine
`engine/` (Kotlin) and `ios/Engine/` (Swift) implement the same shot rules, `FrameDetector`, and
matching unit test suites. Change both together.
