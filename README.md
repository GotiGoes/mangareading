# MangaHub (Rust + Android)

A lightweight Android app with a **Rust core** (`reqwest` + `scraper` + `serde` via JNI) and a native Android **WebView** interface.

## What's New in v1.1

- **Custom App Icon:** Adaptive & round launcher icons bundled across all Android screen densities.
- **Non-Destructive Directory Loading:** Loading a URL now **merges** new sources with your existing defaults and custom sites instead of replacing them (deduplicated in Rust).
- **Import from WebView (JS-Rendered Sites):** Open any directory site in the built-in WebView and tap **Import** to extract links directly from the live rendered page into Rust.
- **Rust Ad & Popup Blocker:** Blocks common ad/tracker/redirect hosts inside WebView (toggleable via **Shield** in the toolbar).
- **Reading History & Resume:** Remembers the last chapter/page visited for each site and provides a **History** button to jump right back in.
- **Reader Mode Tools:** Fullscreen immersive reading toggle and late-night screen dimmer.
- **Category Filters & Source Management:** Filter by All / Saved / Official / Webtoon / Directory / Custom, and long-press any source card to edit, copy URL, or delete.

## Build the APK from Your Phone (GitHub Actions)

1. Upload the unzipped files to your GitHub repo's `main` branch (replacing old files).
2. Open the **Actions** tab and wait for **Build Android APK** to finish (~3–5 minutes).
3. Download **`manga-hub-debug-apk`** from **Artifacts**, unzip, and install `app-debug.apk`.
