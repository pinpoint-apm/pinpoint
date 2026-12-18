package com.navercorp.pinpoint.realtime.dto;

import com.navercorp.pinpoint.common.server.cluster.ClusterKey;
import com.navercorp.pinpoint.realtime.serde.ClusterKeyDeserializer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ATDDemandTest {

    private final JsonMapper mapper = newMapper();

    private static JsonMapper newMapper() {
        SimpleModule module = new SimpleModule("ClusterKeyDeserializer");
        module.addDeserializer(ClusterKey.class, new ClusterKeyDeserializer());
        return JsonMapper.builder().addModule(module).build();
    }

    @Test
    void jsonRoundTrip() {
        ClusterKey clusterKey = new ClusterKey("service-name", "application-name", "agent-id", 1234L);
        ATDDemand demand = new ATDDemand(1L, clusterKey, true, 10, List.of("thread-1"), List.of(7L));

        String json = mapper.writeValueAsString(demand);
        ATDDemand actual = mapper.readValue(json, ATDDemand.class);

        assertThat(actual.getId()).isEqualTo(1L);
        assertThat(actual.getClusterKey()).isEqualTo(clusterKey);
        assertThat(actual.isLight()).isTrue();
        assertThat(actual.getLimit()).isEqualTo(10);
        assertThat(actual.getThreadNameList()).containsExactly("thread-1");
        assertThat(actual.getLocalTraceIdList()).containsExactly(7L);
    }

    @Test
    void lightPropertyName() {
        ClusterKey clusterKey = new ClusterKey("service-name", "application-name", "agent-id", 1234L);
        ATDDemand demand = new ATDDemand(1L, clusterKey, true, 0, null, null);

        String json = mapper.writeValueAsString(demand);

        // the property name of the previous setter based ATDDemand
        assertThat(json).contains("\"light\":true").doesNotContain("isLight");
    }

    @Test
    void missingOptionalLists() {
        String json = """
                {"id":1,"clusterKey":{"serviceName":"service-name","applicationName":"application-name",\
                "agentId":"agent-id","startTimestamp":1234},"light":true,"limit":0}""";

        ATDDemand actual = mapper.readValue(json, ATDDemand.class);

        assertThat(actual.isLight()).isTrue();
        assertThat(actual.getThreadNameList()).isNull();
        assertThat(actual.getLocalTraceIdList()).isNull();
    }

    @Test
    void nullClusterKey() {
        assertThatThrownBy(() -> new ATDDemand(1L, null, true, 0, null, null))
                .isInstanceOf(NullPointerException.class);
    }
}
