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
package com.navercorp.pinpoint.alarm.core.uristat.vo;

import com.navercorp.pinpoint.alarm.core.vo.CoreAlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;

import java.util.List;
import java.util.Objects;

/**
 * The URI stats of one application over a range, narrowed by the rule's filters.
 */
public class UriStatAlarmQuery {

    private final String tenantId;
    private final String serviceName;
    private final String applicationName;
    private final long from;
    private final long to;
    private final List<Filter> filters;

    public UriStatAlarmQuery(String tenantId, String serviceName, String applicationName,
                             long from, long to, List<Filter> filters) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.serviceName = Objects.requireNonNull(serviceName, "serviceName");
        this.applicationName = Objects.requireNonNull(applicationName, "applicationName");
        this.from = from;
        this.to = to;
        this.filters = List.copyOf(filters);
    }

    public String getTenantId() {
        return tenantId;
    }

    public String getServiceName() {
        return serviceName;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public long getFrom() {
        return from;
    }

    public long getTo() {
        return to;
    }

    public List<Filter> getFilters() {
        return filters;
    }

    /**
     * {@code column} is written into the statement as it is, so it has to be one of the data
     * source's own filter keys. {@code value} is bound.
     */
    public record Filter(String column, AlarmFilter.Op op, String value) {

        public Filter {
            Objects.requireNonNull(column, "column");
            if (!CoreAlarmDataSource.URI_STAT.filterKeys().contains(column)) {
                throw new IllegalArgumentException("not a URI_STAT filter key: " + column);
            }
            Objects.requireNonNull(op, "op");
            Objects.requireNonNull(value, "value");
        }

        public static Filter of(AlarmFilter filter) {
            return new Filter(filter.getKey(), filter.getOp(), filter.getValue());
        }
    }
}
