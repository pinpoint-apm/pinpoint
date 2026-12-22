/*
 * Copyright 2026 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.rabbitmq.client.interceptor;

import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;
import com.navercorp.pinpoint.plugin.rabbitmq.client.RabbitMQClientConstants;
import com.navercorp.pinpoint.plugin.rabbitmq.client.field.setter.ContentHeaderSetter;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Method;
import com.rabbitmq.client.impl.AMQContentHeader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class CommandAssemblerConstructInterceptorTest {

    private CommandAssemblerConstructInterceptor interceptor;
    private Method publish;
    private AMQP.BasicProperties properties;
    private TestAssembler assembler;

    @BeforeEach
    public void setUp() {
        final Trace trace = mock(Trace.class);
        when(trace.canSampled()).thenReturn(false);
        final TraceContext traceContext = mock(TraceContext.class);
        when(traceContext.currentRawTraceObject()).thenReturn(trace);

        this.interceptor = new CommandAssemblerConstructInterceptor(traceContext, mock(InterceptorScope.class));
        this.publish = mock(Method.class);
        when(publish.protocolMethodName()).thenReturn("basic.publish");
        this.properties = new AMQP.BasicProperties.Builder().contentType("text/plain").headers(Collections.<String, Object>singletonMap("key", "value")).build();
        this.assembler = new TestAssembler();
    }

    @Test
    public void injectsHeaders_byteArrayBody() {
        // ~5.30.x (Method, AMQContentHeader, byte[])
        interceptor.after(assembler, new Object[]{publish, properties, new byte[0]}, null, null);

        assertInjected();
    }

    @Test
    public void injectsHeaders_byteBufferBody() {
        // 5.31.0+ (Method, AMQContentHeader, ByteBuffer)
        interceptor.after(assembler, new Object[]{publish, properties, ByteBuffer.allocate(0)}, null, null);

        assertInjected();
    }

    private void assertInjected() {
        assertThat(assembler.injected).isInstanceOf(AMQP.BasicProperties.class);
        final AMQP.BasicProperties copy = (AMQP.BasicProperties) assembler.injected;
        assertThat(copy).isNotSameAs(properties);
        assertThat(copy.getContentType()).isEqualTo("text/plain");
        assertThat(copy.getHeaders()).containsEntry("key", "value").containsEntry(RabbitMQClientConstants.META_SAMPLED, "1");
        // the properties of the caller is not changed
        assertThat(properties.getHeaders()).containsOnlyKeys("key");
    }

    @Test
    public void skips_whenBodyArgumentIsMissing() {
        interceptor.after(assembler, new Object[]{publish, properties}, null, null);

        assertThat(assembler.injected).isNull();
    }

    @Test
    public void skips_whenNotBasicPublish() {
        final Method consume = mock(Method.class);
        when(consume.protocolMethodName()).thenReturn("basic.consume");

        interceptor.after(assembler, new Object[]{consume, properties, ByteBuffer.allocate(0)}, null, null);

        assertThat(assembler.injected).isNull();
    }

    @Test
    public void skips_whenConstructorFailed() {
        interceptor.after(assembler, new Object[]{publish, properties, new byte[0]}, null, new IllegalStateException());

        assertThat(assembler.injected).isNull();
    }

    private static class TestAssembler implements ContentHeaderSetter {
        private AMQContentHeader injected;

        @Override
        public void _$PINPOINT$_setContentHeader(AMQContentHeader contentHeader) {
            this.injected = contentHeader;
        }
    }
}
