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

import com.navercorp.pinpoint.alarm.vo.AlarmCondition.ComparisonOp;

import java.util.Objects;

/**
 * The URIs whose own value of {@code metric} meets {@code op threshold}, furthest past it first.
 */
public class UriStatLineQuery extends UriStatAlarmQuery {

    private final String metric;
    private final ComparisonOp op;
    private final double threshold;
    private final int limit;

    public UriStatLineQuery(UriStatAlarmQuery query, String metric, ComparisonOp op, double threshold, int limit) {
        super(query.getTenantId(), query.getServiceName(), query.getApplicationName(),
                query.getFrom(), query.getTo(), query.getFilters());
        this.metric = Objects.requireNonNull(metric, "metric");
        this.op = Objects.requireNonNull(op, "op");
        this.threshold = threshold;
        this.limit = limit;
    }

    public String getMetric() {
        return metric;
    }

    /** Written into the statement as it is, so it only ever comes from {@link ComparisonOp}. */
    public String getOpSymbol() {
        return op.symbol();
    }

    public boolean isAscending() {
        return op.isBelow();
    }

    public double getThreshold() {
        return threshold;
    }

    public int getLimit() {
        return limit;
    }
}
