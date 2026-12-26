### v2.0.0
- Multi-instance private rooms (`room_key` isolation + `created_by` host FKs)
- Two-factor private entry via `/api/rooms/enter-private` and join-code rotation
- `room_members` tracking with `409 Conflict` host-departure guards
- Persistent `JOIN`/`LEAVE` events broadcast to `/topic/room/{roomKey}`
- Read-cursor/unread sync, stale-state cleanup, scoped search, and modular static frontend (`index.html`, `css/`, `js/`)
