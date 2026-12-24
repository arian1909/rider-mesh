use std::collections::HashMap;
use std::io;
use std::net::SocketAddr;
use std::pin::Pin;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::task::{Context, Poll};
use std::time::{Duration, Instant};

use futures_util::{SinkExt, StreamExt};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, ReadBuf};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{mpsc, RwLock};
use tokio_tungstenite::tungstenite::protocol::WebSocketConfig;
use tokio_tungstenite::tungstenite::Message;

const DEFAULT_BIND_ADDR: &str = "127.0.0.1:19455";
const MAX_ROOMS: usize = 64;
const MAX_PEERS_PER_ROOM: usize = 24;
const MAX_MSG_BYTES: usize = 2048;
const MAX_MSGS_PER_SEC: u32 = 120;
const SEND_QUEUE_CAP: usize = 128;
const LOG_THROTTLE_INTERVAL: Duration = Duration::from_secs(5);
const PING_INTERVAL: Duration = Duration::from_secs(25);
const IDLE_TIMEOUT: Duration = Duration::from_secs(90);
const MAX_HTTP_HEAD_BYTES: usize = 4096;

#[derive(Clone)]
struct PeerEntry {
    tx: PeerTx,
    dropped: Arc<AtomicU64>,
    last_drop_log_ms: Arc<AtomicU64>,
}

type PeerTx = mpsc::Sender<Vec<u8>>;

#[derive(Default)]
struct RoomState {
    peers: HashMap<u64, PeerEntry>,
}

struct RelayState {
    rooms: RwLock<HashMap<String, RoomState>>,
    next_peer_id: AtomicU64,
    dropped_frames: AtomicU64,
    forwarded_frames: AtomicU64,
    started_at: Instant,
    max_rooms: usize,
    max_peers_per_room: usize,
}

impl RelayState {
    fn new(max_rooms: usize, max_peers_per_room: usize) -> Self {
        Self {
            rooms: RwLock::new(HashMap::new()),
            next_peer_id: AtomicU64::new(1),
            dropped_frames: AtomicU64::new(0),
            forwarded_frames: AtomicU64::new(0),
            started_at: Instant::now(),
            max_rooms,
            max_peers_per_room,
        }
    }

    async fn join(&self, room_id: &str, tx: PeerTx) -> Result<(u64, usize, Arc<AtomicU64>), &'static str> {
        let mut rooms = self.rooms.write().await;
        if !rooms.contains_key(room_id) && rooms.len() >= self.max_rooms {
            return Err("room limit reached");
        }
        let room = rooms.entry(room_id.to_owned()).or_default();
        if room.peers.len() >= self.max_peers_per_room {
            return Err("room full");
        }
        let peer_id = self.next_peer_id.fetch_add(1, Ordering::Relaxed);
        let dropped = Arc::new(AtomicU64::new(0));
        room.peers.insert(
            peer_id,
            PeerEntry {
                tx,
                dropped: Arc::clone(&dropped),
                last_drop_log_ms: Arc::new(AtomicU64::new(0)),
            },
        );
        Ok((peer_id, room.peers.len(), dropped))
    }

    async fn leave(&self, room_id: &str, peer_id: u64) -> usize {
        let mut rooms = self.rooms.write().await;
        let mut remaining = 0;
        if let Some(room) = rooms.get_mut(room_id) {
            room.peers.remove(&peer_id);
            remaining = room.peers.len();
            if room.peers.is_empty() {
                rooms.remove(room_id);
            }
        }
        remaining
    }

    async fn broadcast(&self, room_id: &str, sender_id: u64, payload: &[u8]) {
        let rooms = self.rooms.read().await;
        let Some(room) = rooms.get(room_id) else {
            return;
        };
        let now_ms = self.started_at.elapsed().as_millis() as u64;
        for (&peer_id, entry) in &room.peers {
            if peer_id == sender_id {
                continue;
            }
            match entry.tx.try_send(payload.to_vec()) {
                Ok(()) => {
                    self.forwarded_frames.fetch_add(1, Ordering::Relaxed);
                }
                Err(_) => {
                    self.dropped_frames.fetch_add(1, Ordering::Relaxed);
                    let total_drop = entry.dropped.fetch_add(1, Ordering::Relaxed) + 1;
                    let prev_log = entry.last_drop_log_ms.load(Ordering::Relaxed);
                    if prev_log == 0 || now_ms.saturating_sub(prev_log) >= LOG_THROTTLE_INTERVAL.as_millis() as u64 {
                        entry.last_drop_log_ms.store(now_ms, Ordering::Relaxed);
                        let short_room = &room_id[..room_id.len().min(6)];
                        eprintln!(
                            "konvox-relay DROP room={short_room} from_peer={sender_id} to_peer={peer_id} peer_drops={total_drop} qcap={SEND_QUEUE_CAP}"
                        );
                    }
                }
            }
        }
    }

    async fn health_json(&self) -> String {
        let rooms = self.rooms.read().await;
        let room_count = rooms.len();
        let peer_count: usize = rooms.values().map(|r| r.peers.len()).sum();
        let uptime_s = self.started_at.elapsed().as_secs();
        let fwd = self.forwarded_frames.load(Ordering::Relaxed);
        let drop = self.dropped_frames.load(Ordering::Relaxed);
        format!(
            "{{\"ok\":true,\"rooms\":{room_count},\"peers\":{peer_count},\"uptime_s\":{uptime_s},\"forwarded\":{fwd},\"dropped\":{drop}}}"
        )
    }
}

/// AsyncRead + AsyncWrite wrapper that replays an already-read HTTP header prefix.
struct PrefixStream {
    prefix: Vec<u8>,
    pos: usize,
    inner: TcpStream,
}

impl AsyncRead for PrefixStream {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        if self.pos < self.prefix.len() {
            let remaining = &self.prefix[self.pos..];
            let to_copy = remaining.len().min(buf.remaining());
            buf.put_slice(&remaining[..to_copy]);
            self.pos += to_copy;
            return Poll::Ready(Ok(()));
        }
        Pin::new(&mut self.inner).poll_read(cx, buf)
    }
}

impl AsyncWrite for PrefixStream {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        Pin::new(&mut self.inner).poll_write(cx, buf)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_shutdown(cx)
    }
}

struct RateLimiter {
    window_start: Instant,
    count: u32,
    max_per_sec: u32,
}

impl RateLimiter {
    fn new(max_per_sec: u32) -> Self {
        Self {
            window_start: Instant::now(),
            count: 0,
            max_per_sec,
        }
    }

    fn allow(&mut self) -> bool {
        let now = Instant::now();
        if now.duration_since(self.window_start) >= Duration::from_secs(1) {
            self.window_start = now;
            self.count = 0;
        }
        if self.count >= self.max_per_sec {
            return false;
        }
        self.count += 1;
        true
    }
}

fn validate_room_path(path: &str) -> Option<String> {
    let clean = path.split('?').next().unwrap_or(path);
    let raw = clean.strip_prefix("/ws/")?;
    if raw.len() != 24 || !raw.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    Some(raw.to_ascii_lowercase())
}

fn parse_request_target(head: &[u8]) -> Option<(String, String)> {
    let text = std::str::from_utf8(head).ok()?;
    let first_line = text.lines().next()?;
    let mut parts = first_line.split_whitespace();
    let method = parts.next()?.to_owned();
    let path = parts.next()?.to_owned();
    Some((method, path))
}

async fn write_http_response(stream: &mut TcpStream, status: &str, content_type: &str, body: &str) {
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n{body}",
        body.len()
    );
    let _ = stream.write_all(resp.as_bytes()).await;
    let _ = stream.flush().await;
    let _ = stream.shutdown().await;
}

async fn read_http_head(stream: &mut TcpStream) -> io::Result<Option<Vec<u8>>> {
    let mut buf = Vec::with_capacity(512);
    let mut chunk = [0u8; 512];
    let deadline = Instant::now() + Duration::from_secs(5);
    loop {
        if let Some(pos) = buf.windows(4).position(|w| w == b"\r\n\r\n") {
            let _ = pos;
            return Ok(Some(buf));
        }
        if buf.len() >= MAX_HTTP_HEAD_BYTES {
            return Ok(None);
        }
        let now = Instant::now();
        if now >= deadline {
            return Ok(None);
        }
        let n = tokio::time::timeout(deadline - now, stream.read(&mut chunk))
            .await
            .map_err(|_| io::Error::new(io::ErrorKind::TimedOut, "http head timeout"))??;
        if n == 0 {
            return Ok(None);
        }
        buf.extend_from_slice(&chunk[..n]);
    }
}

async fn handle_client(mut stream: TcpStream, state: Arc<RelayState>) {
    let _ = stream.set_nodelay(true);
    let head = match read_http_head(&mut stream).await {
        Ok(Some(h)) => h,
        _ => return,
    };

    let Some((method, target)) = parse_request_target(&head) else {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", "bad request").await;
        return;
    };

    if method == "GET" && (target == "/healthz" || target == "/healthz/") {
        let body = state.health_json().await;
        write_http_response(&mut stream, "200 OK", "application/json", &body).await;
        return;
    }

    if method != "GET" {
        write_http_response(&mut stream, "405 Method Not Allowed", "text/plain", "method not allowed").await;
        return;
    }

    let Some(room_id) = validate_room_path(&target) else {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", "invalid room path").await;
        return;
    };

    let (tx, mut rx) = mpsc::channel::<Vec<u8>>(SEND_QUEUE_CAP);
    let (peer_id, peer_count, peer_dropped) = match state.join(&room_id, tx).await {
        Ok(v) => v,
        Err(reason) => {
            write_http_response(&mut stream, "503 Service Unavailable", "text/plain", reason).await;
            return;
        }
    };
    let short_room = &room_id[..room_id.len().min(6)];
    eprintln!("konvox-relay JOIN room={short_room} peer={peer_id} peers={peer_count}");

    let mut ws_config = WebSocketConfig::default();
    ws_config.max_message_size = Some(MAX_MSG_BYTES);
    ws_config.max_frame_size = Some(MAX_MSG_BYTES);

    let prefix_stream = PrefixStream {
        prefix: head,
        pos: 0,
        inner: stream,
    };

    let ws_stream = match tokio_tungstenite::accept_async_with_config(prefix_stream, Some(ws_config)).await {
        Ok(ws) => ws,
        Err(err) => {
            eprintln!("konvox-relay HANDSHAKE_ERR room={short_room} peer={peer_id} err={err}");
            state.leave(&room_id, peer_id).await;
            return;
        }
    };

    let (mut ws_sink, mut ws_source) = ws_stream.split();
    let mut ping_timer = tokio::time::interval(PING_INTERVAL);
    ping_timer.tick().await; // skip immediate tick
    let mut last_rx = Instant::now();
    let mut last_rl_log = Instant::now() - LOG_THROTTLE_INTERVAL;
    let mut limiter = RateLimiter::new(MAX_MSGS_PER_SEC);
    let mut rx_count: u64 = 0;
    let mut close_reason = "closed";

    loop {
        tokio::select! {
            outbound = rx.recv() => {
                match outbound {
                    Some(bytes) => {
                        if ws_sink.send(Message::Binary(bytes)).await.is_err() {
                            close_reason = "write_err";
                            break;
                        }
                    }
                    None => {
                        close_reason = "queue_closed";
                        break;
                    }
                }
            }
            incoming = ws_source.next() => {
                match incoming {
                    Some(Ok(Message::Binary(data))) => {
                        last_rx = Instant::now();
                        if !data.is_empty() && data.len() <= MAX_MSG_BYTES {
                            if limiter.allow() {
                                rx_count += 1;
                                state.broadcast(&room_id, peer_id, &data).await;
                            } else if last_rl_log.elapsed() >= LOG_THROTTLE_INTERVAL {
                                last_rl_log = Instant::now();
                                eprintln!("konvox-relay RATELIMIT room={short_room} peer={peer_id} cap={MAX_MSGS_PER_SEC}/s");
                            }
                        }
                    }
                    Some(Ok(Message::Ping(payload))) => {
                        last_rx = Instant::now();
                        if ws_sink.send(Message::Pong(payload)).await.is_err() {
                            close_reason = "pong_err";
                            break;
                        }
                    }
                    Some(Ok(Message::Pong(_))) => {
                        last_rx = Instant::now();
                    }
                    Some(Ok(Message::Close(_))) => {
                        close_reason = "client_close";
                        break;
                    }
                    Some(Err(_)) => {
                        close_reason = "read_err";
                        break;
                    }
                    None => {
                        close_reason = "eof";
                        break;
                    }
                    Some(Ok(_)) => {
                        last_rx = Instant::now();
                    }
                }
            }
            _ = ping_timer.tick() => {
                if last_rx.elapsed() >= IDLE_TIMEOUT {
                    close_reason = "idle_timeout";
                    break;
                }
                if ws_sink.send(Message::Ping(Vec::new())).await.is_err() {
                    close_reason = "ping_err";
                    break;
                }
            }
        }
    }

    let _ = ws_sink.close().await;
    let remaining = state.leave(&room_id, peer_id).await;
    let total_drops = peer_dropped.load(Ordering::Relaxed);
    eprintln!(
        "konvox-relay LEAVE room={short_room} peer={peer_id} reason={close_reason} rx={rx_count} peer_drops={total_drops} peers={remaining}"
    );
}

async fn run_server(listener: TcpListener, state: Arc<RelayState>) {
    loop {
        let Ok((stream, _peer_addr)) = listener.accept().await else {
            tokio::time::sleep(Duration::from_millis(50)).await;
            continue;
        };
        let state_clone = Arc::clone(&state);
        tokio::spawn(async move {
            handle_client(stream, state_clone).await;
        });
    }
}

#[tokio::main]
async fn main() -> io::Result<()> {
    let bind_str = std::env::var("BIND_ADDR").unwrap_or_else(|_| DEFAULT_BIND_ADDR.to_owned());
    let bind_addr: SocketAddr = bind_str
        .parse()
        .map_err(|e| io::Error::new(io::ErrorKind::InvalidInput, e))?;
    let max_rooms = std::env::var("MAX_ROOMS")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(MAX_ROOMS);
    let max_peers = std::env::var("MAX_PEERS_PER_ROOM")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(MAX_PEERS_PER_ROOM);

    let listener = TcpListener::bind(bind_addr).await?;
    let state = Arc::new(RelayState::new(max_rooms, max_peers));
    eprintln!("konvox-relay listening on http://{bind_addr} (rooms={max_rooms}, peers/room={max_peers})");

    tokio::select! {
        _ = run_server(listener, Arc::clone(&state)) => {}
        _ = tokio::signal::ctrl_c() => {
            eprintln!("konvox-relay shutting down");
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio_tungstenite::connect_async;

    #[test]
    fn validates_exact_24_hex_room_paths() {
        assert_eq!(
            validate_room_path("/ws/fbfa703e2c46e41c78cffe68"),
            Some("fbfa703e2c46e41c78cffe68".to_owned())
        );
        assert_eq!(
            validate_room_path("/ws/FBFA703E2C46E41C78CFFE68?v=1"),
            Some("fbfa703e2c46e41c78cffe68".to_owned())
        );
        assert_eq!(validate_room_path("/ws/short"), None);
        assert_eq!(validate_room_path("/ws/zzzz703e2c46e41c78cffe68"), None);
        assert_eq!(validate_room_path("/other/fbfa703e2c46e41c78cffe68"), None);
    }

    #[test]
    fn rate_limiter_caps_bursts() {
        let mut rl = RateLimiter::new(3);
        assert!(rl.allow());
        assert!(rl.allow());
        assert!(rl.allow());
        assert!(!rl.allow());
    }

    #[tokio::test]
    async fn healthz_and_room_isolation_work() {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let state = Arc::new(RelayState::new(8, 8));
        let srv = tokio::spawn(run_server(listener, Arc::clone(&state)));

        // 1. Check /healthz
        let mut http = TcpStream::connect(addr).await.unwrap();
        http.write_all(b"GET /healthz HTTP/1.1\r\nHost: localhost\r\n\r\n")
            .await
            .unwrap();
        let mut buf = Vec::new();
        http.read_to_end(&mut buf).await.unwrap();
        let text = String::from_utf8(buf).unwrap();
        assert!(text.contains("200 OK"));
        assert!(text.contains("\"ok\":true"));

        // 2. Connect A & B to room 1, C to room 2
        let url1 = format!("ws://{addr}/ws/111111111111111111111111");
        let url2 = format!("ws://{addr}/ws/222222222222222222222222");
        let (mut a, _) = connect_async(&url1).await.unwrap();
        let (mut b, _) = connect_async(&url1).await.unwrap();
        let (mut c, _) = connect_async(&url2).await.unwrap();

        let sample = vec![0xA2u8, 1, 2, 3, 4, 5];
        a.send(Message::Binary(sample.clone())).await.unwrap();

        let b_msg = tokio::time::timeout(Duration::from_secs(2), b.next())
            .await
            .unwrap()
            .unwrap()
            .unwrap();
        assert_eq!(b_msg, Message::Binary(sample));

        // C in room 2 must NOT receive room 1 packet
        let c_res = tokio::time::timeout(Duration::from_millis(200), c.next()).await;
        assert!(c_res.is_err());

        // A must NOT echo its own message back
        let a_res = tokio::time::timeout(Duration::from_millis(120), a.next()).await;
        assert!(a_res.is_err());

        srv.abort();
    }
}
