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


import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * @author youngjin.kim2
 */
public class ATDSupply implements RealtimeSupply {

    private final List<ActiveThreadDump> threadDumps; // required
    private final @Nullable String type; // optional
    private final @Nullable String subType; // optional
    private final @Nullable String version; // optional

    public ATDSupply(List<ActiveThreadDump> threadDumps,
                     @Nullable String type,
                     @Nullable String subType,
                     @Nullable String version) {
        this.threadDumps = Objects.requireNonNull(threadDumps, "threadDumps");
        this.type = type;
        this.subType = subType;
        this.version = version;
    }

    public List<ActiveThreadDump> getThreadDumps() {
        return threadDumps;
    }

    @Nullable
    public String getType() {
        return type;
    }

    @Nullable
    public String getSubType() {
        return subType;
    }

    @Nullable
    public String getVersion() {
        return version;
    }
}
