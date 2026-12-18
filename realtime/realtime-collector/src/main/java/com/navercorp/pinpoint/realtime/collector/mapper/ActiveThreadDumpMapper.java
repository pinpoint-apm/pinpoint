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
package com.navercorp.pinpoint.realtime.collector.mapper;

import com.navercorp.pinpoint.grpc.trace.PActiveThreadDump;
import com.navercorp.pinpoint.grpc.trace.PActiveThreadLightDump;
import com.navercorp.pinpoint.realtime.dto.ActiveThreadDump;

/**
 * @author youngjin.kim2
 */
class ActiveThreadDumpMapper {

    static ActiveThreadDump from(PActiveThreadDump dump) {
        return new ActiveThreadDump(
                dump.getStartTime(),
                dump.getLocalTraceId(),
                ThreadDumpMapper.from(dump.getThreadDump()),
                dump.getSampled(),
                dump.getTransactionId(),
                dump.getEntryPoint());
    }

    static ActiveThreadDump fromLight(PActiveThreadLightDump dump) {
        return new ActiveThreadDump(
                dump.getStartTime(),
                dump.getLocalTraceId(),
                ThreadDumpMapper.from(dump.getThreadDump()),
                dump.getSampled(),
                dump.getTransactionId(),
                dump.getEntryPoint());
    }

}
