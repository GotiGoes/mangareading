# MangaHub v3.0 (Kotatsu-Style Rust + Android Native Reader)

A native Android manga reader built around a Kotatsu-inspired **`MangaSourceProvider` trait in Rust** (`get_list` → `get_details` → `get_pages`) with a native image chapter reader, cover grid, local `.cbz`/`.zip` support, and a user-loadable JSON/CSS-selector plugin engine.

## Architecture (Inspired by Kotatsu)

- **`rust-core/src/provider.rs`** — Unified `MangaSourceProvider` trait (`get_list`, `get_details`, `get_pages`).
- **`rust-core/src/mangadex.rs`** — Native **MangaDex v5 Public API** provider (`api.mangadex.org`) with cover art, English chapters, and At-Home page server resolution.
- **`rust-core/src/local_cbz.rs`** — Native **Local `.cbz` / `.zip`** comic archive reader with natural numeric page sorting and fast cache extraction.
- **`rust-core/src/plugin_engine.rs`** — Extensible **JSON + CSS-selector plugin engine** (`scraper` + `reqwest`) so you can add custom site parsers as JSON without rebuilding the APK.
- **`android/`** — Native 3-column Cover Grid (`MainActivity`), Manga Details & Chapter List (`MangaDetailActivity`), and Native Image Chapter Reader (`ReaderActivity` with Vertical Webtoon scroll, Paged snap mode, Night Dimmer, Referer headers, and Prev/Next chapter navigation).

## Build the APK on GitHub Actions

1. Replace the files in your repo's `main` branch with this archive's contents.
2. Wait for **Build Android APK** in the **Actions** tab and download **`manga-hub-debug-apk`**.
