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

package com.navercorp.pinpoint.common.server.bo;

import com.navercorp.pinpoint.io.SpanVersion;

import java.util.concurrent.TimeUnit;

/**
 * The time unit of the raw span time fields: the timestamps and the elapsed time.
 * Pre-V3 spans persist epoch millis, TRACE_V3 spans persist epoch nanos;
 * the raw {@code long} stays on the owning Bo and it is converted with the {@link TimeUnit} on access.
 *
 * @author Woonduk Kang(emeroad)
 */
public final class TraceTimeUnit {

    private TraceTimeUnit() {
    }

    /**
     * @param version the version as the unsigned byte that is stored
     * @return the time unit of the raw time fields of the version
     */
    public static TimeUnit ofVersion(byte version) {
        if (version == SpanVersion.TRACE_V3) {
            return TimeUnit.NANOSECONDS;
        }
        return TimeUnit.MILLISECONDS;
    }
}
