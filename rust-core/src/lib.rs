mod local_cbz;
mod mangadex;
mod models;
mod plugin_engine;
mod provider;

use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use local_cbz::LocalCbzProvider;
use mangadex::MangaDexProvider;
use models::{ApiResult, SourceInfo};
use plugin_engine::{sample_plugin_template, JsonPluginConfig, JsonPluginProvider};
use provider::MangaSourceProvider;

fn parse_plugins(plugins_json: &str) -> Vec<JsonPluginConfig> {
    serde_json::from_str::<Vec<JsonPluginConfig>>(plugins_json).unwrap_or_default()
}

fn resolve_provider(
    source_id: &str,
    plugins_json: &str,
    local_dir: &str,
) -> Result<Box<dyn MangaSourceProvider>, String> {
    if source_id == "mangadex" {
        return Ok(Box::new(MangaDexProvider));
    }
    if source_id == "local_cbz" {
        return Ok(Box::new(LocalCbzProvider::new(local_dir)));
    }
    for cfg in parse_plugins(plugins_json) {
        if cfg.id == source_id {
            return Ok(Box::new(JsonPluginProvider { cfg }));
        }
    }
    Err(format!("Unknown source: {}", source_id))
}

fn to_jstring<'local>(env: JNIEnv<'local>, s: String) -> jstring {
    env.new_string(s)
        .expect("couldn't create java string")
        .into_raw()
}

fn get_str<'local>(env: &mut JNIEnv<'local>, s: &JString<'local>) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_listSources<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    plugins_json: JString<'local>,
    local_dir: JString<'local>,
) -> jstring {
    let p_str = get_str(&mut env, &plugins_json);
    let l_str = get_str(&mut env, &local_dir);

    let mut sources: Vec<SourceInfo> = vec![
        MangaDexProvider.info(),
        LocalCbzProvider::new(&l_str).info(),
    ];
    for cfg in parse_plugins(&p_str) {
        sources.push(JsonPluginProvider { cfg }.info());
    }
    let json = serde_json::to_string(&ApiResult::ok(sources)).unwrap_or_else(|_| "{}".into());
    to_jstring(env, json)
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_getMangaList<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source_id: JString<'local>,
    page: jint,
    query: JString<'local>,
    plugins_json: JString<'local>,
    local_dir: JString<'local>,
) -> jstring {
    let sid = get_str(&mut env, &source_id);
    let q = get_str(&mut env, &query);
    let p_str = get_str(&mut env, &plugins_json);
    let l_str = get_str(&mut env, &local_dir);

    let res = match resolve_provider(&sid, &p_str, &l_str) {
        Ok(prov) => match prov.get_list(page.max(0) as u32, &q) {
            Ok(list) => ApiResult::ok(list),
            Err(e) => ApiResult::err(e),
        },
        Err(e) => ApiResult::err(e),
    };
    let json = serde_json::to_string(&res).unwrap_or_else(|_| "{}".into());
    to_jstring(env, json)
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_getMangaDetails<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source_id: JString<'local>,
    manga_id: JString<'local>,
    plugins_json: JString<'local>,
    local_dir: JString<'local>,
) -> jstring {
    let sid = get_str(&mut env, &source_id);
    let mid = get_str(&mut env, &manga_id);
    let p_str = get_str(&mut env, &plugins_json);
    let l_str = get_str(&mut env, &local_dir);

    let res = match resolve_provider(&sid, &p_str, &l_str) {
        Ok(prov) => match prov.get_details(&mid) {
            Ok(details) => ApiResult::ok(details),
            Err(e) => ApiResult::err(e),
        },
        Err(e) => ApiResult::err(e),
    };
    let json = serde_json::to_string(&res).unwrap_or_else(|_| "{}".into());
    to_jstring(env, json)
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_getChapterPages<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source_id: JString<'local>,
    chapter_id: JString<'local>,
    plugins_json: JString<'local>,
    local_dir: JString<'local>,
    cache_dir: JString<'local>,
) -> jstring {
    let sid = get_str(&mut env, &source_id);
    let cid = get_str(&mut env, &chapter_id);
    let p_str = get_str(&mut env, &plugins_json);
    let l_str = get_str(&mut env, &local_dir);
    let c_str = get_str(&mut env, &cache_dir);

    let res = match resolve_provider(&sid, &p_str, &l_str) {
        Ok(prov) => match prov.get_pages(&cid, &c_str) {
            Ok(pages) => ApiResult::ok(pages),
            Err(e) => ApiResult::err(e),
        },
        Err(e) => ApiResult::err(e),
    };
    let json = serde_json::to_string(&res).unwrap_or_else(|_| "{}".into());
    to_jstring(env, json)
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_validatePluginJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    plugin_json: JString<'local>,
) -> jstring {
    let raw = get_str(&mut env, &plugin_json);
    let res: ApiResult<JsonPluginConfig> = match serde_json::from_str::<JsonPluginConfig>(&raw) {
        Ok(cfg) => {
            if cfg.id.trim().is_empty() || cfg.name.trim().is_empty() {
                ApiResult::err("Plugin 'id' and 'name' cannot be empty")
            } else {
                ApiResult::ok(cfg)
            }
        }
        Err(e) => ApiResult::err(format!("Invalid plugin JSON: {}", e)),
    };
    let json = serde_json::to_string(&res).unwrap_or_else(|_| "{}".into());
    to_jstring(env, json)
}

#[no_mangle]
pub extern "system" fn Java_com_mangahub_app_RustBridge_samplePluginJson<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    to_jstring(env, sample_plugin_template())
}
