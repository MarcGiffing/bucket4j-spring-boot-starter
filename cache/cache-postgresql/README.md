# PostgreSQL cache

The `cache-postgresql` module stores rate-limit buckets in PostgreSQL for synchronous Servlet and method-based rate limiting. Applications sharing the database can share bucket state.

## Dependencies

Add a feature module and the PostgreSQL cache module, using the same project version for both:

```xml
<dependency>
    <groupId>com.giffing.bucket4j.spring.boot.starter</groupId>
    <artifactId>starter-servlet</artifactId>
    <version>${bucket4j-spring-boot-starter.version}</version>
</dependency>
<dependency>
    <groupId>com.giffing.bucket4j.spring.boot.starter</groupId>
    <artifactId>cache-postgresql</artifactId>
    <version>${bucket4j-spring-boot-starter.version}</version>
</dependency>
```

Define `bucket4j-spring-boot-starter.version` in your Maven properties. The application also needs Spring MVC, a Jakarta Bean Validation implementation, and a configured JDBC `DataSource` (for example, via `spring-boot-starter-webmvc`, `spring-boot-starter-validation`, and `spring-boot-starter-jdbc`). The cache module includes the PostgreSQL driver and Bucket4j PostgreSQL dependency.

## Database setup

Create the table before starting the application:

```sql
CREATE TABLE IF NOT EXISTS bucket (
    id VARCHAR(255) PRIMARY KEY,
    state BYTEA,
    expires_at BIGINT,
    explicit_lock BIGINT
);
```

Choose an `id` length large enough for the resulting bucket keys, including the filter URL prefix. The primary key already creates an index. Cache names do not select separate PostgreSQL tables.

## Configuration

Configure the `DataSource` and a Servlet filter for an existing `/hello` endpoint:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/mydb
spring.datasource.username=${DB_USER}
spring.datasource.password=${DB_PASSWORD}

bucket4j.enabled=true
bucket4j.cache-provider=postgresql
bucket4j.filters[0].cache-name=buckets
bucket4j.filters[0].url=^/hello.*
bucket4j.filters[0].rate-limits[0].cache-key=getRemoteAddr()
bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=5
bucket4j.filters[0].rate-limits[0].bandwidths[0].time=10
bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=seconds
bucket4j.filters[0].rate-limits[0].bandwidths[0].refill-speed=interval
```

This allows five requests per IP address every ten seconds; subsequent requests receive HTTP 429 until tokens are refilled. See the [PostgreSQL example](../../examples/postgresql) and the [main README](../../README.adoc) for other configurations.

## Expired buckets

PostgreSQL does not remove expired rows automatically. Configure an expiration strategy and enable the cleanup job:

```properties
bucket4j.proxy.expiration.strategy=refill-up-to-max
bucket4j.proxy.expiration.duration=10m
bucket4j.expired-entries-cleanup.enabled=true
bucket4j.expired-entries-cleanup.cron=0 0 * * * *
```

The PostgreSQL module stores bucket state, but does not provide a filter configuration cache manager. Dynamic filter configuration caching requires a separate compatible `CacheManager` bean.
