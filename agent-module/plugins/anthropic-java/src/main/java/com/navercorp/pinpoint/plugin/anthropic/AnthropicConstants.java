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

package com.navercorp.pinpoint.plugin.anthropic;

import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.trace.AnnotationKeyProvider;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.trace.ServiceTypeProvider;

public final class AnthropicConstants {
    private AnthropicConstants() {
    }

    /** The request itself: terminal node in the server map, keyed by the base URL host. */
    public static final ServiceType ANTHROPIC = ServiceTypeProvider.getByName("ANTHROPIC");
    /**
     * Events recorded later through an AsyncContext (stream end, async future), and the HTTP send of an async call
     * on the SDK's own thread.
     */
    public static final ServiceType ANTHROPIC_INTERNAL = ServiceTypeProvider.getByName("ANTHROPIC_INTERNAL");

    /**
     * The scope of an async create: the RequestOptions it builds carry the call's AsyncContext to the SDK's HTTP
     * send, which runs on another thread.
     */
    public static final String ASYNC_CALL_SCOPE = "ANTHROPIC_ASYNC_CALL_SCOPE";

    // The gen_ai.* keys are the commons AnnotationKey.GEN_AI_*, shared with the other LLM SDK plugins: the
    // OpenTelemetry GenAI semantic conventions, and the values every LLM plugin records that the conventions lack
    // (gen_ai.status, gen_ai.request.params). Anthropic-specific values use an anthropic.* namespace (this plugin's
    // type-provider.yml).
    /** Number of tool_use content blocks: tool calls the application is asked to run. */
    public static final AnnotationKey RESPONSE_TOOL_USE = AnnotationKeyProvider.getByCode(430);
    public static final AnnotationKey STREAM_EVENTS = AnnotationKeyProvider.getByCode(431);

    /** gen_ai.provider.name and gen_ai.operation.name of every call. */
    public static final String GEN_AI_PROVIDER = "anthropic";
    public static final String GEN_AI_OPERATION_CHAT = "chat";

    public static final String STATUS_COMPLETED = "completed";
    /** The stream ended, or the caller closed it, before message_delta brought the stop reason. */
    public static final String STATUS_CLOSED = "closed";
    public static final String STATUS_ERROR = "error";
}
