use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex as StdMutex};
use std::time::Duration;

use futures_util::{SinkExt, StreamExt};
use krypton_core::telemetry::{record_breadcrumb, Level};
use serde_json::{json, Value};
use tokio::sync::{broadcast, mpsc, RwLock};
use tokio::task::JoinHandle;
use tokio_tungstenite::connect_async;
use tokio_tungstenite::tungstenite::Message;

use crate::config::NetworkConfig;
use crate::error::{NetError, Result};
use crate::models::{SyncEvent, SyncMember};

#[derive(Debug)]
enum OutboundCommand {
    Json(String),
    Close,
}

/// Real-time Watch Party WebSocket client using `tokio-tungstenite`.
pub struct WatchPartyClient {
    config: Arc<RwLock<NetworkConfig>>,
    events_tx: broadcast::Sender<SyncEvent>,
    connected: Arc<AtomicBool>,
    state: Arc<StdMutex<ClientState>>,
}

struct ClientState {
    outbound_tx: Option<mpsc::UnboundedSender<OutboundCommand>>,
    task_handle: Option<JoinHandle<()>>,
}

impl WatchPartyClient {
    pub fn new(config: NetworkConfig) -> Self {
        let (events_tx, _) = broadcast::channel(64);
        Self {
            config: Arc::new(RwLock::new(config)),
            events_tx,
            connected: Arc::new(AtomicBool::new(false)),
            state: Arc::new(StdMutex::new(ClientState {
                outbound_tx: None,
                task_handle: None,
            })),
        }
    }

    pub async fn update_config(&self, config: NetworkConfig) {
        *self.config.write().await = config;
    }

    pub fn subscribe(&self) -> broadcast::Receiver<SyncEvent> {
        self.events_tx.subscribe()
    }

    pub fn is_connected(&self) -> bool {
        self.connected.load(Ordering::SeqCst)
    }

    /// Connects to Watch Party WebSocket derived dynamically from `NetworkConfig` (`https://` -> `wss://`).
    pub async fn connect(&self, room_id: &str, token: &str) -> Result<()> {
        let cfg = self.config.read().await.clone();
        let ws_url = cfg
            .watch_party_ws_url(room_id, token)
            .ok_or(NetError::GatewayNotConfigured)?;
        self.connect_url(&ws_url, room_id).await
    }

    /// Connects directly to an explicit `ws://` or `wss://` Watch Party URL.
    pub async fn connect_url(&self, ws_url: &str, room_id: &str) -> Result<()> {
        self.disconnect();

        record_breadcrumb("sync", "Connecting Watch Party WebSocket", Level::Info, None);
        let (ws_stream, _) = connect_async(ws_url)
            .await
            .map_err(|e| NetError::WebSocket(e.to_string()))?;

        let (mut write, mut read) = ws_stream.split();
        let (outbound_tx, mut outbound_rx) = mpsc::unbounded_channel::<OutboundCommand>();

        self.connected.store(true, Ordering::SeqCst);
        let _ = self.events_tx.send(SyncEvent::Connected {
            room_id: room_id.to_string(),
        });

        let events_tx = self.events_tx.clone();
        let connected_flag = self.connected.clone();
        let state_arc = self.state.clone();

        let handle = tokio::spawn(async move {
            let mut ping_interval = tokio::time::interval(Duration::from_secs(30));
            ping_interval.tick().await;

            loop {
                tokio::select! {
                    incoming = read.next() => {
                        match incoming {
                            Some(Ok(Message::Text(text))) => {
                                if let Some(evt) = parse_sync_event(&text) {
                                    let _ = events_tx.send(evt);
                                }
                            }
                            Some(Ok(Message::Close(_))) | None => {
                                break;
                            }
                            Some(Ok(Message::Ping(payload))) => {
                                if write.send(Message::Pong(payload)).await.is_err() {
                                    break;
                                }
                            }
                            Some(Ok(_)) => {}
                            Some(Err(err)) => {
                                tracing::warn!("Watch Party WebSocket read error: {err}");
                                break;
                            }
                        }
                    }
                    cmd = outbound_rx.recv() => {
                        match cmd {
                            Some(OutboundCommand::Json(payload)) => {
                                if write.send(Message::text(payload)).await.is_err() {
                                    break;
                                }
                            }
                            Some(OutboundCommand::Close) | None => {
                                let _ = write.send(Message::Close(None)).await;
                                break;
                            }
                        }
                    }
                    _ = ping_interval.tick() => {
                        if write.send(Message::Ping(Default::default())).await.is_err() {
                            break;
                        }
                    }
                }
            }

            connected_flag.store(false, Ordering::SeqCst);
            if let Ok(mut guard) = state_arc.lock() {
                guard.outbound_tx = None;
            }
            let _ = events_tx.send(SyncEvent::Disconnected);
        });

        if let Ok(mut guard) = self.state.lock() {
            guard.outbound_tx = Some(outbound_tx);
            guard.task_handle = Some(handle);
        }

        Ok(())
    }

    pub fn send_play(&self, position_ms: u64) -> Result<()> {
        self.send_json_value(json!({
            "type": "play",
            "position_ms": position_ms,
        }))
    }

    pub fn send_pause(&self, position_ms: u64) -> Result<()> {
        self.send_json_value(json!({
            "type": "pause",
            "position_ms": position_ms,
        }))
    }

    pub fn send_seek(&self, position_ms: u64) -> Result<()> {
        self.send_json_value(json!({
            "type": "seek",
            "position_ms": position_ms,
        }))
    }

    pub fn send_chat(&self, message: &str) -> Result<()> {
        self.send_json_value(json!({
            "type": "chat",
            "message": message,
        }))
    }

    pub fn send_sync_position(&self, position_ms: u64) -> Result<()> {
        self.send_json_value(json!({
            "type": "sync_position",
            "position_ms": position_ms,
        }))
    }

    fn send_json_value(&self, value: Value) -> Result<()> {
        let payload = serde_json::to_string(&value)?;
        let guard = self
            .state
            .lock()
            .map_err(|_| NetError::WebSocket("Watch Party lock poisoned".to_string()))?;
        let tx = guard.outbound_tx.as_ref().ok_or(NetError::NotConnected)?;
        tx.send(OutboundCommand::Json(payload))
            .map_err(|_| NetError::NotConnected)
    }

    pub fn disconnect(&self) {
        self.connected.store(false, Ordering::SeqCst);
        if let Ok(mut guard) = self.state.lock() {
            if let Some(tx) = guard.outbound_tx.take() {
                let _ = tx.send(OutboundCommand::Close);
            }
            if let Some(handle) = guard.task_handle.take() {
                handle.abort();
            }
        }
    }
}

impl Drop for WatchPartyClient {
    fn drop(&mut self) {
        self.disconnect();
    }
}

/// Parses an incoming Watch Party WebSocket JSON payload into a typed `SyncEvent`.
pub fn parse_sync_event(text: &str) -> Option<SyncEvent> {
    let val: Value = serde_json::from_str(text).ok()?;
    let event_type = val.get("type")?.as_str()?;
    let server_time = val
        .get("server_time")
        .and_then(|v| v.as_u64())
        .unwrap_or(0);

    match event_type {
        "room_info" => {
            let members = val
                .get("members")
                .and_then(|v| v.as_array())
                .map(|arr| {
                    arr.iter()
                        .filter_map(|m| serde_json::from_value::<SyncMember>(m.clone()).ok())
                        .collect()
                })
                .unwrap_or_default();
            Some(SyncEvent::RoomInfo {
                room_id: val
                    .get("room_id")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string(),
                file_id: val
                    .get("file_id")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string(),
                host_username: val
                    .get("host_username")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string(),
                members,
                member_count: val
                    .get("member_count")
                    .and_then(|v| v.as_i64())
                    .unwrap_or(0) as i32,
            })
        }
        "play" => Some(SyncEvent::Play {
            position_ms: val
                .get("position_ms")
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
            from_user: val
                .get("from_user")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            server_time,
        }),
        "pause" => Some(SyncEvent::Pause {
            position_ms: val
                .get("position_ms")
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
            from_user: val
                .get("from_user")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            server_time,
        }),
        "seek" => Some(SyncEvent::Seek {
            position_ms: val
                .get("position_ms")
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
            from_user: val
                .get("from_user")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            server_time,
        }),
        "user_joined" => Some(SyncEvent::UserJoined {
            username: val
                .get("username")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            member_count: val
                .get("member_count")
                .and_then(|v| v.as_i64())
                .unwrap_or(0) as i32,
        }),
        "user_left" => Some(SyncEvent::UserLeft {
            username: val
                .get("username")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            member_count: val
                .get("member_count")
                .and_then(|v| v.as_i64())
                .unwrap_or(0) as i32,
        }),
        "chat" => Some(SyncEvent::Chat {
            message: val
                .get("message")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            from_user: val
                .get("from_user")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            timestamp: val
                .get("timestamp")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
        }),
        "error" => Some(SyncEvent::Error {
            message: val
                .get("message")
                .and_then(|v| v.as_str())
                .unwrap_or("Unknown error")
                .to_string(),
        }),
        "room_closed" => Some(SyncEvent::RoomClosed),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_all_watch_party_sync_events() {
        let room_info = r#"{"type":"room_info","room_id":"r1","file_id":"f1","host_username":"alice","members":[{"user_id":7,"username":"alice"}],"member_count":1}"#;
        assert_eq!(
            parse_sync_event(room_info),
            Some(SyncEvent::RoomInfo {
                room_id: "r1".to_string(),
                file_id: "f1".to_string(),
                host_username: "alice".to_string(),
                members: vec![SyncMember {
                    user_id: 7,
                    username: "alice".to_string(),
                }],
                member_count: 1,
            })
        );

        let play = r#"{"type":"play","position_ms":42500,"from_user":"bob","server_time":1700000}"#;
        assert_eq!(
            parse_sync_event(play),
            Some(SyncEvent::Play {
                position_ms: 42_500,
                from_user: "bob".to_string(),
                server_time: 1_700_000,
            })
        );

        let closed = r#"{"type":"room_closed"}"#;
        assert_eq!(parse_sync_event(closed), Some(SyncEvent::RoomClosed));
    }
}
