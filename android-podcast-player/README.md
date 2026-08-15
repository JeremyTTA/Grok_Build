# Podcatch

A podcast player for Android. Native Kotlin, Jetpack Compose, Media3/ExoPlayer.

No account, no backend, no API keys. It reads podcast RSS feeds directly and stores
everything on the phone.

## What it does

**Listening**
- Background playback that keeps going with the screen off, driven by a
  `MediaSessionService` — so you get lock-screen, notification, Bluetooth, headset and
  Android Auto controls without extra work.
- Remembers your position in every episode, per episode, and resumes there.
- Variable speed (0.8×–3×), configurable skip-back/skip-forward, sleep timer with an
  "end of episode" option.
- An Up Next queue you can reorder; playback rolls straight into the next episode.
- Resumes after the app is killed — the notification's play button rebuilds the queue
  from the database.

**Getting podcasts in**
- Search a public directory (Apple's iTunes Search API — free, keyless) and a "popular
  right now" chart on the Discover tab.
- Paste an RSS feed URL. Paste a *website* URL and it will find the feed the page
  advertises.
- Accepts feeds shared from other apps, plus `podcast://`, `pcast://`, `feed://` and
  `itpc://` links.

**Offline**
- Download episodes for offline listening, resumable across dropped connections.
- Optional auto-download of new episodes per show.
- Wi-Fi-only downloads and delete-after-playing, both on by default.
- A Downloads screen showing what is on disk and how much space it uses.

**Housekeeping**
- Background feed refresh every few hours via WorkManager.
- Unplayed badges per show, "continue listening" shelf, mark played/unplayed, archive.
- Material 3 with Material You dynamic colour, light and dark.

## Building it

You need [Android Studio](https://developer.android.com/studio) (Ladybug or newer).
Everything else — the Gradle wrapper, the SDK, the dependencies — Android Studio
fetches on first open.

```bash
git clone https://github.com/jeremytta/Grok_Build.git
cd Grok_Build/android-podcast-player
```

Then **File → Open** that folder in Android Studio, let it sync, and press Run with
your phone plugged in (USB debugging on) or an emulator running.

From the command line, with `ANDROID_HOME` set and the SDK installed:

```bash
./gradlew assembleDebug          # APK at app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # build and push to the connected device
./gradlew test                   # unit tests
```

To sideload the APK without Android Studio: enable Developer options → USB debugging on
the phone, then `adb install app/build/outputs/apk/debug/app-debug.apk`.

For a release build you will need your own signing key; `./gradlew assembleRelease`
produces an unsigned APK until you add a `signingConfig`.

- `minSdk` 26 (Android 8.0), `targetSdk` 35, Kotlin 2.0.21, AGP 8.7.3.

## How it is put together

Single Gradle module, `:app`. Dependencies are wired by hand in `AppContainer` rather
than with a DI framework — at this size it is less machinery for the same result, and
it keeps the build down to one annotation processor.

```
data/
  db/          Room entities, DAOs, database. Podcast → Episode → QueueItem.
  remote/      Feed fetching and parsing, podcast directory search.
  repository/  PodcastRepository (the app's data API), SettingsRepository.
  download/    WorkManager download job, file store, download coordinator.
  work/        Periodic feed refresh.
playback/
  PlaybackService   ExoPlayer + MediaSession, in a service so it outlives the UI.
  PlayerController  The app's handle on the service; republishes state as flows.
ui/            Compose screens, one package per screen, each with its ViewModel.
util/          Text/HTML/date parsing and display formatting.
```

A few decisions worth knowing about if you come back to this later:

- **The player's playlist is the queue.** The `queue` table only mirrors it, so the
  queue survives the process being killed. One source of truth, no reconciliation.
- **`MediaItem` URIs do not cross the Binder.** A `MediaItem` sent from the app to the
  service loses its `localConfiguration`, so the URI travels in `requestMetadata` and
  `PlaybackService.onAddMediaItems` re-attaches it. This is the standard Media3 gotcha
  and the cause of "it plays nothing and throws no error" if you remove it.
- **Feed parsing ignores XML namespaces.** Feeds bind the iTunes namespace to a dozen
  different prefixes and some get the URI wrong outright; matching the literal tag name
  is what actually works on real feeds.
- **Settings live in SharedPreferences, not DataStore.** The playback service needs to
  read skip intervals synchronously while it builds the player.
- **Episodes are inserted with `IGNORE` on conflict** so a feed refresh can never clobber
  your listening position.

## Tests

```bash
./gradlew test
```

27 unit tests covering the parts most likely to break on a real feed: RSS and Atom
parsing, iTunes-namespace handling, malformed enclosures, HTML stripping, the many date
and duration formats feeds use, search-response mapping, and display formatting.

The feed parser takes its `XmlPullParser` as a parameter so the tests can run on a plain
JVM instead of needing a device.

## Licence

All rights reserved.
