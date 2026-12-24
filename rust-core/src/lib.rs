use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use scraper::{Html, Selector};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashSet;
use std::time::Duration;
use url::Url;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaSource {
    pub name: String,
    pub url: String,
    #[serde(default = "default_category")]
    pub category: String,
    #[serde(default)]
    pub description: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiscoverManga {
    pub mal_id: u64,
    pub title: String,
    pub image_url: String,
    pub score: String,
    pub chapters: String,
    pub status: String,
    pub synopsis: String,
    pub url: String,
}

fn default_category() -> String {
    "Directory".to_string()
}

#[derive(Debug, Serialize)]
struct FetchResponse {
    ok: bool,
    error: Option<String>,
    sources: Vec<MangaSource>,
}

#[derive(Debug, Serialize)]
struct DiscoverResponse {
    ok: bool,
    error: Option<String>,
    items: Vec<DiscoverManga>,
}

#[derive(Debug, Serialize)]
struct MergeResponse {
    added_count: usize,
    total_count: usize,
    sources: Vec<MangaSource>,
}

#[derive(Debug, Deserialize)]
struct JsonDirectoryWrapper {
    sources: Vec<MangaSource>,
}

fn starter_sources() -> Vec<MangaSource> {
    vec![
        MangaSource {
            name: "MANGA Plus by SHUEISHA".into(),
            url: "https://mangaplus.shueisha.co.jp/".into(),
            category: "Official".into(),
            description: "Simultaneous official Shueisha chapters.".into(),
        },
        MangaSource {
            name: "WEBTOON".into(),
            url: "https://www.webtoons.com/".into(),
            category: "Webtoon".into(),
            description: "Vertical-scroll comics and manhwa.".into(),
        },
        MangaSource {
            name: "VIZ Manga".into(),
            url: "https://www.viz.com/read".into(),
            category: "Official".into(),
            description: "Official Shonen Jump & VIZ library.".into(),
        },
        MangaSource {
            name: "Kodansha".into(),
            url: "https://kodansha.us/".into(),
            category: "Official".into(),
            description: "Official Kodansha digital catalog.".into(),
        },
        MangaSource {
            name: "Tapas".into(),
            url: "https://tapas.io/comics".into(),
            category: "Webtoon".into(),
            description: "Indie comics, webtoons, and manhwa.".into(),
        },
    ]
}

fn normalize_host_key(raw_url: &str) -> String {
    if let Ok(u) = Url::parse(raw_url.trim()) {
        if let Some(host) = u.host_str() {
            let h = host.trim_start_matches("www.").to_lowercase();
            let path = u.path().trim_end_matches('/');
            if path.is_empty() || path == "/" {
                return h;
            }
            return format!("{}{}", h, path.to_lowercase());
        }
    }
    raw_url.trim().trim_end_matches('/').to_lowercase()
}

fn parse_json_directory(body: &str) -> Option<Vec<MangaSource>> {
    if let Ok(list) = serde_json::from_str::<Vec<MangaSource>>(body) {
        if !list.is_empty() {
            return Some(list);
        }
    }
    if let Ok(wrapped) = serde_json::from_str::<JsonDirectoryWrapper>(body) {
        if !wrapped.sources.is_empty() {
            return Some(wrapped.sources);
        }
    }
    None
}

fn is_ignored_host(host: &str, base_host: &str) -> bool {
    let h = host.to_lowercase();
    let bh = base_host.trim_start_matches("www.").to_lowercase();
    let nh = h.trim_start_matches("www.");
    if !bh.is_empty() && (nh == bh || nh.ends_with(&format!(".{}", bh))) {
        return true;
    }
    let ignored = [
        "discord.gg",
        "discord.com",
        "twitter.com",
        "x.com",
        "t.co",
        "bsky.app",
        "mastodon.social",
        "reddit.com",
        "github.com",
        "githubusercontent.com",
        "youtube.com",
        "youtu.be",
        "instagram.com",
        "facebook.com",
        "fb.com",
        "tiktok.com",
        "linkedin.com",
        "t.me",
        "telegram.me",
        "patreon.com",
        "ko-fi.com",
        "buymeacoffee.com",
        "paypal.com",
        "play.google.com",
        "apps.apple.com",
        "google.com",
        "googleapis.com",
        "gstatic.com",
        "googletagmanager.com",
        "cloudflare.com",
        "cdnjs.cloudflare.com",
        "jsdelivr.net",
        "unpkg.com",
        "w3.org",
        "schema.org",
        "mozilla.org",
        "gravatar.com",
        "wp.com",
        "imgur.com",
        "disqus.com",
        "vercel.app",
        "netlify.app",
    ];
    ignored
        .iter()
        .any(|d| nh == *d || nh.ends_with(&format!(".{}", d)))
}

fn is_blocked_ad_url(raw_url: &str) -> bool {
    let Ok(parsed) = Url::parse(raw_url) else {
        return false;
    };
    let Some(host) = parsed.host_str() else {
        return false;
    };
    let h = host.to_lowercase();
    let blocked_domains = [
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "highrevenuegate.com",
        "effectivegatecpm.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "hilltopads.net",
        "monetag.com",
        "onclickalgo.com",
        "a-ads.com",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "criteo.com",
        "amazon-adsystem.com",
        "scorecardresearch.com",
        "quantserve.com",
        "histats.com",
        "mc.yandex.ru",
        "pushwoosh.com",
        "onesignal.com",
    ];
    blocked_domains
        .iter()
        .any(|d| h == *d || h.ends_with(&format!(".{}", d)))
}

fn is_generic_label(s: &str) -> bool {
    let l = s.trim().to_lowercase();
    matches!(
        l.as_str(),
        "" | "visit"
            | "open"
            | "link"
            | "go"
            | "site"
            | "website"
            | "here"
            | "read"
            | "view"
            | "more"
            | "details"
            | "external"
            | "official"
            | "home"
            | "menu"
            | "info"
            | "click"
            | "share"
    )
}

fn is_asset_path(path: &str) -> bool {
    let p = path.to_lowercase();
    let exts = [
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico", ".css", ".js", ".woff",
        ".woff2", ".ttf", ".json", ".xml", ".pdf", ".mp4",
    ];
    exts.iter().any(|e| p.ends_with(e))
}

fn prettify_host(host: &str) -> String {
    let first = host.split('.').next().unwrap_or(host);
    let mut chars = first.chars();
    match chars.next() {
        Some(c) => format!("{}{}", c.to_uppercase(), chars.as_str()),
        None => host.to_string(),
    }
}

fn infer_category(page_url: &str, hint: &str) -> String {
    let combined = format!("{} {}", page_url, hint).to_lowercase();
    if combined.contains("anime") || combined.contains("streaming") {
        "Anime".to_string()
    } else if combined.contains("webtoon") || combined.contains("manhwa") {
        "Webtoon".to_string()
    } else if combined.contains("manga") || combined.contains("comic") {
        "Manga".to_string()
    } else {
        "Directory".to_string()
    }
}

fn collect_from_json_value(
    val: &Value,
    base_host: &str,
    page_url: &str,
    seen_hosts: &mut HashSet<String>,
    out: &mut Vec<MangaSource>,
) {
    if out.len() >= 300 {
        return;
    }
    match val {
        Value::Array(arr) => {
            for item in arr {
                collect_from_json_value(item, base_host, page_url, seen_hosts, out);
            }
        }
        Value::Object(map) => {
            let url_keys = ["url", "link", "href", "site", "website", "domain", "mainUrl"];
            let name_keys = ["name", "title", "label", "siteName", "displayName"];
            let desc_keys = ["description", "desc", "summary", "note", "info", "tags"];

            let mut found_url: Option<String> = None;
            for k in &url_keys {
                if let Some(s) = map.get(*k).and_then(|v| v.as_str()) {
                    let t = s.trim();
                    if t.starts_with("http://") || t.starts_with("https://") {
                        found_url = Some(t.to_string());
                        break;
                    }
                }
            }

            if let Some(u_str) = found_url {
                if let Ok(resolved) = Url::parse(&u_str) {
                    if !is_asset_path(resolved.path()) {
                        if let Some(host) = resolved.host_str() {
                            if !is_ignored_host(host, base_host)
                                && !is_blocked_ad_url(resolved.as_str())
                            {
                                let nh = host.trim_start_matches("www.").to_lowercase();
                                if seen_hosts.insert(nh.clone()) {
                                    let mut name = prettify_host(&nh);
                                    for nk in &name_keys {
                                        if let Some(ns) = map.get(*nk).and_then(|v| v.as_str()) {
                                            let nt = ns.trim();
                                            if nt.len() >= 2 && nt.len() <= 60 && !is_generic_label(nt) {
                                                name = nt.to_string();
                                                break;
                                            }
                                        }
                                    }
                                    let mut desc = nh.clone();
                                    for dk in &desc_keys {
                                        if let Some(ds) = map.get(*dk).and_then(|v| v.as_str()) {
                                            let dt = ds.trim();
                                            if !dt.is_empty() {
                                                desc = dt.chars().take(120).collect();
                                                break;
                                            }
                                        }
                                    }
                                    let cat = infer_category(page_url, &desc);
                                    out.push(MangaSource {
                                        name,
                                        url: resolved.to_string(),
                                        category: cat,
                                        description: desc,
                                    });
                                }
                            }
                        }
                    }
                }
            }

            for v in map.values() {
                collect_from_json_value(v, base_host, page_url, seen_hosts, out);
            }
        }
        _ => {}
    }
}

fn parse_captured_and_html(
    captured_json: &str,
    body: &str,
    base_url: &Url,
) -> Vec<MangaSource> {
    let base_host = base_url.host_str().unwrap_or_default();
    let page_url_str = base_url.as_str();
    let mut seen_hosts: HashSet<String> = HashSet::new();
    let mut results: Vec<MangaSource> = Vec::new();

    // 1. Process sites captured from live page fetch/XHR JSON responses
    if let Ok(val) = serde_json::from_str::<Value>(captured_json) {
        collect_from_json_value(&val, base_host, page_url_str, &mut seen_hosts, &mut results);
    }

    // 2. Process embedded JSON scripts (__NEXT_DATA__, application/json) + DOM links
    let document = Html::parse_document(body);
    let script_selector = Selector::parse("script").expect("valid selector");
    for script in document.select(&script_selector) {
        let text: String = script.text().collect();
        let trimmed = text.trim();
        if (trimmed.starts_with('{') && trimmed.ends_with('}'))
            || (trimmed.starts_with('[') && trimmed.ends_with(']'))
        {
            if let Ok(val) = serde_json::from_str::<Value>(trimmed) {
                collect_from_json_value(&val, base_host, page_url_str, &mut seen_hosts, &mut results);
            }
        }
    }

    let link_selector = Selector::parse("a[href], [data-url], [data-href]").expect("valid selector");
    let img_selector = Selector::parse("img[alt]").expect("valid selector");

    for element in document.select(&link_selector) {
        if results.len() >= 300 {
            break;
        }
        let href = element
            .value()
            .attr("href")
            .or_else(|| element.value().attr("data-url"))
            .or_else(|| element.value().attr("data-href"));
        let Some(href) = href else {
            continue;
        };
        let Ok(resolved) = base_url.join(href.trim()) else {
            continue;
        };
        if resolved.scheme() != "http" && resolved.scheme() != "https" {
            continue;
        }
        if is_asset_path(resolved.path()) {
            continue;
        }
        let Some(host) = resolved.host_str() else {
            continue;
        };
        if is_ignored_host(host, base_host) || is_blocked_ad_url(resolved.as_str()) {
            continue;
        }

        let normalized_host = host.trim_start_matches("www.").to_lowercase();
        if !seen_hosts.insert(normalized_host.clone()) {
            continue;
        }

        let raw_text: String = element
            .text()
            .collect::<Vec<_>>()
            .join(" ")
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ");

        let aria_label = element
            .value()
            .attr("aria-label")
            .unwrap_or_default()
            .trim()
            .to_string();
        let title_attr = element
            .value()
            .attr("title")
            .unwrap_or_default()
            .trim()
            .to_string();
        let img_alt = element
            .select(&img_selector)
            .next()
            .and_then(|img| img.value().attr("alt"))
            .unwrap_or_default()
            .trim()
            .to_string();

        let candidate_name =
            if raw_text.len() >= 2 && raw_text.len() <= 55 && !is_generic_label(&raw_text) {
                raw_text
            } else if aria_label.len() >= 2
                && aria_label.len() <= 55
                && !is_generic_label(&aria_label)
            {
                aria_label
            } else if title_attr.len() >= 2
                && title_attr.len() <= 55
                && !is_generic_label(&title_attr)
            {
                title_attr.clone()
            } else if img_alt.len() >= 2 && img_alt.len() <= 55 && !is_generic_label(&img_alt) {
                img_alt
            } else {
                prettify_host(&normalized_host)
            };

        let description = if !title_attr.is_empty() && title_attr != candidate_name {
            format!("{} • {}", normalized_host, title_attr)
        } else {
            normalized_host
        };

        results.push(MangaSource {
            name: candidate_name,
            url: resolved.to_string(),
            category: infer_category(page_url_str, &description),
            description,
        });
    }

    results
}

fn fetch_sources_impl(raw_url: &str) -> FetchResponse {
    let trimmed = raw_url.trim();
    let normalized = if trimmed.starts_with("http://") || trimmed.starts_with("https://") {
        trimmed.to_string()
    } else {
        format!("https://{}", trimmed)
    };

    let parsed_url = match Url::parse(&normalized) {
        Ok(u) => u,
        Err(e) => {
            return FetchResponse {
                ok: false,
                error: Some(format!("Invalid URL: {}", e)),
                sources: vec![],
            };
        }
    };

    let client = match reqwest::blocking::Client::builder()
        .user_agent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36")
        .timeout(Duration::from_secs(15))
        .build()
    {
        Ok(c) => c,
        Err(e) => {
            return FetchResponse {
                ok: false,
                error: Some(format!("HTTP client error: {}", e)),
                sources: vec![],
            };
        }
    };

    let response = match client.get(parsed_url.clone()).send() {
        Ok(r) => r,
        Err(e) => {
            return FetchResponse {
                ok: false,
                error: Some(format!("Network error: {}", e)),
                sources: vec![],
            };
        }
    };

    if !response.status().is_success() {
        return FetchResponse {
            ok: false,
            error: Some(format!("Server returned HTTP {}", response.status().as_u16())),
            sources: vec![],
        };
    }

    let body = match response.text() {
        Ok(t) => t,
        Err(e) => {
            return FetchResponse {
                ok: false,
                error: Some(format!("Failed reading body: {}", e)),
                sources: vec![],
            };
        }
    };

    if let Some(json_sources) = parse_json_directory(&body) {
        return FetchResponse {
            ok: true,
            error: None,
            sources: json_sources,
        };
    }

    let html_sources = parse_captured_and_html("[]", &body, &parsed_url);
    FetchResponse {
        ok: !html_sources.is_empty(),
        error: if html_sources.is_empty() {
            Some("No static links found".into())
        } else {
            None
        },
        sources: html_sources,
    }
}

fn extract_from_captured_and_html_impl(
    captured_json: &str,
    html: &str,
    raw_base_url: &str,
) -> FetchResponse {
    let parsed_url = match Url::parse(raw_base_url.trim()) {
        Ok(u) => u,
        Err(e) => {
            return FetchResponse {
                ok: false,
                error: Some(format!("Invalid base URL: {}", e)),
                sources: vec![],
            };
        }
    };
    let sources = parse_captured_and_html(captured_json, html, &parsed_url);
    if sources.is_empty() {
        return FetchResponse {
            ok: false,
            error: Some("No external site links detected yet. Expand a row or reload the page, then tap Pick (or tap a site and use '+ Save').".into()),
            sources: vec![],
        };
    }
    FetchResponse {
        ok: true,
        error: None,
        sources,
    }
}

fn fetch_discover_manga_impl(query: &str) -> DiscoverResponse {
    let q = query.trim();
    let api_url = if q.is_empty() {
        "https://api.jikan.moe/v4/top/manga?limit=20&filter=bypopularity".to_string()
    } else {
        let mut u = Url::parse("https://api.jikan.moe/v4/manga").expect("valid base");
        u.query_pairs_mut()
            .append_pair("q", q)
            .append_pair("limit", "20")
            .append_pair("sfw", "true")
            .append_pair("order_by", "members")
            .append_pair("sort", "desc");
        u.to_string()
    };

    let client = match reqwest::blocking::Client::builder()
        .user_agent("MangaHub-Rust-Android/2.1")
        .timeout(Duration::from_secs(20))
        .build()
    {
        Ok(c) => c,
        Err(e) => {
            return DiscoverResponse {
                ok: false,
                error: Some(format!("Client error: {:?}", e)),
                items: vec![],
            };
        }
    };

    let resp = match client.get(&api_url).send() {
        Ok(r) => r,
        Err(e) => {
            return DiscoverResponse {
                ok: false,
                error: Some(format!("Network error: {:?}", e)),
                items: vec![],
            };
        }
    };

    if !resp.status().is_success() {
        return DiscoverResponse {
            ok: false,
            error: Some(format!("API HTTP {}", resp.status().as_u16())),
            items: vec![],
        };
    }

    let json_val: Value = match resp.json() {
        Ok(v) => v,
        Err(e) => {
            return DiscoverResponse {
                ok: false,
                error: Some(format!("JSON parse error: {}", e)),
                items: vec![],
            };
        }
    };

    let mut items = Vec::new();
    if let Some(arr) = json_val.get("data").and_then(|d| d.as_array()) {
        for entry in arr {
            let mal_id = entry.get("mal_id").and_then(|v| v.as_u64()).unwrap_or(0);
            let title = entry
                .get("title_english")
                .and_then(|v| v.as_str())
                .filter(|s| !s.is_empty())
                .or_else(|| entry.get("title").and_then(|v| v.as_str()))
                .unwrap_or("Untitled")
                .to_string();
            let image_url = entry
                .pointer("/images/jpg/large_image_url")
                .or_else(|| entry.pointer("/images/jpg/image_url"))
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let score = entry
                .get("score")
                .and_then(|v| v.as_f64())
                .map(|s| format!("★ {:.2}", s))
                .unwrap_or_else(|| "★ N/A".into());
            let chapters = entry
                .get("chapters")
                .and_then(|v| v.as_u64())
                .map(|c| format!("{} ch", c))
                .unwrap_or_else(|| "Ongoing".into());
            let status = entry
                .get("status")
                .and_then(|v| v.as_str())
                .unwrap_or("Unknown")
                .to_string();
            let synopsis = entry
                .get("synopsis")
                .and_then(|v| v.as_str())
                .unwrap_or("No synopsis available.")
                .to_string();
            let url = entry
                .get("url")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();

            items.push(DiscoverManga {
                mal_id,
                title,
                image_url,
                score,
                chapters,
                status,
                synopsis,
                url,
            });
        }
    }

    DiscoverResponse {
        ok: true,
        error: None,
        items,
    }
}

fn merge_sources_impl(existing_json: &str, incoming_json: &str) -> MergeResponse {
    let mut existing: Vec<MangaSource> = serde_json::from_str(existing_json).unwrap_or_default();
    let incoming: Vec<MangaSource> = serde_json::from_str(incoming_json).unwrap_or_default();

    if existing.is_empty() {
        existing = starter_sources();
    }

    let mut seen: HashSet<String> = existing.iter().map(|s| normalize_host_key(&s.url)).collect();
    let mut added = 0usize;

    for src in incoming {
        let key = normalize_host_key(&src.url);
        if seen.insert(key) {
            existing.push(src);
            added += 1;
        }
    }

    MergeResponse {
        added_count: added,
        total_count: existing.len(),
        sources: existing,
    }
}

fn filter_sources_impl(sources_json: &str, query: &str, category: &str) -> String {
    let sources: Vec<MangaSource> = serde_json::from_str(sources_json).unwrap_or_default();
    let q = query.trim().to_lowercase();
    let cat = category.trim().to_lowercase();

    let filtered: Vec<MangaSource> = sources
        .into_iter()
        .filter(|s| {
            let cat_ok = cat.is_empty() || cat == "all" || s.category.to_lowercase() == cat;
            let query_ok = q.is_empty()
                || s.name.to_lowercase().contains(&q)
                || s.url.to_lowercase().contains(&q)
                || s.category.to_lowercase().contains(&q)
                || s.description.to_lowercase().contains(&q);
            cat_ok && query_ok
        })
        .collect();

    serde_json::to_string(&filtered).unwrap_or_else(|_| "[]".into())
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_defaultSources<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let json = serde_json::to_string(&starter_sources()).unwrap_or_else(|_| "[]".into());
    env.new_string(json)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_fetchSources<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    url: JString<'local>,
) -> jstring {
    let url_str: String = env.get_string(&url).map(|s| s.into()).unwrap_or_default();
    let resp = fetch_sources_impl(&url_str);
    let json = serde_json::to_string(&resp)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"Serialization error","sources":[]}"#.into());
    env.new_string(json)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_extractFromCapturedAndHtml<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    captured_json: JString<'local>,
    html: JString<'local>,
    base_url: JString<'local>,
) -> jstring {
    let cap_str: String = env
        .get_string(&captured_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let html_str: String = env.get_string(&html).map(|s| s.into()).unwrap_or_default();
    let url_str: String = env
        .get_string(&base_url)
        .map(|s| s.into())
        .unwrap_or_default();
    let resp = extract_from_captured_and_html_impl(&cap_str, &html_str, &url_str);
    let json = serde_json::to_string(&resp)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"Serialization error","sources":[]}"#.into());
    env.new_string(json)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_fetchDiscoverManga<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
) -> jstring {
    let q: String = env.get_string(&query).map(|s| s.into()).unwrap_or_default();
    let resp = fetch_discover_manga_impl(&q);
    let json = serde_json::to_string(&resp)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"Serialization error","items":[]}"#.into());
    env.new_string(json)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_mergeSources<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    existing_json: JString<'local>,
    incoming_json: JString<'local>,
) -> jstring {
    let existing_str: String = env
        .get_string(&existing_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let incoming_str: String = env
        .get_string(&incoming_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let resp = merge_sources_impl(&existing_str, &incoming_str);
    let json = serde_json::to_string(&resp)
        .unwrap_or_else(|_| r#"{"added_count":0,"total_count":0,"sources":[]}"#.into());
    env.new_string(json)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_filterSources<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    sources_json: JString<'local>,
    query: JString<'local>,
    category: JString<'local>,
) -> jstring {
    let sources_str: String = env
        .get_string(&sources_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let query_str: String = env.get_string(&query).map(|s| s.into()).unwrap_or_default();
    let category_str: String = env
        .get_string(&category)
        .map(|s| s.into())
        .unwrap_or_default();
    let out = filter_sources_impl(&sources_str, &query_str, &category_str);
    env.new_string(out)
        .expect("couldn't create java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_isBlockedUrl<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    url: JString<'local>,
) -> jboolean {
    let url_str: String = env.get_string(&url).map(|s| s.into()).unwrap_or_default();
    if is_blocked_ad_url(&url_str) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
