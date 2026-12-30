package com.navercorp.pinpoint.collector.handler.grpc;

import com.navercorp.pinpoint.collector.service.ExceptionMetaDataService;
import com.navercorp.pinpoint.common.server.bo.exception.ExceptionMetaDataBo;
import com.navercorp.pinpoint.common.server.io.ServerHeader;
import com.navercorp.pinpoint.common.server.io.ServerRequest;
import com.navercorp.pinpoint.common.server.io.ServerResponse;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.grpc.trace.PExceptionMetaData;
import com.navercorp.pinpoint.grpc.trace.PResult;
import com.navercorp.pinpoint.grpc.trace.PTransactionId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GrpcExceptionMetaDataHandlerTest {

    private final ExceptionMetaDataService service = mock(ExceptionMetaDataService.class);
    private final GrpcExceptionMetaDataHandler handler = new GrpcExceptionMetaDataHandler(service);

    @Test
    void transactionId_v2() {
        ServerTraceId v2 = new PinpointServerTraceIdV2(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
        String encoded = v2.toString().split("\\^")[0];

        PResult result = handle(encoded);

        ArgumentCaptor<ExceptionMetaDataBo> captor = ArgumentCaptor.forClass(ExceptionMetaDataBo.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().getTransactionId()).isEqualTo(v2);
        assertThat(result.getSuccess()).isTrue();
    }

    @Test
    void transactionId_v2_malformed() {
        PResult result = handle("agentId");

        verifyNoInteractions(service);
        assertThat(result.getSuccess()).isFalse();
    }

    @SuppressWarnings("unchecked")
    private PResult handle(String agentIdField) {
        PTransactionId transactionId = PTransactionId.newBuilder().setAgentId(agentIdField).setAgentStartTime(2).setSequence(0).build();
        ServerHeader header = mock(ServerHeader.class);
        when(header.getAgentId()).thenReturn("agent");
        when(header.getApplicationName()).thenReturn("app");
        when(header.getServiceName()).thenReturn("service");
        ServerRequest<PExceptionMetaData> request = mock(ServerRequest.class);
        when(request.getHeader()).thenReturn(header);
        when(request.getData()).thenReturn(PExceptionMetaData.newBuilder().setTransactionId(transactionId).setSpanId(1).build());
        ServerResponse<PResult> response = mock(ServerResponse.class);

        handler.handleRequest(request, response);

        ArgumentCaptor<PResult> captor = ArgumentCaptor.forClass(PResult.class);
        verify(response).write(captor.capture());
        return captor.getValue();
    }
}
