package com.navercorp.pinpoint.realtime.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ATCSupplyTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void jsonRoundTrip() {
        ATCSupply supply = newSupply("service-name");

        String json = mapper.writeValueAsString(supply);
        ATCSupply actual = mapper.readValue(json, ATCSupply.class);

        assertThat(actual).isEqualTo(supply);
        assertThat(actual.getServiceName()).isEqualTo("service-name");
        assertThat(actual.getApplicationName()).isEqualTo("application-name");
        assertThat(actual.getAgentId()).isEqualTo("agent-id");
        assertThat(actual.getStartTimestamp()).isEqualTo(1234L);
        assertThat(actual.getCollectorId()).isEqualTo("collector-id");
        assertThat(actual.getValues()).containsExactly(1, 2, 3, 4);
        assertThat(actual.getMessage()).isEqualTo(ATCSupply.Message.OK);
    }

    @Test
    void missingServiceName() {
        String json = """
                {"applicationName":"application-name","agentId":"agent-id","startTimestamp":1234,\
                "collectorId":"collector-id","values":[],"message":"OK"}""";

        assertThatThrownBy(() -> mapper.readValue(json, ATCSupply.class))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void equalsByServiceName() {
        ATCSupply supply = newSupply("service-name");

        assertThat(supply).isEqualTo(newSupply("service-name")).hasSameHashCodeAs(newSupply("service-name"));
        assertThat(supply).isNotEqualTo(newSupply("other-service"));
    }

    @Test
    void nullField() {
        assertThatThrownBy(() -> new ATCSupply("service-name", "application-name", "agent-id", 1234L, null, List.of(), ATCSupply.Message.OK))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ATCSupply("service-name", "application-name", "agent-id", 1234L, "collector-id", null, ATCSupply.Message.OK))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ATCSupply("service-name", "application-name", "agent-id", 1234L, "collector-id", List.of(), null))
                .isInstanceOf(NullPointerException.class);
    }

    private static ATCSupply newSupply(String serviceName) {
        return new ATCSupply(serviceName, "application-name", "agent-id", 1234L, "collector-id", List.of(1, 2, 3, 4), ATCSupply.Message.OK);
    }
}
