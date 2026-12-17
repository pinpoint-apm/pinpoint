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

import com.navercorp.pinpoint.bootstrap.async.AsyncContextAccessor;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentClass;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentException;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentMethod;
import com.navercorp.pinpoint.bootstrap.instrument.Instrumentor;
import com.navercorp.pinpoint.bootstrap.instrument.MethodFilters;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.MatchableTransformTemplate;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.MatchableTransformTemplateAware;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallback;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallbackParametersBuilder;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.ExecutionPolicy;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPlugin;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPluginSetupContext;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.HttpClientExecuteAsyncInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.MessageCreateAsyncInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.MessageCreateInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.MessageCreateStreamingInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.RequestOptionsConstructorInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.RequestOptionsDeriveInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.StreamResponseCloseInterceptor;
import com.navercorp.pinpoint.plugin.anthropic.interceptor.StreamResponseStreamInterceptor;

import java.lang.reflect.Modifier;
import java.security.ProtectionDomain;

/**
 * Pinpoint plugin for anthropic-java 2.x / 3.x Messages.
 * <p>
 * anthropic-java is generated like openai-java, so the same hooks apply. Pinpoint interceptors cannot replace return
 * values, so instead of wrapping the SDK's responses:
 * <ul>
 *   <li>sync: the top-level {@code MessageServiceImpl.create} is intercepted, which already returns the parsed
 *   Message (the raw-response API used directly is not covered);</li>
 *   <li>async: a {@code whenComplete} callback is attached to the returned future, and the RequestOptions that the
 *   call builds take its AsyncContext to the HTTP send, which the SDK runs on another thread;</li>
 *   <li>streaming: state is stored on the returned StreamResponse wrapper, and when {@code stream()} is called its
 *   captured {@code $transform} is swapped for an event-observing one, and the stream it maps ({@code $this_map})
 *   for one that observes what the SDK throws while it reads the stream.</li>
 * </ul>
 */
public class AnthropicPlugin implements ProfilerPlugin, MatchableTransformTemplateAware {
    static final String MESSAGE_SERVICE = "com.anthropic.services.blocking.MessageServiceImpl";
    static final String MESSAGE_SERVICE_ASYNC = "com.anthropic.services.async.MessageServiceAsyncImpl";
    /** Anonymous object created by the internal extension {@code StreamResponse<T>.map(transform)} in StreamResponse.kt. */
    static final String STREAM_RESPONSE_MAP = "com.anthropic.core.http.StreamResponseKt$map$1";
    static final String STREAM_TRANSFORM_FIELD = "$transform";
    /** The stream the wrapper maps: the receiver of the extension, which Kotlin captures as {@code $this_map}. */
    static final String STREAM_SOURCE_FIELD = "$this_map";

    static final String CREATE_PARAMS = "com.anthropic.models.messages.MessageCreateParams";
    static final String REQUEST_OPTIONS = "com.anthropic.core.RequestOptions";
    static final String HTTP_REQUEST = "com.anthropic.core.http.HttpRequest";

    // Before 2.58.0, ClientOptions.baseUrl() is null (2.2.0+) or missing (2.0.x/2.1.x) for a client built by
    // AnthropicOkHttpClient: the base URL is only in the backend of the OkHttp-based HTTP client, which ClientOptions
    // keeps as originalHttpClient, wrapped in a PhantomReachableClosingHttpClient from 2.2.0 on.
    static final String CLIENT_OPTIONS = "com.anthropic.core.ClientOptions";
    static final String CLOSING_HTTP_CLIENT = "com.anthropic.core.http.PhantomReachableClosingHttpClient";
    static final String OKHTTP_HTTP_CLIENT = "com.anthropic.client.okhttp.OkHttpClient";

    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());
    private MatchableTransformTemplate transformTemplate;

    @Override
    public void setup(ProfilerPluginSetupContext context) {
        final AnthropicPluginConfig config = new AnthropicPluginConfig(context.getConfig());
        if (!config.isEnable()) {
            logger.info("Disable {}", this.getClass().getSimpleName());
            return;
        }
        logger.info("{} config:{}", this.getClass().getSimpleName(), config);

        transformTemplate.transform(MESSAGE_SERVICE, MessageServiceTransform.class);
        transformTemplate.transform(CLIENT_OPTIONS, ClientOptionsTransform.class);
        transformTemplate.transform(CLOSING_HTTP_CLIENT, ClosingHttpClientTransform.class);
        transformTemplate.transform(OKHTTP_HTTP_CLIENT, OkHttpHttpClientTransform.class,
                TransformCallbackParametersBuilder.newBuilder()
                        .addBoolean(config.isAsyncEnable())
                        .build());
        if (config.isAsyncEnable()) {
            transformTemplate.transform(MESSAGE_SERVICE_ASYNC, MessageServiceAsyncTransform.class);
            transformTemplate.transform(REQUEST_OPTIONS, RequestOptionsTransform.class);
        }
        if (config.isStreamEnable()) {
            transformTemplate.transform(STREAM_RESPONSE_MAP, StreamResponseMapTransform.class);
        }
    }

    static void addClientOptionsGetter(InstrumentClass target) throws InstrumentException {
        if (target.hasField("clientOptions")) {
            target.addGetter(ClientOptionsGetter.class, "clientOptions");
        }
    }

    public static class MessageServiceTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            addClientOptionsGetter(target);

            final InstrumentMethod create = target.getDeclaredMethod("create", CREATE_PARAMS, REQUEST_OPTIONS);
            if (create != null) {
                create.addInterceptor(MessageCreateInterceptor.class);
            }
            final InstrumentMethod createStreaming = target.getDeclaredMethod("createStreaming", CREATE_PARAMS, REQUEST_OPTIONS);
            if (createStreaming != null) {
                createStreaming.addInterceptor(MessageCreateStreamingInterceptor.class);
            }
            return target.toBytecode();
        }
    }

    public static class MessageServiceAsyncTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            addClientOptionsGetter(target);

            final InstrumentMethod create = target.getDeclaredMethod("create", CREATE_PARAMS, REQUEST_OPTIONS);
            if (create != null) {
                create.addScopedInterceptor(MessageCreateAsyncInterceptor.class, AnthropicConstants.ASYNC_CALL_SCOPE, ExecutionPolicy.BOUNDARY);
            }
            return target.toBytecode();
        }
    }

    /**
     * RequestOptions carries the AsyncContext of an async call from create to the HTTP send: the SDK passes the same
     * instance to every attempt of the call, while it builds a new HttpRequest for each.
     */
    public static class RequestOptionsTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            target.addField(AsyncContextAccessor.class);
            for (InstrumentMethod constructor : target.getDeclaredConstructors()) {
                constructor.addScopedInterceptor(RequestOptionsConstructorInterceptor.class, AnthropicConstants.ASYNC_CALL_SCOPE, ExecutionPolicy.INTERNAL);
            }
            for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.modifierNot(Modifier.STATIC))) {
                if (REQUEST_OPTIONS.equals(method.getReturnType())) {
                    method.addInterceptor(RequestOptionsDeriveInterceptor.class);
                }
            }
            return target.toBytecode();
        }
    }

    public static class ClientOptionsTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            if (!target.hasField("originalHttpClient")) {
                return null;
            }
            target.addGetter(OriginalHttpClientGetter.class, "originalHttpClient");
            return target.toBytecode();
        }
    }

    public static class ClosingHttpClientTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            if (!target.hasField("httpClient")) {
                return null;
            }
            target.addGetter(HttpClientDelegateGetter.class, "httpClient");
            return target.toBytecode();
        }
    }

    /**
     * The backend getter reads the base URL of a client before 2.58.0; the executeAsync interceptor continues the
     * trace of an async call in the HTTP send, which the OkHttp plugin traces then.
     */
    public static class OkHttpHttpClientTransform implements TransformCallback {
        private final boolean asyncEnable;

        public OkHttpHttpClientTransform(Boolean asyncEnable) {
            this.asyncEnable = Boolean.TRUE.equals(asyncEnable);
        }

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            boolean transformed = false;
            if (target.hasField("backend")) {
                target.addGetter(BackendGetter.class, "backend");
                transformed = true;
            }
            if (asyncEnable) {
                final InstrumentMethod executeAsync = target.getDeclaredMethod("executeAsync", HTTP_REQUEST, REQUEST_OPTIONS);
                if (executeAsync != null) {
                    executeAsync.addInterceptor(HttpClientExecuteAsyncInterceptor.class);
                    transformed = true;
                }
            }
            return transformed ? target.toBytecode() : null;
        }
    }

    public static class StreamResponseMapTransform implements TransformCallback {
        private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            if (!target.hasField(STREAM_TRANSFORM_FIELD)) {
                // Layout changed: streaming falls back to the request event only.
                logger.info("{} has no {} field. Anthropic stream completion tracking disabled.", className, STREAM_TRANSFORM_FIELD);
                return null;
            }
            target.addField(AnthropicStreamStateAccessor.class);
            target.addGetter(StreamTransformGetter.class, STREAM_TRANSFORM_FIELD);
            target.addSetter(StreamTransformSetter.class, STREAM_TRANSFORM_FIELD, true);
            if (target.hasField(STREAM_SOURCE_FIELD)) {
                target.addGetter(StreamSourceGetter.class, STREAM_SOURCE_FIELD);
                target.addSetter(StreamSourceSetter.class, STREAM_SOURCE_FIELD, true);
            } else {
                // Layout changed: a failure while the stream is read and the stream's end are not observed. The call
                // ends on message_stop, or when the caller closes the stream.
                logger.info("{} has no {} field. Anthropic stream failure and end tracking disabled.",
                        className, STREAM_SOURCE_FIELD);
            }

            final InstrumentMethod stream = target.getDeclaredMethod("stream");
            if (stream != null) {
                stream.addInterceptor(StreamResponseStreamInterceptor.class);
            }
            final InstrumentMethod close = target.getDeclaredMethod("close");
            if (close != null) {
                close.addInterceptor(StreamResponseCloseInterceptor.class);
            }
            return target.toBytecode();
        }
    }

    @Override
    public void setTransformTemplate(MatchableTransformTemplate transformTemplate) {
        this.transformTemplate = transformTemplate;
    }
}
