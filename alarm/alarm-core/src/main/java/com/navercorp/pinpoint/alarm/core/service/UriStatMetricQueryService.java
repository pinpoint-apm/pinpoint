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
package com.navercorp.pinpoint.alarm.core.service;

import com.navercorp.pinpoint.alarm.core.uristat.dao.PinotUriStatAlarmDao;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatAlarmQuery;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatLine;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatLineQuery;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatTotals;
import com.navercorp.pinpoint.alarm.core.vo.CoreAlarmDataSource;
import com.navercorp.pinpoint.alarm.evaluation.ConditionEvaluator;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryKey;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Detail;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Details;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.QueriedRange;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryService;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition.ComparisonOp;
import com.navercorp.pinpoint.alarm.vo.AlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmState;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.pinot.tenant.TenantProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Reads what the URIs of an application served.
 *
 * <p>A rule is compared against the value over every URI the filters keep. The detail lines
 * name the URIs behind it: for a count, the URIs that served the most; for the rest, the URIs
 * that met the condition by their own value.
 */
public class UriStatMetricQueryService implements MetricQueryService {

    private static final Logger logger = LogManager.getLogger(UriStatMetricQueryService.class);

    /**
     * The collector writes a URI's requests as 30 second buckets, and a bucket's rows keep landing
     * for about a bucket after it closes. A range that ends now would count the newest buckets
     * half filled, so it ends on a bucket boundary that far back and leaves them for a later check.
     */
    private static final long BUCKET_MS = 30_000L;
    private static final long INGEST_DELAY_MS = 60_000L;

    private final PinotUriStatAlarmDao uriStatAlarmDao;
    private final TenantProvider tenantProvider;
    private final RuleApplicationResolver applicationResolver;
    private final ConditionEvaluator conditionEvaluator = new ConditionEvaluator();

    public UriStatMetricQueryService(PinotUriStatAlarmDao uriStatAlarmDao, TenantProvider tenantProvider,
                                     RuleApplicationResolver applicationResolver) {
        this.uriStatAlarmDao = Objects.requireNonNull(uriStatAlarmDao, "uriStatAlarmDao");
        this.tenantProvider = Objects.requireNonNull(tenantProvider, "tenantProvider");
        this.applicationResolver = Objects.requireNonNull(applicationResolver, "applicationResolver");
    }

    @Override
    public AlarmDataSource getDataSource() {
        return CoreAlarmDataSource.URI_STAT;
    }

    @Override
    public MetricQueryResult query(AlarmRuleV2 rule, List<AlarmCondition> conditions,
                                   List<AlarmFilter> filters, AlarmState state) {
        Map<MetricQueryKey, Reading> readings = read(rule, conditions, filters);
        Map<MetricQueryKey, Double> values = new HashMap<>();
        readings.forEach((key, reading) -> values.put(key, reading.value()));
        // The lines are a multi-stage read per leaf, so they wait until the whole rule fires.
        boolean fired = readings.values().stream().anyMatch(Reading::namesUris)
                && conditionEvaluator.evaluate(rule.getConditions(), values);

        MetricQueryResult.Builder result = MetricQueryResult.builder();
        readings.forEach((key, reading) -> {
            Details details = fired && reading.namesUris() ? details(rule, reading) : Details.NONE;
            result.put(key, reading.value(), reading.window(), details.summary(), details.lines(), details.omitted());
        });
        return result.build();
    }

    private Map<MetricQueryKey, Reading> read(AlarmRuleV2 rule, List<AlarmCondition> conditions,
                                              List<AlarmFilter> filters) {
        long endMs = Math.floorDiv(System.currentTimeMillis() - INGEST_DELAY_MS, BUCKET_MS) * BUCKET_MS;
        Application application = applicationResolver.resolve(rule);
        List<UriStatAlarmQuery.Filter> queryFilters = validateFilterKeys(filters).stream()
                .map(UriStatAlarmQuery.Filter::of)
                .toList();
        Map<MetricQueryKey, List<AlarmCondition>> leavesByKey = conditions.stream()
                .collect(Collectors.groupingBy(MetricQueryKey::from));

        Map<Integer, UriStatTotals> totalsByWindow = new HashMap<>();
        Map<MetricQueryKey, Reading> readings = new LinkedHashMap<>();
        for (AlarmCondition leaf : conditions) {
            MetricQueryKey key = MetricQueryKey.from(leaf);
            if (readings.containsKey(key)) {
                continue;
            }
            Metric metric = Metric.byCode(leaf.getMetric());
            if (metric == null) {
                logger.warn("Unknown {} metric='{}', rule_id={}, skipping",
                        getDataSource().name(), leaf.getMetric(), rule.getId());
                continue;
            }
            int windowSec = windowSecOf(rule, leaf);
            QueriedRange window = new QueriedRange(endMs - windowSec * 1000L, endMs);
            UriStatAlarmQuery query = new UriStatAlarmQuery(tenantProvider.getTenantId(), rule.getServiceName(),
                    application.getApplicationName(), window.fromMs(), window.toMs(), queryFilters);
            UriStatTotals totals = totalsByWindow.computeIfAbsent(windowSec, sec -> uriStatAlarmDao.selectTotals(query));

            Double value = metric.total(totals);
            if (value == null) {
                // No request in the window, so there is no response time or apdex to report.
                continue;
            }
            readings.put(key, new Reading(leaf, metric, query, window, totals, value,
                    namesUris(leavesByKey.get(key), metric, value)));
        }
        return readings;
    }

    private record Reading(AlarmCondition leaf, Metric metric, UriStatAlarmQuery query, QueriedRange window,
                           UriStatTotals totals, double value, boolean namesUris) {
    }

    /**
     * Only a leaf that fired names its URIs. Leaves that share a key differ in their threshold, so
     * no one set of URIs met them, except for a count, whose lines are the busiest URIs either way.
     */
    private static boolean namesUris(List<AlarmCondition> leavesOfKey, Metric metric, double value) {
        if (metric.isCount()) {
            return leavesOfKey.stream().anyMatch(leaf -> leaf.isMetBy(value));
        }
        return leavesOfKey.size() == 1 && leavesOfKey.get(0).isMetBy(value);
    }

    private Details details(AlarmRuleV2 rule, Reading reading) {
        AlarmCondition leaf = reading.leaf();
        Metric metric = reading.metric();
        UriStatTotals totals = reading.totals();
        List<UriStatLine> lines;
        try {
            lines = uriStatAlarmDao.selectLines(linesOf(reading.query(), leaf, metric));
        } catch (RuntimeException e) {
            // The lines only name the URIs; the value is already read, so the alarm goes out without them.
            logger.warn("Failed to read the {} lines, rule_id={}, metric={}",
                    getDataSource().name(), rule.getId(), leaf.getMetric(), e);
            return Details.NONE;
        }
        long met = lines.isEmpty() ? 0 : lines.get(0).met();
        List<Detail> described = lines.stream()
                .map(line -> new Detail(metric.lineText(line), line.uri(), null))
                .toList();
        return new Details(summary(leaf, metric, met, totals.uris()), described, Math.toIntExact(met - lines.size()));
    }

    private static UriStatLineQuery linesOf(UriStatAlarmQuery query, AlarmCondition leaf, Metric metric) {
        int limit = MetricQueryResult.Builder.MAX_LINES;
        if (metric.isCount()) {
            return new UriStatLineQuery(query, metric.code, ComparisonOp.GT, 0, limit);
        }
        return new UriStatLineQuery(query, metric.code, leaf.getOp(), leaf.getThreshold(), limit);
    }

    private static String uriCount(long count) {
        return String.format("%d URI%s", count, count == 1 ? "" : "s");
    }

    /**
     * For a total, how many URIs served; for failures, how many of them failed; for the rest, how
     * many met the condition, such as "3 of 12 URIs > 500ms".
     */
    private static String summary(AlarmCondition leaf, Metric metric, long met, long uris) {
        return switch (metric) {
            case TOTAL_COUNT -> uriCount(uris);
            case FAILURE_COUNT -> String.format("%d of %s failed", met, uriCount(uris));
            default -> String.format("%d of %s %s %s", met, uriCount(uris),
                    leaf.getOp().symbol(), metric.format(leaf.getThreshold()));
        };
    }

    private enum Metric {
        TOTAL_COUNT("total_count", ""),
        FAILURE_COUNT("failure_count", ""),
        FAILURE_RATE("failure_rate", "%"),
        APDEX_SCORE("apdex_score", ""),
        AVG_RESPONSE_MS("avg_response_ms", "ms"),
        MAX_RESPONSE_MS("max_response_ms", "ms");

        private final String code;
        private final String unit;

        Metric(String code, String unit) {
            this.code = code;
            this.unit = unit;
        }

        static Metric byCode(String code) {
            for (Metric metric : values()) {
                if (metric.code.equals(code)) {
                    return metric;
                }
            }
            return null;
        }

        boolean isCount() {
            return this == TOTAL_COUNT || this == FAILURE_COUNT;
        }

        /**
         * The value over all the URIs, or null when none served a request: a count is then zero,
         * but an apdex or a response time has nothing to describe.
         */
        Double total(UriStatTotals totals) {
            if (totals.totalCount() == 0 && !isCount()) {
                return null;
            }
            return switch (this) {
                case TOTAL_COUNT -> totals.totalCount();
                case FAILURE_COUNT -> totals.failureCount();
                case FAILURE_RATE -> totals.failureCount() * 100 / totals.totalCount();
                case APDEX_SCORE -> totals.apdexScore();
                case AVG_RESPONSE_MS -> totals.avgResponseMs();
                case MAX_RESPONSE_MS -> totals.maxResponseMs();
            };
        }

        /** Two decimals at most, so a value just past the threshold does not print as the threshold. */
        String format(double value) {
            return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + unit;
        }

        /** A rate also carries its counts, since one failed call of one ranks as high as it gets. */
        String lineText(UriStatLine line) {
            String text = format(line.value());
            if (this == FAILURE_RATE) {
                return text + " (" + line.failures() + " of " + line.calls() + ")";
            }
            return text;
        }
    }
}
