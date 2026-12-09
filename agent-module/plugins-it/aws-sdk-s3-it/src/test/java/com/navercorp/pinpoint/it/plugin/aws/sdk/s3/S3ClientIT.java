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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.lang.reflect.Method;

/**
 * The synchronous client with the HTTP client that the SDK version selects by default:
 * Apache HttpClient 4 or Apache HttpClient 5.
 * The S3 destination is recorded on invoke(), and the HTTP event stays in the call tree as an INTERNAL type.
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@JvmVersion(8)
@Dependency({"software.amazon.awssdk:s3:[2.20.162],[2.30.28],[2.41.22],[2.59.1]", PluginITConstants.VERSION})
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-aws-sdk-s3-plugin", "com.navercorp.pinpoint:pinpoint-httpclient4-plugin", "com.navercorp.pinpoint:pinpoint-httpclient5-plugin"})
public class S3ClientIT {

    private static FakeS3Server server;
    private static S3Client client;

    @BeforeAll
    public static void beforeClass() throws Exception {
        server = new FakeS3Server();
        server.start();
        client = S3TestClients.syncBuilder(server).build();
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
        verifyHttpClient(verifier, FakeS3Server.BUCKET);
    }

    @Test
    public void headBucketNotFound() throws Exception {
        final HeadBucketRequest request = HeadBucketRequest.builder().bucket(FakeS3Server.MISSING_BUCKET).build();
        S3Exception exception = null;
        try {
            client.headBucket(request);
        } catch (S3Exception e) {
            exception = e;
        }
        Assertions.assertNotNull(exception);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        S3TraceVerifier.verifySync(verifier, server, request, exception);
        verifyHttpClient(verifier, FakeS3Server.MISSING_BUCKET);
    }

    private void verifyHttpClient(PluginTestVerifier verifier, String bucket) throws Exception {
        // The Apache HttpClient plugins record the request line URI
        final String url = "/" + bucket;
        // An HTTP_CLIENT type inside the S3 event would add the endpoint to the server map twice
        if (isApache5()) {
            final Class<?> clazz = Class.forName("org.apache.hc.client5.http.impl.classic.InternalHttpClient");
            final Method doExecute = clazz.getDeclaredMethod("doExecute", Class.forName("org.apache.hc.core5.http.HttpHost"),
                    Class.forName("org.apache.hc.core5.http.ClassicHttpRequest"), Class.forName("org.apache.hc.core5.http.protocol.HttpContext"));
            verifier.verifyDiscreteTrace(Expectations.event("HTTP_CLIENT_5_INTERNAL", doExecute, null, null, server.getHostAndPort(),
                    Expectations.annotation("http.internal.display", url), Expectations.annotation("http.url", url),
                    Expectations.annotation("http.status.code", Expectations.anyAnnotationValue())));
        } else {
            final Class<?> clazz = Class.forName("org.apache.http.protocol.HttpRequestExecutor");
            final Method execute = clazz.getMethod("execute", Class.forName("org.apache.http.HttpRequest"),
                    Class.forName("org.apache.http.HttpClientConnection"), Class.forName("org.apache.http.protocol.HttpContext"));
            verifier.verifyDiscreteTrace(Expectations.event("HTTP_CLIENT_4_INTERNAL", execute, null, null, server.getHostAndPort(),
                    Expectations.annotation("http.internal.display", url), Expectations.annotation("http.url", url),
                    Expectations.annotation("http.status.code", Expectations.anyAnnotationValue()), Expectations.annotation("http.io", Expectations.anyAnnotationValue())));
        }
    }

    private boolean isApache5() {
        try {
            Class.forName("software.amazon.awssdk.http.apache5.Apache5HttpClient");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
