# MangaHub v2.0 (Rust + Android)

A redesigned Android manga hub powered by a **Rust core** (`reqwest` + `scraper` + `serde` via JNI) with a modern dark UI, native manga API discovery, and JS-aware directory scanning.

## What's New in v2.0

- **JS-Aware Directory Scanner (`Pick`):** Tapping **Pick** now renders the directory URL in an off-screen JavaScript-enabled WebView before sending the live DOM to Rust—so React/Next.js/Vue directory sites return their real list of sites instead of 1 static social/footer link.
- **Strict Junk & Social Filtering in Rust:** Filters out `t.co`, `twitter.com`, `x.com`, CDNs, font hosts, analytics, and social links automatically.
- **Native Rust Manga Discovery API (`Discover` tab):** Connects directly from Rust to the public **Jikan / MyAnimeList API** to browse trending manga and search titles with cover art, ratings, chapters, and synopses—tap any title to open a search for it on any of your added sources.
- **Full UI Overhaul:** Deep obsidian & teal-cyan theme matching your app icon, rounded cards with subtle borders, colored site monogram badges, a 3-tab bottom navigation bar (**Sources**, **Discover**, **Library**), and unified button styling.

## Build the APK on GitHub Actions

1. Replace the files in your repo's `main` branch with the contents of this archive.
2. Open the **Actions** tab and download **`manga-hub-debug-apk`** once **Build Android APK** completes.
