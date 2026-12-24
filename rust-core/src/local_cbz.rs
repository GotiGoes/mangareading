use crate::models::{MangaChapter, MangaDetails, MangaItem, MangaPage, SourceInfo};
use crate::provider::MangaSourceProvider;
use std::fs::{self, File};
use std::io;
use std::path::{Path, PathBuf};
use zip::ZipArchive;

pub struct LocalCbzProvider {
    pub local_dir: PathBuf,
}

impl LocalCbzProvider {
    pub fn new(dir: &str) -> Self {
        Self {
            local_dir: PathBuf::from(dir),
        }
    }

    fn is_image_name(name: &str) -> bool {
        let l = name.to_lowercase();
        !l.starts_with("__macosx")
            && (l.ends_with(".jpg")
                || l.ends_with(".jpeg")
                || l.ends_with(".png")
                || l.ends_with(".webp")
                || l.ends_with(".gif"))
    }

    fn natural_key(s: &str) -> Vec<(u8, String, u64)> {
        let mut out = Vec::new();
        let mut buf = String::new();
        let mut is_num = false;
        for ch in s.chars() {
            let d = ch.is_ascii_digit();
            if buf.is_empty() {
                is_num = d;
                buf.push(ch);
            } else if d == is_num {
                buf.push(ch);
            } else {
                if is_num {
                    out.push((1, String::new(), buf.parse::<u64>().unwrap_or(0)));
                } else {
                    out.push((0, buf.to_lowercase(), 0));
                }
                buf.clear();
                is_num = d;
                buf.push(ch);
            }
        }
        if !buf.is_empty() {
            if is_num {
                out.push((1, String::new(), buf.parse::<u64>().unwrap_or(0)));
            } else {
                out.push((0, buf.to_lowercase(), 0));
            }
        }
        out
    }

    fn extract_first_cover(&self, archive_path: &Path) -> String {
        let Ok(file) = File::open(archive_path) else {
            return String::new();
        };
        let Ok(mut archive) = ZipArchive::new(file) else {
            return String::new();
        };
        let mut img_names: Vec<String> = (0..archive.len())
            .filter_map(|i| {
                let f = archive.by_index(i).ok()?;
                let n = f.name().to_string();
                if Self::is_image_name(&n) {
                    Some(n)
                } else {
                    None
                }
            })
            .collect();
        img_names.sort_by_key(|a| Self::natural_key(a));
        let Some(first) = img_names.first() else {
            return String::new();
        };
        let cover_dir = self.local_dir.join(".covers");
        let _ = fs::create_dir_all(&cover_dir);
        let stem = archive_path
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or("cbz");
        let ext = Path::new(first)
            .extension()
            .and_then(|s| s.to_str())
            .unwrap_or("jpg");
        let out_path = cover_dir.join(format!("{}.{}", stem, ext));
        if !out_path.exists() {
            if let Ok(mut entry) = archive.by_name(first) {
                if let Ok(mut out_file) = File::create(&out_path) {
                    let _ = io::copy(&mut entry, &mut out_file);
                }
            }
        }
        format!("file://{}", out_path.to_string_lossy())
    }
}

impl MangaSourceProvider for LocalCbzProvider {
    fn info(&self) -> SourceInfo {
        SourceInfo {
            id: "local_cbz".into(),
            name: "Local CBZ".into(),
            kind: "local".into(),
            base_url: self.local_dir.to_string_lossy().to_string(),
            description: "Read imported .cbz and .zip manga archives offline".into(),
        }
    }

    fn get_list(&self, page: u32, query: &str) -> Result<Vec<MangaItem>, String> {
        if page > 0 {
            return Ok(vec![]);
        }
        let _ = fs::create_dir_all(&self.local_dir);
        let q = query.trim().to_lowercase();
        let mut items = Vec::new();

        let entries = fs::read_dir(&self.local_dir)
            .map_err(|e| format!("Cannot read local library: {}", e))?;
        for entry in entries.flatten() {
            let path = entry.path();
            if !path.is_file() {
                continue;
            }
            let ext = path
                .extension()
                .and_then(|s| s.to_str())
                .unwrap_or("")
                .to_lowercase();
            if ext != "cbz" && ext != "zip" {
                continue;
            }
            let title = path
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Comic")
                .to_string();
            if !q.is_empty() && !title.to_lowercase().contains(&q) {
                continue;
            }
            let cover_url = self.extract_first_cover(&path);
            items.push(MangaItem {
                id: path.to_string_lossy().to_string(),
                source_id: "local_cbz".into(),
                title,
                cover_url,
                status: "Offline".into(),
                rating: ext.to_uppercase(),
                description: "Local comic archive".into(),
            });
        }
        items.sort_by(|a, b| a.title.to_lowercase().cmp(&b.title.to_lowercase()));
        Ok(items)
    }

    fn get_details(&self, manga_id: &str) -> Result<MangaDetails, String> {
        let path = Path::new(manga_id);
        let title = path
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or("Comic")
            .to_string();
        let cover_url = self.extract_first_cover(path);
        let file = File::open(path).map_err(|e| format!("Open CBZ failed: {}", e))?;
        let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid ZIP/CBZ: {}", e))?;
        let page_count = (0..archive.len())
            .filter(|&i| {
                archive
                    .by_index(i)
                    .ok()
                    .map(|f| Self::is_image_name(f.name()))
                    .unwrap_or(false)
            })
            .count();

        Ok(MangaDetails {
            manga: MangaItem {
                id: manga_id.to_string(),
                source_id: "local_cbz".into(),
                title: title.clone(),
                cover_url,
                status: "Offline".into(),
                rating: format!("{} pages", page_count),
                description: format!("Local archive: {}", path.file_name().and_then(|s| s.to_str()).unwrap_or("")),
            },
            tags: vec!["Local".into(), "CBZ".into()],
            chapters: vec![MangaChapter {
                id: manga_id.to_string(),
                title: format!("Read Full Archive ({} pages)", page_count),
                chapter_num: "1".into(),
                volume: String::new(),
                scanlator: "Offline".into(),
                date: String::new(),
            }],
        })
    }

    fn get_pages(&self, chapter_id: &str, cache_dir: &str) -> Result<Vec<MangaPage>, String> {
        let path = Path::new(chapter_id);
        let file = File::open(path).map_err(|e| format!("Open CBZ failed: {}", e))?;
        let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid ZIP/CBZ: {}", e))?;

        let mut img_names: Vec<String> = (0..archive.len())
            .filter_map(|i| {
                let f = archive.by_index(i).ok()?;
                let n = f.name().to_string();
                if Self::is_image_name(&n) {
                    Some(n)
                } else {
                    None
                }
            })
            .collect();
        img_names.sort_by_key(|a| Self::natural_key(a));

        let out_dir = Path::new(cache_dir).join("cbz_active");
        let _ = fs::remove_dir_all(&out_dir);
        fs::create_dir_all(&out_dir).map_err(|e| format!("Cache dir error: {}", e))?;

        let mut pages = Vec::new();
        for (idx, name) in img_names.iter().enumerate() {
            let ext = Path::new(name)
                .extension()
                .and_then(|s| s.to_str())
                .unwrap_or("jpg");
            let dest = out_dir.join(format!("page_{:04}.{}", idx, ext));
            let mut entry = archive
                .by_name(name)
                .map_err(|e| format!("Read entry error: {}", e))?;
            let mut out_file =
                File::create(&dest).map_err(|e| format!("Write page error: {}", e))?;
            io::copy(&mut entry, &mut out_file).map_err(|e| format!("Extract error: {}", e))?;

            pages.push(MangaPage {
                index: idx,
                image_url: format!("file://{}", dest.to_string_lossy()),
                referer: None,
            });
        }
        Ok(pages)
    }
}
