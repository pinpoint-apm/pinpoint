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
package com.navercorp.pinpoint.it.plugin.aws.sdk.s3;

import com.navercorp.pinpoint.bootstrap.plugin.test.Expectations;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.it.plugin.utils.AgentPath;
import com.navercorp.pinpoint.it.plugin.utils.PluginITConstants;
import com.navercorp.pinpoint.test.plugin.api.Dependency;
import com.navercorp.pinpoint.test.plugin.api.ImportPlugin;
import com.navercorp.pinpoint.test.plugin.api.JvmVersion;
import com.navercorp.pinpoint.test.plugin.api.PinpointAgent;
import com.navercorp.pinpoint.test.plugin.api.PluginForkedTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

import java.lang.reflect.Method;

/**
 * The synchronous client with the URLConnection HTTP client.
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@JvmVersion(8)
@Dependency({"software.amazon.awssdk:s3:[2.59.1]", "software.amazon.awssdk:url-connection-client:2.59.1", PluginITConstants.VERSION})
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-aws-sdk-s3-plugin", "com.navercorp.pinpoint:pinpoint-jdk-http-plugin"})
public class S3ClientUrlConnectionIT {

    private static FakeS3Server server;
    private static S3Client client;

    @BeforeAll
    public static void beforeClass() throws Exception {
        server = new FakeS3Server();
        server.start();
        client = S3TestClients.syncBuilder(server).httpClient(UrlConnectionHttpClient.create()).build();
    }

    @AfterAll
    public static void afterClass() {
        if (client != null) {
            client.close();
        }
        if (server != null) {
            server.stop();
        }
    }

    @Test
    public void headBucket() throws Exception {
        final HeadBucketRequest request = HeadBucketRequest.builder().bucket(FakeS3Server.BUCKET).build();
        client.headBucket(request);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        S3TraceVerifier.verifySync(verifier, server, request, null);

        final String url = server.getUrl() + "/" + FakeS3Server.BUCKET;
        final Method connect = Class.forName("sun.net.www.protocol.http.HttpURLConnection").getMethod("connect");
        verifier.verifyDiscreteTrace(Expectations.event("JDK_HTTPURLCONNECTOR_INTERNAL", connect, null, null, server.getHostAndPort(),
                Expectations.annotation("http.internal.display", url), Expectations.annotation("http.url", url)));
    }
}
