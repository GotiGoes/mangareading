use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use scraper::{Html, Selector};
use serde::{Deserialize, Serialize};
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

fn default_category() -> String {
    "Manga".to_string()
}

#[derive(Debug, Serialize)]
struct FetchResponse {
    ok: bool,
    error: Option<String>,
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
            description: "Official simultaneous manga releases from Shueisha.".into(),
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
            description: "Official Shonen Jump and VIZ Media catalog.".into(),
        },
        MangaSource {
            name: "Kodansha".into(),
            url: "https://kodansha.us/".into(),
            category: "Official".into(),
            description: "Official Kodansha digital manga catalog.".into(),
        },
        MangaSource {
            name: "Tapas".into(),
            url: "https://tapas.io/comics".into(),
            category: "Webtoon".into(),
            description: "Indie comics, webtoons, and manhwa.".into(),
        },
    ]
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
    if h == base_host.to_lowercase() {
        return true;
    }
    let ignored = [
        "discord.gg",
        "discord.com",
        "twitter.com",
        "x.com",
        "reddit.com",
        "github.com",
        "youtube.com",
        "instagram.com",
        "facebook.com",
        "t.me",
        "patreon.com",
        "ko-fi.com",
    ];
    ignored.iter().any(|d| h == *d || h.ends_with(&format!(".{}", d)))
}

fn parse_html_directory(body: &str, base_url: &Url) -> Vec<MangaSource> {
    let document = Html::parse_document(body);
    let link_selector = Selector::parse("a[href]").expect("valid selector");
    let base_host = base_url.host_str().unwrap_or_default();

    let mut seen_hosts: HashSet<String> = HashSet::new();
    let mut results: Vec<MangaSource> = Vec::new();

    for element in document.select(&link_selector) {
        let Some(href) = element.value().attr("href") else {
            continue;
        };
        let Ok(resolved) = base_url.join(href.trim()) else {
            continue;
        };
        if resolved.scheme() != "http" && resolved.scheme() != "https" {
            continue;
        }
        let Some(host) = resolved.host_str() else {
            continue;
        };
        if is_ignored_host(host, base_host) {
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

        let name = if raw_text.len() >= 2 && raw_text.len() <= 60 {
            raw_text
        } else {
            normalized_host.clone()
        };

        let title_attr = element
            .value()
            .attr("title")
            .unwrap_or_default()
            .trim()
            .to_string();

        let description = if !title_attr.is_empty() && title_attr != name {
            title_attr
        } else {
            normalized_host
        };

        results.push(MangaSource {
            name,
            url: resolved.to_string(),
            category: "Directory".to_string(),
            description,
        });

        if results.len() >= 200 {
            break;
        }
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

    let status = response.status();
    if !status.is_success() {
        return FetchResponse {
            ok: false,
            error: Some(format!("Server returned HTTP {}", status.as_u16())),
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

    let html_sources = parse_html_directory(&body, &parsed_url);
    if html_sources.is_empty() {
        return FetchResponse {
            ok: false,
            error: Some("No external site links found on this page (it may load content dynamically via JavaScript).".into()),
            sources: vec![],
        };
    }

    FetchResponse {
        ok: true,
        error: None,
        sources: html_sources,
    }
}

fn filter_sources_impl(sources_json: &str, query: &str) -> String {
    let sources: Vec<MangaSource> = serde_json::from_str(sources_json).unwrap_or_default();
    let q = query.trim().to_lowercase();
    if q.is_empty() {
        return serde_json::to_string(&sources).unwrap_or_else(|_| "[]".into());
    }
    let filtered: Vec<MangaSource> = sources
        .into_iter()
        .filter(|s| {
            s.name.to_lowercase().contains(&q)
                || s.url.to_lowercase().contains(&q)
                || s.category.to_lowercase().contains(&q)
                || s.description.to_lowercase().contains(&q)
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
    let url_str: String = env
        .get_string(&url)
        .map(|s| s.into())
        .unwrap_or_default();
    let resp = fetch_sources_impl(&url_str);
    let json = serde_json::to_string(&resp)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"Serialization error","sources":[]}"#.into());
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
) -> jstring {
    let sources_str: String = env
        .get_string(&sources_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let query_str: String = env
        .get_string(&query)
        .map(|s| s.into())
        .unwrap_or_default();
    let out = filter_sources_impl(&sources_str, &query_str);
    env.new_string(out)
        .expect("couldn't create java string")
        .into_raw()
}
