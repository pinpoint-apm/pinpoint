/*
 * Copyright 2026 NAVER Corp.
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
package com.navercorp.pinpoint.it.plugin.openai;

import com.navercorp.pinpoint.bootstrap.plugin.test.ExpectedTrace;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.it.plugin.utils.AgentPath;
import com.navercorp.pinpoint.it.plugin.utils.PluginITConstants;
import com.navercorp.pinpoint.test.plugin.api.Dependency;
import com.navercorp.pinpoint.test.plugin.api.ImportPlugin;
import com.navercorp.pinpoint.test.plugin.api.PinpointAgent;
import com.navercorp.pinpoint.test.plugin.api.PluginForkedTest;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.annotation;
import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.event;

/**
 * The SDK sends a call with OkHttp. With both plugins the HTTP request stays in the call tree, but it is not a server
 * map link (OK_HTTP_CLIENT_INTERNAL): the OPENAI event already links the endpoint. The request of an async call is
 * sent on an OkHttp dispatcher thread.
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-openai-java-plugin", "com.navercorp.pinpoint:pinpoint-okhttp-plugin"})
@Dependency({"com.openai:openai-java:[4.114.0]", PluginITConstants.VERSION})
public class OpenAiJavaWithOkHttpIT {

    private static MockOpenAiServer server;
    private OpenAIClient client;

    @BeforeAll
    public static void beforeAll() throws Exception {
        server = MockOpenAiServer.start();
    }

    @AfterAll
    public static void afterAll() {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    public void newClient() {
        client = OpenAIOkHttpClient.builder()
                .baseUrl(server.baseUrl())
                .apiKey("it-test-key")
                .maxRetries(0)
                .build();
    }

    @AfterEach
    public void closeClient() {
        client.close();
    }

    @Test
    public void create() throws Exception {
        client.chat().completions().create(params());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyDiscreteTrace(httpRequest());
    }

    @Test
    public void createAsync() throws Exception {
        client.async().chat().completions().create(params()).get(10, TimeUnit.SECONDS);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        // the dispatcher thread sends its events when it ends the call, after the future completes
        verifier.awaitTrace(httpRequest(), 20, 5000);
        verifier.printCache();
        verifier.verifyDiscreteTrace(httpRequest());
    }

    private static ChatCompletionCreateParams params() {
        return ChatCompletionCreateParams.builder()
                .model("gpt-4o-mini")
                .addUserMessage("Hello")
                .build();
    }

    private static ExpectedTrace httpRequest() throws Exception {
        // OK_HTTP_CLIENT would add the endpoint to the server map again, as an UNKNOWN node beside the OPENAI node
        return event("OK_HTTP_CLIENT_INTERNAL",
                Class.forName("okhttp3.internal.http.BridgeInterceptor").getDeclaredMethod("intercept", Class.forName("okhttp3.Interceptor$Chain")),
                null, null, server.hostAndPort(),
                annotation("http.url", server.baseUrl() + "/chat/completions"),
                annotation("http.status.code", 200));
    }
}
