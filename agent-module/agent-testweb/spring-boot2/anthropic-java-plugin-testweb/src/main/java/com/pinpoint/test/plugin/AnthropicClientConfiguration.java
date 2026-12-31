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

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Two Anthropic clients: one for the Anthropic API base URL, one for an LLM gateway base URL with response validation.
 * <p>
 * With {@code testweb.anthropic.mock=true} (the default) both send every request to the embedded
 * {@link MockAnthropicServer} through an HTTP proxy: no API key is needed and nothing leaves the machine, while the
 * base URL hosts still show up as the Anthropic destinations in Pinpoint.
 */
@Configuration
public class AnthropicClientConfiguration {

    @Bean(destroyMethod = "close")
    public MockAnthropicServer mockAnthropicServer() throws IOException {
        return MockAnthropicServer.start();
    }

    @Bean(destroyMethod = "close")
    public AnthropicClient anthropicClient(MockAnthropicServer server,
                                           @Value("${testweb.anthropic.mock:true}") boolean mock,
                                           @Value("${testweb.anthropic.base-url}") String baseUrl,
                                           @Value("${testweb.anthropic.api-key}") String apiKey) {
        return builder(server, mock, baseUrl, apiKey).build();
    }

    @Bean(destroyMethod = "close")
    public AnthropicClient gatewayAnthropicClient(MockAnthropicServer server,
                                                  @Value("${testweb.anthropic.mock:true}") boolean mock,
                                                  @Value("${testweb.anthropic.gateway-base-url}") String baseUrl,
                                                  @Value("${testweb.anthropic.api-key}") String apiKey) {
        return builder(server, mock, baseUrl, apiKey).responseValidation(true).build();
    }

    /**
     * A client of the base URL. With {@code mock}, every request goes to the mock server through its proxy.
     */
    private static AnthropicOkHttpClient.Builder builder(MockAnthropicServer server, boolean mock, String baseUrl, String apiKey) {
        final AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .maxRetries(0);
        if (mock) {
            builder.proxy(server.proxy());
        }
        return builder;
    }
}
