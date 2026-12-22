# Glass changes to nagomi

Vendored from [msk1039/nagomi](https://github.com/msk1039/nagomi) at commit `01e93a4` (2026-09-29), PolyForm
Noncommercial 1.0.0 (see `LICENSE`; non-commercial use only). Used as Glass's Fire TV
screensaver. Built with `..\build.ps1` into `GP-Launcher/launcher/app/src/main/assets/nagomi/`.

Only the pond itself is kept: the web app around it is gone (see "Removed" below).

- `src/main.ts`: a JSON `structuredClone` fallback for WebViews older than Chrome 98, then loads `tv-main.ts`.
- `src/tv.ts`: URL options (`seed`, `weather`, `rain`, `giant`) and `tvRandom(salt)` seeded generators.
- `src/tv-main.ts`: UI-free pond (no React, sound, analytics or saved settings), 30 fps, and
  `window.glassTv.setWeather(id, rain)` (fade through black) for live sky changes from Android.
  Hardened fork (crash101g): the 480x270 pond is stretched to the screen with smooth scaling instead of
  `image-rendering: pixelated` (soft edges instead of 4x4 blocks on 1080p, same frame rate). Drawing at 2x
  (960x540) was tried and dropped: the Fire TV Stick 4K's GPU fell from ~16 to ~6 fps.
- `src/tv-randomize.ts`: random koi count, sizes, tiny-fish schools, lotus leaves/flowers and duckweed per seed;
  larger tiny fish and butterflies and longer, wider rain rings for viewing from across a room.
  Collections are written field by field (the store only validates leaf values).
- `src/fish-appearance.ts`: random variety per fish with a slight colour shift; the giant is gold (kin showa) or
  platinum (hariwake) with its own saddles and sumi spots (`GIANT_PATCHES`).
- `src/weather.ts`, `src/weather-pass.ts`: two optional preset terms, `haze`/`hazeColor` (drifting fog, used by mist
  and lightly by overcast) and `grade`/`gradeColor` (a one-hue luminance grade: amber sunset, blue moonlight). Sunset,
  overcast, mist, deep-clear and moonlight retuned so each reads differently at a glance; `setPreset(id, immediate)`
  lets the screensaver open straight on its sky instead of fading in from sunny.
- `src/koi.ts`: fish 0 becomes the giant koi (about 2.6x length, slower, wider turns) when `giant=1`.
- `src/school.ts`: seeded from the session seed instead of the fixed `0x00c0ffee`.
- `src/water-surface.ts`: each ring's radius, fade and strength are worked out once per frame on the CPU instead of
  per pixel (same result), and on TV pixels skip rings whose band is too far away to matter. TV rain is 14 drops/s
  with up to 24 rings: at 32 drops/s (~58 rings) the stick's GPU dropped the pond to ~15 fps in rain.

## Removed

Nothing on a TV can tap the pond or open a settings panel, so the web app's parts went (4.5):

- The React interface (`app.tsx`, `web-main.tsx`, `components/`, `hooks/`, the settings panels, `styles.css`), the
  river sound, saved settings (`settings/persistence.ts`, `performance-prefs.ts`) and the hosting files (`public/`,
  `wrangler.jsonc`), with their packages: only `three` is left, plus `vite`, `vitest` and `typescript` to build and
  test.
- Tap and keyboard play: calling the koi to a point, scattering them, tiny fish fleeing, and touch ripples, with their
  settings (`callResponse`, `callRise*`, `flee`, `ripples.types.touch`, `touchWeight`). Ripples now come from rain
  and feeding koi only.
- The store's undo/redo, React snapshots and per-path listeners (`settings/store.ts`), and the panel-only settings
  metadata (`keepsFamilyPreview`, section titles and groups).
- The `?tv` switch: everything that was TV-only is now simply how the pond works.
