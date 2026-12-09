/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.aws.sdk.s3.interceptor;

import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventBlockSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.plugin.request.ClientDatabaseRequestAdaptor;
import com.navercorp.pinpoint.bootstrap.plugin.request.ClientDatabaseRequestRecorder;
import com.navercorp.pinpoint.bootstrap.plugin.request.ClientDatabaseRequestWrapper;
import com.navercorp.pinpoint.bootstrap.plugin.request.ClientDatabaseRequestWrapperAdaptor;
import com.navercorp.pinpoint.bootstrap.util.InterceptorUtils;
import com.navercorp.pinpoint.common.plugin.util.HostAndPort;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.AwsSdkS3Constants;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.AwsSdkS3PluginConfig;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.S3ExecutionAttributeUtils;

import java.net.URI;

/**
 * Records the S3 destination on invoke(), which runs the whole request pipeline: signing, retries, the HTTP call and
 * the response handling. The asynchronous handler returns a future, so only the call time is recorded for it.
 */
public class BaseClientHandlerInvokeInterceptor extends SpanEventBlockSimpleAroundInterceptorForPlugin {
    private final ClientDatabaseRequestRecorder<ClientDatabaseRequestWrapper> clientRequestRecorder;
    private final boolean markError;

    public BaseClientHandlerInvokeInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);

        final ClientDatabaseRequestAdaptor<ClientDatabaseRequestWrapper> clientRequestAdaptor = ClientDatabaseRequestWrapperAdaptor.INSTANCE;
        this.clientRequestRecorder = new ClientDatabaseRequestRecorder<>(clientRequestAdaptor);
        this.markError = AwsSdkS3PluginConfig.isMarkError(traceContext.getProfilerConfig());
    }

    @Override
    public boolean checkBeforeTraceBlockBegin(Trace trace, Object target, Object[] args) {
        return S3ExecutionAttributeUtils.isS3(S3ExecutionAttributeUtils.getExecutionAttributes(args));
    }

    @Override
    public void doInBeforeTrace(SpanEventRecorder recorder, Object target, Object[] args) throws Exception {
        recorder.recordServiceType(AwsSdkS3Constants.AWS_SDK_S3);
    }

    @Override
    public void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) throws Exception {
        recorder.recordApi(methodDescriptor);
        recorder.recordException(markError, throwable);

        final URI uri = S3ExecutionAttributeUtils.getClientEndpoint(S3ExecutionAttributeUtils.getExecutionAttributes(args));
        if (uri == null) {
            return;
        }

        final ClientDatabaseRequestWrapper clientRequest = new S3ClientDatabaseRequestWrapper(uri);
        this.clientRequestRecorder.record(recorder, clientRequest);
        final String url = getUrl(uri);
        if (url != null) {
            final String httpUrl = InterceptorUtils.getHttpUrl(url, Boolean.FALSE);
            recorder.recordAttribute(AnnotationKey.HTTP_URL, httpUrl);
        }
    }

    String getUrl(URI uri) {
        if (uri.isAbsolute()) {
            return uri.toString();
        }
        return HostAndPort.toHostAndPortString(uri.getHost(), uri.getPort());
    }
}
