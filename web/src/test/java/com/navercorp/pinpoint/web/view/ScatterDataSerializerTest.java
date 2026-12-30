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

package com.navercorp.pinpoint.web.view;

import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.server.util.json.Jackson;
import com.navercorp.pinpoint.web.scatter.ScatterDataBuilder;
import com.navercorp.pinpoint.web.scatter.vo.Dot;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class ScatterDataSerializerTest {

    private static final long FROM = 1700000000000L;
    private static final long TO = FROM + 60_000;

    private final JsonMapper mapper = Jackson.newMapper();

    @Test
    public void serialize_v1() {
        ServerTraceId id1 = new PinpointServerTraceId("txAgent", 1690000000000L, 1);
        ServerTraceId id2 = new PinpointServerTraceId("txAgent", 1690000000000L, 2);
        ServerTraceId id3 = new PinpointServerTraceId("txAgent2", 1690000000000L, 1);

        JsonNode scatter = serialize(id1, id2, id3);

        // one metadata for each transaction agent
        assertThat(scatter.get("metadata")).hasSize(2);
        assertThat(scatter.get("dotList")).allMatch(dot -> dot.get(3).isNumber());
        assertThat(readTransactionIds(scatter)).containsExactlyInAnyOrder(id1, id2, id3);
    }

    @Test
    public void serialize_v2() {
        ServerTraceId id1 = new PinpointServerTraceIdV2(newTraceId(1));
        ServerTraceId id2 = new PinpointServerTraceIdV2(newTraceId(2));

        JsonNode scatter = serialize(id1, id2);

        assertThat(scatter.get("metadata")).hasSize(1);
        assertThat(scatter.get("dotList")).allMatch(dot -> dot.get(3).isString());
        assertThat(readTransactionIds(scatter)).containsExactlyInAnyOrder(id1, id2);
    }

    @Test
    public void serialize_otel() {
        ServerTraceId id1 = new OtelServerTraceId(newTraceId(1));
        ServerTraceId id2 = new OtelServerTraceId(newTraceId(2));

        JsonNode scatter = serialize(id1, id2);

        assertThat(scatter.get("metadata")).hasSize(1);
        assertThat(scatter.get("dotList")).allMatch(dot -> dot.get(3).isString());
        assertThat(readTransactionIds(scatter)).containsExactlyInAnyOrder(id1, id2);
    }

    private JsonNode serialize(ServerTraceId... transactionIds) {
        ScatterDataBuilder builder = new ScatterDataBuilder(FROM, TO, 100, 100);
        for (ServerTraceId transactionId : transactionIds) {
            builder.addDot(new Dot(transactionId, FROM + 1000, 10, 0, "agentId"));
        }
        return mapper.readTree(mapper.writeValueAsString(builder.build()));
    }

    // same as the frontend: a number is completed with the metadata, a string is the complete id
    private List<ServerTraceId> readTransactionIds(JsonNode scatter) {
        List<ServerTraceId> result = new ArrayList<>();
        for (JsonNode dot : scatter.get("dotList")) {
            JsonNode metadata = scatter.get("metadata").get(dot.get(2).asString());
            assertThat(metadata.get(0).asString()).isEqualTo("agentId");

            JsonNode transactionId = dot.get(3);
            if (transactionId.isString()) {
                result.add(ServerTraceId.of(transactionId.asString()));
            } else {
                result.add(ServerTraceId.of(metadata.get(1).asString() + "^" + metadata.get(2).asString() + "^" + transactionId.asString()));
            }
        }
        return result;
    }

    private byte[] newTraceId(int lastByte) {
        final byte[] traceId = new byte[16];
        traceId[15] = (byte) lastByte;
        return traceId;
    }
}
