# BabaOS

This is the home screen I made for my TV stick. It is an Android TV app that replaces the
stock Home, and I use it on my own TV. I wanted something fast and simple with no ads: the
time, my apps and something nice to look at.

![Snow falling on the home screen, settling on the dock and sliding off](docs/snow.gif)

The snow piles up on the dock, and when enough has gathered it slides off.
[Watch it as a video](docs/snow.mp4).

## What it does

- **Moving weather.** Leaves, snow, sunshine or rain. Pick one, or let it follow the month.
- **Wallpapers.** Twelve of them, with three clock styles. In Still Lake the clock stands behind
  the mountains.
- **Apps.** Hold OK on an app to move it or hide it.
- **Settings.** Wallpaper, sound, clock, sleep timer and more, all with the remote.
- **Sleep screen.** A black screen with the time, after 2, 5 or 10 minutes.
- **Baba TV.** A small player for M3U channel lists you add yourself. No channels are included.
- **AirPlay controls** for the separate
  [AirPlay Receiver](https://github.com/jqssun/android-airplay-server) app, if it is installed.

| | |
|---|---|
| ![Home screen with the Toronto skyline](docs/home.jpg) | ![Falling leaves over a mountain](docs/leaves.jpg) |
| ![The clock behind the mountains on Still Lake](docs/lake.jpg) | ![Rain over a green forest](docs/rain.jpg) |
| ![Choosing a wallpaper in Settings](docs/settings.jpg) | ![The menu for moving or hiding an app](docs/menu.jpg) |

## How it stays smooth

A TV stick is slow, so the app avoids work wherever it can:

- The screen is laid out once. After that only position, size and transparency change.
- The blur and glass are drawn once per wallpaper on a background thread, then reused as images.
- The settings pages are prepared while the remote is idle, so they open straight away.
- The weather creates no new objects while it runs, and stops when Home is not on screen.

On my Xiaomi stick (Android TV 11), measured on December 24, 2026, there were no late frames
moving across the apps and one when opening Settings.

## Build it

You need the Android SDK with build-tools 35.0.1 and platform 35, plus JDK 21. There is no
Gradle and nothing to download.

```bash
./build.sh
```

The script signs the app with the debug key in `~/.android/debug.keystore`. Android Studio
creates that key the first time it runs an app.

## Install it

Turn on USB or wireless debugging on the TV and connect to it with `adb`. It needs Android 9
or newer.

```bash
adb install -r build/babaos.apk
```

```bash
adb shell cmd package set-home-activity tv.babaos.home/.MainActivity
```

Some devices prefer their own launcher and will keep opening it.

To go back, remove the app and the TV returns to its original Home:

```bash
adb uninstall tv.babaos.home
```

If you turned off the original launcher, turn it back on before you do this.

## Where things are

| Path | What it holds |
|---|---|
| `src/tv/babaos/home/Home.java` | The home screen |
| `src/tv/babaos/home/Season.java` | Leaves, snow, sunshine and rain |
| `src/tv/babaos/home/Glass.java`, `Lens.java`, `Backdrop.java` | Wallpaper, blur and glass |
| `src/tv/babaos/home/Setup.java` | Settings |
| `src/tv/babaos/home/Sleep.java` | Sleep screen |
| `player/Live.html` | The Baba TV player |
| `wallpapers/` | Wallpapers and their small versions |

If BabaOS fails to start three times in a row, it opens a plain screen with buttons to try
again, reset, or go back to the original Home.

## Still to do

- The weather numbers are sample data. It isn't connected to a weather service yet.
- Baba TV forgets its channels when it closes, and still has an older design.
- I haven't tested it over long stretches yet.

## Credits

App icon loading, image caching and the clock timer are adapted from
[CleanYourTV](https://github.com/Gathin23/cleanyourtv) (MIT). The text is set in
[Inter](https://github.com/rsms/inter). The full notices are in [NOTICE.txt](NOTICE.txt).

App names and logos belong to their owners.
