# Website

The public site lives in `site/` and is published to **https://inilauncher.bootta.dev** by GitHub Pages
(`.github/workflows/pages.yml`, on every push to `master` that touches `site/`). Only `site/` is published; the
developer docs in `docs/` stay out of it.

| Page | Source | Address |
|---|---|---|
| Home (presentation) | `site/index.html` | `/` |
| Privacy policy | `site/privacy.md` | `/privacy` (Settings → Privacy and the Play listing link here) |
| Not found | `site/404.html` | any missing page |

## Editing

**Keep it current:** every change that adds, removes or visibly changes a feature updates the feature tour (and any
screenshot that now shows an old screen) in the same change, along with the README's Features list. Before a release,
check the site shows what's new. Project rule: `CLAUDE.md` → "Website and README: keep them in step with the app".

- **Text and layout:** `site/index.html`, `site/_layouts/default.html` (header and footer), `site/assets/site.css`,
  `site/assets/site.js`. Dark by default, light when the device prefers it. The header's switch (Auto → Dark → Light)
  overrides that and is remembered in the visitor's browser; screenshots fade between their dark and light picture.
- **Motion:** the hero phone is drawn in HTML over `site/assets/shots/wall-dark|light.webp` (the screenshot
  wallpapers) and plays a short demo: swipe up, type "cam", Camera opens. Its text matches the `home` screenshot, so
  change both together. Each feature group plays through its pictures (5 s each), pauses on hover or out of view,
  and stops once the visitor picks one. Sections rise in on scroll. With *reduce motion* on the visitor's device
  nothing moves: `<html>` gets the `anim` class only without it, and every animation is scoped to that class.
- **Feature tour:** `site/_data/features.yml`. Each group is one block of the tour, its items are the tabs. Each item
  names a `shot`: `site/assets/shots/features/<shot>-dark.webp` and `-light.webp` (`single: true` uses one picture for
  both, `fit: contain` for pictures that aren't a whole screen). An item with `cycle` (a list of `s` + `label`) shows
  `<shot>-<s>-dark|light.webp` one after another in the phone, each with its label in a chip, every 1.5 s while it's on
  screen; a tap shows the next one, and with reduced motion only tapping does. Its tab stays selected long enough for
  one round. Quote `s` values YAML reads as true/false, like `"off"`. `more` is the "Also here" list. Keep item texts to one
  or two lines; on phones only the titles show as tabs, with the selected text under them.
- **Download buttons:** set `play_url` (and optionally `apk_url`) in `site/_config.yml`. A button shows only when it
  has a link; until then the page offers the source code.
- **Screenshots:** `site/assets/shots/features/*.webp`, 720 px wide, taken on the screenshot emulator
  ([App releases & updates → The screenshot emulator](app-updates.md#the-screenshot-emulator)) with every extra turned
  on, made-up contacts and calendar events, and text messages sent with `adb emu sms send`. Nothing comes from a personal
  phone. Convert with `cwebp -q 78 -resize 720 0 in.png -o out.webp`.
  To compare several looks in one picture, take one shot per look with only that setting changed and combine them
  with `scripts/split-shot.py` (it writes the 720 px WebP itself), or show them one after another with `cycle`. The
  icons item cycles through the demo home screen in each icon style (`icons-<style>-dark|light.webp`: `off system mono
  gray letter letter-color letter-outline`), each a whole emulator shot with only the icon style changed.
- **Privacy policy:** keep `site/privacy.md` in step with [Permissions & privacy](permissions.md) whenever a feature
  changes what it needs or sends, and update its date.
- **Preview locally:** `scripts/site.sh`, then open http://inilauncher-site.localhost:4000 (`SITE_PORT` for another
  port). It builds with the same Jekyll and plugins as GitHub Pages (the `github-pages` gem in `scripts/site/Gemfile`),
  in Docker, and reloads the page on every save. Needs Docker (e.g. Rancher Desktop) running; the first start
  downloads the gems into the `inilauncher-site-gems` volume. Ctrl+C stops it. Check both themes, a phone width, and
  *reduce motion* (DevTools → Rendering → Emulate prefers-reduced-motion) before pushing.

## One-time setup

1. **DNS** (where `bootta.dev` is managed): a `CNAME` record `inilauncher` → `bootta11.github.io`. On Cloudflare set it
   to **DNS only** (grey cloud), so GitHub can issue the HTTPS certificate.
2. **Repo → Settings → Pages:** Source **GitHub Actions**. Under Custom domain enter `inilauncher.bootta.dev` and save.
3. Push (or run the **Website** workflow by hand), wait for the certificate, then tick **Enforce HTTPS**. `.dev` sites
   only open over HTTPS, so the site is unreachable until the certificate exists.
4. Recommended: **GitHub account → Settings → Pages → Verified domains**, verify `bootta.dev`, so no other GitHub
   Pages site can claim a subdomain of it.
5. **Play Console:** Store listing → Website `https://inilauncher.bootta.dev`; App content → Privacy policy
   `https://inilauncher.bootta.dev/privacy`.
