/*
 * Copyright 2026 NAVER Corp.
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

import org.apache.pinot.client.Connection;
import org.apache.pinot.client.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;

import java.io.IOException;

@SpringBootApplication
public class PinotPluginTestStarter {

    public static void main(String[] args) {
        SpringApplication.run(PinotPluginTestStarter.class, args);
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    public FakePinotBroker fakePinotBroker(@Value("${pinot.fake-broker.port}") int port) throws IOException {
        return new FakePinotBroker(port);
    }

    // java client with a fixed broker list: no controller, no zookeeper
    @Bean(destroyMethod = "close")
    @DependsOn("fakePinotBroker")
    public Connection pinotConnection(@Value("${pinot.fake-broker.port}") int port) {
        return ConnectionFactory.fromHostList("localhost:" + port);
    }
}
