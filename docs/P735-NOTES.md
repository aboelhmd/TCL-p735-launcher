# TCL P735: what the launcher does here

TV: TCL P735 (reports as "Smart TV Pro", device BeyondTV4, product G03_4K_GB), Google TV on Android 11,
2 GB RAM, wired Ethernet (<tv ip>). Done on 20 Oct 2026 with the tools in this repo.
Nothing was uninstalled or flashed; every change is a `pm disable-user` or a setting and can be undone.

## What changed

1. **32 packages disabled**, plus the stock launcher: TCL telemetry (ttvs, guard, bi, logkit), TCL content/ads rows (waterfall,
   partnercustomizer, messagebox, usercenter, overseasappshow, channelplus, esticker, dashboard, e-manual),
   preloaded apps (browser, gallery, hearing aid, mic manager, TCL phone sharing, Miracast), the Google
   Assistant / TCL voice services, the firmware updater, the stock Google TV launcher and the first-run
   wizard. The exact list, with comments, is [the G03 list upstream](https://github.com/Gathin23/cleanyourtv/blob/main/examples/tcl-g03-google-tv/debloat.txt).
2. **Kept on purpose**: Live TV and HDMI (`com.tcl.tv`, `com.tcl.tvinput`), TCL settings, Input/Quick panel
   (`com.tcl.suspension`), remote and Bluetooth services, Chromecast built-in, TCL USB media player,
   Play Games, Play Store and Play Services, Netflix and your other apps. Game mode
   (`com.tcl.gamebar`) is also kept, for the PS5.
3. **New launcher** `com.gathin.tvhome` is Home: black background, a dock of four apps you pick, the rest of the apps in a 4-column grid, Inputs / network / Settings pills, Outfit clock.
   Live TV is removed from the Inputs menu (no antenna or cable; it only showed a black screen).
   Remote buttons it re-creates: Netflix (4062), YouTube (4065), Prime Video (4099),
   the old TCL Guard button (4140), Settings gear (83 and 4077). They are set in `app_keys` and
   `settings_key_keycodes` in config.xml; find a button's code with `adb shell logcat -s TclPhoneWindowManager`.
   After every reinstall Android leaves the button helper enabled but unbound: switch the accessibility services
   off and on again (the install script's output says "enabled", that is not proof) and test with the real remote.
4. **Clock screensaver** set (`com.gathin.tvhome/.ClockDream`).
5. **Private DNS** set to AdGuard DNS (blocks ad/tracker domains system-wide; it does NOT block YouTube ads;
   AdGuard sees the TV's DNS queries).

## Game Master (PS5): stays manual

Game Master (ALLM, low lag, game picture) stays on across Home and power cycles, and the TV shows "Game Master : On/Off" in the banner
every time the PS5 input starts. TCL turns it off **only when its Options bar (or the Picture / Sound pages) is opened while the current
source is not the console**, for example from Home: the log says "game console isn't plugged in, turn off game master". Switch it on again
from Options while the PS5 is on screen, or from Settings > System > Game Master.

What was tried, so nobody repeats it:
- `settings put` and `com.tcl.tvmanager`'s `setSpecialModeEnable` do nothing for an ordinary app (the call returns success, reads always say "off").
- TCL Settings' slices have no Game Master switch. The Options bar, the Picture page and the Sound page all run the reset when opened off the console.
- Driving the Options bar through an accessibility service worked (read the banner, open the bar, press On), but it depends on the bar's layout
  and on where its focus was left, it needs a service that can read other windows, and it is not reliable enough, so it was removed.
- A launcher panel to replace Options away from the console cannot change picture mode, sound mode or brightness, so it was dropped too.

## Bluetooth button and the compact network button

A small Bluetooth button sits between the network and Settings buttons and opens the TV's "Remotes & Accessories" page directly
(`com.android.tv.settings/com.tcl.android.tv.settings.accessories.AccessoriesActivity`, set in `bluetooth_settings_component`; leave it
empty to use Android's own Bluetooth page). Going this way never touches TCL's Options bar, which turns Game Master off when it
opens away from the PS5. `bluetooth_button` switches it off. On Ethernet the network button says "LAN" with the VPN badge instead of
"Ethernet", and the home date uses a short weekday ("WED 21 OCTOBER", `date_format_home`) so the fourth button fits beside it.

## Weather, Control Center and Recent apps (added 27 Oct)

- **Weather** under the date ("27° Clear"): Open-Meteo, one small request every 30 minutes while Home is shown, the place is
  `weather_lat` / `weather_lon` in config.xml (your own city), empty values hide it. Needs the `INTERNET` permission.
- **Control Center**: the remote's gear button opens a glass panel (`settings_key_panel` true) over Home or any app: free memory
  and a bar on top, then Sleep, Network, Bluetooth, Inputs, Settings, and round buttons for Recent apps, Apps (re-enable something)
  and Launcher settings. Nothing in it opens TCL's Options bar or its Picture / Sound pages (they turn Game Master off off-console),
  so the old "Display" row was dropped. Bluetooth opens the Accessories page. Sleep uses the accessibility lock-screen action
  (`HomeKeyService.sleep()`).
- **Recent apps** (`RecentAppsActivity`): big banner cards of the TV apps that were in front lately, newest first, with the memory
  bar. OK opens one. The list comes from usage statistics, which needs once, over ADB:
  `appops set com.gathin.tvhome GET_USAGE_STATS allow` (without it the screen says so). No screenshots of apps, nothing runs in the
  background. There is deliberately no "close an app" action: this TV's firmware answers `killBackgroundProcesses` from an ordinary app
  with "Invalid packageName" and kills nothing (the same call from adb shell, `am kill`, works), so a close button only looked like it
  worked. The TV frees cached apps itself when memory is short.
- **Hold Back** (about half a second, anywhere) opens Recent apps; the first press still goes to the app as a normal Back
  (`back_long_press_recent`). **Hold Home** goes back to what was playing: from Home the last app or the last HDMI input, from an app the
  one before it, so two holds swap between two apps (`home_long_press_last_app`). Last app and previous app are tracked from window-change
  events only. Both checked with the real remote.
- Focus highlights everywhere (top bar, panel, rows, cards) are glass now, not solid white: `pill_bg`, `input_row_bg`, `tile_glass_bg*`,
  `card_bg` and the `pill_text*` selectors.

## Taken from upstream 3.1 (27 Oct)

Ported by hand onto this 2.4-based copy (the full 3.1 was not taken on purpose, it would mean moving all our own changes again):
- **Key helpers survive reboots and force stops** (upstream #644, #670): `HomeKeyService` and `InputKeyService` are `directBootAware` and
  read the config only after the unlock (`UnlockWait`); the TCL G03 firmware this TV runs skips a service that is not direct-boot aware
  at boot. `ServiceRepair` puts the helpers back on the enabled list when Home starts after a force stop (`restore_key_services`).
  It needs `WRITE_SECURE_SETTINGS`, granted once over adb:
  `pm grant com.gathin.tvhome android.permission.WRITE_SECURE_SETTINGS`. Checked: force-stop, then Home, and both helpers were enabled
  and bound again without touching anything. A real reboot has not been tried yet.
- **Tiles released when Home is hidden and memory is short** (#585): `onTrimMemory` in MainActivity. Checked that Home comes back whole;
  on this TV the saving is small (the launcher is about 58 MB while hidden either way).
After a reinstall the helpers still need one manual enable (or toggle) to be recorded; after that they restore themselves.

## Apps that restart when you come back

Some apps close their splash screen and keep another activity as the root of their task (for example `NewDashboardActivity`), so the normal TV entry
(`SplashActivity`) no longer matches the task: every launch from Home ran the splash and started a new copy of the dashboard,
so it looked like the app had restarted. The launcher can open that root activity directly (`resume_components`
in config.xml), which Android treats as "go back to the task you were in". Checked: open a section, Home, open again from the
dock, same screen and same process. Cold start from a closed app also works.
For another app that does this, find the root with `adb shell dumpsys activity activities` (the `Hist #0` of its task), check
in the app's manifest that it is `exported`, and add `package/.Activity` to `resume_components`.
A different cause is the TV killing the app for memory (2 GB RAM, many apps open): Netflix was restarted by the system
while we were testing; the process age in `ps -A -o PID,ETIME,NAME` shows it.



## Change the dock order or the wallpaper

- **Dock**: edit `dock_apps` in [`launcher/app/src/main/res/values/config.xml`](launcher/app/src/main/res/values/config.xml)
  (package names, in dock order), then rebuild and reinstall:
  `TV_HOST=<tv ip> INPUT_KEY_SERVICE=1 HOME_KEY_SERVICE=1 STOCK_LAUNCHER=none launcher/build-and-install.sh`
  (`STOCK_LAUNCHER=none` because the stock launcher is already disabled).
- **No rebuild**: copy a theme folder from upstream's `themes/`, change `dock_apps` and set `"wallpaper": true` with your picture as
  `wallpaper.jpg` next to `config.json`, then `TV_HOST=<tv ip> tools/theme.sh themes/<your-folder>`.
  `tools/theme.sh --reset` removes it. Ready-made themes are in upstream's `themes/`.
- On the TV: hold OK on Settings for Launcher settings (columns, animations) and reordering.

## Private DNS undo

```bash
adb shell settings put global private_dns_mode opportunistic
```

If an app ever stops playing or the TV says "No internet", run that line.

## Closing ADB (important)

USB debugging with network ADB listens on port 5555 in plaintext. When you are finished: Developer options >
turn **USB debugging** (and **Network debugging** if present) off, **Revoke USB debugging authorisations**,
reboot the TV, then from your computer `nc -vz <tv ip> 5555` must fail. This TV has `ro.adb.secure=1`
(a computer must be approved on the TV), which is the safe setting, but close it anyway.


## Files

| File | What |
|---|---|
| `launcher/build-and-install.sh` | build the launcher and make it Home |
| `tools/restore.sh` | the repo's generic restore |
