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

package com.navercorp.pinpoint.profiler.context.id;

import com.navercorp.pinpoint.bootstrap.context.TraceId;
import com.navercorp.pinpoint.common.profiler.util.TransactionId;
import com.navercorp.pinpoint.common.profiler.util.TransactionIdUtils;
import com.navercorp.pinpoint.common.profiler.util.TransactionIdV2;
import com.navercorp.pinpoint.profiler.name.v1.ObjectNameV1;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

public class TimeRandomTraceIdFactoryTest {

    private final TimeRandomTraceIdFactory factory = new TimeRandomTraceIdFactory();

    @Test
    public void newTraceId_v1Format() {
        TraceId traceId = factory.newTraceId(7);

        String[] parts = traceId.getTransactionId().split("\\^");
        Assertions.assertEquals(3, parts.length);
        Assertions.assertEquals(22, parts[0].length());
        // the version, not the agentStartTime
        Assertions.assertEquals("2", parts[1]);
        // not the local transaction id
        Assertions.assertEquals("0", parts[2]);
        Assertions.assertTrue(traceId.isRoot());
    }

    @Test
    public void newTraceId_agentIdFieldHolds16Bytes() {
        TransactionId transactionId = TransactionIdUtils.parseTransactionId(factory.newTraceId(1).getTransactionId());

        Assertions.assertEquals(TransactionIdV2.class, transactionId.getClass());
        byte[] id = Base64.getUrlDecoder().decode(transactionId.getAgentId());
        Assertions.assertEquals(16, id.length);
    }

    @Test
    public void newTransactionId_timePrefix() {
        long epochMillis = 1795660641403L;

        TransactionIdV2 transactionId = TimeRandomTraceIdFactory.newTransactionId(epochMillis);

        Assertions.assertEquals(epochMillis, transactionId.getHigh() >>> 16);
    }

    @Test
    public void newTransactionId_random80Bits() {
        long highOr = 0;
        long highAnd = -1;
        long lowOr = 0;
        long lowAnd = -1;
        for (int i = 0; i < 1000; i++) {
            TransactionIdV2 transactionId = TimeRandomTraceIdFactory.newTransactionId(0);
            highOr |= transactionId.getHigh();
            highAnd &= transactionId.getHigh();
            lowOr |= transactionId.getLow();
            lowAnd &= transactionId.getLow();
        }
        // every bit of the random part has been both 0 and 1, the time part is not touched
        Assertions.assertEquals(0xFFFFL, highOr);
        Assertions.assertEquals(0, highAnd);
        Assertions.assertEquals(-1, lowOr);
        Assertions.assertEquals(0, lowAnd);
    }

    @Test
    public void newTransactionId_noDuplicateInSameMillis() {
        long epochMillis = System.currentTimeMillis();
        int count = 100000;

        Set<String> ids = new HashSet<>(count * 2);
        for (int i = 0; i < count; i++) {
            ids.add(TimeRandomTraceIdFactory.newTransactionId(epochMillis).getId());
        }
        Assertions.assertEquals(count, ids.size());
    }

    @Test
    public void continueTraceId_roundTrip() {
        TraceId parent = factory.newTraceId(3);

        TraceId child = factory.continueTraceId(parent.getTransactionId(), parent.getSpanId(), 100L, (short) 0);

        Assertions.assertEquals(parent.getTransactionId(), child.getTransactionId());
        Assertions.assertEquals(parent.getSpanId(), child.getParentSpanId());
        Assertions.assertEquals(100L, child.getSpanId());
    }

    @Test
    public void continueTraceId_v1() {
        String v1 = "upstream-agent^1700000000000^7";

        TraceId child = factory.continueTraceId(v1, 2222L, 1001L, (short) 0);

        Assertions.assertEquals(v1, child.getTransactionId());
    }

    @Test
    public void defaultFactory_continueTraceId_v2() {
        // an agent that creates the version 1 reads the version 2
        TraceIdFactory defaultFactory = new DefaultTraceIdFactory(new ObjectNameV1("agentId", "agentName", "applicationName"), 1700000000000L);
        TraceId parent = factory.newTraceId(3);

        TraceId child = defaultFactory.continueTraceId(parent.getTransactionId(), parent.getSpanId(), 100L, (short) 0);

        Assertions.assertEquals(parent.getTransactionId(), child.getTransactionId());
    }

    @Test
    public void continueTraceId_malformed() {
        // rejected, not handled as V1
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> factory.continueTraceId("agentId^2^0", 2222L, 1001L, (short) 0));
    }
}
