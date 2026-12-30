/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.trace.span;

import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.util.StringUtils;
import com.navercorp.pinpoint.web.trace.controller.TransactionController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public class SpanFilters {
    private static final long DEFAULT_FOCUS_TIMESTAMP = Long.parseLong(TransactionController.DEFAULT_FOCUS_TIMESTAMP);


    public static Predicate<SpanBo> spanFilter(long spanId, String agentId, long focusTimestamp) {
        FilterBuilder builder = newBuilder();

        if (spanId != SpanId.NULL) {
            Predicate<SpanBo> filter = SpanFilters.spanIdFilter(spanId);
            builder.addFilter(filter);
        }
        if (StringUtils.hasLength(agentId)) {
            Predicate<SpanBo> filter = SpanFilters.agentIdFilter(agentId);
            builder.addFilter(filter);
        }
        if (focusTimestamp != DEFAULT_FOCUS_TIMESTAMP) {
            Predicate<SpanBo> filter = SpanFilters.collectorAcceptTimeFilter(focusTimestamp);
            builder.addFilter(filter);
        }
//
//        Predicate<SpanBo> filter = filterChain.stream()
//                .reduce(x -> true, Predicate::and);
//        return filter;
        return builder.build();
    }

    public static FilterBuilder newBuilder() {
        return new FilterBuilder();
    }

    public static class FilterBuilder {
        private final List<Predicate<SpanBo>> predicates = new ArrayList<>();

        public void addFilter(Predicate<SpanBo> filter) {
            Objects.requireNonNull(filter, "filter");
            this.predicates.add(filter);
        }

        public Predicate<SpanBo> build() {
            return new PredicateChain(predicates);
        }
    }

    public static class PredicateChain implements Predicate<SpanBo> {
        private final Predicate<SpanBo>[] predicates;

        @SuppressWarnings("unchecked")
        public PredicateChain(List<Predicate<SpanBo>> predicates) {
            Objects.requireNonNull(predicates, "predicates");
            this.predicates = predicates.toArray(new Predicate[0]);
        }

        @Override
        public boolean test(SpanBo spanBo) {
            for (Predicate<SpanBo> predicate : predicates) {
                if (!predicate.test(spanBo)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public String toString() {
            return "PredicateChain{" +
                    "predicates=" + Arrays.toString(predicates) +
                    '}';
        }
    }

    public static Predicate<SpanBo> collectorAcceptTimeFilter(final long collectorAcceptTime) {
        return new CollectorAcceptTimePredicate(collectorAcceptTime);
    }


    private static class CollectorAcceptTimePredicate implements Predicate<SpanBo> {
        private final long collectorAcceptTime;

        public CollectorAcceptTimePredicate(long collectorAcceptTime) {
            this.collectorAcceptTime = collectorAcceptTime;
        }

        @Override
        public boolean test(SpanBo spanBo) {
            return spanBo.getCollectorAcceptTime() == collectorAcceptTime;
        }

        @Override
        public String toString() {
            return "collectorAcceptTimeFilter:" + collectorAcceptTime;
        }
    }

    public static Predicate<SpanBo> spanIdFilter(final long spanId) {
        return new SpanIdPredicate(spanId);
    }


    private static class SpanIdPredicate implements Predicate<SpanBo> {
        private final long spanId;

        public SpanIdPredicate(long spanId) {
            this.spanId = spanId;
        }

        @Override
        public boolean test(SpanBo spanBo) {
            return spanBo.getSpanId() == spanId;
        }

        @Override
        public String toString() {
            return "spanIdFilter:" + spanId;
        }
    }

    public static Predicate<SpanBo> agentIdFilter(String agentId) {
        return new SpanAgentIdPredicate(agentId);
    }

    // Also used in SpanQueryBuilder
    private static class SpanAgentIdPredicate implements Predicate<SpanBo> {
        private final String agentId;

        public SpanAgentIdPredicate(String agentId) {
            this.agentId = Objects.requireNonNull(agentId, "agentId");
        }

        @Override
        public boolean test(SpanBo spanBo) {
            return agentId.equals(spanBo.getAgentId());
        }

        @Override
        public String toString() {
            return "agentIdFilter:" + agentId;
        }
    }

    // -----------------------
    // SpanQueryBuilder
    public static Predicate<SpanBo> transactionIdFilter(ServerTraceId transactionId) {
        Objects.requireNonNull(transactionId, "transactionId");
        return new Predicate<>() {
            @Override
            public boolean test(SpanBo spanBo) {
                return isSameTransaction(transactionId, spanBo.getTransactionId());
            }

            @Override
            public String toString() {
                return "transactionId=" + transactionId;
            }
        };
    }

    public static boolean isSameTransaction(ServerTraceId transactionId, ServerTraceId spanTransactionId) {
        if (transactionId instanceof PinpointServerTraceId || spanTransactionId instanceof PinpointServerTraceId) {
            return transactionId.equals(spanTransactionId);
        }
        // The Pinpoint V2 spans and the OpenTelemetry spans of the same 16-byte trace id are one transaction in the same row
        return spanTransactionId != null && Arrays.equals(transactionId.getId(), spanTransactionId.getId());
    }

    public static Predicate<SpanBo> applicationIdFilter(String applicationName) {
        Objects.requireNonNull(applicationName, "applicationName");

        return new Predicate<>() {
            @Override
            public boolean test(SpanBo spanBo) {
                return applicationName.equals(spanBo.getApplicationName());
            }

            @Override
            public String toString() {
                return "applicationName=" + applicationName;
            }
        };
    }


    public static Predicate<SpanBo> responseTimeFilter(int responseTime) {
        return new Predicate<>() {
            @Override
            public boolean test(SpanBo spanBo) {
                return responseTime == spanBo.getElapsed();
            }

            @Override
            public String toString() {
                return "responseTime=" + responseTime;
            }
        };
    }





}
