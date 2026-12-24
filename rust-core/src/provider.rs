use crate::models::{MangaDetails, MangaItem, MangaPage, SourceInfo};

pub trait MangaSourceProvider: Send + Sync {
    fn info(&self) -> SourceInfo;
    fn get_list(&self, page: u32, query: &str) -> Result<Vec<MangaItem>, String>;
    fn get_details(&self, manga_id: &str) -> Result<MangaDetails, String>;
    fn get_pages(&self, chapter_id: &str, cache_dir: &str) -> Result<Vec<MangaPage>, String>;
}
