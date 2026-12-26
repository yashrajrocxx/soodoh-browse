use std::collections::HashSet;
use std::fs;
use std::io::Write;
use std::path::Path;
use std::sync::{Arc, OnceLock, RwLock};
use std::time::Duration;

use adblock::cosmetic_filter_cache::ProceduralOrActionFilter;
use adblock::engine::{Engine, RegexDiscardPolicy};
use adblock::lists::{FilterSet, ParseOptions};
use adblock::request::Request;
use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{JNI_FALSE, JNI_TRUE, jboolean, jint, jstring};
use serde::Serialize;

const ADBLOCK_CRATE_VERSION: &str = "0.14.0";

static ENGINE: OnceLock<RwLock<Option<Arc<Engine>>>> = OnceLock::new();

fn engine_slot() -> &'static RwLock<Option<Arc<Engine>>> {
    ENGINE.get_or_init(|| RwLock::new(None))
}

fn current_engine() -> Option<Arc<Engine>> {
    engine_slot().read().ok().and_then(|guard| guard.clone())
}

fn install_engine(engine: Engine) {
    engine.set_regex_discard_policy(RegexDiscardPolicy {
        cleanup_interval: Duration::from_secs(20),
        discard_unused_time: Duration::from_secs(60),
    });
    if let Ok(mut guard) = engine_slot().write() {
        *guard = Some(Arc::new(engine));
    }
}

fn read_jstring(env: &mut JNIEnv, value: &JString) -> Option<String> {
    if value.is_null() {
        return None;
    }
    env.get_string(value).ok().map(|s| s.into())
}

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn compile_engine_from_lists(lists: Vec<String>, parse_options: ParseOptions) -> Engine {
    let mut filter_set = FilterSet::new(false);
    for text in lists {
        if !text.is_empty() {
            filter_set.add_filter_list(text, parse_options);
        }
    }
    Engine::new_with_filter_set(filter_set)
}

fn write_atomic(path: &Path, bytes: &[u8]) -> std::io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp = path.with_extension("tmp");
    {
        let mut f = fs::File::create(&tmp)?;
        f.write_all(bytes)?;
        f.sync_all()?;
    }
    fs::rename(&tmp, path)?;
    Ok(())
}

#[derive(Serialize)]
struct CosmeticResourcesPayload {
    #[serde(rename = "hideSelectors")]
    hide_selectors: Vec<String>,
    #[serde(rename = "styleSelectors")]
    style_selectors: Vec<(String, String)>,
    exceptions: Vec<String>,
    generichide: bool,
    #[serde(rename = "injectedScript")]
    injected_script: String,
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    to_jstring(&mut env, ADBLOCK_CRATE_VERSION)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeIsReady(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    if current_engine().is_some() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

/// Compiles one or more ABP/uBO filter lists provided as a JSON array of strings,
/// installs the new immutable `Engine` atomically, and returns the serialized byte size (>0)
/// or a negative value on failure. If `outPath` is non-empty, writes a `.dat` cache file atomically.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeCompileListsJson(
    mut env: JNIEnv,
    _class: JClass,
    lists_json: JString,
    out_path: JString,
) -> jint {
    let Some(raw_json) = read_jstring(&mut env, &lists_json) else {
        return -1;
    };
    let Ok(lists): Result<Vec<String>, _> = serde_json::from_str(&raw_json) else {
        return -2;
    };

    let engine = compile_engine_from_lists(lists, ParseOptions::default());
    let serialized = engine.serialize();
    let byte_len = serialized.len().min(i32::MAX as usize) as jint;

    if let Some(dest) = read_jstring(&mut env, &out_path)
        && !dest.is_empty()
        && write_atomic(Path::new(&dest), &serialized).is_err()
    {
        install_engine(engine);
        return -3;
    }

    install_engine(engine);
    byte_len
}

/// Compiles a single raw ABP/uBO filter text directly into the active engine (fast baseline init).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeInstallFromText(
    mut env: JNIEnv,
    _class: JClass,
    rules_text: JString,
) -> jboolean {
    let Some(text) = read_jstring(&mut env, &rules_text) else {
        return JNI_FALSE;
    };
    let engine = compile_engine_from_lists(vec![text], ParseOptions::default());
    install_engine(engine);
    JNI_TRUE
}

/// Deserializes a previously serialized `.dat` cache file (verified with SeaHash checksum)
/// using zero-copy ownership and installs it atomically.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeLoadFromFile(
    mut env: JNIEnv,
    _class: JClass,
    dat_path: JString,
) -> jboolean {
    let Some(path) = read_jstring(&mut env, &dat_path) else {
        return JNI_FALSE;
    };
    let Ok(bytes) = fs::read(&path) else {
        return JNI_FALSE;
    };
    let mut engine = Engine::default();
    // Safety: `bytes` is moved exclusively into the engine and never mutated afterward.
    let loaded = unsafe { engine.deserialize_from_owner(bytes) };
    if loaded.is_err() {
        return JNI_FALSE;
    }
    install_engine(engine);
    JNI_TRUE
}

/// Evaluates a single network request synchronously on Chromium's network thread.
/// Returns:
/// - `null` if allowed (zero extra allocation)
/// - `"B"` if blocked
/// - `"R:<url>"` if `$removeparam` produced a rewritten URL
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeCheckNetwork(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
    source_url: JString,
    request_type: JString,
    method: JString,
) -> jstring {
    let Some(engine) = current_engine() else {
        return std::ptr::null_mut();
    };
    let Some(req_url) = read_jstring(&mut env, &url) else {
        return std::ptr::null_mut();
    };
    let src_url = read_jstring(&mut env, &source_url).unwrap_or_default();
    let req_type = read_jstring(&mut env, &request_type).unwrap_or_else(|| "other".to_string());
    let req_method = read_jstring(&mut env, &method).unwrap_or_else(|| "get".to_string());

    let effective_source = if src_url.is_empty() {
        req_url.as_str()
    } else {
        src_url.as_str()
    };

    let Ok(request) = Request::new(
        req_url.as_str(),
        effective_source,
        req_type.as_str(),
        req_method.as_str(),
    ) else {
        return std::ptr::null_mut();
    };

    let result = engine.check_network_request(&request);
    if result.should_block() {
        return to_jstring(&mut env, "B");
    }
    if let Some(rewritten) = result.rewritten_url
        && !rewritten.is_empty()
        && rewritten != req_url
    {
        let mut out = String::with_capacity(rewritten.len() + 2);
        out.push_str("R:");
        out.push_str(&rewritten);
        return to_jstring(&mut env, &out);
    }
    std::ptr::null_mut()
}

/// Returns page-specific cosmetic filtering resources as compact JSON.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeUrlCosmeticResources(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
) -> jstring {
    let Some(engine) = current_engine() else {
        return std::ptr::null_mut();
    };
    let Some(page_url) = read_jstring(&mut env, &url) else {
        return std::ptr::null_mut();
    };
    if page_url.is_empty() {
        return std::ptr::null_mut();
    }

    let res = engine.url_cosmetic_resources(page_url.as_str());
    let mut hide_selectors: Vec<String> = res.hide_selectors.into_iter().collect();
    let mut style_selectors: Vec<(String, String)> = Vec::new();

    for raw_action in res.procedural_actions {
        if let Ok(parsed) = serde_json::from_str::<ProceduralOrActionFilter>(&raw_action)
            && let Some((sel, style)) = parsed.as_css()
        {
            if style == "display: none !important" {
                hide_selectors.push(sel);
            } else {
                style_selectors.push((sel, style));
            }
        }
    }

    let payload = CosmeticResourcesPayload {
        hide_selectors,
        style_selectors,
        exceptions: res.exceptions.into_iter().collect(),
        generichide: res.generichide,
        injected_script: res.injected_script,
    };

    match serde_json::to_string(&payload) {
        Ok(json) => to_jstring(&mut env, &json),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Matches generic cosmetic CSS selectors for DOM classes and IDs discovered on a page.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_soodoh_browse_engine_RustAdBlockNative_nativeHiddenClassIdSelectors(
    mut env: JNIEnv,
    _class: JClass,
    classes_json: JString,
    ids_json: JString,
    exceptions_json: JString,
) -> jstring {
    let Some(engine) = current_engine() else {
        return std::ptr::null_mut();
    };
    let classes: Vec<String> = read_jstring(&mut env, &classes_json)
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default();
    let ids: Vec<String> = read_jstring(&mut env, &ids_json)
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default();
    let exceptions: HashSet<String> = read_jstring(&mut env, &exceptions_json)
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default();

    if classes.is_empty() && ids.is_empty() {
        return to_jstring(&mut env, "[]");
    }

    let selectors = engine.hidden_class_id_selectors(&classes, &ids, &exceptions);
    match serde_json::to_string(&selectors) {
        Ok(json) => to_jstring(&mut env, &json),
        Err(_) => to_jstring(&mut env, "[]"),
    }
}
