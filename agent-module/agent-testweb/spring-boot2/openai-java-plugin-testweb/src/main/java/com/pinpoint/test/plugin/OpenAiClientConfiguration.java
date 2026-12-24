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

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Two OpenAI clients: one for an OpenAI base URL, one for an Azure OpenAI resource URL with response validation.
 * <p>
 * With {@code testweb.openai.mock=true} (the default) both send every request to the embedded {@link MockOpenAiServer}
 * through an HTTP proxy: no API key is needed and nothing leaves the machine, while the base URL hosts still show up
 * as the OpenAI destinations in Pinpoint.
 */
@Configuration
public class OpenAiClientConfiguration {

    @Bean(destroyMethod = "close")
    public MockOpenAiServer mockOpenAiServer() throws IOException {
        return MockOpenAiServer.start();
    }

    @Bean(destroyMethod = "close")
    public OpenAIClient openAiClient(MockOpenAiServer server,
                                     @Value("${testweb.openai.mock:true}") boolean mock,
                                     @Value("${testweb.openai.base-url}") String baseUrl,
                                     @Value("${testweb.openai.api-key}") String apiKey) {
        return builder(server, mock, baseUrl, apiKey).build();
    }

    @Bean(destroyMethod = "close")
    public OpenAIClient azureOpenAiClient(MockOpenAiServer server,
                                          @Value("${testweb.openai.mock:true}") boolean mock,
                                          @Value("${testweb.openai.azure-base-url}") String baseUrl,
                                          @Value("${testweb.openai.api-key}") String apiKey) {
        return builder(server, mock, baseUrl, apiKey).responseValidation(true).build();
    }

    /**
     * A client of the base URL. With {@code mock}, every request goes to the mock server through its proxy.
     */
    private static OpenAIOkHttpClient.Builder builder(MockOpenAiServer server, boolean mock, String baseUrl, String apiKey) {
        final OpenAIOkHttpClient.Builder builder = OpenAIOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .maxRetries(0);
        if (mock) {
            builder.proxy(server.proxy());
        }
        return builder;
    }
}
