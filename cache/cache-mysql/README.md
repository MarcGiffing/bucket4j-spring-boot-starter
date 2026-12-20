# Bucket4j MySQL Cache

The `cache-mysql` module provides synchronous distributed rate limiting with MySQL.

Set `bucket4j.cache-provider=mysql` and configure a Spring `DataSource`. The JDBC table can use:

```sql
CREATE TABLE IF NOT EXISTS bucket (
    id VARCHAR(255) PRIMARY KEY,
    state BLOB,
    expires_at BIGINT,
    explicit_lock BIGINT
);
```
