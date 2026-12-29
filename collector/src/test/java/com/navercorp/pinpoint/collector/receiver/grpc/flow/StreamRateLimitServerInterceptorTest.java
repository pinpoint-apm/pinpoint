package com.navercorp.pinpoint.collector.receiver.grpc.flow;

import com.google.protobuf.Empty;
import com.navercorp.pinpoint.grpc.Header;
import com.navercorp.pinpoint.grpc.trace.PSpanMessage;
import com.navercorp.pinpoint.grpc.trace.SpanGrpc;
import io.github.bucket4j.Bandwidth;
import io.grpc.Attributes;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptors;
import io.grpc.ServiceDescriptor;
import io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.MetadataUtils;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StreamRateLimitServerInterceptorTest {

    @Test
    void interceptCall() {
        Bandwidth bandwidth = bandwidth();

        RateLimitClientStreamServerInterceptor interceptor = new RateLimitClientStreamServerInterceptor("span-service", bandwidth, Duration.ofSeconds(1));

        ServiceDescriptor desc = SpanGrpc.getServiceDescriptor();
        MethodDescriptor<PSpanMessage, Empty> methodDescriptor = (MethodDescriptor<PSpanMessage, Empty>) desc.getMethods().iterator().next();
        ServerCall<PSpanMessage, Empty> call = getServerCall(methodDescriptor);

        Metadata headers = getMetadata();

        ServerCallHandler<PSpanMessage, Empty> handler = Mockito.mock(ServerCallHandler.class);
        ServerCall.Listener<PSpanMessage> serverCallListener = Mockito.mock(ServerCall.Listener.class);

        when(handler.startCall(call, headers)).thenReturn(serverCallListener);

        ServerCall.Listener<PSpanMessage> listener = interceptor.interceptCall(call, headers, handler);
        listener.onMessage(PSpanMessage.newBuilder().build());

        verify(serverCallListener).onMessage(any());
    }



    private Bandwidth bandwidth() {
        return Bandwidth.builder()
                .capacity(100)
                .refillGreedy(100, Duration.ofSeconds(1))
                .build();
    }


    private ServerCall<PSpanMessage, Empty> getServerCall(MethodDescriptor<PSpanMessage, Empty> methodDescriptor) {
        ServerCall<PSpanMessage, Empty> call = Mockito.mock(ServerCall.class);

        when(call.getMethodDescriptor()).thenReturn(methodDescriptor);

        SocketAddress inetSocketAddress = new InetSocketAddress(80);
        Attributes attributes = Attributes.newBuilder().set(Grpc.TRANSPORT_ATTR_REMOTE_ADDR, inetSocketAddress).build();
        when(call.getAttributes()).thenReturn(attributes);

        return call;
    }

    private Metadata getMetadata() {
        Metadata headers = new Metadata();
        headers.put(Header.AGENT_ID_KEY, "agent-1234");
        headers.put(Header.APPLICATION_NAME_KEY, "app-abc");
        return headers;
    }


    @Test
    void interceptCall_bandwidth() {
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(1)
                .refillGreedy(1, Duration.ofMinutes(1))
                .build();
        RateLimitClientStreamServerInterceptor interceptor = new RateLimitClientStreamServerInterceptor("span-service", bandwidth, Duration.ofSeconds(1));

        ServiceDescriptor desc = SpanGrpc.getServiceDescriptor();
        MethodDescriptor<PSpanMessage, Empty> methodDescriptor = (MethodDescriptor<PSpanMessage, Empty>) desc.getMethods().iterator().next();

        ServerCall<PSpanMessage, Empty> call = getServerCall(methodDescriptor);

        Metadata headers = getMetadata();

        ServerCallHandler<PSpanMessage, Empty> handler = Mockito.mock(ServerCallHandler.class);
        ServerCall.Listener<PSpanMessage> serverCallListener = Mockito.mock(ServerCall.Listener.class);

        when(handler.startCall(call, headers)).thenReturn(serverCallListener);

        ServerCall.Listener<PSpanMessage> listener = interceptor.interceptCall(call, headers, handler);
        PSpanMessage spanMessage = PSpanMessage.newBuilder().build();
        listener.onMessage(spanMessage);
        listener.onMessage(PSpanMessage.newBuilder().build());

        verify(serverCallListener).onMessage(spanMessage);
        // Only for the dropped message: the delegate asks for the next one after a message it receives
        verify(call).request(1);
    }

    @Test
    void interceptCall_bandwidth_streamContinuesAfterDrop() throws Exception {
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(1)
                .refillGreedy(1, Duration.ofMinutes(1))
                .build();
        RateLimitClientStreamServerInterceptor interceptor = new RateLimitClientStreamServerInterceptor("span-service", bandwidth, Duration.ofSeconds(1));

        StreamObserver<PSpanMessage> serverStream = Mockito.mock(StreamObserver.class);
        SpanGrpc.SpanImplBase spanService = new SpanGrpc.SpanImplBase() {
            @Override
            public StreamObserver<PSpanMessage> sendSpan(StreamObserver<Empty> responseObserver) {
                return serverStream;
            }
        };

        Server server = NettyServerBuilder.forAddress(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
                .addService(ServerInterceptors.intercept(spanService, interceptor))
                .build()
                .start();
        ManagedChannel channel = NettyChannelBuilder.forAddress(server.getListenSockets().get(0))
                .usePlaintext()
                .intercept(MetadataUtils.newAttachHeadersInterceptor(getMetadata()))
                .build();
        try {
            StreamObserver<PSpanMessage> clientStream = SpanGrpc.newStub(channel).sendSpan(Mockito.mock(StreamObserver.class));
            for (int i = 0; i < 10; i++) {
                clientStream.onNext(PSpanMessage.getDefaultInstance());
            }
            clientStream.onCompleted();

            // Delivered only after every message has been read, so it never comes if a drop stops the stream
            verify(serverStream, timeout(5000)).onCompleted();
            verify(serverStream).onNext(any());
        } finally {
            channel.shutdownNow();
            server.shutdownNow();
        }
    }
}