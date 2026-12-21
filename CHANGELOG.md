# Changelog

What changed in each version. From 1.3 this is a personal fork: versions are built and installed here (see
[RELEASING.md](RELEASING.md)); 1.2.2 and earlier are upstream Glass TV releases.

## 5.0 · 2026-12-20

### Added

- **No-computer ADB now works across Android 7 to the latest Android TV, Google TV and Fire TV.** Both **Direct
  Connection** (port 5555 on Fire TV and Android TV) and **Pairing Code Connection** (6-digit Wireless Debugging on
  Google TV and Android 11+) now support both permission setup and running ADB Shell commands, whether you run them
  from the TV or from your phone. Once paired over Wireless Debugging, commands run straight over encrypted TLS with
  no VPN prompt and no port 5555 needed; devices without Wireless Debugging fall back seamlessly to Direct Connection.
- **Full 11-language support for Wireless Debugging.** Every Wireless Debugging pairing prompt, status message and
  error notice is now translated across all 11 languages.

### Changed

- **An even smaller download (927 KB).** Release builds now run with full code shrinking and optimization alongside
  unused-asset cleanup, bringing the APK down from ~1.1 MB to **927 KB** while also hardening release security
  (`debuggable` disabled).
- **Cleaner TV ADB Shell menu.** When **Settings › ADB Shell** shows a green dot (all permissions granted), the
  redundant **Set up permissions again** option is hidden so you go straight to **Run a command**. If permissions are
  ever lost, the red dot brings the setup option back.
- **Simpler header and clearer ADB controls on the phone page.** The device line under the title now reads cleanly
  (for example, `Android TV 14 · Performance`) without resolution or API numbers. ADB methods are clearly labelled
  **Direct Connection (Fire TV / Android TV)** and **Pairing Code Connection (Google TV / Android 11+)**, and the Pair
  and Run buttons only highlight once input is ready.
- **More breathing room in the app grid.** Grid rows are slightly taller so the focus frame never crowds app labels
  on the row above.
- **More reliable sync and tighter security under the hood.** Replaced deprecated multi-process preferences with an
  atomic shared state store between the TV and phone companion, added a busy guard so overlapping phone ADB commands
  don't clobber each other, enforced HTTPS-only connections for self-updates and GitHub Subscriptions, and split media,
  top-bar status and phone command routing into dedicated modules.

### Fixed

- **First-launch language selection and intro flow.** Picking a language on a fresh install now applies immediately to
  the welcome intro, with no brief flash of the home screen in between and protection against accidental remote presses.
- **More reliable file pickers on the phone page.** Improved file-input handling for Push APK and backup import across
  mobile browsers, with upfront upload size validation.

## 4.7.7 · 2026-12-19

### Changed

- **Push APK shows activity while installing.** The progress bar now keeps moving during the waiting and TV confirmation
  stages so it's clear Android is still finishing the install in the background.

## 4.7.6 · 2026-12-19

### Fixed

- **Push APK lets every phone pick `.apk`, `.apks` and `.xapk` files.** Some mobile file pickers greyed out APK files
  because of the browser's file-type filter; the filter is now removed while the page and TV still validate the file
  extension and ZIP header.

## 4.7.5 · 2026-12-19

### Fixed

- **System Home stays on the TV's own home screen.** Glass Pro Launcher now checks each launcher's runtime enabled
  state before picking the TV's original home (on Fire OS, `HomeActivity_vNext` ships disabled in its manifest and is
  enabled at runtime), and no longer lets Fire OS's `HomeStarterActivity` trampoline end the visit and jump back.

## 4.7.4 · 2026-12-18

### Fixed

- **No Network page after a restart on Fire TV sticks.** On Wi-Fi, an app that starts a VPN at boot (some Home
  button tools do) can make Fire OS open its Network page while Wi-Fi is still connecting, and it stayed up over
  Glass Pro Launcher. Glass Pro Launcher never starts one at boot, but in the first two minutes after boot it now
  comes back over that page (at most three times). Opening it yourself works as before: from the Wi-Fi pill, from
  Fire OS Settings, or from another app. Fire OS 7 and 8 with the Home button service on.

## 4.7.3 · 2026-12-17

### Fixed

- **A long name slides on every song change.** After a shorter song, Now Playing cut the next name down to the
  shorter song's width and often didn't slide it; it now uses the full width, and the pill ends
  12dp after the shortened name, as the art starts 12dp in. A song that changes while the dock is
  away slides its name when the dock comes back, not unseen. The time pill's name slides again when the next song
  comes while the last name is still up, or the artist arrives a moment after the title, and rests on the shortened
  name for a moment before the time comes back.
- **Back to Glass Pro Launcher right after an update (Fire OS 6 and 7).** An update closes Glass Pro Launcher, and
  the app used before showed for a few seconds until the Home button service was back. On Android 9 and older Glass
  Pro Launcher now opens itself the moment the update is in; newer Fire OS doesn't allow that, so there the service
  still brings it back.
- **Now Playing keeps still between songs.** Players that send an update every second no longer restart its spring
  to a new width, and pausing as a long name fades back leaves it dimmed as it should be.

## 4.7.2 · 2026-12-17

### Changed

- **Now Playing fits the song.** The pill is as wide as the title and artist need (up to the same cap as before), so
  a short one no longer trails empty space; it springs to the new width when the song changes. The art and the end of
  the text both sit 12dp in from the pill's ends, so the inside looks centred; the compact clock's time pill does the
  same with its art and beat.
- **A long name slides once.** When the title and artist don't fit, Now Playing waits a moment, then slides them from
  start to end, once, with the edges fading out, and comes back to the shortened name. It does this for a new song
  and when the focus lands on it. The time pill's song name (compact clock) does the same, and the time waits for it
  to finish (12 seconds at most; a very long name slides faster).

## 4.7.1 · 2026-12-17

### Fixed

- **Notices on the left.** With the compact clock on the left (**Dock's left edge** or **Top left**), notices such as
  downloading an update, an app placed or hidden still lined up with the buttons' right edge and grew leftwards, so a
  long one could run off the screen. They now line up with the left edge, under the time pill, and grow to the right.

## 4.7 · 2026-12-17

### Added

- **The time pill shows what's playing.** With the compact clock and music playing, the time pill grows like the
  Dynamic Island: the album art before the time and a little beat after it, which lies down to three dots when
  paused. A new song shows its name in the pill for 5 seconds, then the time comes back. It grows towards the dock's
  middle and never changes height, so it stays level with the dock, and in the corner when the dock fades.
- **Rewind and fast-forward skip songs on the home screen.** With something playing or paused, the remote's
  rewind and fast-forward keys (and skip back / forward, where a remote has them) go to the previous and next
  song or video (many players, Spotify among them, ignore those keys from the background). One step per press;
  inside an app the keys work as that app decides.
- **The compact clock on the left.** On the phone page, **Position** now has four choices: **Dock's left edge** and
  **Dock's right edge** line the time pill and the buttons up with that edge of the dock (and move the pill into that corner
  when the dock fades), **Top left** and **Top right** keep them near that corner. On the left everything is
  mirrored: the buttons fly out to the right, menus and the QR panel hang from a button's left edge. Opening the
  buttons still lands on QR, as on the right. The pill sits at the same heights on either side.

### Changed

- **Now Playing goes a minute after the music stops.** Paused or stopped for a minute, the pill (and the time
  pill's art and beat) goes; playing again brings it back.
- **Reordering on the phone saves once, with Done.** Each move used to save at once ("Saved" over and over, and the
  TV redrawing each time); now moving apps only changes the page, **Done** sends the new order once and **Cancel**
  leaves the TV as it was.
- **Menu on Now Playing does nothing.** It used to pause or play; OK still opens the app.
- **Paused shows as the pause badge only.** Now Playing no longer starts with "Paused ·", so the song's name keeps
  its room; the badge on the art says it's paused.
- **A shorter Display tab on the phone page.** Choices with two or three options sit side by side, with only the
  picked one's explanation under them; **Fade after**, **Fold the buttons back after** and **Effects** are wheels
  like the iPhone's alarm clock, the values either side just peeking in. Notes that said nothing new are gone, and
  every choice, slider and wheel lines up with the text. The clock size shows only with the standard clock (compact
  has no big clock). **Dock glow** is part of the Dock card, as **Glow**; **Apps in the dock** is **Number of apps**
  (4, 5 or 6); the effects resolution is part of **Effects** (as **Resolution**, a wheel, only on TVs that have a
  choice: 1440p and up). Seconds are written out ("10 seconds", not "10 s") and labels lose their brackets
  ("Automatic · Quality", the explanation under it) in every language.

### Fixed

- **Now Playing kept up with the player.** Pausing or a new song sometimes didn't show until you went back to the
  home screen: the player's updates went to a copy of its connection that had been thrown away.

## 4.6 · 2026-12-16

### Added

- **Glass that catches the light.** Every glass panel (the dock, the top-bar buttons, the clock pill and the
  menus) now has a bright bevel along its rim, as glass has on iOS: a crisp line with a soft glow inside it,
  brightest on the side facing the light and again, fainter, on the opposite side. The light comes from the
  focus frame, so the shine follows it as you move around (from the top left with Balanced effects).
  Frosted and basic glass also get a soft light along the top; clear glass gets only the bevel, so it stays
  as see-through as before.
- **Glass with depth.** The glass panels float a little above the background: a soft shadow below and around
  each one (only outside it, so clear glass stays see-through), and the inside of the bottom edge a touch darker,
  as thick glass is. The shadows follow the panels as the page slides, menus pop and the dock fades.
- **A glass focus frame.** The focus frame matches the glass: a lighter sheen, a softer rim and the same bevel,
  brightest at its top-left and bottom-right corners. The rim stays thick enough to see from the sofa.
- **Frosted glass adjusts to your background.** Over a bright picture or video it darkens a little, so white words
  and icons stay readable; over a very dark one it lightens a touch so it still shows. Each panel looks at what is
  behind it, so a picture that is bright at the top and dark at the bottom gets a darker top bar and a lighter
  dock. With a video it follows the video as it plays (where the live blur runs). Basic glass changes only
  slightly; clear glass is left untouched, as any tint would cloud it. With the built-in background nothing
  changes: the glass is already tuned for it.
- **Lighter, more colourful frosted glass.** Frosted glass blurs half as much and is dimmed far less, so it's
  lighter and you can still tell what's behind it, and what shows through is about 40 % more colourful instead
  of going grey, as glass is on iOS: with pictures, and with videos as they play. Over a bright background the
  tone still darkens it enough for white words to read.
- **Glass bends at its edges.** Like thick glass, its edges show what lies just outside them, bent in: an
  orange sky above the dock runs along the dock's top edge and round its corners. Strongest at the very edge,
  fading inwards. Frosted glass bends its blur; clear glass bends the picture itself, like a lens, while its
  middle stays fully see-through (with a picture background; a video keeps clear glass's edges straight).
  On Android 10 and later, the lens also splits the light a little, as real glass does: hard edges in the
  picture get faint red and blue fringes along the rim.
  The lens bends smoothly, with no steps; on Android 10 and later it is drawn in one pass, so it stays light.
  Small glass (the top-bar buttons and the clock) keeps straight edges: a lens there would be too thin to see.
- **Effects instead of device levels.** The phone page's "Device level" is now "Effects", named for what you
  get rather than for your TV: **Performance** (the glass as it was), **Balanced** (the lighter frost, the colour,
  the tone, the light, the depth and the glass focus frame; the light stays above, so nothing redraws as the
  focus moves) and **Quality** (all of it, plus bent edges and the light following the focus). Each choice says
  what it gives. Automatic still picks one from how smoothly your TV runs, and your setting carries over.
  The Portuguese note about live blur no longer shows broken characters.

### Changed

- **Each glass is one material.** With basic glass the dock was a nearly solid dark panel while the top-bar
  buttons were a faint white, so over a colourful background they looked like two different designs. Both now share one
  dark tint: the dock about 70%, the smaller buttons about 50% and their menus about 85% (thickest, so the
  words stay clear), so the background shows through all of them alike, and less than through clear glass.
  Frosted and clear glass follow the same rule: frosted glass's buttons were a faint white beside a dark dock and
  are now the same dark grey, and clear glass's buttons were darker than its dock and are now a little lighter.
- **Frosted glass over a video needs Android 12.** Before Android 12 there's no GPU blur, so frosted glass
  could only show a still blur while the video moved behind it, which looked wrong. On those TVs a video
  background now gets Clear glass (frosted glass over a picture is unchanged), and the phone page greys out
  Frosted with the reason. The slower processor-made live blur, used on Quality before Android 12, is gone.

### Fixed

- **An app's menu no longer sits over its name.** Holding an app in the dock (or pressing Menu) opened its menu
  right over the big app name, which showed through the glass. The name now fades out as the menu pops and
  comes back when it closes, as it already did for the top-bar buttons' menus.
  Moving up from the dock to the top-bar buttons fades the name out the same way, rather than leaving it dimmed.
- **Black frosted glass with some videos.** Frosted glass blurs a picture of your video. Some videos, such as
  4K 10-bit HEVC as phones record, came out of the TV's thumbnail maker as plain black, though the TV plays
  them; one that fades in from black did too. So on Performance (and wherever the video isn't blurred live)
  the glass was solid black. Now Glass Pro Launcher decodes a frame itself (past any fade) when the TV's
  picture is black, and frosted glass never shows black: without a usable picture it stays plain glass.
  A video you already set is fixed by itself.

## 4.5 · 2026-12-16

### Added

- **Reorder your apps from your phone.** The phone page's Apps tab has a **Reorder** button: hold an app and drag
  it where it should go (or drag its ≡ handle at once), in the dock, below it, or from one to the other. Tapping an
  app and then where it goes works too. Like Move on the TV, dragging into a full dock moves its last app down to
  the first place below. The TV updates as you go; if the apps changed on the TV in the meantime (an app installed,
  hidden or moved there), the page says so and reloads instead of saving an old list. Handy without a remote at
  hand, or for a long list.

### Changed

- **A smaller download.** The koi pond came with the whole website it was made for: its fonts, scripts, interface,
  sound and tap-to-call-the-fish play, none of which a TV uses. Only the pond itself is left, in the APK and in the
  source, and the APK is about 30 % smaller (1.6 MB → 1.1 MB).
- **Top-bar menus reach down to the dock's glass.** A menu (or the Wi-Fi / Bluetooth peek, or the QR panel) used to
  stop above the dock's big app name, leaving that strip unused; now the name fades out as the menu pops and comes
  back as it closes, and the menu reaches down to the dock's glass itself: about a third taller at 1080p, so long
  menus scroll less and the QR code can be bigger. Going from one menu to the next (Settings › Language) keeps the
  name out of the way, with no flicker in between. Worked out from the screen each time, so it holds at any
  resolution, density, font size and language.

### Fixed

- **Fire OS 6: the home screen could stay hidden for a few seconds after Home.** If Glass Pro Launcher came back
  quicker than the cover that hides Amazon's own home screen went up, that cover then stayed on top of Glass Pro
  Launcher for up to 7 seconds. A cover that comes too late now isn't put up at all.
- **Moving an app on the TV while the phone reorders.** A change from the phone page arriving in the middle of a Move
  on the TV now waits for that Move to finish, instead of reloading the apps under it.

## 4.4.5 · 2026-12-16

### Changed

- **Home goes to the dock's first app.** Pressing Home, from an app or on the home screen itself, always puts the
  focus on the first app in the dock, wherever it was before (an app further along the dock, or the apps below).
  With the dock emptied, it goes to the first app below instead.

### Fixed

- **Home on Fire OS 6 went back to where you left off.** Coming back from an app opened from the apps below, the
  focus stayed down there instead of going up to the dock, and Home on the home screen itself did nothing. Fire OS 6
  brings Glass Pro Launcher back in a different way after Home, which the focus never heard about; it now does.

## 4.4.3 · 2026-12-15

### Changed

- **The glass frame bounces.** The focus frame pops in with the menus' jelly wobble when it crosses between the top
  bar, the dock and the apps below (from 60 %, over 0.65 s). A menu's selection frame pops on every move (from
  80 %), and moving an app does too: picking it up swells the frame (from 125 %), setting it down pops it back
  (from 75 %). Moves within a row keep their light spring, so holding a direction isn't busy.

### Fixed

- **A long menu shows there's more.** A top-bar menu stopped above the dock could end cleanly between two rows,
  with nothing to say more was below (Settings ended at Hidden Apps, Updates out of sight). It now ends partway
  through a row, worked out each time it opens from the rows themselves, so it holds in every language, font size
  and screen; scrolling keeps part of the next row in view too. Settings, Hidden Apps and Language alike.

## 4.4.2 · 2026-12-15

### Changed

- **Menus pop out of their buttons.** A top-bar menu now swells out of its button's corner and wobbles to rest, the
  same bounce as the compact clock's buttons, and shrinks back into it when it closes. Going from one menu to the
  next (Settings › Language) gives a little wobble in place; Wi-Fi and Bluetooth, which appear while the focus
  rests on their button, pop more gently.
- **Hidden Apps and Language are one list each.** No more Previous page / Next page: like the other menus they
  hang under the Settings button, stop above the dock and scroll as you move through them. Language opens on the
  one in use.
- **Resting on the compact clock opens the buttons on the last one**, the one nearest the time pill, as OK does.
  It used to land on the button used last, which could be anywhere along the row.

### Fixed

- **Opening Hidden Apps no longer brings its first app back.** The OK that opened the list landed on its first app
  when held a moment too long; for half a second after it opens, the list now ignores OK.

- **The focus frame finds its place after an install screen.** Coming back to the home screen, the frame is now put
  straight onto what has the focus once everything is laid out, and follows the compact clock's time pill when it
  moves in line with the dock, instead of staying where it was left.
- **Centred panels no longer open the compact clock's buttons.** What's new and an app update's notes opened the
  folded buttons behind them, as if a button's menu had been opened.

## 4.4.1 · 2026-12-15

### Fixed

- **The focus frame no longer sticks between two buttons after an install.** With the compact clock, leaving the home
  screen (an app update's install screen, say) folds the buttons into the time pill; the focus frame was still
  gliding after them and stopped halfway between the Settings and QR buttons. It now goes straight to the dock, and
  a menu left open closes rather than hanging from the folded buttons.

## 4.4 · 2026-12-15

### Fixed

- **The update dot shows on the compact clock's time pill.** The pill cut it off, so an update waiting showed no dot
  while the buttons were folded away.
- **Top-bar menus no longer cover the dock or the other buttons.** A long menu, like Settings with updates waiting,
  used to move up over the top bar and down over the dock's tiles, which with clear glass showed through its words.
  It now hangs under its button and stops above the dock; what doesn't fit scrolls as you move through it.
- **The QR panel stops above the dock.** The code now sits left of the words, so the panel is wide and low, and the
  code is as big as fits between the QR button and the dock (140 to 200 dp), still sharp for the phone's camera. With
  long words or a large font size the words get a wider column first (never reaching over the clock), then the code
  gets smaller (to 120 dp), then the panel's words (to the standard font size).
- **The home screen looks the same on every TV.** It is laid out for a 960 × 540 dp screen, which is what TVs report,
  but a TV with another screen density, or with its Display size changed, had the dock pushed off the bottom or
  everything small and high. Glass Pro Launcher now works out its own density from the screen's pixels: standard TVs
  are unchanged, others show the same home screen scaled to fit.

## 4.3 · 2026-12-15

### Added

- **Compact clock.** On the phone page, **Display › Clock and date › Style › Compact** takes away the big clock and
  date and folds the top bar's buttons into one small glass pill that shows only the time. Go up to it and, after a
  second's rest (or at once with OK, Left or Right), it bursts and the buttons shoot out of it one by one, spinning in
  an arc and wobbling into place. Leave them alone for the time you pick (**Fold the buttons back after**, 5 to 60
  seconds, 10 by default) and they fly back into the pill, the farthest first, and the focus goes down to the dock.
  An update waiting shows as a dot on the pill. The clock size doesn't apply in compact mode; with the idle fade on,
  **Time pill** chooses whether the pill fades too. **Position** chooses where the pill and the buttons sit: **Line
  up with the dock** (the default) ends them on the dock's right edge, and when the dock fades away a pill that stays
  slides into the top right corner, and back when the dock returns; **Top right** keeps them at the usual place, where
  they stay.
- **Koi pond on Fire OS 6.** The koi pond now starts by itself after the idle time on Fire OS 6 too. Fire OS 6 never
  runs the Home button service, which used to time it, so Glass Pro Launcher now asks Fire OS when the remote was last
  used. Run **Settings › ADB Shell › Set up permissions again** once.
- **The koi pond goes before the TV's own screensaver.** If the TV's own screensaver would start before the time you
  picked, the koi pond starts 5 seconds before it instead (never sooner than 30 seconds), so the TV's screensaver
  doesn't take over. **Settings › Screensaver** says so, and how to keep your time: on Fire TV, **Settings › Display &
  Sounds › Screensaver › Start Time › Never**.

### Fixed

- **What's new and release notes no longer sit over the home screen.** While the panel in the middle is open, the
  clock, the top bar, the dock and the grid fade out behind it, so the text is easy to read, with clear glass too.

## 4.2 · 2026-12-15

### Added

- **What's new.** After an update, the first time Glass Pro Launcher opens it shows what changed, once, in a glass
  panel in the middle of the screen. **Don't show again** in the panel turns it off; the phone page's **More** tab
  turns it back on. Long notes scroll: press Up into the text, then Up and Down.
- **Release notes before updating a GitHub app.** Choosing **Update *app* to *version*** in Settings first shows that
  release's notes from GitHub, with **Update** and **Not now** (focus starts on Not now). Updating from the phone page
  skips this.

### Fixed

- **Fire OS 6: Home now opens Glass Pro Launcher.** Fire OS 6.7 never turns on other apps' accessibility services, so
  the Home button service never ran there. On Fire OS 6 (Android 7.1) Glass Pro Launcher now watches for the Amazon
  home screen and brings itself back: about 1 second after power-on, and in about a quarter of a second after Home
  (it moves its own screen forward in a way Android 7.1's 5-second hold after Home doesn't stop). Fire TV Settings
  and the **System Home** tile are left alone, and Home brings Glass Pro Launcher back from either, as on Fire OS 8.
  For that moment after Home, a blurred picture of Glass Pro Launcher's background (a video background's first
  frame) covers the screen, so Amazon's home isn't seen at all.
  Run **Settings › ADB Shell › Set up permissions again** once.
  Fire OS 7, Fire OS 8 and other TVs are unchanged.
- On Fire OS 6 the koi pond doesn't start by itself after the idle time (that needs the Home button service).

## 4.1 · 2026-12-15

### Fixed

- **Fire OS 6 (Android 7.1): Now Playing and the green dot.** Setup turned on Now Playing's notification access with
  a command that only exists from Android 8.1. On Fire OS 6 it did nothing but still reported success, so setup said
  it was done while Settings › ADB Shell stayed red and Now Playing stayed empty. Setup now writes the setting
  directly on Android 7.1 – 8.0. If you already ran setup there, there's nothing to do: Glass Pro Launcher fixes it
  itself the next time it opens.

### Docs

- README: the Downloader code **7175518** in every language, and what to do when setup fails on Fire OS 6 (it allows
  one ADB connection at a time).

## 4.0 · 2026-12-13

### Added

- **Push APK** on the phone page's More tab: pick an app file on your phone (`.apk`, or a `.apks` / `.xapk` bundle of
  split APKs) and the TV shows Android's own "Do you want to install…?" screen. The phone shows the upload, then asks
  you to choose Install on the TV, then says whether it worked and why not (cancelled, signed by someone else or older
  than the installed version, not for this TV, not enough space, blocked, or not a working app).
  **Nothing is left on the TV.** The upload never becomes a file: it streams straight into Android's installer.
  - Once it's installed, Android clears the install itself.
  - If it fails or is refused, Glass Pro Launcher gives the install up and Android deletes what it staged.
  - The same happens if the upload is cut off, the phone page closes, or the page is silent for 2 minutes.
  - Anything left over by a power cut or a killed process is cleared the next time Glass Pro Launcher starts or the
    phone page opens.

  One install at a time, up to 1 GB, and only with the QR code's key. The first time, the TV may ask you to allow Glass
  Pro Launcher to install apps. 11 languages.
- **GitHub Subscriptions** on the phone page's More tab: subscribed apps from GitHub Releases stay up to date (up to
  30), even ones you never open or that can't update themselves. Glass Pro Launcher checks them with its own daily
  update check; a newer release gets the Settings dot, a notice, and an "Update *app* to *version*" row in Settings,
  under Glass Pro Launcher's own update. Installing streams the download straight into Android's installer (nothing
  left on the TV), marked as an update of that app only, so Android refuses a different app, key or an older version.
  - **Its own page**: the More tab only shows how many apps are subscribed and whether any has an update, with a
    Manage subscriptions button. The page lists one row per app (tap it for the repository, file, versions and
    Unsubscribe; an Install button shows without opening it), Check now at the top and Subscribe to an app at the
    bottom. ‹ Back, the phone's back gesture or another tab leaves it.
  - **Subscribing**: pick one of the apps you installed yourself and paste its `owner/repo` or github.com link.
  - **Betas**: an app that has a beta installed (its version or package is named as a beta, or it is newer than the
    newest stable release) gets pre-releases too, and a file named as a beta first; other apps get stable releases
    only. Change it on the phone under Versions.
  - **Picking the right file**: only `.apk` files, never one for a processor the TV can't run; this TV's own
    processor before a universal file, a TV build before a phone one, a release build before a debug one. You can
    pick another file on the phone; from then on the same file (its name with the version taken out) is used for
    every release.
  - **Checking it's the same app**: when you subscribe, pick a file or change Versions, the TV downloads that file
    once, checks it is the same app signed by the same key as the one installed, and deletes it. A wrong repository or
    file shows on the phone instead of offering a broken update.
  - Unchanged releases cost nothing (GitHub ETags), so the 60-an-hour limit isn't reached. With daily checks off,
    nothing is checked until you tap Check now. 11 languages.
- **Apps in the dock** on the phone page's Display tab: 4 (standard), 5 or 6. The row stays as wide as before and the
  tiles get smaller, keeping their shape; every row of the grid below has as many, lined up under the dock's tiles.
  The glass band keeps its width and bottom edge, and the app name above it moves down with it, so the gaps stay the
  same. A fuller dock takes the first apps of the grid; a smaller one puts the apps it no longer holds first in the
  grid. Works with any dock size.
- **Fade away when idle** has two more choices on the phone page's Display tab once it is on: **Fade after** 5, 10
  (standard), 20, 30 or 60 seconds, and **Clock and date**: stay, or fade away too, leaving only the background. Any
  button brings everything back, as before. 11 languages.
- **Clock and date size** on the phone page's Display tab: 60% to 100% (standard), in steps of 5. Only the size
  changes: the digits stay level with the top of the buttons on the right, on the same left edge, and the date stays
  as wide as the time. The five round buttons on the right shrink half as much (the clock at 60%, the
  buttons at 80%), keeping their top right corner, so they stay in proportion.

### Changed

- **Lighter frosted glass.** The frosted dock and menus have a lighter tint, so the blurred background shows through
  instead of looking almost black; menu words get a soft shadow so they stay easy to read.
- **Smoother over a video background.** The video now plays on the TV's own video hardware (a SurfaceView),
  so the GPU no longer redraws the whole screen for each video frame; on a 1.8 GB Fire TV with a 4K H.265 video,
  moving the focus came out 16% late before. Live frosted glass copies the frame off the main thread (Android 8 and
  later), blurs 10 times a second instead of 15, waits while the focus is moving and stops while the dock has faded
  away (it took 70% of a processor on that TV, with 31% of frames late).
- **Device level is about effects only.** Video backgrounds no longer depend on it: every TV takes videos up to
  60 seconds and 150 MB, H.264 or H.265, and 4K on TVs with a 4K hardware decoder; each video is still test-played
  on the TV first, and the free space is checked. Pictures up to 20 MB everywhere.
- **Measuring the level**: only frames drawn up to 2 seconds after a button press count (a video alone always looks
  smooth), and from Android 12 a frame whose GPU work runs long counts as late too. Memory only sets the lowest
  specs a level may be measured up to: a 1.5 GB TV that keeps running smoothly can now be offered High.
- With a level picked by hand, the phone page says when it is struggling ("At this level 31% of frames came late
  while you used the remote").
- After sending a video, the phone page explains the choices: 4K looks sharper and a 1080p version uses less
  memory (the video now fills the screen at the TV's own resolution), and 24 or 30 fps is lighter than 60.
- The phone page's More tab is in a new order: ADB Shell, Push APK and GitHub Subscriptions first, then updates, language and
  screensaver, then the GitHub link, and the backup last.
- Version numbers leave off a last ".0": this is Glass Pro Launcher 4.0, not 4.0.0 (3.2.1 stays 3.2.1). On the TV, the
  phone page and in notices.
- Settings › Updates starts with "Updates", then "• Glass Pro Launcher 4.0" and "• GitHub Subscriptions: 5
  Applications" on lines of their own.
- In Settings, Glass Pro Launcher's own update is always the first row and the GitHub Subscriptions updates follow
  straight under it, with one line under them all.

## 3.2 · 2026-12-06

### Added

- **More on the phone page's More tab**, set out from the everyday to the rarely needed:
  - **Language**, with a line saying it's for the home screen and this page.
  - **Screensaver**: when it starts, and **Preview on TV**.
  - **Updates**: the installed version, *Check daily* or *Only when I ask*, **Check now** (the answer shows on the phone
    and the TV), and, when a newer version is waiting, **Install on TV**. The TV still asks you to confirm it.
  - **Backup**, as before.
  - **ADB Shell**: whether the permissions are set up, **Set up permissions** (again), and a command box: type a command
    on the phone and its output appears under it. The first time, the TV asks to allow the VPN and USB debugging.
  - **About**: the version and **Open on GitHub**.
  All in 11 languages. The TV's own Settings menu still has all of them.

### Changed

- The language and screensaver, which shared one "Home screen" card, now have a card each.

## 3.1 · 2026-12-06

### Added

- **Live frosted glass on Android 12 and later.** Over a video background the frosted panels now follow the video on
  mid-range TVs too, not only high-end ones: from Android 12 the GPU blurs the frame (`RenderEffect`), so it costs
  almost no CPU and runs at about 30 frames a second. High-end TVs on Android 11 or earlier keep the CPU blur (about 15
  a second), and if the GPU blur can't start, high-end TVs fall back to it. Entry-level TVs keep the blurred first
  frame. The phone page's note says which TVs get it, in all 11 languages.

## 3.0 · 2026-12-06

### Added

- **Advanced Settings from your phone.** A **QR** button in the top bar (after Settings). OK shows a QR code and the
  address; scan it on a phone on the same network (Wi-Fi or wired). The page (in all 11 languages) can rename apps, hide them, give them
  your own icon cropped on the phone, set a picture or short video as the background, switch between the plain and
  frosted glass, turn the dock glow on or off, pick the effect resolution on 1440p and 4K screens, pick the language
  and screensaver, and export or import a backup zip. Changes show on the TV straight away. The page carries the
  Glass Pro Launcher icon, so it is easy to spot on the phone.
  - The page is served by a small web server in its own process (`:web`), so trouble there never takes the home
    screen down. It only answers private home-network addresses, needs a fresh 128-bit key from the QR code, lets one
    phone in at a time, shuts after 10 wrong keys and stops after 10 minutes of quiet. **Disconnect** on the TV sends
    the phone away and retires its key.
  - Videos are checked before they are used: format, size, length, HDR and whether the TV can decode them smoothly
    (the first 5 seconds are test-played on the TV's own decoder).
- **Device tiers.** Glass Pro Launcher sorts the TV into Entry, Mid or High from its memory, Android version and 4K
  decoding, then keeps measuring how many frames the home screen draws late. If it keeps struggling the tier drops one
  step and a notice says so; if it runs smoothly for a long time the phone page suggests going up. A tier you pick
  yourself is never changed.
- **Frosted glass.** Panels can show a blurred copy of the background behind them; on High-tier TVs the frost follows a
  video background as it plays.
- **Clear glass.** A third glass style: barely-there panels with a thin edge, so the background shows through. The app
  name, clock, menus and focus frame get a soft shadow so they stay readable on a bright picture; menus and notices turn
  see-through too. It needs no blur, so it is light enough for any TV.
- **Show more of your background.** Two dock options on the phone page, both off unless you turn them on:
  - **Dock size**: a slider from 60% to 100% (steps of 5). A smaller dock also sits a little lower, never closer to the
    TV's edge than the 75% dock; the focus frame and menus follow it.
    Down in the app grid it grows back to full size, so it lines up with the grid tiles.
  - **Fade away when idle**: after 10 seconds without a button press the dock, its app name, the glow and the
    top-bar buttons fade out; only the clock and date stay. It fades from the top bar too, and waits for an open menu
    to close. The next press only brings everything back, so nothing opens or moves by surprise.
- **Safe mode.** Two crashes within a minute (or three within two minutes) set the background aside and return to the
  plain look, with a notice, so a bad setting can't lock you out of your TV.

### Changed

- Settings subtitles say what each item does and spell out the screensaver minutes.
- The app icon and banner show a bigger glass tile (80% of the banner's height).

### Fixed

- Settings files are written whole or not at all (written to a temporary file, synced, then swapped in).
- Half-finished uploads and leftover backup files are cleaned up when the server next starts.
- A huge icon inside an imported backup is scaled down when read instead of crashing the home screen.
- An imported background video or picture is checked like a new upload; a bad one is dropped.
- Opening the app list no longer fails some thumbnails with "busy" when many load at once.
- Malformed requests from the page get a clear "bad request" instead of being half-applied.
- ADB Shell and first-run setup no longer crash on Android 7.1 TVs (the oldest Fire TVs).
- A fresh install on a TV without the Fire TV apps the dock names (Google TV, other Android TVs) no longer shows an
  empty dock: the first apps from the grid move up. A dock you arranged yourself is never changed.
- Changing the TV's display size or density now lays the home screen out again instead of leaving it half-sized.
- On a full disk, renaming or hiding an app from the phone says the TV is out of storage instead of claiming it
  saved; a new icon is written whole or not at all, so the old one is never damaged.
- The crop window for backgrounds no longer shows the word "null" under its hint.
- The phone page no longer calls a 4K TV "1080p": it shows the screen (4K) and the size Android draws apps at
  (1080p on Fire TV), and explains why there is no higher effect resolution to pick.
  The "1080p power saving" choice now only shows on TVs that draw at 1440p or more, where it does something.
- Picking a photo or video on the phone could drop the connection: on a busy TV the low-memory killer stopped the
  page's server. It now runs as a foreground service while open, and a 4K video's first frame is decoded straight
  at the size kept instead of full size.

## 2.2 · 2026-12-04

### Added

- **Network and Bluetooth at a glance.** Rest on the Wi-Fi or Bluetooth button for half a second (passing over it
  looks nothing up). Wi-Fi: its name, then band, Wi-Fi standard and signal (`5 GHz | Wi-Fi 6 | Signal 80%`), each
  only if the TV reports it. Ethernet: the link speed where the TV lets it be read. Offline: a red dot. Bluetooth: your
  paired devices, a green dot when connected and a red one when not, lined up on the right. When something can't be
  read (the Wi-Fi name without location access, a device's connection) nothing is shown rather than a guess.
  OK on the buttons still opens the TV's Wi-Fi and Bluetooth settings.

## 2.1 · 2026-12-03

### Added

- **Hold OK on an app** to open its menu, same as pressing Menu (☰). A short press still opens the app.

## 2.0 · 2026-12-02

### Added

- **11 languages** in Settings › Language: English, 繁體中文, 简体中文, Français, 日本語, 한국어, Deutsch, Español,
  Português (Brasil), Italiano, Русский.
- **Sets itself up, no computer.** Accept the VPN request and tick **Always allow** once. **Settings › ADB Shell**
  runs any adb command on the TV (green dot = all set). Based on [Stickman](https://github.com/MohamedNofal/stickman).

### Changed

- **Top bar:** Now Playing (only while something plays), then Wi-Fi, Bluetooth, Shortcuts (🔗) and Settings.
- **Tile menu:** App Info, Move, Hide, More › (Rename, Change Icon, Add to Shortcuts).
- **System Home** tile opens the TV's own home screen, on Fire TV, Google TV and other Android TVs.
- Shortcuts start empty.
- APK is now about 1.3 MB.

### Removed

- The Cast tile and the greeting above the clock.

## 1.5 · 2026-12-02

### Added

- **Your own name and icon for any tile.** A tile's Menu (☰) › **More ›** has **Rename** and **Change Icon ›**. Change Icon lists
  the pictures in the TV's Downloads folder (PNG, JPG, WebP), with a preview of each. A wide picture fills the tile
  like a TV banner; a square one sits in the middle like an icon. Glass keeps its own shrunk copy, so the picture can be
  deleted from Downloads afterwards. **Original name** and **Original icon** put the app's own back. The first time,
  the TV asks to let Glass read photos and media.
- **Any app in the Settings menu.** **More ›** also has **Add to Settings** / **Remove from Settings**; added
  apps sit under **System Settings**. Stickman and LANDrop are there to start with and can be removed the same way.

### Changed

- The app is now called **Glass Launcher Pro** (Glass Pro Launcher from 2.0.0), with a new banner: a glass tile with **Glass** and a **PRO** badge.
  Its package name is unchanged, so it installs over the old Glass and keeps everything.

## 1.4 · 2026-12-02

### Added

- **The network pill's icon follows the connection:** an Ethernet port on a wired connection, the Wi-Fi fan on Wi-Fi,
  and a struck-through Wi-Fi fan with **Offline** when there's no network. It switches by itself when the cable is
  plugged in or pulled out.

## 1.3 · 2026-12-02

### Added

- **App shortcuts in the Settings menu:** **Stickman** and **LANDrop**, right under **FireTV Settings**, open those apps
  in one click (a notice says so if one isn't installed).

### Changed

- **No more updates from upstream.** Settings › Updates, the "Update to Glass" row, the **Settings · Update** badge,
  the daily GitHub check and the "Updated to Glass" notice are gone, along with the permission to install APKs.
  `install.sh` no longer asks about update checks.
- Menu labels: **FireTV Settings** and **Hidden Apps**.
- Every build is signed with one fixed key kept in the project (`keystore/glass.keystore`), and the build finds JDK 21
  and the Android SDK by itself.

### Fixed

- **With exactly four rows of apps in the grid, the highlight sat away from the focused tile** and stayed there. Glass
  kept its own running count of how far the grid had scrolled, and that count could drift from the real position; with
  four rows the drift never corrected itself. Glass now reads the real scroll position from the grid every time.

### Faster

- Installing or updating an app reloads the home screen once instead of three or four times (Fire OS sends several
  broadcasts per app, and updates apps in batches).
- Loading apps reads the hidden-apps list once instead of three times.
- The Home button service remembers which windows are app screens instead of asking the system on every screen change.

## 1.2.2 · 2026-11-17

### Fixed

- **The 1.2.1 fix now works for everyone, with no extra permission.** Fire OS only stopped Glass during a web engine
  update because the koi pond's web view ran inside Glass itself. The pond now runs separately, so the update closes
  only the pond (if it's open) and the Glass Home button keeps working. You don't need to run anything after updating.
  The `adb shell pm grant` command from 1.2.1 is now optional: it lets Glass recover if the service is ever stopped
  some other way.
- Glass uses less memory while you're browsing, because the pond's web engine is no longer loaded into it.

## 1.2.1 · 2026-11-17

### Fixed

- **Turning the TV on showed Amazon's home instead of Glass, and Home didn't bring Glass back.** When Fire OS updates
  its built-in web browser engine (it does this overnight, by itself), it stops every app that uses it, Glass
  included. Android then treats the Glass Home button service as crashed and never starts it again. Glass now switches
  the service back on by itself a few seconds later, and opens if Amazon's home is on screen at that moment or the next
  time the TV comes on. If you switched the service off yourself, Glass leaves it off.

  This needs one new permission, which an update can't grant. Run this once (`install.sh` now does it for new
  installs):

  ```bash
  adb shell pm grant com.ivantrj.glasslauncher android.permission.WRITE_SECURE_SETTINGS
  ```

  Without it, Glass works as before. If Home stops opening Glass, switch **Fire TV Settings › Accessibility › Glass
  Home button** off and on again.

## 1.2 · 2026-11-09

### Added

- **Cast tile.** One click opens Fire TV's screen-mirroring receiver, so a phone or laptop can mirror to the TV
  without digging through Amazon's menus (Samsung: Smart View; Windows 11: `Win+K`). The tile only appears on devices
  that have the receiver. For iPhones, install an AirPlay receiver app such as AirScreen; the Cast tile's menu (☰)
  opens it.
- The koi pond screensaver stays off while a phone or laptop is being mirrored.

### Changed

- `debloat.sh` no longer disables Miracast screen mirroring, because the Cast tile uses it.

## 1.1.2 · 2026-11-03

### Added

- **Fire OS 6 support (experimental).** Glass now installs on Fire OS 6 sticks (Android 7.1). It's untested on real
  Fire OS 6 hardware, so please [open an issue](https://github.com/R4maa/glass-tv-launcher/issues) and say what works.
  On Fire OS 6 the Outfit font shows at one weight, with bold where Glass uses heavier text.

## 1.1.1 · 2026-10-25

### Fixed

- After Glass updated itself, the TV showed Amazon's home instead of Glass until you pressed Home. Glass now opens
  again by itself as soon as the update is installed, starting with this one.
- Turning the TV on sometimes left it on Amazon's home. After the stick restarts (Fire OS updates, a power cut), Glass's
  Home button service and Amazon's home start at the same moment, and when Amazon's home got there first nothing
  switched it to Glass. Glass now opens itself at start-up, and also whenever the screen comes on with Amazon's home
  still showing.

## 1.1 · 2026-10-25

The first release with a ready-made APK, so you no longer need to build Glass yourself.

> [!IMPORTANT]
> **Installed Glass before this release?** Your copy was built on your own computer and signed with your own key, so
> Android won't let the release replace it. Uninstall it once
> (`adb -s 192.168.1.50:5555 uninstall com.ivantrj.glasslauncher`, with your stick's IP), then follow the
> [Manual setup](https://github.com/R4maa/glass-tv-launcher#manual-setup) from step 1. Your dock order and Glass
> settings start fresh. Every update after this one installs over the top.

### Added

- **Updates.** Glass checks GitHub once a day for a newer release. When there is one, the Settings pill reads
  **Settings · Update**, and **Settings › Update to Glass x.y.z** installs it after your TV asks you to confirm.
  **Settings › Updates** turns the daily check off or runs one now; with it off, Glass only looks when you choose
  **Check now**. Setup offers to turn the check off.
- Releases are signed with the project's own key, so later versions install over this one.

### Fixed

- After you opened the **Fire TV Home** tile, the Home button and switching the TV on could keep showing Amazon's home
  instead of Glass. Opening any other app or Fire TV Settings now brings Home back to Glass.

### Already in Glass

Everything from before releases began: the Home button opens Glass, the Fire TV Home tile, the Now Playing pill,
rearranging tiles, the Settings menu, and the koi pond screensaver (real time of day and weather, plus a Koi Pond tile to
start it any time). Glass also installs on Fire OS 7 (Android 9), though it hasn't been tried on a real Fire OS 7 stick
yet; see [Compatibility](https://github.com/R4maa/glass-tv-launcher#compatibility).
