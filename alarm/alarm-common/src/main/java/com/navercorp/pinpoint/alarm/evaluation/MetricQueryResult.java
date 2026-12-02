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
package com.navercorp.pinpoint.alarm.evaluation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Metric values for condition evaluation, plus optional human readable detail
 * lines per metric (e.g. the newly seen error groups behind a NEW_GROUP count)
 * and the time range the queries actually covered.
 * <p>
 * Details are plain text plus an optional link so that this module stays independent
 * of any data source specific model.
 */
public record MetricQueryResult(Map<MetricQueryKey, Double> values,
                                Map<MetricQueryKey, Details> details,
                                QueriedRange range) {

    private static final MetricQueryResult EMPTY = new MetricQueryResult(Map.of(), Map.of(), null);

    public MetricQueryResult {
        // LinkedHashMap, not Map.copyOf: an immutable map randomizes its iteration order
        // per JVM, and the message layout reads the metrics in order (${metric} takes the
        // first one), so the same rule would render differently after every restart.
        values = unmodifiableCopy(Objects.requireNonNull(values, "values"));
        details = unmodifiableCopy(Objects.requireNonNull(details, "details"));
    }

    private static <V> Map<MetricQueryKey, V> unmodifiableCopy(Map<MetricQueryKey, V> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }

    public static MetricQueryResult empty() {
        return EMPTY;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Details details(MetricQueryKey key) {
        return details.getOrDefault(key, Details.NONE);
    }

    /**
     * The detail lines of one metric. {@code omitted} is how many lines the query itself left
     * out, as when it describes only a sample of the groups.
     * <p>
     * {@code summary} is one line that stands for all of them, such as how many agents met the
     * condition, or null.
     */
    public record Details(String summary, List<Detail> lines, int omitted) {

        public static final Details NONE = new Details(null, List.of(), 0);

        public Details {
            lines = List.copyOf(lines);
        }

        public static Details of(List<Detail> lines) {
            return new Details(null, lines, 0);
        }
    }

    /**
     * One detail line. {@code id} names what the line describes on its screen, such as an event
     * id. {@code link} is that screen, as a path under the web's base URL (so it starts with '/').
     * Either is null when there is none.
     */
    public record Detail(String text, String id, String link) {

        public Detail {
            Objects.requireNonNull(text, "text");
        }

        public static Detail of(String text) {
            return new Detail(text, null, null);
        }
    }

    /**
     * Collects the values of one query. A metric keeps {@value #MAX_LINES} detail lines at most,
     * so one application with many agents or URIs does not flood the message. The message counts
     * the rest.
     */
    public static final class Builder {

        public static final int MAX_LINES = 10;

        private final Map<MetricQueryKey, Double> values = new LinkedHashMap<>();
        private final Map<MetricQueryKey, Details> details = new LinkedHashMap<>();
        private QueriedRange range;

        private Builder() {
        }

        public boolean has(MetricQueryKey key) {
            return values.containsKey(key);
        }

        public Builder put(MetricQueryKey key, double value, QueriedRange window) {
            values.put(key, value);
            range = QueriedRange.union(range, Objects.requireNonNull(window, "window"));
            return this;
        }

        public Builder put(MetricQueryKey key, double value, QueriedRange window, String summary, List<Detail> lines) {
            return put(key, value, window, summary, lines, 0);
        }

        /** {@code omitted} counts the lines the query itself left out, as when it read a sample. */
        public Builder put(MetricQueryKey key, double value, QueriedRange window, String summary, List<Detail> lines,
                           int omitted) {
            put(key, value, window);
            details.put(key, new Details(summary, lines.subList(0, Math.min(lines.size(), MAX_LINES)),
                    omitted + Math.max(0, lines.size() - MAX_LINES)));
            return this;
        }

        public MetricQueryResult build() {
            return new MetricQueryResult(values, details, range);
        }
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * The range the queries behind these values covered, in epoch millis, so that a message
     * links to exactly the data the rule was evaluated on instead of re-deriving the range.
     * Null when no query ran at all, as on a check failure.
     */
    public record QueriedRange(long fromMs, long toMs) {

        /**
         * Widest of the two: a rule with several leaves queries several ranges. {@code left}
         * is the accumulator and starts out null; {@code right} is always a queried range.
         */
        public static QueriedRange union(QueriedRange left, QueriedRange right) {
            if (left == null) {
                return right;
            }
            return new QueriedRange(Math.min(left.fromMs, right.fromMs), Math.max(left.toMs, right.toMs));
        }
    }
}
