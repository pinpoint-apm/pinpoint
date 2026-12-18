/*
 * Copyright 2023 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.realtime.dto;

import com.navercorp.pinpoint.common.server.bo.event.ThreadDumpBo;
import org.jspecify.annotations.Nullable;

/**
 * @author youngjin.kim2
 */
public class ActiveThreadDump {

    private final long startTime; // required
    private final long localTraceId; // required
    private final @Nullable ThreadDumpBo threadDump; // required
    private final boolean sampled; // required
    private final @Nullable String transactionId; // optional
    private final @Nullable String entryPoint; // optional

    public ActiveThreadDump(long startTime,
                            long localTraceId,
                            @Nullable ThreadDumpBo threadDump,
                            boolean sampled,
                            @Nullable String transactionId,
                            @Nullable String entryPoint) {
        this.startTime = startTime;
        this.localTraceId = localTraceId;
        this.threadDump = threadDump;
        this.sampled = sampled;
        this.transactionId = transactionId;
        this.entryPoint = entryPoint;
    }

    public long getStartTime() {
        return startTime;
    }

    public long getLocalTraceId() {
        return localTraceId;
    }

    @Nullable
    public ThreadDumpBo getThreadDump() {
        return threadDump;
    }

    public boolean isSampled() {
        return sampled;
    }

    @Nullable
    public String getTransactionId() {
        return transactionId;
    }

    @Nullable
    public String getEntryPoint() {
        return entryPoint;
    }
}
