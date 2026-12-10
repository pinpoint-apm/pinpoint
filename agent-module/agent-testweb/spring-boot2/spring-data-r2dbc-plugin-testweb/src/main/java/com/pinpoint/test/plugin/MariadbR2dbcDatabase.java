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

import io.r2dbc.spi.ConnectionFactory;
import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import org.mariadb.r2dbc.MariadbConnectionConfiguration;
import org.mariadb.r2dbc.MariadbConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@Qualifier("mariadb")
public class MariadbR2dbcDatabase implements R2dbcDatabase {

    private MariadbConnectionFactory connectionFactory;

    @Value("${r2dbc.mariadb.host}")
    private String host;
    @Value("${r2dbc.mariadb.port}")
    private int port;

    @PostConstruct
    public void init() throws Exception {
        MariadbConnectionConfiguration.Builder builder = MariadbConnectionConfiguration.builder();
        MariadbConnectionConfiguration connectionConfiguration = builder.host(host)
                .port(port)
                .username("root")
                .password("")
                .database("test")
                .build();
        connectionFactory = new MariadbConnectionFactory(connectionConfiguration);
    }

    @PreDestroy
    public void destroy() {
    }

    @Override
    public ConnectionFactory getConnectionFactory() {
        return this.connectionFactory;
    }
}
