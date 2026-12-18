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

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.common.plugin.util.HostAndPort;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.util.ArrayArgumentUtils;
import com.openai.core.ClientOptions;
import com.openai.models.ChatModel;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionStreamOptions;
import com.openai.models.completions.CompletionUsage;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Extracts span attributes from openai-java model objects, and records them for the interceptors. A call is recorded
 * on the span event that completes it, which carries gen_ai.provider.name: the request event of a synchronous call, of
 * a call that throws or of a stream that is not observed, else the OPENAI_INTERNAL event recorded when the stream or
 * the async future ends.
 * <p>
 * openai-java accessors for required fields throw OpenAIInvalidDataException when the field is
 * missing, so every extraction is guarded: a broken field must never break the application call.
 * Message content (prompts, completions) is deliberately not captured.
 */
public final class OpenAiAttributes {
    private static final PluginLogger logger = PluginLogManager.getLogger(OpenAiAttributes.class);
    private static final int MAX_EXPECTED_CHOICES = 128;

    private OpenAiAttributes() {
    }

    private static ChatCompletionCreateParams params(Object[] args) {
        return ArrayArgumentUtils.getArgument(args, 0, ChatCompletionCreateParams.class);
    }

    /**
     * Records the end point ({@code host} or {@code host:port}) and the destination ({@code host}) of the client's base
     * URL, on the request event and on the event that completes the call alike.
     *
     * @param baseUri {@link #baseUri(Object)}, null when unknown
     */
    static void recordDestination(SpanEventRecorder recorder, URI baseUri) {
        if (baseUri == null) {
            return;
        }
        recorder.recordEndPoint(HostAndPort.toHostAndPortString(baseUri.getHost(), baseUri.getPort()));
        recorder.recordDestinationId(baseUri.getHost());
    }

    /**
     * @return the client's base URL, null when unknown or without a host
     */
    static URI baseUri(Object target) {
        if (!(target instanceof ClientOptionsGetter)) {
            return null;
        }
        try {
            final ClientOptions options = ((ClientOptionsGetter) target)._$PINPOINT$_getClientOptions();
            if (options == null) {
                return null;
            }
            final URI uri = URI.create(options.baseUrl());
            return uri.getHost() == null ? null : uri;
        } catch (Throwable th) {
            debug("baseUrl", th);
            return null;
        }
    }

    /**
     * Records the destination and the request on the request event of a call.
     */
    public static void recordRequest(SpanEventRecorder recorder, Object target, Object[] args, boolean stream) {
        recordDestination(recorder, baseUri(target));
        final ChatCompletionCreateParams params = params(args);
        if (params == null) {
            return;
        }
        final String model = requestModel(params);
        if (model != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_MODEL, model);
        }
        final String requestParams = requestParams(params, stream);
        if (requestParams != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_PARAMS, requestParams);
        }
    }

    private static String requestModel(ChatCompletionCreateParams params) {
        try {
            final ChatModel model = params.model();
            if (model == null) {
                return null;
            }
            try {
                return model.asString();
            } catch (Throwable ignore) {
                return String.valueOf(model);
            }
        } catch (Throwable th) {
            debug("requestModel", th);
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static String requestParams(ChatCompletionCreateParams params, boolean stream) {
        try {
            final StringBuilder sb = new StringBuilder(64);
            sb.append("stream=").append(stream);
            append(sb, "temperature", params.temperature());
            append(sb, "top_p", params.topP());
            final Optional<Long> maxCompletionTokens = params.maxCompletionTokens();
            if (maxCompletionTokens.isPresent()) {
                append(sb, "max_completion_tokens", maxCompletionTokens);
            } else {
                append(sb, "max_tokens", params.maxTokens());
            }
            append(sb, "n", params.n());
            final Optional<? extends List<?>> tools = params.tools();
            if (tools.isPresent()) {
                sb.append(", tools=").append(tools.get().size());
            }
            if (stream) {
                sb.append(", include_usage=").append(includeUsage(params));
            }
            return sb.toString();
        } catch (Throwable th) {
            debug("requestParams", th);
            return null;
        }
    }

    private static void append(StringBuilder sb, String name, Optional<?> value) {
        if (value != null && value.isPresent()) {
            sb.append(", ").append(name).append('=').append(value.get());
        }
    }

    private static boolean includeUsage(ChatCompletionCreateParams params) {
        if (params == null) {
            return false;
        }
        try {
            final Optional<ChatCompletionStreamOptions> options = params.streamOptions();
            if (!options.isPresent()) {
                return false;
            }
            final Optional<Boolean> includeUsage = options.get().includeUsage();
            return includeUsage.isPresent() && includeUsage.get();
        } catch (Throwable th) {
            debug("includeUsage", th);
            return false;
        }
    }

    private static int expectedChoices(ChatCompletionCreateParams params) {
        if (params == null) {
            return 1;
        }
        try {
            final Optional<Long> n = params.n();
            if (!n.isPresent()) {
                return 1;
            }
            return (int) Math.max(1L, Math.min(n.get(), MAX_EXPECTED_CHOICES));
        } catch (Throwable th) {
            debug("expectedChoices", th);
            return 1;
        }
    }

    public static void recordResponse(SpanEventRecorder recorder, Object resultObject) {
        if (!(resultObject instanceof ChatCompletion)) {
            return;
        }
        final ChatCompletion completion = (ChatCompletion) resultObject;
        try {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_MODEL, completion.model());
        } catch (Throwable th) {
            debug("response.model", th);
        }
        try {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_ID, completion.id());
        } catch (Throwable th) {
            debug("response.id", th);
        }
        try {
            final StringBuilder reasons = new StringBuilder();
            int toolCalls = 0;
            for (ChatCompletion.Choice choice : completion.choices()) {
                appendReason(reasons, finishReason(choice.finishReason()));
                final Optional<? extends List<?>> calls = choice.message().toolCalls();
                if (calls.isPresent()) {
                    toolCalls += calls.get().size();
                }
            }
            if (reasons.length() > 0) {
                recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, reasons.toString());
            }
            if (toolCalls > 0) {
                recorder.recordAttribute(OpenAiConstants.RESPONSE_TOOL_CALLS, toolCalls);
            }
        } catch (Throwable th) {
            debug("response.choices", th);
        }
        try {
            final Optional<CompletionUsage> usage = completion.usage();
            if (usage.isPresent()) {
                recordUsage(recorder, usage.get());
            }
        } catch (Throwable th) {
            debug("response.usage", th);
        }
    }

    /**
     * prompt_tokens counts the cached tokens too, as gen_ai.usage.input_tokens does; OpenAI charges no cache writes.
     */
    static void recordUsage(SpanEventRecorder recorder, CompletionUsage usage) {
        if (usage == null) {
            return;
        }
        try {
            // prompt_tokens: every input token, the cached ones included. OpenAI charges no cache writes.
            recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_INPUT_TOKENS, usage.promptTokens());
            recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_OUTPUT_TOKENS, usage.completionTokens());
        } catch (Throwable th) {
            debug("usage.tokens", th);
        }
        try {
            final Optional<CompletionUsage.PromptTokensDetails> details = usage.promptTokensDetails();
            if (details.isPresent()) {
                final Optional<Long> cached = details.get().cachedTokens();
                if (cached.isPresent() && cached.get() > 0) {
                    recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_CACHE_READ_INPUT_TOKENS, cached.get().longValue());
                }
            }
        } catch (Throwable th) {
            debug("usage.cached", th);
        }
    }

    /**
     * The request half of a call that the completion event records: see {@link OpenAiCall}.
     */
    public static OpenAiCall newCall(Object target, Object[] args, boolean stream) {
        final ChatCompletionCreateParams params = params(args);
        return new OpenAiCall(params == null ? null : requestModel(params), baseUri(target), stream);
    }

    public static OpenAiStreamState newStreamState(AsyncContext asyncContext, long startNanos, Object[] args, boolean markError,
                                                   OpenAiCall call) {
        final ChatCompletionCreateParams params = params(args);
        return new OpenAiStreamState(asyncContext, startNanos, includeUsage(params), expectedChoices(params), markError, call);
    }

    /**
     * Records the call on its request event, when that event completes it. The request model is already there.
     *
     * @param status {@link OpenAiConstants#STATUS_COMPLETED} or {@link OpenAiConstants#STATUS_ERROR}; null when the
     *               end of the call is not observed (a stream that is not tracked)
     * @param error  the exception that failed the call, or null
     */
    public static void recordCall(SpanEventRecorder recorder, boolean stream, String status, Throwable error) {
        recordCall(recorder, null, stream, status, error);
    }

    /**
     * Records what the call is and how it ended, on the span event that completes it. gen_ai.provider.name is recorded
     * once per call and marks that event; the response and its usage follow.
     *
     * @param requestModel null on the request event, which records it before the call
     * @param status       {@link OpenAiConstants#STATUS_COMPLETED} and the like, null when the end is not observed
     * @param error        the exception that failed the call, or null
     */
    static void recordCall(SpanEventRecorder recorder, String requestModel, boolean stream, String status, Throwable error) {
        recorder.recordAttribute(AnnotationKey.GEN_AI_PROVIDER_NAME, OpenAiConstants.GEN_AI_PROVIDER);
        recorder.recordAttribute(AnnotationKey.GEN_AI_OPERATION_NAME, OpenAiConstants.GEN_AI_OPERATION_CHAT);
        if (requestModel != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_MODEL, requestModel);
        }
        if (stream) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_STREAM, true);
        }
        if (status != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_STATUS, status);
        }
        if (error != null) {
            recorder.recordAttribute(AnnotationKey.ERROR_TYPE, error.getClass().getName());
        }
    }

    static String finishReason(ChatCompletion.Choice.FinishReason reason) {
        if (reason == null) {
            return null;
        }
        try {
            return reason.asString();
        } catch (Throwable ignore) {
            return String.valueOf(reason);
        }
    }

    static String finishReason(ChatCompletionChunk.Choice.FinishReason reason) {
        if (reason == null) {
            return null;
        }
        try {
            return reason.asString();
        } catch (Throwable ignore) {
            return String.valueOf(reason);
        }
    }

    static void appendReason(StringBuilder sb, String reason) {
        if (reason == null) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(',');
        }
        sb.append(reason);
    }

    /**
     * Would record a stream or future completion under the request that started the call. Known issue: AsyncContext
     * has no way yet to record an event from plugin code (a stream transform, a future callback), so the completion is
     * not recorded.
     */
    static void recordCompletion(AsyncContext asyncContext, Consumer<SpanEventRecorder> completion) {
    }

    /**
     * Seconds, as the gen_ai.* durations are, to the millisecond.
     */
    static double toSeconds(long nanos) {
        return Math.max(0L, nanos / 1_000_000L) / 1000d;
    }

    static void debug(String what, Throwable th) {
        if (logger.isDebugEnabled()) {
            logger.debug("Failed to extract {}: {}", what, th.toString());
        }
    }
}
