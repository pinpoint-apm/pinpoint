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

import com.anthropic.backends.Backend;
import com.anthropic.core.ClientOptions;
import com.anthropic.core.http.HttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.Model;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.ThinkingConfigParam;
import com.anthropic.models.messages.Usage;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.common.plugin.util.HostAndPort;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.util.ArrayArgumentUtils;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Extracts span attributes from anthropic-java model objects, and records them for the interceptors. A call is recorded
 * on the span event that completes it, which carries gen_ai.provider.name: the request event of a synchronous call, of
 * a call that throws or of a stream that is not observed, else the ANTHROPIC_INTERNAL event recorded when the stream or
 * the async future ends.
 * <p>
 * anthropic-java accessors for required fields throw AnthropicInvalidDataException when the field is missing, so every
 * extraction is guarded: a broken field must never break the application call. Message content (prompts, completions)
 * is deliberately not captured.
 * <p>
 * The plugin is compiled against 2.2.0. Every SDK method called here exists with the same descriptor in 2.0.0 - 3.x,
 * except {@code ClientOptions.baseUrl()}, which appeared in 2.2.0, and {@code MessageCreateParams.temperature()/topP()/
 * topK()}, which 3.0.0 removed. Both are called behind a flag that the first NoSuchMethodError sets.
 */
public final class AnthropicAttributes {
    private static final PluginLogger logger = PluginLogManager.getLogger(AnthropicAttributes.class);

    static final long UNKNOWN_TOKENS = -1L;

    /**
     * Set once the SDK in use turns out to have no sampling parameters (anthropic-java 3.x), so that NoSuchMethodError
     * is thrown at most once per class loader.
     */
    private static volatile boolean samplingParamsRemoved = false;
    /** Set once ClientOptions turns out to have no baseUrl() (anthropic-java 2.0.x/2.1.x). */
    private static volatile boolean clientOptionsBaseUrlMissing = false;

    private AnthropicAttributes() {
    }

    private static MessageCreateParams params(Object[] args) {
        return ArrayArgumentUtils.getArgument(args, 0, MessageCreateParams.class);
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
            // The Anthropic API, or the base URL of a Bedrock / Vertex AI backend or of a gateway.
            final String baseUrl = baseUrl(options);
            if (baseUrl == null) {
                return null;
            }
            final URI uri = URI.create(baseUrl);
            return uri.getHost() == null ? null : uri;
        } catch (Throwable th) {
            debug("baseUrl", th);
            return null;
        }
    }

    /**
     * {@code ClientOptions.baseUrl()}, which client builders fill from 2.58.0 on, whatever the HTTP client. Before, it
     * is null (2.2.0+) or missing (2.0.x/2.1.x), and the base URL is read from the backend of the OkHttp-based HTTP
     * client.
     */
    static String baseUrl(ClientOptions options) {
        if (!clientOptionsBaseUrlMissing) {
            try {
                final String baseUrl = options.baseUrl();
                if (baseUrl != null) {
                    return baseUrl;
                }
            } catch (NoSuchMethodError missingBefore220) {
                clientOptionsBaseUrlMissing = true;
            }
        }
        return backendBaseUrl(options);
    }

    private static String backendBaseUrl(Object options) {
        if (!(options instanceof OriginalHttpClientGetter)) {
            return null;
        }
        HttpClient httpClient = ((OriginalHttpClientGetter) options)._$PINPOINT$_getOriginalHttpClient();
        // 2.2.0 - 2.57.0: PhantomReachableClosingHttpClient(OkHttpClient); 2.0.x/2.1.x: the OkHttpClient itself
        if (httpClient instanceof HttpClientDelegateGetter) {
            httpClient = ((HttpClientDelegateGetter) httpClient)._$PINPOINT$_getDelegateHttpClient();
        }
        if (!(httpClient instanceof BackendGetter)) {
            return null;
        }
        final Backend backend = ((BackendGetter) httpClient)._$PINPOINT$_getBackend();
        return backend == null ? null : backend.baseUrl();
    }

    /**
     * Records the destination and the request on the request event of a call.
     */
    public static void recordRequest(SpanEventRecorder recorder, Object target, Object[] args, boolean stream) {
        recordDestination(recorder, baseUri(target));
        final MessageCreateParams params = params(args);
        if (params == null) {
            return;
        }
        final String model = requestModel(params);
        if (model != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_MODEL, model);
        }
        recorder.recordAttribute(AnnotationKey.GEN_AI_REQUEST_PARAMS, requestParams(params, stream));
    }

    private static String requestModel(MessageCreateParams params) {
        try {
            return modelName(params.model());
        } catch (Throwable th) {
            debug("request.model", th);
            return null;
        }
    }

    static String modelName(Model model) {
        if (model == null) {
            return null;
        }
        try {
            return model.asString();
        } catch (Throwable ignore) {
            return String.valueOf(model);
        }
    }

    /** e.g. {@code stream=true, temperature=0.2, max_tokens=1024, thinking=enabled(budget_tokens=2048), tools=3} */
    private static String requestParams(MessageCreateParams params, boolean stream) {
        final StringBuilder sb = new StringBuilder(64);
        sb.append("stream=").append(stream);
        appendSamplingParams(sb, params);
        try {
            sb.append(", max_tokens=").append(params.maxTokens());
        } catch (Throwable th) {
            debug("request.max_tokens", th);
        }
        appendThinking(sb, params);
        try {
            final Optional<? extends List<?>> tools = params.tools();
            if (tools.isPresent()) {
                sb.append(", tools=").append(tools.get().size());
            }
        } catch (Throwable th) {
            debug("request.tools", th);
        }
        return sb.toString();
    }

    private static void appendSamplingParams(StringBuilder sb, MessageCreateParams params) {
        if (samplingParamsRemoved) {
            return;
        }
        try {
            append(sb, "temperature", params.temperature());
            append(sb, "top_p", params.topP());
            append(sb, "top_k", params.topK());
        } catch (NoSuchMethodError removedIn3x) {
            samplingParamsRemoved = true;
        } catch (Throwable th) {
            debug("request.sampling", th);
        }
    }

    private static void appendThinking(StringBuilder sb, MessageCreateParams params) {
        try {
            final Optional<ThinkingConfigParam> thinking = params.thinking();
            if (!thinking.isPresent()) {
                return;
            }
            final ThinkingConfigParam config = thinking.get();
            if (config.isEnabled()) {
                sb.append(", thinking=enabled(budget_tokens=").append(config.asEnabled().budgetTokens()).append(')');
                return;
            }
            // disabled, or a type added after 2.2.0 (adaptive, between_tools)
            final String type = unionVariant(config.toString());
            if (type != null) {
                sb.append(", thinking=").append(type);
            }
        } catch (Throwable th) {
            debug("request.thinking", th);
        }
    }

    /**
     * The variant of a union from its {@code toString()}, {@code Union{variantName=...}}, in snake case. Every
     * anthropic-java version formats its unions this way, so this names variants that the plugin cannot reference
     * because they are newer than the SDK it is compiled against.
     */
    static String unionVariant(String unionString) {
        if (unionString == null) {
            return null;
        }
        final int open = unionString.indexOf('{');
        final int equals = unionString.indexOf('=', open + 1);
        if (open < 0 || equals <= open + 1) {
            return null;
        }
        final String variant = unionString.substring(open + 1, equals);
        if (variant.startsWith("_")) {
            // _unknown: JSON that this SDK version does not model
            return null;
        }
        final StringBuilder sb = new StringBuilder(variant.length() + 4);
        for (int i = 0; i < variant.length(); i++) {
            final char ch = variant.charAt(i);
            if (!Character.isLetterOrDigit(ch)) {
                return null;
            }
            if (Character.isUpperCase(ch)) {
                sb.append('_').append(Character.toLowerCase(ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static void append(StringBuilder sb, String name, Optional<?> value) {
        if (value != null && value.isPresent()) {
            sb.append(", ").append(name).append('=').append(value.get());
        }
    }

    public static void recordResponse(SpanEventRecorder recorder, Object resultObject) {
        if (!(resultObject instanceof Message)) {
            return;
        }
        final Message message = (Message) resultObject;
        try {
            final String model = modelName(message.model());
            if (model != null) {
                recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_MODEL, model);
            }
        } catch (Throwable th) {
            debug("response.model", th);
        }
        try {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_ID, message.id());
        } catch (Throwable th) {
            debug("response.id", th);
        }
        try {
            final Optional<StopReason> stopReason = message.stopReason();
            if (stopReason.isPresent()) {
                recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, stopReason(stopReason.get()));
            }
        } catch (Throwable th) {
            debug("response.stop_reason", th);
        }
        try {
            int toolUse = 0;
            for (ContentBlock block : message.content()) {
                if (block.isToolUse()) {
                    toolUse++;
                }
            }
            if (toolUse > 0) {
                recorder.recordAttribute(AnthropicConstants.RESPONSE_TOOL_USE, toolUse);
            }
        } catch (Throwable th) {
            debug("response.content", th);
        }
        try {
            final Usage usage = message.usage();
            recordUsage(recorder, usage.inputTokens(), usage.outputTokens(),
                    usage.cacheReadInputTokens().orElse(0L), usage.cacheCreationInputTokens().orElse(0L));
        } catch (Throwable th) {
            debug("response.usage", th);
        }
    }

    /**
     * The Anthropic API counts cache reads and writes apart from {@code input_tokens}. gen_ai.usage.input_tokens is
     * their sum, every input token, as the semconv defines it (and as openai-java's prompt_tokens and the SDK's own
     * OpenTelemetry spans report it); the cache counts are recorded on their own as well.
     *
     * @param outputTokens {@link #UNKNOWN_TOKENS} when not known, e.g. a stream closed before its message_delta
     */
    static void recordUsage(SpanEventRecorder recorder, long inputTokens, long outputTokens, long cacheReadInputTokens, long cacheCreationInputTokens) {
        recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_INPUT_TOKENS, inputTokens + cacheReadInputTokens + cacheCreationInputTokens);
        if (outputTokens != UNKNOWN_TOKENS) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_OUTPUT_TOKENS, outputTokens);
        }
        if (cacheReadInputTokens > 0) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_CACHE_READ_INPUT_TOKENS, cacheReadInputTokens);
        }
        if (cacheCreationInputTokens > 0) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_USAGE_CACHE_WRITE_INPUT_TOKENS, cacheCreationInputTokens);
        }
    }

    /**
     * The request half of a call that the completion event records: see {@link AnthropicCall}.
     */
    public static AnthropicCall newCall(Object target, Object[] args, boolean stream) {
        final MessageCreateParams params = params(args);
        return new AnthropicCall(params == null ? null : requestModel(params), baseUri(target), stream);
    }

    /**
     * Records the call on its request event, when that event completes it. The request model is already there.
     *
     * @param status {@link AnthropicConstants#STATUS_COMPLETED} or {@link AnthropicConstants#STATUS_ERROR}; null when the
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
     * @param status       {@link AnthropicConstants#STATUS_COMPLETED} and the like, null when the end is not observed
     * @param error        the exception that failed the call, or null
     */
    static void recordCall(SpanEventRecorder recorder, String requestModel, boolean stream, String status, Throwable error) {
        recorder.recordAttribute(AnnotationKey.GEN_AI_PROVIDER_NAME, AnthropicConstants.GEN_AI_PROVIDER);
        recorder.recordAttribute(AnnotationKey.GEN_AI_OPERATION_NAME, AnthropicConstants.GEN_AI_OPERATION_CHAT);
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

    static String stopReason(StopReason reason) {
        if (reason == null) {
            return null;
        }
        try {
            return reason.asString();
        } catch (Throwable ignore) {
            return String.valueOf(reason);
        }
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
