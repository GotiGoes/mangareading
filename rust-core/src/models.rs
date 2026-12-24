use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SourceInfo {
    pub id: String,
    pub name: String,
    pub kind: String, // "api", "local", "plugin"
    pub base_url: String,
    pub description: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaItem {
    pub id: String,
    pub source_id: String,
    pub title: String,
    pub cover_url: String,
    pub status: String,
    pub rating: String,
    pub description: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaChapter {
    pub id: String,
    pub title: String,
    pub chapter_num: String,
    pub volume: String,
    pub scanlator: String,
    pub date: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaDetails {
    pub manga: MangaItem,
    pub tags: Vec<String>,
    pub chapters: Vec<MangaChapter>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaPage {
    pub index: usize,
    pub image_url: String,
    pub referer: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct ApiResult<T: Serialize> {
    pub ok: bool,
    pub error: Option<String>,
    pub data: Option<T>,
}

impl<T: Serialize> ApiResult<T> {
    pub fn ok(data: T) -> Self {
        Self {
            ok: true,
            error: None,
            data: Some(data),
        }
    }

    pub fn err(msg: impl Into<String>) -> Self {
        Self {
            ok: false,
            error: Some(msg.into()),
            data: None,
        }
    }
}
