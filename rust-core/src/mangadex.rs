use crate::models::{MangaChapter, MangaDetails, MangaItem, MangaPage, SourceInfo};
use crate::provider::MangaSourceProvider;
use reqwest::blocking::Client;
use serde_json::Value;
use std::time::Duration;
use url::Url;

pub struct MangaDexProvider;

impl MangaDexProvider {
    fn client() -> Result<Client, String> {
        Client::builder()
            .user_agent("MangaHub-Rust-Android/3.0")
            .timeout(Duration::from_secs(20))
            .build()
            .map_err(|e| format!("HTTP client error: {}", e))
    }

    fn pick_localized(obj: Option<&Value>) -> String {
        let Some(map) = obj.and_then(|v| v.as_object()) else {
            return String::new();
        };
        for key in ["en", "ja-ro", "ja"] {
            if let Some(s) = map.get(key).and_then(|v| v.as_str()) {
                if !s.trim().is_empty() {
                    return s.trim().to_string();
                }
            }
        }
        map.values()
            .find_map(|v| v.as_str())
            .unwrap_or("")
            .trim()
            .to_string()
    }

    fn extract_cover(manga_id: &str, relationships: Option<&Value>) -> String {
        let Some(arr) = relationships.and_then(|v| v.as_array()) else {
            return String::new();
        };
        for rel in arr {
            if rel.get("type").and_then(|v| v.as_str()) == Some("cover_art") {
                if let Some(fname) = rel
                    .pointer("/attributes/fileName")
                    .and_then(|v| v.as_str())
                {
                    return format!(
                        "https://uploads.mangadex.org/covers/{}/{}.256.jpg",
                        manga_id, fname
                    );
                }
            }
        }
        String::new()
    }

    fn parse_manga_entry(entry: &Value) -> MangaItem {
        let id = entry
            .get("id")
            .and_then(|v| v.as_str())
            .unwrap_or_default()
            .to_string();
        let attrs = entry.get("attributes");
        let title = Self::pick_localized(attrs.and_then(|a| a.get("title")));
        let desc = Self::pick_localized(attrs.and_then(|a| a.get("description")));
        let status = attrs
            .and_then(|a| a.get("status"))
            .and_then(|v| v.as_str())
            .unwrap_or("unknown")
            .to_string();
        let year = attrs
            .and_then(|a| a.get("year"))
            .and_then(|v| v.as_u64())
            .map(|y| y.to_string())
            .unwrap_or_else(|| "MangaDex".into());
        let cover_url = Self::extract_cover(&id, entry.get("relationships"));

        MangaItem {
            id,
            source_id: "mangadex".into(),
            title: if title.is_empty() {
                "Untitled".into()
            } else {
                title
            },
            cover_url,
            status,
            rating: year,
            description: desc,
        }
    }
}

impl MangaSourceProvider for MangaDexProvider {
    fn info(&self) -> SourceInfo {
        SourceInfo {
            id: "mangadex".into(),
            name: "MangaDex".into(),
            kind: "api".into(),
            base_url: "https://api.mangadex.org".into(),
            description: "Official public MangaDex v5 REST API".into(),
        }
    }

    fn get_list(&self, page: u32, query: &str) -> Result<Vec<MangaItem>, String> {
        let client = Self::client()?;
        let limit = 24u32;
        let offset = page.saturating_mul(limit);

        let mut u = Url::parse("https://api.mangadex.org/manga").map_err(|e| e.to_string())?;
        {
            let mut pairs = u.query_pairs_mut();
            pairs.append_pair("limit", &limit.to_string());
            pairs.append_pair("offset", &offset.to_string());
            pairs.append_pair("includes[]", "cover_art");
            pairs.append_pair("contentRating[]", "safe");
            pairs.append_pair("contentRating[]", "suggestive");
            pairs.append_pair("hasAvailableChapters", "true");
            pairs.append_pair("availableTranslatedLanguage[]", "en");
            let q = query.trim();
            if q.is_empty() {
                pairs.append_pair("order[followedCount]", "desc");
            } else {
                pairs.append_pair("title", q);
                pairs.append_pair("order[relevance]", "desc");
            }
        }

        let resp = client
            .get(u)
            .send()
            .map_err(|e| format!("Network error: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!("MangaDex HTTP {}", resp.status().as_u16()));
        }

        let json: Value = resp.json().map_err(|e| format!("JSON error: {}", e))?;
        let mut out = Vec::new();
        if let Some(arr) = json.get("data").and_then(|v| v.as_array()) {
            for entry in arr {
                out.push(Self::parse_manga_entry(entry));
            }
        }
        Ok(out)
    }

    fn get_details(&self, manga_id: &str) -> Result<MangaDetails, String> {
        let client = Self::client()?;
        let detail_url = format!(
            "https://api.mangadex.org/manga/{}?includes[]=cover_art",
            manga_id
        );
        let resp = client
            .get(&detail_url)
            .send()
            .map_err(|e| format!("Network error: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!("MangaDex detail HTTP {}", resp.status().as_u16()));
        }
        let detail_json: Value = resp.json().map_err(|e| format!("JSON error: {}", e))?;
        let data = detail_json
            .get("data")
            .ok_or_else(|| "Missing manga data".to_string())?;
        let manga = Self::parse_manga_entry(data);

        let mut tags = Vec::new();
        if let Some(tag_arr) = data.pointer("/attributes/tags").and_then(|v| v.as_array()) {
            for t in tag_arr {
                let name = Self::pick_localized(t.pointer("/attributes/name"));
                if !name.is_empty() {
                    tags.push(name);
                }
            }
        }

        let feed_url = format!(
            "https://api.mangadex.org/manga/{}/feed?translatedLanguage[]=en&order[chapter]=desc&limit=100&includes[]=scanlation_group&contentRating[]=safe&contentRating[]=suggestive&includeExternalUrl=0",
            manga_id
        );
        let feed_resp = client
            .get(&feed_url)
            .send()
            .map_err(|e| format!("Feed error: {}", e))?;
        let mut chapters = Vec::new();
        if feed_resp.status().is_success() {
            if let Ok(feed_json) = feed_resp.json::<Value>() {
                if let Some(arr) = feed_json.get("data").and_then(|v| v.as_array()) {
                    for ch in arr {
                        let cid = ch
                            .get("id")
                            .and_then(|v| v.as_str())
                            .unwrap_or_default()
                            .to_string();
                        let attrs = ch.get("attributes");
                        let pages_count = attrs
                            .and_then(|a| a.get("pages"))
                            .and_then(|v| v.as_u64())
                            .unwrap_or(0);
                        if pages_count == 0 {
                            continue;
                        }
                        let ch_num = attrs
                            .and_then(|a| a.get("chapter"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("Oneshot")
                            .to_string();
                        let vol = attrs
                            .and_then(|a| a.get("volume"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .to_string();
                        let raw_title = attrs
                            .and_then(|a| a.get("title"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim()
                            .to_string();
                        let title = if raw_title.is_empty() {
                            format!("Chapter {}", ch_num)
                        } else {
                            format!("Ch. {} — {}", ch_num, raw_title)
                        };
                        let date = attrs
                            .and_then(|a| a.get("publishAt"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .chars()
                            .take(10)
                            .collect::<String>();

                        let mut scanlator = "Unknown".to_string();
                        if let Some(rels) = ch.get("relationships").and_then(|v| v.as_array()) {
                            for rel in rels {
                                if rel.get("type").and_then(|v| v.as_str())
                                    == Some("scanlation_group")
                                {
                                    if let Some(n) =
                                        rel.pointer("/attributes/name").and_then(|v| v.as_str())
                                    {
                                        scanlator = n.to_string();
                                        break;
                                    }
                                }
                            }
                        }

                        chapters.push(MangaChapter {
                            id: cid,
                            title,
                            chapter_num: ch_num,
                            volume: vol,
                            scanlator,
                            date,
                        });
                    }
                }
            }
        }

        Ok(MangaDetails {
            manga,
            tags,
            chapters,
        })
    }

    fn get_pages(&self, chapter_id: &str, _cache_dir: &str) -> Result<Vec<MangaPage>, String> {
        let client = Self::client()?;
        let url = format!("https://api.mangadex.org/at-home/server/{}", chapter_id);
        let resp = client
            .get(&url)
            .send()
            .map_err(|e| format!("At-Home network error: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!("At-Home HTTP {}", resp.status().as_u16()));
        }
        let json: Value = resp.json().map_err(|e| format!("JSON error: {}", e))?;
        let base_url = json
            .get("baseUrl")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "Missing baseUrl".to_string())?;
        let hash = json
            .pointer("/chapter/hash")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "Missing chapter hash".to_string())?;

        // Prefer dataSaver for faster mobile loading, fallback to full data
        let (mode, files) = if let Some(arr) = json
            .pointer("/chapter/dataSaver")
            .and_then(|v| v.as_array())
            .filter(|a| !a.is_empty())
        {
            ("data-saver", arr)
        } else if let Some(arr) = json.pointer("/chapter/data").and_then(|v| v.as_array()) {
            ("data", arr)
        } else {
            return Err("No pages returned for this chapter".into());
        };

        let mut pages = Vec::new();
        for (idx, fname_val) in files.iter().enumerate() {
            if let Some(fname) = fname_val.as_str() {
                pages.push(MangaPage {
                    index: idx,
                    image_url: format!("{}/{}/{}/{}", base_url, mode, hash, fname),
                    referer: Some("https://mangadex.org/".into()),
                });
            }
        }
        Ok(pages)
    }
}
