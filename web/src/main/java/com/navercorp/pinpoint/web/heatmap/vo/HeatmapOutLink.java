/*
 * Copyright 2026 NAVER Corp.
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

package com.navercorp.pinpoint.web.heatmap.vo;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * What the collector stored in the link table for a link drawn on the server map.
 *
 * @param destinationServiceType null : a rpc client, its type is not known
 */
public record HeatmapOutLink(String serviceName,
                                String applicationName,
                                int applicationServiceType,
                                List<String> destinations,
                                @Nullable Integer destinationServiceType) {

    public HeatmapOutLink {
        Objects.requireNonNull(serviceName, "serviceName");
        Objects.requireNonNull(applicationName, "applicationName");
        Objects.requireNonNull(destinations, "destinations");
    }

    // true : stored with the type of the rpc client the caller used, which hbase does not have.
    // e.g. appA -> host1:8080(HTTP_CLIENT)
    public boolean isRpcDestination() {
        return destinationServiceType == null;
    }
}
