# Bucket4j MariaDB Cache

The `cache-mariadb` module provides synchronous distributed rate limiting with MariaDB.

Set `bucket4j.cache-provider=mariadb` and configure a Spring `DataSource`. The JDBC table can use:

```sql
CREATE TABLE IF NOT EXISTS bucket (
    id VARCHAR(255) PRIMARY KEY,
    state BLOB,
    expires_at BIGINT,
    explicit_lock BIGINT
);
```
