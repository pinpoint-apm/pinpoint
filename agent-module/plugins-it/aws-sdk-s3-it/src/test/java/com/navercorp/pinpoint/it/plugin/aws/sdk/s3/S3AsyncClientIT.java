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
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.util.concurrent.ExecutionException;

/**
 * The asynchronous client with the Netty HTTP client, which the SDK selects by default.
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@JvmVersion(8)
@Dependency({"software.amazon.awssdk:s3:[2.20.162],[2.30.28],[2.41.22],[2.59.1]", PluginITConstants.VERSION})
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-aws-sdk-s3-plugin"})
public class S3AsyncClientIT {

    private static FakeS3Server server;
    private static S3AsyncClient client;

    @BeforeAll
    public static void beforeClass() throws Exception {
        server = new FakeS3Server();
        server.start();
        client = S3TestClients.asyncBuilder(server).build();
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
        client.headBucket(request).get();

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        S3TraceVerifier.verifyAsync(verifier, server, request);
    }

    @Test
    public void headBucketNotFound() throws Exception {
        final HeadBucketRequest request = HeadBucketRequest.builder().bucket(FakeS3Server.MISSING_BUCKET).build();
        Throwable exception = null;
        try {
            client.headBucket(request).get();
        } catch (ExecutionException e) {
            exception = e.getCause();
        }
        Assertions.assertInstanceOf(S3Exception.class, exception);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        S3TraceVerifier.verifyAsync(verifier, server, request);
        S3TraceVerifier.verifyAsyncFailure(verifier);
    }
}
