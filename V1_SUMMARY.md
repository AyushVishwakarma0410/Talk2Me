# Talk2Me — v1 Summary

Multi-room real-time messaging MVP built with **Spring Boot 4.0.5**, **Hibernate 7**, **WebSockets (STOMP + SockJS)**, **Spring Data JPA**, **MySQL**, and a single-page frontend (`index.html`).

## What’s Included in v1
- **Real-Time Multi-Room Routing:** Dynamic STOMP subscriptions (`/topic/room/{roomId}`) and inbound handlers (`/app/chat/{roomId}/send`, `/app/chat/{roomId}/addUser`) with centralized room normalization (`trim`, lowercase, fallback to `general`).
- **Persistent History:** `ChatMessage` JPA entity backed by MySQL (`talk2me`) with a composite index `idx_room_timestamp (room_id, timestamp)` and `GET /history?roomId=...`.
- **History Cleanup:** Room-level deletion via `DELETE /history?roomId=...` and a **Clear history** action in the UI.
- **SPA Frontend:** Responsive two-pane layout with preset and custom rooms, Enter-to-send (`Shift+Enter` for newline), auto-scroll, safe `textContent`/DOM rendering, and `sessionStorage`-scoped display names for independent multi-tab testing.

## Verified End-to-End
- MySQL connectivity and `chat_message` schema/index creation.
- Multi-tab messaging and room isolation (`#general` vs. `#backend`).
- History replay across page reloads and room-history clearing.

## Intentional v1 Scope Limits
- No authentication, authorization, or per-message ownership checks.
- No history pagination (`Pageable`) yet.
- No disconnect `LEAVE` event listener or live room-clear STOMP broadcast yet.
- Runs directly on the host JVM/MySQL rather than a containerized Compose stack.

## Next Up (v2)
- Broadcast `JOIN`/`LEAVE` live without persisting join spam (or filter history), plus add a `SessionDisconnectEvent` listener.
- Move database credentials to environment variables (`${DB_PASSWORD}`) / local ignored config.
- Add cursor/page-based history loading and `Docker Compose` support.