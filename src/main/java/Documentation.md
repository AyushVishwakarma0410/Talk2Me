
```markdown
# Talk2Me (v1)

A real-time, multi-room chat application built with **Spring Boot 4**, **STOMP over WebSockets (SockJS)**, **Spring Data JPA (Hibernate 7)**, and **MySQL 8**.  
Talk2Me v1 focuses on clean layered backend architecture, room-scoped message routing, and persistent chat history with composite indexing.

---

## Tech Stack

| Layer | Technology |
|---|---|
| **Backend** | Java 23, Spring Boot 4.0.5, Spring Web, Spring WebSocket (STOMP + SockJS) |
| **Persistence** | Spring Data JPA, Hibernate ORM 7.2.7, MySQL 8 (HikariCP) |
| **Frontend** | Vanilla HTML/CSS/JS Single-Page App (`src/main/resources/static/index.html`) |
| **Build & Server** | Maven, Embedded Apache Tomcat 11 |

---

## Architecture & Project Structure

The project follows a standard Spring Boot layered architecture under the root package `com.example.demo` so component scanning discovers all beans automatically:

```text
src/main/java/com/example/demo/
├── DemoApplication.java                  # Entry point & component scan root
├── ActiveUserManager.java                # Thread-safe in-memory per-room presence tracker
├── Configuration/
│   └── WebSocketConfig.java              # STOMP endpoint (/chat-socket) & broker (/app, /topic)
├── Controller/
│   └── ChatController.java               # REST history/delete endpoints & STOMP message handlers
├── EventListener/
│   └── WebSocketEventListener.java       # Listens for SessionDisconnectEvent to broadcast LEAVE
├── Model/
│   └── ChatMessage.java                  # Dual-purpose JPA @Entity & STOMP JSON payload
├── Repository/
│   └── ChatRepository.java               # Spring Data JPA interface for chat_message
└── Service/
    └── ChatService.java                  # Business/orchestration seam between Controller & Repository

```

> **Note:** `WebSocketConfig` and `WebSocketEventListener` must reside inside `com.example.demo.*`. Placing them in root-level packages prevents Spring from loading `@EnableWebSocketMessageBroker`, causing `SimpMessagingTemplate` injection to fail at startup.

---

## Data Model (`chat_message`)

`ChatMessage` serves as both the database entity and the WebSocket wire payload.

| Column / Field | Type | Notes |
| --- | --- | --- |
| `id` | `Long` (PK) | Auto-increment (`IDENTITY`) |
| `room_id` | `String` | Non-null, defaults to `"general"`, normalized via `trim().toLowerCase()` |
| `sender` | `String` | Non-null display name |
| `content` | `TEXT` | Message body or system join/leave text |
| `type` | `Enum (STRING)` | `CHAT`, `JOIN`, or `LEAVE` |
| `timestamp` | `LocalDateTime` | Non-null, initialized on construction (`HH:mm` exposed via `getFormattedTime()`) |

**Indexing:** Composite index `idx_room_timestamp` on `(room_id, timestamp)` optimizes ordered room history queries (`findByRoomIdOrderByTimestampAsc`).

---

## API & Messaging Contract

### REST Endpoints (`@RestController`)

| Method | Endpoint | Query / Path Params | Description | Response |
| --- | --- | --- | --- | --- |
| `GET` | `/history` | `roomId` (default: `"general"`) | Fetches chronological message history for a room | `200 OK` — `List<ChatMessage>` |
| `DELETE` | `/history` | `roomId` (default: `"general"`) | Clears all persisted messages for a room | `200 OK` — count of deleted rows (`Long`) |
| `DELETE` | `/messages/{id}` | `id` (`Long`) | Deletes a single message by primary key | `204 No Content` or `404 Not Found` |

### WebSocket / STOMP Endpoints

* **Handshake URL:** `/chat-socket` (SockJS enabled, `setAllowedOriginPatterns("*")`)
* **Application Prefix:** `/app`
* **Broker Topic Prefix:** `/topic`

| Client Sends To | Server Handler | Behavior | Broadcasts To |
| --- | --- | --- | --- |
| `/app/chat/{roomId}/send` | `ChatController.sendMessage` | Normalizes `roomId`, sets `type = CHAT`, persists via `ChatService` | `/topic/room/{roomId}` |
| `/app/chat/{roomId}/addUser` | `ChatController.addUser` | Normalizes `roomId`, stores `username` & `roomId` in WebSocket session attributes, sets `type = JOIN`, persists | `/topic/room/{roomId}` |
| *(Disconnect)* | `WebSocketEventListener` | Reads `username` & `roomId` from session attributes on `SessionDisconnectEvent`, creates `type = LEAVE` | `/topic/room/{roomId}` |

---

## Frontend Behavior (`index.html`)

* **Tab-isolated identities:** Uses `sessionStorage` so multiple tabs on the same browser can test distinct users simultaneously.
* **Room persistence:** Saves joined custom rooms in `localStorage` (`t2m_rooms`). Default startup room is `#general` (hardcoded `#backend` and `#random` presets removed).
* **Safe rendering:** Uses `textContent` for message bodies to prevent XSS.

---

## Local Setup & Running

1. **Database:** Ensure MySQL 8 is running locally on port `3306`. The JDBC URL uses `createDatabaseIfNotExist=true` for the `talk2me` schema.
2. **Build & Run:**
```bash
mvn clean spring-boot:run

```


3. **Open:** Navigate to `http://localhost:8080` in two separate browser tabs to test real-time messaging, room switching, and persistence across reloads.

---

## Known v1 Limitations (Planned for v2)

* **No authentication or ownership checks:** Anyone can send as any name or delete any message/history.
* **Unbounded history reads:** `GET /history` returns all rows for a room (no cursor pagination yet).
* **Single-JVM presence:** `ActiveUserManager` and the simple STOMP broker run in-memory and do not sync across multiple app instances.
* **Hardcoded local config:** Database credentials need to be externalized to environment variables (`${DB_PASSWORD}`) before deployment.
* **Noisy persistence:** `JOIN` events are currently saved to `chat_message` alongside `CHAT` messages; `LEAVE` and room-clear events are not yet synced identically across all tabs.

```

