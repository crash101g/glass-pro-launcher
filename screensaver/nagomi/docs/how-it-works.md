# How Nagomi works

Nagomi is a procedural koi pond, here running as Glass Pro Launcher's screensaver. The fish are not videos, GIFs, or a long
list of drawings. The program decides how they move and draws their current
shape while it is running.

You do not need animation or graphics knowledge to understand this guide.

## What “procedural” means

A traditional animation is like playing a recorded dance. Every movement was
prepared earlier.

A procedural animation is more like giving a dancer a set of rules:

- Move calmly most of the time.
- Keep some distance from other dancers.
- Avoid the edge of the stage.
- Move the body more strongly when moving faster.

The computer applies these rules many times each second. The result looks
alive because the next pose comes from the current situation, not from a
repeating animation clip.

Nagomi is a rule-based simulation. It is not an AI model, a biological koi
simulation, or a complete simulation of real water.

## The short version

Every displayed frame follows the same pipeline:

```text
fish decisions → movement → flexible body shape
     ↓
pond bed → shadows → fish → water → plants → weather
     ↓
final pixels on the screen
```

The simulation and drawing code are separate. The simulation answers “where
should the fish be?” The renderer answers “what should that look like?”

## 1. Each fish has its own state

Every koi stores values such as its position, direction, speed, size, depth,
and personality. It also has one current swimming state:

| State | What you see |
| --- | --- |
| Glide | Normal, relaxed swimming |
| Coast | Slowing down with little tail movement |
| Hover | Almost staying in one place |
| Burst | A short, fast movement |
| Pivot | A slower but sharper turn |

Each fish changes state at a different time. It also starts with slightly
different speed, size, turning strength, and responsiveness. This is why the
school does not move as one synchronized group.

The random choices use repeatable number generators. They add variation, but
they do not replace the movement rules or randomly teleport fish around.

## 2. Simple intentions create natural movement

A fish does not select its final path in advance. It combines several small
intentions:

- **Wander:** continue forward with a slow changing turn.
- **Cohesion:** stay loosely connected to nearby fish.
- **Alignment:** prefer a direction similar to nearby fish.
- **Separation:** move away before fish overlap.
- **Edge avoidance:** turn back before leaving the pond.

These intentions can disagree. For example, a fish can want to stay with its
neighbours while also turning away from the edge. The program gives every intention a weight,
combines them, and turns smoothly toward the result.

The speed and direction are changed gradually. Assigning them instantly would
make the koi look like sliding icons instead of swimming animals.

## 3. A flexible spine creates the swimming pose

Each koi has a chain of 14 invisible points from its head to its tail. This
chain is its procedural spine.

The head follows the movement rules. Every point behind it follows the point
in front while keeping a fixed distance. Points near the tail respond more
loosely, which produces follow-through during a turn.

A sideways wave is then added along the spine. The wave is small near the head
and large near the tail. Faster fish and burst movements increase the tail
effort. The renderer builds the body, fins, markings, and tail around this
changing spine.

This means one fish shape can produce thousands of poses without storing
thousands of images.

## 4. Fish can move through depth

Depth is another changing value on each fish. A shallow fish looks brighter
and closer to the surface. A deeper fish receives stronger water tinting and a
different shadow strength.

Fish spend varying amounts of time near the surface or deeper in the pond.
The depth changes smoothly, so they do not suddenly jump between two visual
styles.

## 5. Ripples come from rain and feeding koi

A calm koi near the surface sometimes gulps at it, leaving a small ring at its
mouth. In rain, drops land at random spots across the pond. Each ripple is an
expanding ring that fades as it grows; the water surface bends the scene below
along each ring, and floating duckweed drifts as the rings pass under it.

## 6. The water is made from layers

Three.js draws the pond in several passes rather than as one flat picture:

1. The pond bed creates the deep and shallow colors.
2. Plant and fish shadows are added in their correct depth order.
3. Large koi and tiny schools are drawn.
4. The water surface adds currents, tint, refraction, and ripple distortion.
5. Lotus leaves, flowers, duckweed, and butterflies are placed above it.
6. The selected weather applies the final light, color, clouds, or rain.

Intermediate render textures let the water distort the underwater scene
without also distorting objects that float above the surface.

## 7. Weather and settings change the rules

Weather presets are more than colored filters. A preset supplies final values
for selected koi, pond-bed, and water settings. Changing weather overwrites
only those fields; everything else (such as the random pond the screensaver
deals at start) stays as it is.

Every setting is declared once, in
[`src/settings/definition.ts`](../src/settings/definition.ts): its default,
valid range, and which subsystem should refresh when it changes. A single store
([`src/settings/store.ts`](../src/settings/store.ts)) computes each setting's
effective value as `defaults ⊕ weather ⊕ overrides`, writes it into one
mutable object (`store.live`), and notifies the affected subsystem.

[`src/config.ts`](../src/config.ts) re-exports pieces of `store.live` under
their old names (`FISH`, `WATER`, `LOTUS_LEAVES`, …) so the simulation and
renderer keep reading plain objects every frame.

**To add a setting:** add a node in `src/settings/definition.ts` with its
bounds and, if a subsystem needs to react to it, an `effect` tag. If that tag
is new, add a handler for it in `src/settings/effects.ts`.

## Why the pond stays responsive

The logical pond is only `480 × 270` pixels and is scaled to the screen. The
simulation uses a fixed 60 updates per second, which keeps movement stable even
when the display frame rate changes.

On a TV the pond is drawn at 30 fps. The simulation still steps at 60 Hz;
the lower cap just runs more steps per drawn frame.

The renderer also reuses geometry buffers, fish objects, ripples, and render
targets instead of creating new ones every frame. This keeps allocation and
garbage-collection work low.

## Source map

| File | Responsibility |
| --- | --- |
| [`src/tv-main.ts`](../src/tv-main.ts) | Runs the update/render loop for the TV screensaver |
| [`src/tv-randomize.ts`](../src/tv-randomize.ts) | Deals a fresh random pond each start |
| [`src/koi.ts`](../src/koi.ts) | Stores the state of one koi |
| [`src/school.ts`](../src/school.ts) | Controls behavior, steering, depth, and interactions |
| [`src/fish-renderer.ts`](../src/fish-renderer.ts) | Builds fish geometry and combines render layers |
| [`src/water-surface.ts`](../src/water-surface.ts) | Draws currents, tint, and surface distortion |
| [`src/ripple-system.ts`](../src/ripple-system.ts) | Manages reusable ripple events |
| [`src/lotus-leaves.ts`](../src/lotus-leaves.ts) | Builds lotus leaves, flowers, and their shadows |
| [`src/weather.ts`](../src/weather.ts) | Defines the visual weather presets |
| [`src/config.ts`](../src/config.ts) | Re-exports the live settings tree under their old names |
| [`src/settings/definition.ts`](../src/settings/definition.ts) | Declares every setting: default, bounds, effect |
| [`src/settings/store.ts`](../src/settings/store.ts) | Layers defaults, weather, and overrides into one live object |

The important idea is simple: many small rules run continuously, and their
combined result creates the feeling of a living pond.
