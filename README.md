<p align="center"><img src="docs/brand/logo.svg" alt="Simple TV launcher logo" width="120"></p>

# Simple TV launcher

A quieter home screen for Android TV and Google TV boxes. You get a clock, the weather, your day from Google Calendar and one row of apps, laid over a wallpaper. No ads, no rows of recommendations, nothing that autoplays.

This is the Android TV version of [Simple LG launcher](https://github.com/fardroid/Simple-LG-launcher), which I wrote for my LG TV. It looks and works the same, but it is a native Android app in Kotlin and Jetpack Compose, not a web page in a wrapper. It needs no root. It asks for the internet, and for the permission to install apps, which it uses only to update itself when you press its Update tile.

> **The easy way to install it:** give the link to this repository to Claude Code or Codex and ask it to set the launcher up on your box. [AGENTS.md](AGENTS.md) walks the agent through every step: installing, making it the home screen and adding your calendars. It checks with you before it changes anything on the box. You only need the box's IP address and network debugging switched on.

![Home screen: clock, weather with the hourly curve, today's calendar and the app row](docs/screenshots/home.jpg)

| | |
|---|---|
| ![Up on the calendar opens the whole month](docs/screenshots/calendar-month.jpg) | ![Right and left on the weather pick a day; the curve follows](docs/screenshots/weather-day.jpg) |
| ![Settings: the clock, date, weather and calendar in one section](docs/screenshots/settings-widgets.jpg) | ![Settings: the apps as tiles, OK shows or hides one](docs/screenshots/settings-apps.jpg) |

## What's on the screen

- **Clock and date.** A large clock with the weekday and date next to it. Six typefaces, five weights from thin to bold, any size, 12- or 24-hour. The font you pick is used by the other widgets too.
- **Weather** from [Open-Meteo](https://open-meteo.com), no account needed: the temperature now, what it feels like, the wind, an hourly curve for the day and seven days ahead. Press ↑ from the app row to step onto it, then ← → move through the days and the curve redraws for each one. *Detail* makes it a small card with the weather now, or with the next days too.
- **Calendar.** Add the secret iCal address of a Google Calendar (or any `.ics` link). You can add several, and each gets its own colour. Repeating events, exceptions, moved events and all-day events all work. Step onto it with ↑, use ← → to go through the days, and ↑ once more opens the whole month with a dot under each busy day.
- **News.** Headlines from Google News for a country you choose (54 editions, in the launcher's language where the country has one) and from up to eight RSS or Atom feeds of your own, newest first (from the phone, a site's address is enough). ← → turn the pages, OK shows a headline with a QR code to read it on your phone (Settings → Widgets → News).
- **Quote of the day.** From Wikiquote, in the launcher's language: the editors' quote of the day where the language has one, otherwise a quote picked by the date from one of about 400 writers and thinkers.
- **Widgets where you want them.** The launcher lays them out in columns by itself. Or hold OK on a widget: it is in your hand, the arrows move it, OK changes to its size, OK again puts it down. They always line up on one grid, make way for each other, and Back undoes. Settings → Widgets → *Arrange them automatically* goes back.
- **New versions.** Once a day (and on request) the launcher looks on GitHub for a newer release and says so with a banner and an *Update* tile. Pressing the tile shows what is new and asks; then it downloads it, checks its checksum and hands it to Android's installer, which asks you to confirm.
- **Frosted or liquid glass.** The cards blur the wallpaper behind them, as much as you like or not at all (Settings → Appearance → Glass and Frost); liquid glass also bends the picture at their edges, like a lens. They turn light or dark together, depending on how bright the picture is behind them, so the text stays readable on any picture. With *Card background* off, the words lie right on the wallpaper.
- **Your apps in one row**, on a background in the widgets' look. Hold OK on a tile to move it, hide it, open its app info or uninstall it. App names under every tile, only under the selected one, or none. The box's settings are a tile like any other; the launcher's own settings close the row.
- **Icon style.** The icons as they are, or only their logos in one colour, on dark, light or glass tiles, or in the theme's colour (Settings → Appearance).
- **Set up from a phone** (Settings → Home screen). The TV shows a QR code, and the phone's browser opens a page that looks like the TV's Settings: paste calendar links and news feeds, find the city, choose wallpapers, send your own photos, reorder, hide and rename the apps, give them your own icons, save or restore a copy of the settings. There is no app to install: the box serves the page itself, on the home network, only while that screen is open.
- **Websites as tiles.** Add one on the phone page; it opens in the box's browser.
- **Screen saver.** After a while without a key, the apps and the cards make way for the wallpaper alone, which slowly zooms and drifts, in random order. Any key brings everything back.
- **Wallpapers.** A new installation starts with a slideshow of mountains. Thirteen pictures come built in (soft gradients, dunes, auroras, a sea at dawn), shown as a slideshow with shuffle and an interval from 10 seconds to an hour. Settings → Wallpaper → Picture is a gallery with previews: tick the pictures for the slideshow, among the built-in ones, a collection of photos (mountains, nature, space, abstract) that downloads in the background, your own and (once you allow it) the pictures on the box. *Dim the picture* darkens it at night or always.
- **35 languages:** English, Russian, Spanish, French, German, Italian, Portuguese, Turkish, Ukrainian, Chinese (Simplified), Japanese, Korean, Polish (thanks to [DriftEngineer](https://github.com/DriftEngineer)), Lithuanian, Latvian, Estonian, Czech, Slovak, Slovenian, Croatian, Serbian, Hungarian, Romanian, Dutch, Swedish, Danish, Norwegian, Finnish, Catalan, Belarusian, Bulgarian, Greek, Azerbaijani, Vietnamese and Indonesian. It follows the box's language by default. Settings → Home screen → Language changes it.
- **Pixel shift for OLED screens** (Settings → Appearance): the clock, the cards and the apps move a few pixels once a minute.
- **Navigation sound**, if you like: a soft click when the selection moves (Settings → Home screen).

## What you need

- An Android TV or Google TV box with Android 9 or newer.
- A computer on the same network with `adb` ([Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools)).
- Network debugging switched on on the box: Settings → System → About → press *Android TV OS build* seven times, then Settings → System → Developer options → *USB debugging* (on most boxes this also covers debugging over the network). The menu names differ a little between boxes.

I use it on a Xiaomi Mi TV Stick 4K (Android 11, with the Google TV home screen). It is also tried on the Android TV emulator.

## Installing it yourself

Download `SimpleTVLauncher-<version>.apk` from [Releases](https://github.com/fardroid/AndroidTV_Simple_Launcher/releases), open a terminal in that folder and run:

```bash
adb connect <box-ip>:5555                   # the box asks once whether to allow this computer
adb install -r SimpleTVLauncher-<version>.apk
```

The launcher then shows up among the apps as *Simple TV launcher*. From then on it updates itself: when there is a newer version, an *Update* tile appears in the row. Your settings stay.

**Building it yourself** takes JDK 17 or newer and the Android SDK:

```bash
git clone https://github.com/fardroid/AndroidTV_Simple_Launcher.git
cd AndroidTV_Simple_Launcher
./gradlew assembleDebug                     # makes app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Your own build is signed with your computer's key, and Android does not install an app over one signed with another key. So the *Update* tile does not work with it: build the new version and install it the same way. To change between your build and the released one, uninstall the launcher first; its settings go with it, so save a copy from the phone page before that.

## Making it the home screen

**1. Choose it as the home app.** On the box: Settings → Apps → *Default home screen* (the name differs between boxes) → *Simple TV launcher*. Settings → Home screen → *Launcher by default* in the launcher opens that screen for you. On plain Android TV this is all it takes.

**2. On Google TV, also switch on the Home button helper.** Google TV sends the Home button to its own home screen whichever home app you choose. So the launcher comes with a small accessibility service: when the Home button is pressed, or the Google TV home screen comes up anyway, it opens the launcher. Switch it on in Settings → Accessibility → *Simple TV launcher*. It reads nothing on the screen and sends nothing anywhere. Android switches it off again whenever the launcher is updated, so turn it back on after an update. *Launcher by default* in the launcher's settings says *Yes* only when the Home button really opens the launcher, and OK on it opens whichever of the two screens still needs a change.

**Switching the stock home screen off instead.** You can also turn the Google TV home screen off from the computer:

```bash
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx    # undo: pm enable
```

I don't recommend it. On my Xiaomi stick Google TV then opened its set-up wizard (`com.google.android.tungsten.setupwraith`) in place of the home screen and left a black screen, so I switched the stock home screen back on. If you try it anyway, keep the `pm enable` line at hand.

## Calendars

In Google Calendar on a computer, open Settings, choose the calendar, and copy **Secret address in iCal format**. Then, in the launcher: Settings → Widgets → Calendars → *Add a link…*.

Typing a long link with the remote is no fun. Paste it on the phone page instead (Settings → Home screen → *Set up from a phone*), or hand the links over from the computer (separate several with commas):

```bash
adb shell am start -n tld.my.simpletv/.MainActivity --esa calendars "https://…/basic.ics,https://…/basic.ics"
```

The secret address gives read access to that calendar to anyone who has it. It is only kept on the box and only sent to Google. Don't commit it anywhere.

## Wallpapers

The thirteen built-in pictures are in [`app/src/main/assets/wallpapers`](app/src/main/assets/wallpapers): drawn for this launcher and free to use. To add your own, send them from the phone page, or copy them to the launcher's folder on the box. They show up the next time the launcher comes to the front:

```bash
adb push my-picture.jpg /sdcard/Android/data/tld.my.simpletv/files/wallpapers/
```

JPG, PNG or WebP. 1920×1080 or larger looks best; bigger pictures are scaled down when they are loaded.

## Privacy

For the weather the launcher sends the coordinates of your city to Open-Meteo, plus whatever you type into the city search. The calendar links are fetched by the box directly. The news is read from Google News (the country's edition) and from the feeds you add; the quote of the day from Wikiquote and Wikidata; the new-version check from GitHub. The pictures on the box are only read once you allow it, and never leave it. The page for the phone is served by the box on your home network, only while its screen is open; it shows your calendar links only in the copy of the settings you save. The icon of a website you add is fetched from that site. Nothing else leaves the box, and there is no tracking of any kind.

## Working on it

```bash
./gradlew testDebugUnitTest
```

Kotlin and Jetpack Compose in one activity; besides AndroidX and Kotlin coroutines its only library is ZXing's core (the QR code). Everything is laid out on a 1920×1080 design screen, the same as the webOS version. Comments like "a port of `src/lib/plates.ts`" point to the matching file in [Simple LG launcher](https://github.com/fardroid/Simple-LG-launcher), where the same feature first appeared. [CHANGELOG.md](CHANGELOG.md) has the history.

## Credits

- [Simple LG launcher](https://github.com/fardroid/Simple-LG-launcher), the webOS version.
- [Open-Meteo](https://open-meteo.com) for the free weather.

Fonts and other bundled material are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). MIT licence, see [LICENSE](LICENSE). Not affiliated with Google; "Android TV" and "Google TV" are their trademarks.
