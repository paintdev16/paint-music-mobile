#![cfg(target_os = "android")]

mod transition;

use std::collections::HashMap;
use std::ptr;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant};

use jni::JNIEnv;
use jni::objects::{GlobalRef, JObject, JString};
use jni::sys::{JNI_FALSE, JNI_TRUE, jboolean, jlong, jstring};
use paint_core::playback_service::{
    PlaybackEntry, PlaybackService, PlaybackServiceEvent, PlaybackServiceState,
};
use serde_json::json;
use tokio::runtime::{Builder, Runtime};
use tokio::sync::broadcast::{Receiver, error::TryRecvError};

static APPLICATION: OnceLock<GlobalRef> = OnceLock::new();
static RUNTIME: OnceLock<Result<Runtime, std::io::Error>> = OnceLock::new();
static SESSIONS: OnceLock<Mutex<HashMap<jlong, Arc<Mutex<Session>>>>> = OnceLock::new();
static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);

const SAMPLE_ROUNDING: Duration = Duration::from_millis(1);
const SEEK_POLL_TOLERANCE: Duration = Duration::from_millis(500);

enum SeekStatus {
    Pending {
        target: Duration,
        observed_at: Instant,
        was_playing: bool,
    },
    Confirmed(Duration),
    Failed,
}

impl SeekStatus {
    fn label(&self) -> &'static str {
        match self {
            Self::Pending { .. } => "pending",
            Self::Confirmed(_) => "confirmed",
            Self::Failed => "failed",
        }
    }
}

struct Session {
    service: PlaybackService,
    events: Receiver<PlaybackServiceEvent>,
    entry: Option<u64>,
    next: Option<PlaybackEntry>,
    awaiting_transition: bool,
    restore_volume: Option<f32>,
    terminal: Option<&'static str>,
    seek: Option<SeekStatus>,
}

impl Session {
    fn new(service: PlaybackService) -> Self {
        let events = service.subscribe_events();
        Self {
            service,
            events,
            entry: None,
            next: None,
            awaiting_transition: false,
            restore_volume: None,
            terminal: None,
            seek: None,
        }
    }

    async fn clear_next(&mut self) {
        if let Some(next) = self.next.take() {
            // The service may have promoted this occurrence since the last poll.
            let _ = self.service.remove_queued(next.id).await;
        }
    }

    async fn unmute(&mut self) -> bool {
        if let Some(volume) = self.restore_volume {
            if self.service.set_volume(volume).await.is_err() {
                return false;
            }
            self.restore_volume = None;
        }
        true
    }

    async fn start(&mut self, video_id: &str, action: &str) -> bool {
        if matches!(action, "advance" | "follow")
            && let Some(next) = &self.next
            && next.video_id == video_id
        {
            let target = next.id;
            let snapshot = self.service.snapshot();
            if transition::should_skip(
                action,
                self.entry,
                snapshot.current.as_ref().map(|item| item.id),
            ) && snapshot.queue.first().is_some_and(|item| item.id == target)
                && let Some(current) = self.entry
            {
                // A natural transition racing this skip must never skip two tracks.
                let _ = self.service.skip_entry(current).await;
            }
            let snapshot = self.service.snapshot();
            if transition::can_adopt(snapshot.current.map(|item| item.id), target) {
                self.next = None;
                self.entry = Some(target);
                if action == "advance" && snapshot.state == PlaybackServiceState::Paused {
                    return self.service.resume().await.is_ok();
                }
                return true;
            }
        }
        // play_by_id retains pending entries. Remove the old lookahead first.
        self.clear_next().await;
        self.entry = self
            .service
            .play_by_id(video_id)
            .await
            .ok()
            .map(|item| item.id);
        self.entry.is_some()
    }

    async fn command(&mut self, action: &str, argument: &str) -> bool {
        match action {
            "play" | "advance" | "follow" | "recover" => {
                if self.restore_volume.is_some() {
                    let _ = self.service.stop().await;
                    if !self.unmute().await {
                        return false;
                    }
                }
                if action == "recover" {
                    let volume = self.service.snapshot().volume();
                    if self.service.set_volume(0.0).await.is_err() {
                        return false;
                    }
                    self.restore_volume = Some(volume);
                }
                self.awaiting_transition = false;
                self.terminal = None;
                self.seek = None;
                self.start(argument, action).await
            }
            "audible" => self.unmute().await,
            "prepare" => {
                if self
                    .next
                    .as_ref()
                    .is_some_and(|item| item.video_id == argument)
                {
                    return true;
                }
                self.clear_next().await;
                if argument.is_empty() {
                    return true;
                }
                if self.service.snapshot().current.as_ref().map(|item| item.id) != self.entry
                    || self.entry.is_none()
                {
                    return false;
                }
                self.next = self.service.enqueue(argument).await.ok();
                self.next.is_some()
            }
            "stop" => {
                self.awaiting_transition = false;
                self.clear_next().await;
                self.entry = None;
                self.terminal = None;
                self.seek = None;
                let stopped = self.service.stop().await.is_ok();
                self.unmute().await && stopped
            }
            "pause" => self.service.pause().await.is_ok(),
            "resume" => self.service.resume().await.is_ok(),
            "seek" => {
                self.drain_events();
                self.seek = None;
                let (Some(entry), Ok(millis)) = (self.entry, argument.parse::<u64>()) else {
                    return false;
                };
                let mut target = Duration::from_millis(millis);
                if self.service.snapshot().duration == Some(target) {
                    target = target.saturating_sub(SAMPLE_ROUNDING);
                }
                if self.service.seek_entry(entry, target).await.is_err() {
                    return false;
                }
                self.seek = Some(SeekStatus::Pending {
                    target,
                    observed_at: Instant::now(),
                    was_playing: self.service.snapshot().state != PlaybackServiceState::Paused,
                });
                true
            }
            _ => false,
        }
    }

    fn drain_events(&mut self) -> bool {
        let mut entry_failed = false;
        loop {
            match self.events.try_recv() {
                Ok(PlaybackServiceEvent::Finished(entry)) if self.entry == Some(entry.id) => {
                    self.terminal = Some("finished");
                }
                Ok(PlaybackServiceEvent::Failed {
                    entry: Some(entry), ..
                }) if self.entry == Some(entry.id) => {
                    entry_failed = true;
                }
                Ok(_) | Err(TryRecvError::Lagged(_)) => {}
                Err(TryRecvError::Empty | TryRecvError::Closed) => break,
            }
        }
        entry_failed
    }

    fn snapshot_json(&mut self) -> String {
        let snapshot = self.service.snapshot();
        let entry_failed = self.drain_events();
        let changed_entry = snapshot
            .current
            .as_ref()
            .is_some_and(|item| Some(item.id) != self.entry);
        // PlaybackService publishes the snapshot just before its events. Allow
        // one poll for delivery, then stop safely if the event was lost.
        self.terminal = transition::terminal_state(
            self.terminal,
            changed_entry,
            entry_failed || self.awaiting_transition,
        );
        self.awaiting_transition = changed_entry && self.terminal.is_none();
        if self.awaiting_transition {
            return r#"{"state":"transition"}"#.to_owned();
        }
        if self.entry.is_some() && snapshot.state == PlaybackServiceState::Failed {
            self.terminal.get_or_insert("failed");
        }
        if let Some(SeekStatus::Pending {
            target,
            observed_at,
            was_playing,
        }) = self.seek
        {
            let same_entry = snapshot
                .current
                .as_ref()
                .is_some_and(|entry| self.entry == Some(entry.id));
            let was_playing = was_playing || snapshot.state != PlaybackServiceState::Paused;
            let tolerance = if !was_playing {
                SAMPLE_ROUNDING
            } else {
                SEEK_POLL_TOLERANCE.max(observed_at.elapsed())
            };
            if self.terminal.is_some() {
                self.seek = Some(SeekStatus::Failed);
            } else if snapshot.state == PlaybackServiceState::Seeking {
                self.seek = Some(SeekStatus::Pending {
                    target,
                    observed_at: Instant::now(),
                    was_playing,
                });
            } else {
                if same_entry
                    && snapshot.position >= target.saturating_sub(SAMPLE_ROUNDING)
                    && snapshot.position <= target.saturating_add(tolerance)
                {
                    self.seek = Some(SeekStatus::Confirmed(target));
                } else if entry_failed {
                    self.seek = Some(SeekStatus::Failed);
                }
            }
        }
        let state = match (self.terminal, self.entry, snapshot.state) {
            (Some(terminal), _, _) => terminal,
            (None, None, _) => "idle",
            // The event is published right after the snapshot. Wait for it rather than
            // exposing Idle between starting or finishing an active entry.
            (None, Some(_), PlaybackServiceState::Idle | PlaybackServiceState::Loading) => {
                "loading"
            }
            (None, Some(_), PlaybackServiceState::Playing) => "playing",
            (None, Some(_), PlaybackServiceState::Paused) => "paused",
            (None, Some(_), PlaybackServiceState::Seeking) => "seeking",
            _ => "failed",
        };
        let position = match self.seek {
            Some(SeekStatus::Confirmed(target))
                if snapshot.position < target
                    && snapshot.position >= target.saturating_sub(SAMPLE_ROUNDING) =>
            {
                target
            }
            _ => snapshot.position,
        };
        json!({
            "state": state,
            "position_ms": i64::try_from(position.as_millis()).unwrap_or(i64::MAX),
            "position_sec": position.as_secs(),
            "duration_sec": snapshot.duration.map_or(0, |duration| duration.as_secs()),
            "seek_status": self.seek.as_ref().map(SeekStatus::label),
        })
        .to_string()
    }
}

fn runtime() -> Option<&'static Runtime> {
    // PlaybackService owns its own audio and network runtime. This runtime only sends commands.
    RUNTIME
        .get_or_init(|| Builder::new_current_thread().build())
        .as_ref()
        .ok()
}

// Independent from the active audio session. Kotlin serializes store operations on IO.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCorePlaybackNative_offlineMedia(
    mut env: JNIEnv<'_>,
    _receiver: JObject<'_>,
    directory: JString<'_>,
    limit: jlong,
    action: JString<'_>,
    media_id: JString<'_>,
) -> jstring {
    let result = (|| -> Result<_, String> {
        let directory = env.get_string(&directory).map(String::from).map_err(|e| e.to_string())?;
        let action = env.get_string(&action).map(String::from).map_err(|e| e.to_string())?;
        let id = env.get_string(&media_id).map(String::from).map_err(|e| e.to_string())?;
        let limit = usize::try_from(limit).ok().and_then(std::num::NonZeroUsize::new)
            .ok_or("invalid limit")?;
        let store = paint_core::OfflineMediaStore::open(directory, limit).map_err(|e| e.to_string())?;
        match action.as_str() {
            "download" if paint_core::is_youtube_video_id(&id) => {
                if store.path_for(&id).is_none() {
                    let rt = Builder::new_current_thread().enable_all().build().map_err(|e| e.to_string())?;
                    rt.block_on(store.download_youtube_music(&id)).map_err(|e| e.to_string())?;
                }
                let path = store.path_for(&id).ok_or("incomplete")?;
                Ok(json!({"path": path}))
            }
            "remove" => {
                store.remove(&id).map_err(|e| e.to_string())?;
                Ok(json!({}))
            }
            "list" => {
                let paths: HashMap<_, _> = store.list().into_iter().filter_map(|item| {
                    store.path_for(&item.media_id).map(|path| (item.media_id, path))
                }).collect();
                Ok(json!({"paths": paths}))
            }
            _ => Err("invalid request".into()),
        }
    })();
    let response = result.unwrap_or_else(|error| json!({"error": error}));
    env.new_string(response.to_string()).map(|s| s.into_raw()).unwrap_or(ptr::null_mut())
}

fn initialize_context(env: &JNIEnv<'_>, application: &JObject<'_>) -> bool {
    if APPLICATION.get().is_some() {
        return true;
    }
    if application.is_null() {
        return false;
    }
    let (Ok(vm), Ok(global)) = (env.get_java_vm(), env.new_global_ref(application)) else {
        return false;
    };
    APPLICATION.get_or_init(|| {
        // CPAL accesses these pointers from native audio threads. The JVM and this
        // global reference to the application context are valid for the process lifetime.
        unsafe {
            ndk_context::initialize_android_context(
                vm.get_java_vm_pointer().cast(),
                global.as_obj().as_raw().cast(),
            );
        }
        global
    });
    true
}

fn sessions() -> &'static Mutex<HashMap<jlong, Arc<Mutex<Session>>>> {
    SESSIONS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn session(handle: jlong) -> Option<Arc<Mutex<Session>>> {
    sessions().lock().ok()?.get(&handle).cloned()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCorePlaybackNative_open(
    env: JNIEnv<'_>,
    _receiver: JObject<'_>,
    application: JObject<'_>,
) -> jlong {
    if !initialize_context(&env, &application) {
        return 0;
    }
    let Some(runtime) = runtime() else { return 0 };
    let Ok(service) = runtime.block_on(PlaybackService::open_default()) else {
        return 0;
    };
    let Ok(mut sessions) = sessions().lock() else {
        return 0;
    };
    let handle = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    sessions.insert(handle, Arc::new(Mutex::new(Session::new(service))));
    handle
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCorePlaybackNative_command(
    mut env: JNIEnv<'_>,
    _receiver: JObject<'_>,
    handle: jlong,
    action: JString<'_>,
    argument: JString<'_>,
) -> jboolean {
    let (Some(runtime), Some(session)) = (runtime(), session(handle)) else {
        return JNI_FALSE;
    };
    let Ok(action) = env.get_string(&action).map(String::from) else {
        return JNI_FALSE;
    };
    let Ok(argument) = env.get_string(&argument).map(String::from) else {
        return JNI_FALSE;
    };
    let Ok(mut session) = session.lock() else {
        return JNI_FALSE;
    };
    if runtime.block_on(session.command(&action, &argument)) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCorePlaybackNative_snapshot(
    env: JNIEnv<'_>,
    _receiver: JObject<'_>,
    handle: jlong,
) -> jstring {
    let response = session(handle)
        .and_then(|session| {
            session
                .lock()
                .ok()
                .map(|mut session| session.snapshot_json())
        })
        .unwrap_or_else(|| {
            String::from(r#"{"state":"failed","position_ms":0,"position_sec":0,"duration_sec":0}"#)
        });
    env.new_string(response)
        .map_or(ptr::null_mut(), JString::into_raw)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_paintmusic_bridge_PaintCorePlaybackNative_close(
    _env: JNIEnv<'_>,
    _receiver: JObject<'_>,
    handle: jlong,
) {
    let closed = sessions()
        .lock()
        .ok()
        .and_then(|mut sessions| sessions.remove(&handle));
    // Dropping the service closes its command channel and releases the audio output.
    drop(closed);
}
