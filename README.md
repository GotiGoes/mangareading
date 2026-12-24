# MangaHub v2.1 (Rust + Android)

A Rust-powered Android directory & reader hub with live SPA/JSON link capture, 1-tap site saving, and native Jikan manga discovery.

## What's Fixed in v2.1

- **Fixed Rust HTTPS on Android (`rustls-tls-webpki-roots`):** Bundles Mozilla root CA certificates directly into the Rust binary so `Discover` (Jikan API) and Rust HTTP requests work reliably on Android without TLS certificate errors.
- **SPA / Collapsed-Accordion Directory Extraction (`fetch` + `XHR` JSON Capture):** Many directory sites render collapsed rows and load their real site URLs via background JSON requests. MangaHub now captures `{name, url}` entries from the page's own `fetch`/`XHR` JSON responses *plus* embedded `<script>` JSON and rendered DOM links, then filters and deduplicates them in Rust when you tap **Pick**.
- **1-Tap `+ Save` in WebView:** Tap **+ Save** on the WebView top bar at any time to bookmark the currently open site straight into your Sources list (with Manga / Anime / Webtoon / Custom category selection).
- **Anime & Manga Category Chips:** Filter your Sources by All, Manga, Anime, Official, Webtoon, Directory, or Custom.
