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
package com.navercorp.pinpoint.plugin.aws.sdk.s3;

import software.amazon.awssdk.core.http.ExecutionContext;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.SdkExecutionAttribute;

import java.net.URI;

public final class S3ExecutionAttributeUtils {
    private static final String S3_SERVICE_NAME = "S3";

    private S3ExecutionAttributeUtils() {
    }

    // The handler and the request pipeline are shared by all AWS services.
    public static boolean isS3(ExecutionAttributes executionAttributes) {
        if (executionAttributes == null) {
            return false;
        }
        final String serviceName = executionAttributes.getAttribute(SdkExecutionAttribute.SERVICE_NAME);
        return S3_SERVICE_NAME.equals(serviceName);
    }

    public static ExecutionAttributes getExecutionAttributes(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            if (arg instanceof ExecutionContext) {
                return ((ExecutionContext) arg).executionAttributes();
            }
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    public static URI getClientEndpoint(ExecutionAttributes executionAttributes) {
        if (executionAttributes == null) {
            return null;
        }
        return executionAttributes.getAttribute(SdkExecutionAttribute.CLIENT_ENDPOINT);
    }
}
