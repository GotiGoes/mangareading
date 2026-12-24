use crate::models::{MangaChapter, MangaDetails, MangaItem, MangaPage, SourceInfo};
use crate::provider::MangaSourceProvider;
use reqwest::blocking::Client;
use scraper::{Html, Selector};
use serde::{Deserialize, Serialize};
use std::time::Duration;
use url::Url;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JsonPluginConfig {
    pub id: String,
    pub name: String,
    pub base_url: String,
    pub list_url_template: String,
    pub item_selector: String,
    pub title_selector: String,
    pub link_selector: String,
    pub cover_selector: String,
    pub chapter_selector: String,
    pub page_img_selector: String,
    #[serde(default)]
    pub referer: Option<String>,
}

pub fn sample_plugin_template() -> String {
    let sample = JsonPluginConfig {
        id: "my_custom_site".into(),
        name: "My Custom Site".into(),
        base_url: "https://example.com".into(),
        list_url_template: "https://example.com/manga?page={page}&q={query}".into(),
        item_selector: ".manga-card".into(),
        title_selector: ".title".into(),
        link_selector: "a".into(),
        cover_selector: "img".into(),
        chapter_selector: ".chapter-list a".into(),
        page_img_selector: ".reader-pages img".into(),
        referer: Some("https://example.com/".into()),
    };
    serde_json::to_string_pretty(&sample).unwrap_or_default()
}

pub struct JsonPluginProvider {
    pub cfg: JsonPluginConfig,
}

impl JsonPluginProvider {
    fn client(&self) -> Result<Client, String> {
        Client::builder()
            .user_agent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36")
            .timeout(Duration::from_secs(20))
            .build()
            .map_err(|e| format!("HTTP client error: {}", e))
    }

    fn fetch_html(&self, url: &str) -> Result<String, String> {
        let client = self.client()?;
        let mut req = client.get(url);
        if let Some(ref r) = self.cfg.referer {
            if !r.is_empty() {
                req = req.header("Referer", r);
            }
        }
        let resp = req.send().map_err(|e| format!("Network error: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!("HTTP {}", resp.status().as_u16()));
        }
        resp.text().map_err(|e| format!("Body error: {}", e))
    }

    fn resolve(&self, base: &str, href: &str) -> String {
        if let Ok(b) = Url::parse(base) {
            if let Ok(j) = b.join(href.trim()) {
                return j.to_string();
            }
        }
        href.trim().to_string()
    }
}

impl MangaSourceProvider for JsonPluginProvider {
    fn info(&self) -> SourceInfo {
        SourceInfo {
            id: self.cfg.id.clone(),
            name: self.cfg.name.clone(),
            kind: "plugin".into(),
            base_url: self.cfg.base_url.clone(),
            description: format!("Custom JSON plugin ({})", self.cfg.base_url),
        }
    }

    fn get_list(&self, page: u32, query: &str) -> Result<Vec<MangaItem>, String> {
        let page_num = page + 1;
        let encoded_q = url::form_urlencoded::byte_serialize(query.trim().as_bytes())
            .collect::<String>();
        let target_url = self
            .cfg
            .list_url_template
            .replace("{page}", &page_num.to_string())
            .replace("{query}", &encoded_q);

        let html = self.fetch_html(&target_url)?;
        let doc = Html::parse_document(&html);

        let item_sel =
            Selector::parse(&self.cfg.item_selector).map_err(|_| "Invalid item_selector")?;
        let title_sel =
            Selector::parse(&self.cfg.title_selector).map_err(|_| "Invalid title_selector")?;
        let link_sel =
            Selector::parse(&self.cfg.link_selector).map_err(|_| "Invalid link_selector")?;
        let cover_sel =
            Selector::parse(&self.cfg.cover_selector).map_err(|_| "Invalid cover_selector")?;

        let mut items = Vec::new();
        for card in doc.select(&item_sel) {
            let title = card
                .select(&title_sel)
                .next()
                .map(|e| e.text().collect::<Vec<_>>().join(" ").trim().to_string())
                .unwrap_or_default();
            let href = card
                .select(&link_sel)
                .next()
                .and_then(|e| e.value().attr("href"))
                .unwrap_or_default();
            if href.is_empty() {
                continue;
            }
            let cover = card
                .select(&cover_sel)
                .next()
                .and_then(|e| {
                    e.value()
                        .attr("data-src")
                        .or_else(|| e.value().attr("data-lazy-src"))
                        .or_else(|| e.value().attr("src"))
                })
                .unwrap_or_default();

            items.push(MangaItem {
                id: self.resolve(&target_url, href),
                source_id: self.cfg.id.clone(),
                title: if title.is_empty() {
                    "Untitled".into()
                } else {
                    title
                },
                cover_url: if cover.is_empty() {
                    String::new()
                } else {
                    self.resolve(&target_url, cover)
                },
                status: "Plugin".into(),
                rating: self.cfg.name.clone(),
                description: String::new(),
            });
        }
        Ok(items)
    }

    fn get_details(&self, manga_id: &str) -> Result<MangaDetails, String> {
        let html = self.fetch_html(manga_id)?;
        let doc = Html::parse_document(&html);
        let ch_sel =
            Selector::parse(&self.cfg.chapter_selector).map_err(|_| "Invalid chapter_selector")?;
        let title_sel = Selector::parse("h1, title").unwrap();
        let page_title = doc
            .select(&title_sel)
            .next()
            .map(|e| e.text().collect::<Vec<_>>().join(" ").trim().to_string())
            .unwrap_or_else(|| "Manga".into());

        let mut chapters = Vec::new();
        for (idx, a) in doc.select(&ch_sel).enumerate() {
            let Some(href) = a.value().attr("href") else {
                continue;
            };
            let text = a.text().collect::<Vec<_>>().join(" ").trim().to_string();
            chapters.push(MangaChapter {
                id: self.resolve(manga_id, href),
                title: if text.is_empty() {
                    format!("Chapter {}", idx + 1)
                } else {
                    text
                },
                chapter_num: (idx + 1).to_string(),
                volume: String::new(),
                scanlator: self.cfg.name.clone(),
                date: String::new(),
            });
        }

        Ok(MangaDetails {
            manga: MangaItem {
                id: manga_id.to_string(),
                source_id: self.cfg.id.clone(),
                title: page_title,
                cover_url: String::new(),
                status: "Plugin".into(),
                rating: self.cfg.name.clone(),
                description: format!("Loaded via custom plugin: {}", self.cfg.name),
            },
            tags: vec!["Plugin".into()],
            chapters,
        })
    }

    fn get_pages(&self, chapter_id: &str, _cache_dir: &str) -> Result<Vec<MangaPage>, String> {
        let html = self.fetch_html(chapter_id)?;
        let doc = Html::parse_document(&html);
        let img_sel = Selector::parse(&self.cfg.page_img_selector)
            .map_err(|_| "Invalid page_img_selector")?;

        let mut pages = Vec::new();
        for (idx, img) in doc.select(&img_sel).enumerate() {
            let src = img
                .value()
                .attr("data-src")
                .or_else(|| img.value().attr("data-original"))
                .or_else(|| img.value().attr("src"))
                .unwrap_or_default();
            if src.is_empty() || src.starts_with("data:") {
                continue;
            }
            pages.push(MangaPage {
                index: idx,
                image_url: self.resolve(chapter_id, src),
                referer: self
                    .cfg
                    .referer
                    .clone()
                    .or_else(|| Some(self.cfg.base_url.clone())),
            });
        }
        if pages.is_empty() {
            return Err("No images matched page_img_selector on this chapter page".into());
        }
        Ok(pages)
    }
}
