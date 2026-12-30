use std::num::NonZeroUsize;
use std::sync::OnceLock;
use std::time::{Duration, Instant};

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use paint_core::{
    CatalogCacheConfig, Client, ClientConfig, ClientContext, MUSIC_ORIGIN, SearchCategory, SongLyrics,
    SuggestedTrackKind, SuggestionHit, Track, TrackThumbnail, is_youtube_video_id,
};
use reqwest::header::ORIGIN;
use serde::Serialize;
use serde_json::{Value, json};
use tokio::runtime::Runtime;
use tokio::sync::{Mutex, OnceCell};

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static CLIENT: OnceLock<OnceCell<Client>> = OnceLock::new();
static LYRICS_CLIENT: OnceLock<Result<Client, String>> = OnceLock::new();
static STREAM_HTTP: OnceLock<OnceCell<reqwest::Client>> = OnceLock::new();
static VISITOR_CACHE: OnceLock<Mutex<Option<(Instant, Option<String>)>>> = OnceLock::new();

const STREAM_HOME: &str = "https://music.youtube.com/";
const STREAM_PLAYER: &str = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
const STREAM_USER_AGENT: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
const STREAM_CLIENT_VERSION: &str = "1.02";

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("failed to build Tokio runtime")
    })
}

async fn get_client() -> Result<&'static Client, String> {
    let cell = CLIENT.get_or_init(OnceCell::new);
    cell.get_or_try_init(|| async {
        let config = ClientConfig {
            base_url: MUSIC_ORIGIN.to_string(),
            context: ClientContext {
                client_version: String::new(),
                language: "es".to_string(),
                region: "PE".to_string(),
                visitor_data: None,
            },
            timeout: Duration::from_secs(15),
        };
        let client = Client::with_web_context(config)
            .await
            .map_err(|e| e.to_string())?;
        let cache_cfg = CatalogCacheConfig {
            ttl: Duration::from_secs(60),
            capacity: NonZeroUsize::new(64).expect("non-zero capacity"),
        };
        Ok(client.with_catalog_cache(cache_cfg))
    })
    .await
}

#[derive(Serialize)]
struct SuggestionsResponse {
    ok: bool,
    terms: Vec<String>,
    hits: Vec<HitDto>,
    error: Option<String>,
}

#[derive(Serialize)]
struct CatalogResponse {
    ok: bool,
    hits: Vec<HitDto>,
    error: Option<String>,
}

#[derive(Serialize)]
#[serde(tag = "type")]
enum HitDto {
    #[serde(rename = "track")]
    Track {
        id: String,
        title: String,
        artists: Vec<String>,
        album_title: Option<String>,
        duration_sec: u32,
        play_count_text: Option<String>,
        is_video: bool,
        thumbnail_url: Option<String>,
    },
    #[serde(rename = "artist")]
    Artist {
        id: String,
        title: String,
        thumbnail_url: Option<String>,
    },
    #[serde(rename = "album")]
    Album {
        id: String,
        title: String,
        thumbnail_url: Option<String>,
    },
    #[serde(rename = "playlist")]
    Playlist {
        id: String,
        title: String,
        author: Option<String>,
        thumbnail_url: Option<String>,
    },
}

fn best_thumbnail(thumbnails: &[TrackThumbnail]) -> Option<String> {
    thumbnails
        .iter()
        .max_by_key(|t| t.width.unwrap_or(0))
        .or_else(|| thumbnails.first())
        .map(|t| t.url.clone())
}

fn map_track(track: Track) -> HitDto {
    let play_count_text = track
        .suggestion_details
        .as_ref()
        .and_then(|d| d.play_count_text.clone());
    let is_video = track
        .suggestion_details
        .as_ref()
        .and_then(|d| d.kind)
        .is_some_and(|k| matches!(k, SuggestedTrackKind::Video));
    let thumbnail_url = best_thumbnail(&track.thumbnails);

    HitDto::Track {
        id: track.video_id,
        title: track.title,
        artists: track.artists,
        album_title: track.album_title,
        duration_sec: track.duration_seconds.unwrap_or(0),
        play_count_text,
        is_video,
        thumbnail_url,
    }
}

fn map_hit(hit: SuggestionHit) -> Option<HitDto> {
    match hit {
        SuggestionHit::Track(track) => Some(map_track(track)),
        SuggestionHit::Artist {
            browse_id,
            title,
            thumbnails,
        } => Some(HitDto::Artist {
            id: browse_id,
            title,
            thumbnail_url: best_thumbnail(&thumbnails),
        }),
        SuggestionHit::Album {
            browse_id,
            title,
            thumbnails,
        } => Some(HitDto::Album {
            id: browse_id,
            title,
            thumbnail_url: best_thumbnail(&thumbnails),
        }),
        SuggestionHit::Playlist(playlist) => Some(HitDto::Playlist {
            id: playlist.playlist_id,
            title: playlist.title,
            author: playlist.author,
            thumbnail_url: best_thumbnail(&playlist.thumbnails),
        }),
        _ => None,
    }
}

fn parse_category(raw: &str) -> SearchCategory {
    match raw {
        "SONGS" => SearchCategory::Songs,
        "VIDEOS" => SearchCategory::Videos,
        "ARTISTS" => SearchCategory::Artists,
        "ALBUMS" => SearchCategory::Albums,
        "PLAYLISTS" => SearchCategory::CommunityPlaylists,
        _ => SearchCategory::All,
    }
}

fn into_jstring(env: &mut JNIEnv, json: String) -> jstring {
    env.new_string(json)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

async fn lookup_lyrics(
    title: String,
    artist: String,
    duration_sec: jint,
) -> Result<Option<SongLyrics>, String> {
    if title.trim().is_empty() || artist.trim().is_empty() {
        return Ok(None);
    }
    let client = LYRICS_CLIENT
        .get_or_init(|| {
            // This client only queries LRCLIB and does not need a live YouTube web context.
            Client::new(ClientConfig {
                base_url: MUSIC_ORIGIN.to_owned(),
                context: ClientContext {
                    client_version: env!("CARGO_PKG_VERSION").to_owned(),
                    language: "es".to_owned(),
                    region: "PE".to_owned(),
                    visitor_data: None,
                },
                timeout: Duration::from_secs(10),
            })
            .map_err(|err| err.to_string())
        })
        .as_ref()
        .map_err(Clone::clone)?;
    let track = Track {
        video_id: String::new(),
        title,
        artists: vec![artist],
        album_title: None,
        duration_seconds: u32::try_from(duration_sec).ok().filter(|seconds| *seconds > 0),
        thumbnails: Vec::new(),
        suggestion_details: None,
    };
    client.lyrics(&track).await.map_err(|err| err.to_string())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCoreNative_lyricsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    title: JString<'local>,
    artist: JString<'local>,
    duration_sec: jint,
) -> jstring {
    let metadata: jni::errors::Result<(String, String)> =
        (|| Ok((env.get_string(&title)?.into(), env.get_string(&artist)?.into())))();
    let result = match metadata {
        Ok((title, artist)) => runtime().block_on(lookup_lyrics(title, artist, duration_sec)),
        Err(err) => Err(format!("No se pudieron leer los datos de la canción: {err}")),
    };
    let response = match result {
        Ok(lyrics) => json!({"ok": true, "lyrics": lyrics}),
        Err(err) => json!({"ok": false, "error": err}),
    };
    into_jstring(&mut env, response.to_string())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCoreNative_searchSuggestionsJson<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
) -> jstring {
    let query_str: String = match env.get_string(&query) {
        Ok(s) => s.into(),
        Err(e) => {
            let err = SuggestionsResponse {
                ok: false,
                terms: vec![],
                hits: vec![],
                error: Some(format!("JNI string error: {e}")),
            };
            return into_jstring(&mut env, serde_json::to_string(&err).unwrap_or_default());
        }
    };

    let response = runtime().block_on(async move {
        match get_client().await {
            Ok(client) => match client.search_suggestions(&query_str).await {
                Ok(sug) => SuggestionsResponse {
                    ok: true,
                    terms: sug.terms,
                    hits: sug.hits.into_iter().filter_map(map_hit).collect(),
                    error: None,
                },
                Err(e) => SuggestionsResponse {
                    ok: false,
                    terms: vec![],
                    hits: vec![],
                    error: Some(e.to_string()),
                },
            },
            Err(e) => SuggestionsResponse {
                ok: false,
                terms: vec![],
                hits: vec![],
                error: Some(e),
            },
        }
    });

    into_jstring(
        &mut env,
        serde_json::to_string(&response).unwrap_or_else(|_| r#"{"ok":false,"terms":[],"hits":[],"error":"serialize"}"#.to_string()),
    )
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCoreNative_searchCatalogJson<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
    category: JString<'local>,
) -> jstring {
    let query_str: String = match env.get_string(&query) {
        Ok(s) => s.into(),
        Err(e) => {
            let err = CatalogResponse {
                ok: false,
                hits: vec![],
                error: Some(format!("JNI query error: {e}")),
            };
            return into_jstring(&mut env, serde_json::to_string(&err).unwrap_or_default());
        }
    };
    let cat_str: String = env
        .get_string(&category)
        .map(|s| s.into())
        .unwrap_or_else(|_| "ALL".to_string());

    let parsed_cat = parse_category(&cat_str);

    let response = runtime().block_on(async move {
        match get_client().await {
            Ok(client) => match client.search_catalog(&query_str, parsed_cat).await {
                Ok(page) => CatalogResponse {
                    ok: true,
                    hits: page.hits.into_iter().filter_map(map_hit).collect(),
                    error: None,
                },
                Err(e) => CatalogResponse {
                    ok: false,
                    hits: vec![],
                    error: Some(e.to_string()),
                },
            },
            Err(e) => CatalogResponse {
                ok: false,
                hits: vec![],
                error: Some(e),
            },
        }
    });

    into_jstring(
        &mut env,
        serde_json::to_string(&response).unwrap_or_else(|_| r#"{"ok":false,"hits":[],"error":"serialize"}"#.to_string()),
    )
}

// Keep opaque radio cursors in Rust. A cancelled Android request must not
// overwrite the continuation of a newer mix.
static RADIO_CURSORS: std::sync::Mutex<std::collections::VecDeque<(i64, paint_core::RadioContinuation)>> =
    std::sync::Mutex::new(std::collections::VecDeque::new());
static NEXT_CURSOR: std::sync::atomic::AtomicI64 = std::sync::atomic::AtomicI64::new(1);

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCoreNative_radioJson(
    mut env: JNIEnv,
    _class: JClass,
    seed: JString,
    cursor: jni::sys::jlong,
) -> jstring {
    let Ok(seed) = env.get_string(&seed).map(String::from) else {
        return into_jstring(&mut env, r#"{"ok":false}"#.into());
    };
    let result = runtime().block_on(async {
        let client = get_client().await?;
        let previous = if cursor == 0 {
            None
        } else {
            let mut cursors = RADIO_CURSORS.lock().map_err(|_| "radio unavailable")?;
            let index = cursors.iter().position(|(id, _)| *id == cursor);
            index.and_then(|index| cursors.remove(index)).map(|(_, token)| token)
        };
        let page = match &previous {
            Some(token) => client.radio_next(token).await,
            None => client.radio(&seed).await,
        }.map_err(|error| error.to_string())?;
        let mut next = 0;
        if let Some(token) = page.continuation.filter(|token| Some(token) != previous.as_ref()) {
            let mut cursors = RADIO_CURSORS.lock().map_err(|_| "radio unavailable")?;
            next = NEXT_CURSOR.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
            if cursors.len() >= 8 {
                cursors.pop_front();
            }
            cursors.push_back((next, token));
        }
        let hits: Vec<_> = page.tracks.into_iter().map(map_track).collect();
        Ok::<_, String>(json!({"ok": true, "hits": hits, "cursor": next}))
    });
    into_jstring(&mut env, result.unwrap_or_else(|_| json!({"ok": false})).to_string())
}

#[derive(Serialize)]
struct StreamResponse {
    ok: bool,
    url: Option<String>,
    user_agent: Option<String>,
    duration_sec: Option<u32>,
    error: Option<String>,
}

async fn get_stream_http() -> Result<&'static reqwest::Client, String> {
    let cell = STREAM_HTTP.get_or_init(OnceCell::new);
    cell.get_or_try_init(|| async {
        reqwest::Client::builder()
            .user_agent(STREAM_USER_AGENT)
            .timeout(Duration::from_secs(18))
            .build()
            .map_err(|e| format!("HTTP init error: {e}"))
    })
    .await
}

fn extract_visitor_data(html: &str) -> Option<String> {
    let marker = "\"VISITOR_DATA\":\"";
    let start = html.find(marker)? + marker.len();
    let rest = &html[start..];
    let end = rest.find('"')?;
    let value = &rest[..end];
    if value.is_empty() {
        None
    } else {
        Some(value.to_string())
    }
}

async fn get_visitor_id(http: &reqwest::Client) -> Option<String> {
    let lock = VISITOR_CACHE.get_or_init(|| Mutex::new(None));
    let mut guard = lock.lock().await;
    if let Some((expires_at, cached)) = guard.as_ref() {
        if Instant::now() < *expires_at {
            return cached.clone();
        }
    }
    let fetched = match http.get(STREAM_HOME).send().await {
        Ok(resp) => resp
            .text()
            .await
            .ok()
            .and_then(|html| extract_visitor_data(&html)),
        Err(_) => None,
    };
    let ttl = if fetched.is_some() {
        Duration::from_secs(30 * 60)
    } else {
        Duration::from_secs(60)
    };
    *guard = Some((Instant::now() + ttl, fetched.clone()));
    fetched
}

async fn resolve_aac_stream(video_id: &str) -> Result<(String, Option<u32>), String> {
    if !is_youtube_video_id(video_id) {
        return Err("ID de YouTube Music inválido".to_string());
    }

    let http = get_stream_http().await?;
    let visitor = get_visitor_id(http).await;

    let mut profile = json!({
        "clientName": "VISIONOS",
        "clientVersion": STREAM_CLIENT_VERSION,
        "deviceMake": "Apple",
        "deviceModel": "RealityDevice17,1",
        "osName": "visionOS",
        "osVersion": "26.5.23O471",
        "userAgent": STREAM_USER_AGENT,
        "hl": "es",
        "gl": "PE"
    });

    let mut req = http
        .post(STREAM_PLAYER)
        .header("X-YouTube-Client-Name", "101")
        .header("X-YouTube-Client-Version", STREAM_CLIENT_VERSION)
        .header(ORIGIN, "https://www.youtube.com");

    if let Some(v) = visitor {
        req = req.header("X-Goog-Visitor-Id", &v);
        profile["visitorData"] = Value::String(v);
    }

    let resp = req
        .json(&json!({
            "videoId": video_id,
            "context": { "client": profile }
        }))
        .send()
        .await
        .map_err(|e| format!("Error de red al consultar player: {e}"))?;

    if !resp.status().is_success() {
        return Err(format!("YouTube respondió HTTP {}", resp.status()));
    }

    let body: Value = resp
        .json()
        .await
        .map_err(|e| format!("Respuesta inválida de player: {e}"))?;

    let status = body["playabilityStatus"]["status"].as_str().unwrap_or("");
    if status != "OK" {
        let reason = body["playabilityStatus"]["reason"]
            .as_str()
            .unwrap_or("Pista no reproducible de forma anónima");
        return Err(reason.to_string());
    }

    let duration_sec = body["videoDetails"]["lengthSeconds"]
        .as_str()
        .and_then(|s| s.parse::<u32>().ok());

    let formats = body["streamingData"]["adaptiveFormats"]
        .as_array()
        .ok_or_else(|| "YouTube no devolvió formatos de audio".to_string())?;

    // Prefer itag 140 (audio/mp4 AAC 128kbps), fallback to any direct audio/mp4 url
    let preferred = formats.iter().find(|f| {
        f["itag"].as_u64() == Some(140)
            && f["url"].as_str().is_some_and(|u| u.starts_with("https://"))
    });
    let fallback = formats.iter().find(|f| {
        f["mimeType"]
            .as_str()
            .is_some_and(|m| m.starts_with("audio/mp4"))
            && f["url"].as_str().is_some_and(|u| u.starts_with("https://"))
    });

    let url = preferred
        .or(fallback)
        .and_then(|f| f["url"].as_str())
        .map(|s| s.to_string())
        .ok_or_else(|| "No se encontró una fuente AAC directa".to_string())?;

    Ok((url, duration_sec))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCoreNative_resolveStreamJson<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    video_id: JString<'local>,
) -> jstring {
    let id_str: String = match env.get_string(&video_id) {
        Ok(s) => s.into(),
        Err(e) => {
            let err = StreamResponse {
                ok: false,
                url: None,
                user_agent: None,
                duration_sec: None,
                error: Some(format!("JNI video_id error: {e}")),
            };
            return into_jstring(&mut env, serde_json::to_string(&err).unwrap_or_default());
        }
    };

    let response = runtime().block_on(async move {
        match resolve_aac_stream(&id_str).await {
            Ok((url, duration_sec)) => StreamResponse {
                ok: true,
                url: Some(url),
                user_agent: Some(STREAM_USER_AGENT.to_string()),
                duration_sec,
                error: None,
            },
            Err(e) => StreamResponse {
                ok: false,
                url: None,
                user_agent: None,
                duration_sec: None,
                error: Some(e),
            },
        }
    });

    into_jstring(
        &mut env,
        serde_json::to_string(&response)
            .unwrap_or_else(|_| r#"{"ok":false,"error":"serialize"}"#.to_string()),
    )
}
