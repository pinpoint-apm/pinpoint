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

import com.navercorp.pinpoint.common.server.cluster.ClusterKey;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * @author youngjin.kim2
 */
public class ATDDemand implements RealtimeDemand {

    private final long id;
    private final ClusterKey clusterKey;
    private final boolean light;
    private final int limit; // optional
    private final @Nullable List<String> threadNameList; // optional
    private final @Nullable List<Long> localTraceIdList; // optional

    public ATDDemand(long id,
                     ClusterKey clusterKey,
                     boolean light,
                     int limit,
                     @Nullable List<String> threadNameList,
                     @Nullable List<Long> localTraceIdList) {
        this.id = id;
        this.clusterKey = Objects.requireNonNull(clusterKey, "clusterKey");
        this.light = light;
        this.limit = limit;
        this.threadNameList = threadNameList;
        this.localTraceIdList = localTraceIdList;
    }

    public long getId() {
        return id;
    }

    public ClusterKey getClusterKey() {
        return clusterKey;
    }

    public boolean isLight() {
        return light;
    }

    public int getLimit() {
        return limit;
    }

    @Nullable
    public List<String> getThreadNameList() {
        return threadNameList;
    }

    @Nullable
    public List<Long> getLocalTraceIdList() {
        return localTraceIdList;
    }

    @Override
    public String toString() {
        return "ATDDemand{" +
                "id=" + id +
                ", clusterKey=" + clusterKey +
                ", isLight=" + light +
                ", limit=" + limit +
                ", threadNameList=" + threadNameList +
                ", localTraceIdList=" + localTraceIdList +
                '}';
    }
}
