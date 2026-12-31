### v3.0.0
- JWT authentication with `JwtAuthenticationFilter` and consistent `401`/`403` JSON error handling
- Private-room history ACLs: membership required for `GET /history` and host privileges required for `DELETE /history`
- Environment-based configuration for database credentials (`DB_USERNAME`, `DB_PASSWORD`) and JWT signing secrets
