package com.pinpoint.test.plugin;

import io.r2dbc.postgresql.PostgresqlConnectionConfiguration;
import io.r2dbc.postgresql.PostgresqlConnectionFactory;
import io.r2dbc.spi.ConnectionFactory;
import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Qualifier("postgresql")
public class PostgresqlR2dbcDatabase implements R2dbcDatabase {
    private PostgresqlConnectionFactory connectionFactory;

    @Value("${r2dbc.postgresql.host}")
    private String host;
    @Value("${r2dbc.postgresql.port}")
    private int port;

    public PostgresqlR2dbcDatabase() {
    }

    @PostConstruct
    public void init() throws Exception {
        connectionFactory = new PostgresqlConnectionFactory(PostgresqlConnectionConfiguration.builder()
                .host(host).port(port).database("test").username("test").password("test").connectTimeout(Duration.ofSeconds(5 * 60)).build());
    }

    @PreDestroy
    public void destroy() {
    }

    @Override
    public ConnectionFactory getConnectionFactory() {
        return this.connectionFactory;
    }
}
