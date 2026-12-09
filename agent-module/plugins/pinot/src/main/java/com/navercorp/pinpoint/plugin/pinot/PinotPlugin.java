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

package com.navercorp.pinpoint.plugin.pinot;

import com.navercorp.pinpoint.bootstrap.instrument.InstrumentClass;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentException;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentMethod;
import com.navercorp.pinpoint.bootstrap.instrument.Instrumentor;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallback;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplate;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplateAware;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.ExecutionPolicy;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPlugin;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPluginSetupContext;
import com.navercorp.pinpoint.plugin.pinot.interceptor.ExecuteQueryAsyncInterceptor;
import com.navercorp.pinpoint.plugin.pinot.interceptor.ExecuteQueryInterceptor;

import java.security.ProtectionDomain;

public class PinotPlugin implements ProfilerPlugin, TransformTemplateAware {
    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());
    private TransformTemplate transformTemplate;

    @Override
    public void setup(ProfilerPluginSetupContext context) {
        final PinotPluginConfig config = new PinotPluginConfig(context.getConfig());
        if (!config.isEnable()) {
            logger.info("Disable {}", this.getClass().getSimpleName());
            return;
        }
        logger.info("{} config:{}", this.getClass().getSimpleName(), config);

        // Every HTTP query of the java client and the JDBC client goes through this transport.
        transformTemplate.transform("org.apache.pinot.client.JsonAsyncHttpPinotClientTransport", TransportTransform.class);
    }

    @Override
    public void setTransformTemplate(TransformTemplate transformTemplate) {
        this.transformTemplate = transformTemplate;
    }

    public static class TransportTransform implements TransformCallback {
        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            final InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            // executeQuery() calls executeQueryAsync() and waits for it, the BOUNDARY policy keeps a single event.
            final InstrumentMethod executeQueryMethod = target.getDeclaredMethod("executeQuery", "java.lang.String", "java.lang.String");
            if (executeQueryMethod != null) {
                executeQueryMethod.addScopedInterceptor(ExecuteQueryInterceptor.class, PinotConstants.PINOT_SCOPE, ExecutionPolicy.BOUNDARY);
            }
            final InstrumentMethod executeQueryAsyncMethod = target.getDeclaredMethod("executeQueryAsync", "java.lang.String", "java.lang.String");
            if (executeQueryAsyncMethod != null) {
                executeQueryAsyncMethod.addScopedInterceptor(ExecuteQueryAsyncInterceptor.class, PinotConstants.PINOT_SCOPE, ExecutionPolicy.BOUNDARY);
            }

            return target.toBytecode();
        }
    }
}
