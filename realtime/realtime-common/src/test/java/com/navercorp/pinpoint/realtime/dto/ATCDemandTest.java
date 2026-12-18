package com.navercorp.pinpoint.realtime.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ATCDemandTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void jsonRoundTrip() {
        ATCDemand demand = new ATCDemand(1L, "service-name", "application-name", "agent-id", 1234L);

        String json = mapper.writeValueAsString(demand);
        ATCDemand actual = mapper.readValue(json, ATCDemand.class);

        assertThat(actual).isEqualTo(demand);
        assertThat(actual.getId()).isEqualTo(1L);
        assertThat(actual.getServiceName()).isEqualTo("service-name");
        assertThat(actual.getApplicationName()).isEqualTo("application-name");
        assertThat(actual.getAgentId()).isEqualTo("agent-id");
        assertThat(actual.getStartTimestamp()).isEqualTo(1234L);
    }

    @Test
    void missingServiceName() {
        String json = """
                {"id":1,"applicationName":"application-name","agentId":"agent-id","startTimestamp":1234}""";

        assertThatThrownBy(() -> mapper.readValue(json, ATCDemand.class))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void emptyField() {
        assertThatThrownBy(() -> new ATCDemand(1L, "", "application-name", "agent-id", 1234L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ATCDemand(1L, "service-name", "", "agent-id", 1234L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ATCDemand(1L, "service-name", "application-name", null, 1234L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
