/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.collector.grpc.ssl;

import com.google.protobuf.Empty;
import com.navercorp.pinpoint.collector.grpc.channelz.ChannelzConfiguration;
import com.navercorp.pinpoint.collector.grpc.config.GrpcAgentReceiverConfiguration;
import com.navercorp.pinpoint.collector.grpc.config.GrpcSpanConfiguration;
import com.navercorp.pinpoint.collector.grpc.config.GrpcStatConfiguration;
import com.navercorp.pinpoint.collector.grpc.config.ServerServiceDefinitions;
import com.navercorp.pinpoint.collector.grpc.config.TestReceiverConfig;
import com.navercorp.pinpoint.common.server.util.AddressFilter;
import io.grpc.CallOptions;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallExecutorSupplier;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerServiceDefinition;
import io.grpc.ServerTransportFilter;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyChannelBuilder;
import io.grpc.protobuf.ProtoUtils;
import io.grpc.stub.ClientCalls;
import io.grpc.stub.ServerCalls;
import io.netty.buffer.ByteBufAllocator;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.TestSocketUtils;

import javax.net.ssl.SSLException;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnableConfigurationProperties
@TestPropertySource(properties = {
        "pinpoint.modules.collector.grpc.ssl.enabled=true",
        "collector.receiver.grpc.ssl.provider_type=jdk",
        "collector.receiver.grpc.ssl.key_file_path=certs/server0.key",
        "collector.receiver.grpc.ssl.key_cert_file_path=certs/server0.pem",
        "collector.receiver.grpc.agent.ssl.bindaddress.ip=127.0.0.1",
        "collector.receiver.grpc.span.ssl.bindaddress.ip=127.0.0.1",
        "collector.receiver.grpc.stat.ssl.bindaddress.ip=127.0.0.1",
})
@ContextConfiguration(classes = {
        GrpcSslModule.class,
        GrpcAgentReceiverConfiguration.class,
        GrpcSpanConfiguration.class,
        GrpcStatConfiguration.class,
        ChannelzConfiguration.class,
        TestReceiverConfig.class,
        GrpcSslModuleTest.TestServices.class,
})
@ExtendWith(SpringExtension.class)
public class GrpcSslModuleTest {

    @DynamicPropertySource
    static void ports(DynamicPropertyRegistry registry) {
        for (String receiver : List.of("agent", "span", "stat")) {
            int port = TestSocketUtils.findAvailableTcpPort();
            registry.add("collector.receiver.grpc." + receiver + ".ssl.bindaddress.port", () -> port);
        }
    }

    @Autowired
    @Qualifier("grpcAgentSslReceiverProperties")
    GrpcSslReceiverProperties agent;
    @Autowired
    @Qualifier("grpcSpanSslReceiverProperties")
    GrpcSslReceiverProperties span;
    @Autowired
    @Qualifier("grpcStatSslReceiverProperties")
    GrpcSslReceiverProperties stat;

    @Test
    public void servesEachServiceOverTls() throws Exception {
        assertServed(agent, "agent");
        assertServed(span, "span");
        assertServed(stat, "stat");
    }

    private void assertServed(GrpcSslReceiverProperties properties, String service) throws SSLException, InterruptedException {
        ManagedChannel channel = NettyChannelBuilder
                .forAddress("127.0.0.1", properties.getBindAddress().getPort())
                // The test certificates are expired
                .sslContext(GrpcSslContexts.forClient().trustManager(InsecureTrustManagerFactory.INSTANCE).build())
                .build();
        try {
            CallOptions options = CallOptions.DEFAULT.withDeadlineAfter(10, TimeUnit.SECONDS);
            Empty response = ClientCalls.blockingUnaryCall(channel, method(service), options, Empty.getDefaultInstance());
            assertEquals(Empty.getDefaultInstance(), response);
        } finally {
            channel.shutdownNow();
            channel.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private static MethodDescriptor<Empty, Empty> method(String service) {
        return MethodDescriptor.<Empty, Empty>newBuilder()
                .setType(MethodDescriptor.MethodType.UNARY)
                .setFullMethodName(MethodDescriptor.generateFullMethodName(service, "ping"))
                .setRequestMarshaller(ProtoUtils.marshaller(Empty.getDefaultInstance()))
                .setResponseMarshaller(ProtoUtils.marshaller(Empty.getDefaultInstance()))
                .build();
    }

    @Configuration
    static class TestServices {

        private static ServerServiceDefinitions services(String service) {
            ServerServiceDefinition definition = ServerServiceDefinition.builder(service)
                    .addMethod(method(service), ServerCalls.asyncUnaryCall((request, observer) -> {
                        observer.onNext(request);
                        observer.onCompleted();
                    }))
                    .build();
            return ServerServiceDefinitions.of(definition);
        }

        @Bean
        public ServerServiceDefinitions agentServiceList() {
            return services("agent");
        }

        @Bean
        public ServerServiceDefinitions spanServiceList() {
            return services("span");
        }

        @Bean
        public ServerServiceDefinitions statServiceList() {
            return services("stat");
        }

        @Bean
        @Qualifier("agentInterceptor")
        public ServerInterceptor agentInterceptorList() {
            return passThrough();
        }

        @Bean
        @Qualifier("spanInterceptor")
        public ServerInterceptor spanInterceptorList() {
            return passThrough();
        }

        @Bean
        @Qualifier("statInterceptor")
        public ServerInterceptor statInterceptorList() {
            return passThrough();
        }

        private static ServerInterceptor passThrough() {
            return new ServerInterceptor() {
                @Override
                public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call, Metadata headers,
                                                                             ServerCallHandler<ReqT, RespT> next) {
                    return next.startCall(call, headers);
                }
            };
        }

        @Bean
        public List<ServerTransportFilter> serverTransportFilterList() {
            return List.of();
        }

        @Bean
        public ServerCallExecutorSupplier grpcAgentServerCallExecutorSupplier() {
            return new ServerCallExecutorSupplier() {
                @Override
                public <ReqT, RespT> Executor getExecutor(ServerCall<ReqT, RespT> call, Metadata metadata) {
                    return null;
                }
            };
        }

        @Bean
        public ByteBufAllocator monitoredByteBufAllocator() {
            return ByteBufAllocator.DEFAULT;
        }

        @Bean
        public AddressFilter addressFilter() {
            return address -> true;
        }
    }
}
