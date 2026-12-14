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

package com.navercorp.pinpoint.plugin.openai;

import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;

import java.net.URI;

/**
 * The request half of a chat completion that ends after its request event (a stream, an async future), recorded with
 * the rest of the call on the completion event: the request model, end point and destination of the request event, so
 * that the call reads from that one event.
 */
public final class OpenAiCall {
    /** null when unknown */
    private final String requestModel;
    /** the client's base URL, null when unknown */
    private final URI baseUri;
    private final boolean stream;

    OpenAiCall(String requestModel, URI baseUri, boolean stream) {
        this.requestModel = requestModel;
        this.baseUri = baseUri;
        this.stream = stream;
    }

    /**
     * @param status {@link OpenAiConstants#STATUS_COMPLETED} and the like
     * @param error  the exception that failed the call, or null
     */
    void record(SpanEventRecorder recorder, String status, Throwable error) {
        OpenAiAttributes.recordDestination(recorder, baseUri);
        OpenAiAttributes.recordCall(recorder, requestModel, stream, status, error);
    }

    @Override
    public String toString() {
        return "OpenAiCall{" +
                "requestModel='" + requestModel + '\'' +
                ", baseUri=" + baseUri +
                ", stream=" + stream +
                '}';
    }
}
