/*
 * Copyright 2022 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.pinpoint.test.plugin;

import io.asyncer.r2dbc.mysql.MySqlConnectionConfiguration;
import io.asyncer.r2dbc.mysql.MySqlConnectionFactory;
import io.asyncer.r2dbc.mysql.constant.SslMode;
import io.r2dbc.spi.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class MysqlR2dbcDatabase implements R2dbcDatabase {
    private ConnectionFactory connectionFactory;

    public MysqlR2dbcDatabase(@Value("${r2dbc.mysql.host}") String host, @Value("${r2dbc.mysql.port}") int port) {
        System.out.println("INIT");
        MySqlConnectionConfiguration connectionConfiguration = MySqlConnectionConfiguration.builder()
                .host(host)
                .port(port)
                .database("test")
                .user("root")
                .password("")
                .connectTimeout(Duration.ofSeconds(5 * 60))
                .sslMode(SslMode.DISABLED)
                .build();
        connectionFactory = MySqlConnectionFactory.from(connectionConfiguration);

        R2dbcEntityTemplate template = new R2dbcEntityTemplate(connectionFactory);
        DatabaseClient databaseClient = template.getDatabaseClient();
        databaseClient.sql("CREATE TABLE IF NOT EXISTS persons (first_name VARCHAR(255), last_name VARCHAR(255), age INTEGER)")
                .fetch()
                .rowsUpdated()
                .subscribe(data -> System.out.println("create=" + data), error -> System.out.println("error=" + error));
    }

    @Override
    public ConnectionFactory getConnectionFactory() {
        return this.connectionFactory;
    }
}
