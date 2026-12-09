# Inilauncher

**Less phone. More you.** A calm, text-first home screen for Android: a few apps, a fast search and simple gestures.
When you want more, turn on only the extras you need.

Website: **https://inilauncher.bootta.dev**

<p>
  <picture><source media="(prefers-color-scheme: light)" srcset="site/assets/shots/features/home-light.webp"><img src="site/assets/shots/features/home-dark.webp" width="200" alt="Home screen with the clock, weather, next events, a note and four apps"></picture>
  <picture><source media="(prefers-color-scheme: light)" srcset="site/assets/shots/features/labels-light.webp"><img src="site/assets/shots/features/labels-dark.webp" width="200" alt="The app list filtered by the Work label"></picture>
  <picture><source media="(prefers-color-scheme: light)" srcset="site/assets/shots/features/search-light.webp"><img src="site/assets/shots/features/search-dark.webp" width="200" alt="Search results with contacts, app shortcuts and apps"></picture>
  <picture><source media="(prefers-color-scheme: light)" srcset="site/assets/shots/features/extras-light.webp"><img src="site/assets/shots/features/extras-dark.webp" width="200" alt="The Extras screen with folding cards"></picture>
</p>

Out of the box it's the time, the date and your apps as plain words, just like
[Olauncher](https://github.com/tanujnotes/Olauncher). Everything else is an **extra** on Settings → Extras, and each
one is off until you turn it on. No ads, no account, no analytics. Features that use the internet are opt-in and say so.

## Features

**Home screen**
- Weather, your next calendar events and a short note under the clock
- Notifications as a line under the clock and dots on apps: read, reply or clear them
- Music controls, a widget panel, and a sub list for apps you use often but don't want on the main list
- Gestures: swipe to open apps, swipe down for notifications, double-tap to lock, a swipe action per home app

**Search & app list**
- Find apps, contacts and app shortcuts in a few letters, with a calculator built in
- Most-used apps at the top, and an A–Z strip to jump through a long list
- Labels: tag apps (Work, Games, AI…), filter the list with one tap, or type `#work` in search
- Folders, hidden apps (optionally behind your fingerprint) and renamed apps
- Hold an app for every action in one list: rename, hide, folder, labels, sub list, app info, uninstall

**Look**
- A plain look by default. Add system, monochrome or grayscale icons, letter dots, or an icon pack.
- Fonts from your phone, text size and alignment
- A new wallpaper every day, light by day and dark at night by the sun. Save one you like to your gallery.
- Blur behind menus, gesture animations and an e-ink mode

**Settings & sharing**
- Extras in folding cards, each with a short ⓘ explanation and a search
- Back up, share or load a whole setup, with screenshots taken on demo screens
- Updates itself (APK build), shows What's new after each update, and lets you send feedback

More detail: [Features](docs/features.md).

## Get it

- **APK:** testers install it from the release server, and the app updates itself
  ([App releases & updates](docs/app-updates.md)).
- **Google Play:** coming.
- **From source:** see [Build and install](#build-and-install) below.

## Privacy

What the launcher knows stays on your phone. The [privacy policy](site/privacy.md) and
[Permissions & privacy](docs/permissions.md) list what each feature needs and whether it uses the network.

---

## Build and install

Requirements: JDK 17 and the Android SDK (`local.properties` with `sdk.dir=…`).

```sh
./gradlew assembleDirectDebug testDirectDebugUnitTest lintDirectDebug
adb install -r app/build/outputs/apk/direct/debug/app-direct-debug.apk
```

Then pick Inilauncher as your home app (Settings → Set as default launcher).

Two flavors: `direct` (released as an APK on Zealot and updates itself) and `play` (for Google Play, no self-update).
Releases are built by CI from `vX.Y.Z` tags; see [App releases & updates](docs/app-updates.md).

## Scripts

- `scripts/release-setup.sh`: one-time setup for releases (signing key, Zealot app and channel, GitHub environment and secrets). Try `--dry-run` first.
- `scripts/push-config.sh`: loads a configuration file into the debug build (see [Configuration files](docs/configuration.md)).
- `scripts/whatsnew-shot.sh`: takes a screenshot for the What's new dialog (see [What's new](docs/app-updates.md#whats-new)).
- `scripts/site.sh`: previews the website locally (see [Website](docs/website.md)); `scripts/split-shot.py` combines several screenshots into one site picture.
- `npm run wallpapers`: a review page for the daily wallpaper list; `scripts/publish-wallpapers.sh` publishes it (see [Daily wallpapers](docs/wallpapers.md)).
- `scripts/brand-translations.py`: refreshes the translated "Inilauncher" strings after an upstream merge (see [Syncing with Olauncher](docs/upstream-sync.md)).

## Docs

- [Features](docs/features.md): what each extra does
- [Permissions & privacy](docs/permissions.md): what each feature needs and whether it uses the network
- [Website](docs/website.md): the public site at https://inilauncher.bootta.dev (`site/`), kept in step with the app's features, with the [privacy policy](site/privacy.md) linked from Settings and the Play listing
- [Architecture](docs/architecture.md): how the fork is laid out
- [Syncing with Olauncher](docs/upstream-sync.md): pulling in upstream fixes
- [App releases & updates](docs/app-updates.md)
- [Configuration files](docs/configuration.md): export, import and share the launcher's setup, with screenshots from the showcase screens; loading one into the debug build
- [Daily wallpapers](docs/wallpapers.md): the photo list, reviewing and publishing it, your own folders, and saving a photo

`npm install && npm run docs` serves these docs at `http://inilauncher-docs.localhost:4410`.

## License and credit

Inilauncher is a modified version of [Olauncher](https://github.com/tanujnotes/Olauncher) by Tanuj ([@tanujnotes](https://github.com/tanujnotes)), changed in 2026 to add the optional extras. Like Olauncher it is free software under the [GNU GPL v3](LICENSE). It comes with no warranty.
