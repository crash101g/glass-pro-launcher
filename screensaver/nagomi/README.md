# nagomi (Glass Pro Launcher's koi pond)

A procedurally animated koi pond, used as Glass Pro Launcher's screensaver. The fish swim on their own, change
depth, school and feed at the surface; ripples, currents, lotus leaves, duckweed, butterflies and changing weather
make the pond feel alive.

The fish are not following a recorded animation. Each fish uses a few simple rules to decide where to swim, how
quickly to turn, and how its body and tail should bend, worked out continuously while you watch. This is called
**procedural animation**. New to it? Read [How Nagomi works](docs/how-it-works.md).

Based on [msk1039/nagomi](https://github.com/msk1039/nagomi) (PolyForm Noncommercial 1.0.0, see `LICENSE`). What
changed for the TV, and what was taken out, is in [GLASS-CHANGES.md](GLASS-CHANGES.md).

## Build

From the `screensaver` folder, with Node.js installed:

```powershell
.\build.ps1
```

It type-checks the pond and builds it into the APK's assets (`GP-Launcher/launcher/app/src/main/assets/nagomi`),
which are committed, so building the APK itself doesn't need Node.

## Test

```powershell
npm test
```

## Tune

Every setting (fish counts and sizes, koi colours, water, lotus leaves, flowers, shadows) is declared in
`src/settings/definition.ts`; `src/tv-randomize.ts` deals a fresh random pond each start.
