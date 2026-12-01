# FMRadio

## LightningOS: Material 3 Expressive

![FM Radio screenshots](screenshots/fmradio_screenshots.jpg)

This fork of the LineageOS FM radio has a new Material 3 Expressive look and new features. Everything uses your wallpaper colours, in light and dark.

**Now playing**
- The frequency sits in a wavy "cookie" shape that slowly turns while the radio plays and bounces when the station changes
- The station's logo, name and radio text sit underneath; tap the name to rename the station
- Drag the dial to fine-tune, or tap either side of it to step 0.1 MHz
- ⏮ ⏭ jump between saved stations (favourites first), ⏪ ⏩ seek, and the big pill turns the radio on and off
- Save, Speaker/Headset and Record chips
- Favourites row: tap a station to play it, long-press to rename or remove it, + opens the station list
- Sleep timer: tap the moon to turn the radio off after 15 minutes to 1½ hours

**Stations** (⋮ → Stations)
- Logos, names, frequencies and radio text; the station that's playing is highlighted
- Tap a star to add a favourite, Scan to search for stations, and long-press a station to rename or remove it

**Recordings** (⋮ → Recordings)
- Every recording with its date and length, and a built-in player with a seek bar
- The radio pauses while a recording plays
- ⋮ on a recording to rename or delete it
- Recordings are saved in Documents/FM Recording

**Station logos**
- Made from each station's initials ("Jazz Cafe" → JC) on a wallpaper colour; stations without a name show their frequency
- Used on the main screen, in the station list, the notification and the widget

**Home screen widget**
- Station logo in the cookie shape, name, a play button and your first four favourites, styled like the AudioFX widget
- While the radio plays the buttons control it directly. When it's off, they open the app and turn the radio on (Android doesn't let widgets start the radio in the background)

**Quick Settings tile**
- A cookie-shaped radio icon that lights up while the radio plays and shows the station's name
- Tap to turn the radio off; when it's off, tap opens the app and turns it on. Long-press opens the app

**What's new**
- ⋮ → What's new lists the changes, and it opens by itself once after each update
- To add a release, add a string array to `res/values/changelog.xml`, list it at the top of `RELEASES` in `ChangelogActivity.java`, and raise `versionCode` in `AndroidManifest.xml` and `app/build.gradle.kts`

**Building**
- In the ROM tree: `m FMRadio`
- For quick testing on any phone: `./gradlew assembleDebug`. This builds a separate `com.android.fmradio.dev` app

**Demo tuner**
- The Gradle test build runs without the FM chip library, so it uses a demo tuner instead (`FmTuner.java`): eight made-up stations from 88.1 to 105.9 MHz with names and changing radio text, seek, scan and RSSI. There's no real sound, but recordings get a short made-up tune so playback can be tried
- Test builds also show crashes on screen with a copy button (`CrashActivity.java`)
- The ROM build always uses the real tuner
