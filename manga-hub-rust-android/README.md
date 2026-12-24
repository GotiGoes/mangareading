# MangaHub (Rust + Android)

A lightweight Android app with a **Rust core** (`reqwest` + `scraper` + `serde` via JNI) and a native Android **WebView** interface. It fetches manga source directories from any compatible HTML or JSON URL, lets you search, filter, and bookmark sites, and provides an interactive in-app browser toolbar to use each site directly.

## Build the APK from Your Phone (GitHub Actions)

1. Create a new repository on [GitHub](https://github.com/new) (public or private).
2. Unzip `manga-hub-rust-android.zip` and upload all files/folders (including `.github/workflows/build-apk.yml`) to the repository's `main` branch.
3. Open the **Actions** tab in your repo.
4. Select **Build Android APK** (it runs automatically on push, or tap **Run workflow**).
5. When the build finishes (~3–5 minutes), scroll to **Artifacts** and download **`manga-hub-debug-apk`**.
6. Unzip the downloaded artifact on your phone and tap **`app-debug.apk`** to install (enable *Install unknown apps* if prompted).

## Using the App

- **Starter Sources:** Comes preloaded with official manga/webtoon platforms so you can test the interface right away.
- **Load a Directory URL:** Enter any public HTML directory page or JSON feed URL in the top bar and tap **Load**. The Rust engine fetches the page, extracts site links/metadata, and updates the list.
- **Add Custom Site:** Tap the **`+`** button to add any site manually.
- **Interact with a Site:** Tap any source card to open it in the built-in WebView with Back, Forward, Reload, Home, and External Browser controls.

## JSON Directory Format (Optional)

If you host or point to a JSON file, either a top-level array or an object with a `sources` array is supported:

```json
[
  {
    "name": "Example Manga",
    "url": "https://example.com",
    "category": "Manga",
    "description": "Optional short description"
  }
]
```

## Project Structure

- `rust-core/` — Rust library (`libmangahub.so`) handling HTTP fetching (`rustls`), HTML/JSON parsing, and search filtering.
- `android/` — Minimal Kotlin + Material 3 Android UI and interactive WebView host.
- `.github/workflows/build-apk.yml` — Automated CI pipeline that cross-compiles Rust for `arm64-v8a` and builds `app-debug.apk`.
