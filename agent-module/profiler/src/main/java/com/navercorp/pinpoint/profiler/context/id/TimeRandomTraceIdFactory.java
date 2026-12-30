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

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Creates a 16 byte transaction id, {@link TransactionIdV2}.
 * <pre>
 * id (16 bytes) = epoch millis (48 bits) + random (80 bits), a new random value for every id
 * </pre>
 * The id is not made of the agentId and the local transaction id of the agent.
 */
public class TimeRandomTraceIdFactory implements TraceIdFactory {

    private static final int RANDOM_HIGH_BITS = 16;
    private static final long RANDOM_HIGH_MASK = 0xFFFFL;

    @Override
    public TraceId newTraceId(long localTransactionId) {
        final TransactionId transactionId = newTransactionId(System.currentTimeMillis());
        return DefaultTraceIdFactory.newTraceId(transactionId);
    }

    @Override
    public TraceId continueTraceId(String transactionId, long parentSpanId, long spanId, short flags) {
        Objects.requireNonNull(transactionId, "transactionId");

        final TransactionId parseTxId = TransactionIdUtils.parseTransactionId(transactionId);
        return DefaultTraceIdFactory.continueTraceId(parseTxId, parentSpanId, spanId, flags);
    }

    static TransactionIdV2 newTransactionId(long epochMillis) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final long high = (epochMillis << RANDOM_HIGH_BITS) | (random.nextLong() & RANDOM_HIGH_MASK);
        final long low = random.nextLong();
        return new TransactionIdV2(high, low);
    }
}
