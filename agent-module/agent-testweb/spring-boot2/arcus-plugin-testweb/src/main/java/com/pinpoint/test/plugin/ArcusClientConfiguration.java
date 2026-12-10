/*
 * Copyright 2024 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.pinpoint.test.plugin;

import net.spy.memcached.ArcusClient;
import net.spy.memcached.ConnectionFactoryBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration
public class ArcusClientConfiguration {

    @Value("${arcus.admin-address}")
    private String adminAddress;

    @Value("${arcus.service-code}")
    private String serviceCode;

    // Created on the first request so that the testweb starts without an Arcus cluster
    @Lazy
    @Bean
    public ArcusClient arcusClient() {
        System.setProperty("net.spy.log.LoggerImpl", "net.spy.memcached.compat.log.Log4JLogger");
        System.setProperty("net.sf.ehcache.skipUpdateCheck", "true");

        ConnectionFactoryBuilder builder = new ConnectionFactoryBuilder();
        builder.setFrontCacheExpireTime(10000);
        builder.setMaxFrontCacheElements(100);
        return ArcusClient.createArcusClient(adminAddress, serviceCode, builder);
    }
}
