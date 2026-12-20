# TCL-P735 launcher: an Android TV / Google TV launcher with Keep watching and Recommended rows

An open-source **Android TV launcher** (Google TV 11) for TCL TVs, tested on the **TCL 65P735 (G03)**. It adds a **Keep watching**
row (Watch Next and "continue watching" cards from your apps, the next episode included, newest first), a **Recommended** row,
a Control Center, Recent apps and remote-button shortcuts to cleanyourtv's launcher, all off until you switch them on.

A fork of the launcher in [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv) (MIT), started from its
commit `d3a688fe` (launcher 2.4, 20 Oct 2026), tested on a TCL 65P735 (Google TV 11, wired Ethernet, 2 GB RAM, 32-bit
userspace). Upstream's launcher is small on purpose and takes no network and no background services, so these changes
live here instead. Nothing is on by default: each is a key in `launcher/app/src/main/res/values/config.xml`.

**Not affiliated with the upstream project. Build it from source** (JDK 17+, Android SDK 34, `launcher/build-and-install.sh`).
There is no APK in this repository.

![Home on a TCL 65P735: clock, Inputs / LAN / Bluetooth / Settings buttons and the dock](docs/screenshots/home.jpg)

## What was added (all off until you switch it on)

| Key | What it does |
|---|---|
| `weather_lat`, `weather_lon` | Temperature and sky under the date, from Open-Meteo, at most one small request every 30 minutes while Home is shown. Empty = nothing is requested. Needs the `INTERNET` permission, which upstream does not have. |
| `settings_key_panel` (upstream key) | The gear button opens a **Control Center**: free memory bar, Sleep, Network, Bluetooth, Inputs, Settings, and round buttons for Recent apps, Apps and Launcher settings. Sleep uses the accessibility lock-screen action. |
| `back_long_press_last_app` | Hold Back (about 0.6 s): back to the last app (or last HDMI input) from Home, to the previous app from an app, so two holds swap between two apps. The first press is still a normal Back. |
| `home_long_press_recent` | Hold Home anywhere: **Recent apps**, big cards of the TV apps used lately, newest first, with a memory bar. Reads usage statistics, so it needs `appops set com.gathin.tvhome GET_USAGE_STATS allow` once. There is no close button on purpose: TCL's firmware ignores `killBackgroundProcesses` from an ordinary app. |
| `watch_shelf` | A **Keep watching** row above the dock (Up from the dock) and, one Up further, a **Recommended** row: what the installed apps publish to Android's TV provider (Watch Next rows, SmartTube History and Recommended, any app's preview channels). **Keep watching** shows what was started and still has time left, with a progress bar, and the **next episode** an app offers once one is finished (Watch Next type NEXT, no bar); other rows that were never started are left out. **Order:** the cards of all apps are on one clock, most recently used first, so a new card pushes the oldest one out (8 cards per app, 14 in all), instead of one card from each app in turn. A row is placed by the time the app gives it (`last_engagement_time_utc_millis`); for apps that give none (a row with no time, SmartTube History) the launcher keeps its own time per card in its private preferences: when it was first seen, moved up when its progress moves or the app lists it above an older card. The Recommended row works the same way, with its own times. Apps are found by themselves; `shelf_exclude_apps` lists packages to ignore. Read only. Needs `pm grant com.gathin.tvhome android.permission.READ_TV_LISTINGS` once, and usage access (the same `appops` grant as Recent apps) to date a card the first time it is seen. The only network use is fetching each card's picture from the http or https address the app published (many providers use http, so the manifest sets `usesCleartextTraffic`). Each row can be switched off in Launcher settings, and holding OK on a card hides that card's app from the rows. The shelf slides away when focus goes below the dock. |
| `home_keeps_position` | Home pressed inside an app comes back on the tile you were on instead of the first one. |
| `resume_components` | Apps that finish their splash screen and keep another activity as the task root restart on every launch from Home. List `package/.RootActivity` here and Home opens that activity, which resumes the app. Find the root with `adb shell dumpsys activity activities` (`Hist #0` of its task). |
| `bluetooth_button`, `bluetooth_settings_component` | A small Bluetooth button next to Settings. On TCL TVs the Options bar's Bluetooth tile turns Game Master off when it opens away from the console, so this opens the Accessories page directly (value in the P735 notes). |
| `restore_key_services` | Puts the two key helpers back on the accessibility list after a force stop (ported from upstream #670, needs `pm grant ... WRITE_SECURE_SETTINGS`). |
| (always on) | The two key services are `directBootAware` and read config after the unlock (upstream #644), tiles are released when Home is hidden and memory is short (upstream #585), and the focus highlight is glass instead of solid white on the top bar, rows, panels and cards. |

## Permissions this adds over upstream, and why

`INTERNET` (weather and the card pictures, which may be plain http: `usesCleartextTraffic`), `READ_TV_LISTINGS` (Keep watching and Recommended, granted by hand over adb), `PACKAGE_USAGE_STATS` (Recent apps, and the time a card was first seen; granted by hand with appops), `WRITE_SECURE_SETTINGS`
(`restore_key_services`, granted by hand with `pm grant`). The accessibility services only filter remote keys and see
window changes; they cannot read what is on the screen. Nothing is logged except the package name of an app being resumed.
Read `AndroidManifest.xml` before you install, as the upstream showcase asks.

## Build and install

```bash
TV_HOST=<tv ip> INPUT_KEY_SERVICE=1 HOME_KEY_SERVICE=1 launcher/build-and-install.sh
```

After every install, switch the two accessibility helpers off and on again (Android leaves them enabled but unbound) and test the
real remote buttons. Turn network ADB off when you are finished and check with `tools/adb-closed.py <tv ip>`.
TV-specific notes: [docs/P735-NOTES.md](docs/P735-NOTES.md).

## Credits and licence

MIT, as upstream: see [LICENSE](LICENSE) (the copyright notice of the upstream authors stays). The Outfit font keeps its own
licence in `launcher/FONT-LICENSE-OFL.txt`. Thanks to Gathin23 and every contributor to cleanyourtv.
