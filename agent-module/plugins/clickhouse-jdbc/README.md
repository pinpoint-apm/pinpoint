## ClickHouse JDBC Driver
* Since: Pinpoint 4.1.0
* See: https://clickhouse.com/
* Range: com.clickhouse/clickhouse-jdbc [0.4.0, 0.11]

### Pinpoint Configuration
pinpoint.config

#### JDBC options.
~~~
# Profile ClickHouse
profiler.jdbc.clickhouse=true
# Allow profiling of setautocommit.
profiler.jdbc.clickhouse.setautocommit=false
# Allow profiling of commit.
profiler.jdbc.clickhouse.commit=false
# Allow profiling of rollback.
profiler.jdbc.clickhouse.rollback=false
# Trace bindvalues for ClickHouse PreparedStatements (overrides profiler.jdbc.tracesqlbindvalue)
#profiler.jdbc.clickhouse.tracesqlbindvalue=true
~~~

### Trace
* `com.clickhouse.jdbc.ClickHouseDriver` and `com.clickhouse.jdbc.ClickHouseDataSource` are traced, for both the V1 (0.4.0 ~ 0.7.x) and the V2 (0.8.0 or later) implementation.
* A batch (`executeBatch()`, `executeLargeBatch()`) is recorded as one event. The event of a `PreparedStatement` has the SQL without the bind values, the event of a `Statement` has no SQL.
* The driver calls the server over HTTP. The event of the HTTP client plugin (httpclient5, `HttpURLConnection`) stays in the call tree, but the call is counted only on the ClickHouse node of the server map.
* The JDBC URL is parsed as `jdbc:(ch|clickhouse)[:protocol]://endpoint[,endpoint][/database][?parameters][#tags]`.

### Limitations
* The legacy driver (`ru.yandex.clickhouse`, 0.3.x or earlier) is not traced.
* The driver of 0.4.0 ~ 0.7.x with `http_connection_provider=HTTP_CLIENT` (the HTTP client of the JDK) sends the request on another thread. The call is also counted on the HTTP node of the server map.
* The driver of 0.8.0 ~ 0.8.5 does not implement `executeLargeUpdate()`.
