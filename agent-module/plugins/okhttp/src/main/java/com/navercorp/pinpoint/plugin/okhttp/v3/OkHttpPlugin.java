/*
 * Copyright 2017 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.plugin.okhttp.v3;

import com.navercorp.pinpoint.bootstrap.async.AsyncContextAccessor;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentClass;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentException;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentMethod;
import com.navercorp.pinpoint.bootstrap.instrument.Instrumentor;
import com.navercorp.pinpoint.bootstrap.instrument.MethodFilters;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallback;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplate;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplateAware;
import com.navercorp.pinpoint.bootstrap.interceptor.BasicMethodInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.ExecutionPolicy;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPlugin;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPluginSetupContext;
import com.navercorp.pinpoint.plugin.okhttp.OkHttpConstants;
import com.navercorp.pinpoint.plugin.okhttp.OkHttpPluginConfig;
import com.navercorp.pinpoint.plugin.okhttp.interceptor.AsyncCallExecuteMethodInterceptor;
import com.navercorp.pinpoint.plugin.okhttp.interceptor.DispatcherEnqueueMethodInterceptor;
import com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.GetResponseWithInterceptorChainMethodInterceptor;
import com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RealCallEnqueueMethodInterceptor;

import java.security.ProtectionDomain;

import static com.navercorp.pinpoint.common.util.VarArgs.va;

/**
 * okhttp 3.x, 4.x, 5.x
 *
 * @author jaehong.kim
 */
public class OkHttpPlugin implements ProfilerPlugin, TransformTemplateAware {
    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());

    private TransformTemplate transformTemplate;

    @Override
    public void setup(ProfilerPluginSetupContext context) {
        final OkHttpPluginConfig config = new OkHttpPluginConfig(context.getConfig());
        if (!config.isEnable()) {
            logger.info("{} disabled", this.getClass().getSimpleName());
            return;
        }
        logger.info("{} config:{}", this.getClass().getSimpleName(), config);
        addRealCall();
        addDispatcher();
        boolean async = OkHttpPluginConfig.isAsync(context.getConfig());
        if (async) {
            addAsyncCall();
        }
        addBridegInterceptor();
        addRequestBuilder();
        addRealConnection();

        // 3.0 ~ 3.3
        addHttpEngine(config);
    }

    private void addRealCall() {
        // ~ 4.3
        transformTemplate.transform("okhttp3.RealCall", RealCallTransform.class);
        // 4.4 +
        transformTemplate.transform("okhttp3.internal.connection.RealCall", RealCallTransform.class);
    }

    public static class RealCallTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.name("execute", "cancel"))) {
                method.addScopedInterceptor(BasicMethodInterceptor.class, va(OkHttpConstants.OK_HTTP_CLIENT_INTERNAL), OkHttpConstants.CALL_SCOPE);
            }

            // the client destination scope of an enqueued call, kept for its request on the dispatcher thread
            target.addField(ClientDestinationCallAccessor.class);
            for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.name("enqueue"))) {
                method.addScopedInterceptor(RealCallEnqueueMethodInterceptor.class, OkHttpConstants.CALL_SCOPE);
            }
            // 4.4 + compiles it as an internal fun of Kotlin, getResponseWithInterceptorChain$okhttp
            for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.name("getResponseWithInterceptorChain", "getResponseWithInterceptorChain$okhttp"))) {
                method.addInterceptor(GetResponseWithInterceptorChainMethodInterceptor.class);
            }

            return target.toBytecode();
        }
    }

    private void addDispatcher() {
        transformTemplate.transform("okhttp3.Dispatcher", DispatcherTransform.class);
    }

    public static class DispatcherTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.name("execute", "cancel"))) {
                method.addInterceptor(BasicMethodInterceptor.class, va(OkHttpConstants.OK_HTTP_CLIENT_INTERNAL));
            }

            // ~ 3.x
            InstrumentMethod enqueueMethod = target.getDeclaredMethod("enqueue", "okhttp3.RealCall$AsyncCall");
            if (enqueueMethod == null) {
                // [4.0, 4.3] - kotlin `internal fun enqueue` is compiled as enqueue$okhttp
                enqueueMethod = target.getDeclaredMethod("enqueue$okhttp", "okhttp3.RealCall$AsyncCall");
            }
            if (enqueueMethod == null) {
                // 4.4 + moved RealCall to okhttp3.internal.connection
                enqueueMethod = target.getDeclaredMethod("enqueue$okhttp", "okhttp3.internal.connection.RealCall$AsyncCall");
            }
            if (enqueueMethod != null) {
                enqueueMethod.addInterceptor(DispatcherEnqueueMethodInterceptor.class);
            }

            return target.toBytecode();
        }
    }

    private void addAsyncCall() {
        // ~ 4.3
        transformTemplate.transform("okhttp3.RealCall$AsyncCall", AsyncCallTransform.class);
        // 4.4 +
        transformTemplate.transform("okhttp3.internal.connection.RealCall$AsyncCall", AsyncCallTransform.class);
    }

    public static class AsyncCallTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            // ~ 3.x
            InstrumentMethod executeMethod = target.getDeclaredMethod("execute");
            if (executeMethod == null) {
                // 4.0 + removed the NamedRunnable.execute() template method
                executeMethod = target.getDeclaredMethod("run");
            }
            if (executeMethod != null) {
                target.addField(AsyncContextAccessor.class);
                executeMethod.addInterceptor(AsyncCallExecuteMethodInterceptor.class);
            }

            return target.toBytecode();
        }
    }

    private void addHttpEngine(final OkHttpPluginConfig config) {
        transformTemplate.transform("okhttp3.internal.http.HttpEngine", HttpEngineTransform.class);
    }

    public static class HttpEngineTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            target.addGetter(OkHttpConstants.USER_REQUEST_GETTER_V3, OkHttpConstants.FIELD_USER_REQUEST);
            target.addGetter(OkHttpConstants.USER_RESPONSE_GETTER_V3, OkHttpConstants.FIELD_USER_RESPONSE);

            final OkHttpPluginConfig config = new OkHttpPluginConfig(instrumentor.getProfilerConfig());
            final InstrumentMethod sendRequestMethod = target.getDeclaredMethod("sendRequest");
            if (sendRequestMethod != null) {
                sendRequestMethod.addScopedInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.HttpEngineSendRequestMethodInterceptor.class, OkHttpConstants.SEND_REQUEST_SCOPE);
            }

            final InstrumentMethod connectMethod = target.getDeclaredMethod("connect");
            if (connectMethod != null) {
                connectMethod.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.HttpEngineConnectMethodInterceptor.class);
            }

            final InstrumentMethod readResponseMethod = target.getDeclaredMethod("readResponse");
            if (readResponseMethod != null) {
                readResponseMethod.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.HttpEngineReadResponseMethodInterceptor.class);
            }

            return target.toBytecode();
        }
    }


    private void addBridegInterceptor() {
        transformTemplate.transform("okhttp3.internal.http.BridgeInterceptor", BridgeInterceptorTransform.class);
    }

    public static class BridgeInterceptorTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            final InstrumentMethod proceedMethod = target.getDeclaredMethod("intercept", "okhttp3.Interceptor$Chain");
            if (proceedMethod != null) {
                proceedMethod.addScopedInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.BridgeInterceptorInterceptMethodInterceptor.class, OkHttpConstants.SEND_REQUEST_SCOPE, ExecutionPolicy.ALWAYS);
            }

            return target.toBytecode();
        }
    }

    private void addRequestBuilder() {
        transformTemplate.transform("okhttp3.Request$Builder", RequestBuilderTransform.class);
    }

    public static class RequestBuilderTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);
            target.addGetter(HeadersBuilder.class, "headers");

            final InstrumentMethod buildMethod = target.getDeclaredMethod("build");
            if (buildMethod != null) {
                target.addGetter(com.navercorp.pinpoint.plugin.okhttp.v3.HttpUrlGetter.class, OkHttpConstants.FIELD_HTTP_URL);
                buildMethod.addScopedInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RequestBuilderBuildMethodInterceptor.class, OkHttpConstants.SEND_REQUEST_SCOPE, ExecutionPolicy.INTERNAL);
            }

            return target.toBytecode();
        }
    }

    private void addRealConnection() {
        transformTemplate.transform("okhttp3.internal.connection.RealConnection", RealConnectionTransform.class);
    }

    public static class RealConnectionTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            boolean addRouteGetter = false;
            // 3.4.x, 3.5.x
            final InstrumentMethod connectMethod1 = target.getDeclaredMethod("connect", "int", "int", "int", "java.util.List", "boolean");
            if (connectMethod1 != null) {
                connectMethod1.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RealConnectionConnectMethodInterceptor.class);
                addRouteGetter = true;
            }
            // 3.6.x - 3.8.x
            final InstrumentMethod connectMethod2 = target.getDeclaredMethod("connect", "int", "int", "int", "boolean");
            if (connectMethod2 != null) {
                connectMethod2.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RealConnectionConnectMethodInterceptor.class);
                addRouteGetter = true;
            }
            // 3.9.0
            final InstrumentMethod connectMethod3 = target.getDeclaredMethod("connect", "int", "int", "int", "boolean", "okhttp3.Call", "okhttp3.EventListener");
            if (connectMethod3 != null) {
                connectMethod3.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RealConnectionConnectMethodInterceptor.class);
                addRouteGetter = true;
            }
            // 3.10.0+
            final InstrumentMethod connectMethod4 = target.getDeclaredMethod("connect", "int", "int", "int", "int", "boolean", "okhttp3.Call", "okhttp3.EventListener");
            if (connectMethod4 != null) {
                connectMethod4.addInterceptor(com.navercorp.pinpoint.plugin.okhttp.v3.interceptor.RealConnectionConnectMethodInterceptor.class);
                addRouteGetter = true;
            }

            if (addRouteGetter) {
                target.addGetter(com.navercorp.pinpoint.plugin.okhttp.v3.RouteGetter.class, "route");
            }

            return target.toBytecode();
        }
    }

    @Override
    public void setTransformTemplate(TransformTemplate transformTemplate) {
        this.transformTemplate = transformTemplate;
    }
}