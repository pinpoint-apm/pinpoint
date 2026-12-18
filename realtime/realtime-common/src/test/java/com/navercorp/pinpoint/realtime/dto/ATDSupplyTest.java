package com.navercorp.pinpoint.realtime.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ATDSupplyTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void jsonRoundTrip() {
        ActiveThreadDump threadDump = new ActiveThreadDump(1000L, 7L, null, true, "transactionId", "entryPoint");
        ATDSupply supply = new ATDSupply(List.of(threadDump), "type", "subType", "version");

        String json = mapper.writeValueAsString(supply);
        ATDSupply actual = mapper.readValue(json, ATDSupply.class);

        assertThat(actual.getType()).isEqualTo("type");
        assertThat(actual.getSubType()).isEqualTo("subType");
        assertThat(actual.getVersion()).isEqualTo("version");
        assertThat(actual.getThreadDumps()).hasSize(1);
        ActiveThreadDump actualThreadDump = actual.getThreadDumps().get(0);
        assertThat(actualThreadDump.getStartTime()).isEqualTo(1000L);
        assertThat(actualThreadDump.getLocalTraceId()).isEqualTo(7L);
        assertThat(actualThreadDump.getThreadDump()).isNull();
        assertThat(actualThreadDump.isSampled()).isTrue();
        assertThat(actualThreadDump.getTransactionId()).isEqualTo("transactionId");
        assertThat(actualThreadDump.getEntryPoint()).isEqualTo("entryPoint");
    }

    @Test
    void missingOptionalFields() {
        ATDSupply actual = mapper.readValue("{\"threadDumps\":[]}", ATDSupply.class);

        assertThat(actual.getThreadDumps()).isEmpty();
        assertThat(actual.getType()).isNull();
        assertThat(actual.getSubType()).isNull();
        assertThat(actual.getVersion()).isNull();
    }
}
