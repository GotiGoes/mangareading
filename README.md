# MangaHub (Rust + Android)

A lightweight Android app with a **Rust core** (`reqwest` + `scraper` + `serde` via JNI) and a native Android **WebView** interface.

## What's New in v1.2

- **Selective Directory Picker:** When you tap **Pick** on any directory URL (or **Pick** inside the WebView for JavaScript-rendered directories), MangaHub opens a searchable multi-select checklist so you can choose *only* the exact sites you want to add—without dumping unwanted links or overwriting your defaults.
- **Saved Directory Bookmarks:** Save any directory URL you visit often so you can reopen or scan it in one tap.
- **Smarter Rust Link Extraction:** Extracts names cleanly from link text, `aria-label`, `title`, `img[alt]`, and `data-url`/`data-href` attributes while skipping generic button labels like "Visit" or "Open".
- **Build Fix:** Fixed the Kotlin string newline syntax error in `MainActivity.kt`.

## How to Select & Add Sources from Any Directory Site

1. Type any directory URL in the top bar.
2. Tap **Pick** to fetch & pick directly in Rust—or tap **Go** to open the directory in the WebView (best for JavaScript-rendered sites), let it load, and tap **Pick** on the bottom toolbar.
3. Search or scroll through the detected sites, check the ones you want, and tap **Add Selected**.

## Build the APK from Your Phone (GitHub Actions)

1. Upload the unzipped files to your GitHub repo's `main` branch.
2. Open the **Actions** tab and wait for **Build Android APK** to finish.
3. Download **`manga-hub-debug-apk`** from **Artifacts**, unzip, and install `app-debug.apk`.
