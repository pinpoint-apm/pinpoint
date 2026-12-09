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
import software.amazon.awssdk.core.SdkRequest;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.client.handler.ClientExecutionParams;
import software.amazon.awssdk.core.http.ExecutionContext;
import software.amazon.awssdk.core.http.HttpResponseHandler;
import software.amazon.awssdk.core.internal.handler.BaseAsyncClientHandler;
import software.amazon.awssdk.core.internal.handler.BaseSyncClientHandler;
import software.amazon.awssdk.core.internal.http.RequestExecutionContext;
import software.amazon.awssdk.core.internal.http.TransformingAsyncResponseHandler;
import software.amazon.awssdk.core.internal.http.pipeline.stages.utils.ExceptionReportingUtils;
import software.amazon.awssdk.http.SdkHttpFullRequest;

import java.lang.reflect.Method;

final class S3TraceVerifier {
    private static final String DESTINATION_ID = "S3";

    private S3TraceVerifier() {
    }

    static void verifySync(PluginTestVerifier verifier, FakeS3Server server, SdkRequest request, Exception exception) throws Exception {
        final Method doExecute = BaseSyncClientHandler.class.getDeclaredMethod("doExecute", ClientExecutionParams.class, ExecutionContext.class, HttpResponseHandler.class);
        final Method invoke = findInvoke(BaseSyncClientHandler.class);
        verify(verifier, server, request, exception, doExecute, invoke);
    }

    static void verifyAsync(PluginTestVerifier verifier, FakeS3Server server, SdkRequest request) throws Exception {
        final Method doExecute = BaseAsyncClientHandler.class.getDeclaredMethod("doExecute", ClientExecutionParams.class, ExecutionContext.class, TransformingAsyncResponseHandler.class);
        final Method invoke = findInvoke(BaseAsyncClientHandler.class);
        // The asynchronous invoke() returns a future. The failure is not recorded on it.
        verify(verifier, server, request, null, doExecute, invoke);
    }

    // The failure of an asynchronous call is recorded when the SDK reports it
    static void verifyAsyncFailure(PluginTestVerifier verifier) throws Exception {
        final Method reportFailure = ExceptionReportingUtils.class.getDeclaredMethod("reportFailureToInterceptors", RequestExecutionContext.class, Throwable.class);
        // The SDK appends to the message of the exception afterwards, so only the exception annotation is checked
        verifier.verifyDiscreteTrace(Expectations.event("AWS_SDK_S3_INTERNAL", reportFailure, Expectations.notNull("")));
    }

    private static void verify(PluginTestVerifier verifier, FakeS3Server server, SdkRequest request, Exception exception, Method doExecute, Method invoke) {
        if (exception == null) {
            verifier.verifyDiscreteTrace(Expectations.event("AWS_SDK_S3_INTERNAL", doExecute, Expectations.annotation("http.internal.display", request.toString())));
            verifier.verifyDiscreteTrace(Expectations.event("AWS_SDK_S3", invoke, null, server.getHostAndPort(), DESTINATION_ID,
                    Expectations.annotation("http.url", server.getUrl())));
        } else {
            verifier.verifyDiscreteTrace(Expectations.event("AWS_SDK_S3_INTERNAL", doExecute, exception, Expectations.annotation("http.internal.display", request.toString()), Expectations.notNull("")));
            // The failure is counted on the S3 node of the server map
            verifier.verifyDiscreteTrace(Expectations.event("AWS_SDK_S3", invoke, exception, null, server.getHostAndPort(), DESTINATION_ID,
                    Expectations.notNull(""), Expectations.annotation("http.url", server.getUrl())));
        }
    }

    // The first parameter, SdkClientConfiguration, was added in 2.21.0.
    private static Method findInvoke(Class<?> clazz) throws NoSuchMethodException {
        for (Method method : clazz.getDeclaredMethods()) {
            if (method.getName().equals("invoke")) {
                return method;
            }
        }
        throw new NoSuchMethodException(clazz.getName() + ".invoke");
    }
}
