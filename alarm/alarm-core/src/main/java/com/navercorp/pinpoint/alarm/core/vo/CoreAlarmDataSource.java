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
package com.navercorp.pinpoint.alarm.core.vo;

import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Detail;
import com.navercorp.pinpoint.alarm.vo.AlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmMetricDefinition;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/**
 * What a rule can measure about an application this installation already collects.
 *
 * <p>Split by where the numbers are read from rather than by what they are called, because a
 * data source is what the evaluation job routes on: one metric query service reads each of
 * these, and mixing two storages behind one name would mean one query having to know about
 * both.
 *
 * <p>The metric names are the ones the v1 alarm used, lowercased. Keeping them recognisable
 * matters more than tidiness here -- an operator moving a rule across reads these, and a rule
 * stores the name rather than an ordinal, so a rename is a migration.
 */
public enum CoreAlarmDataSource implements AlarmDataSource {

    /**
     * Responses the application served, summed over the rule's window. Read from the map
     * statistics, which is the same source the server map draws its node histograms from, so a
     * rule and the screen an operator checks it against cannot disagree.
     */
    APPLICATION_RESPONSE("Application Response",
            List.of(),
            List.of(
                    new AlarmMetricDefinition("slow_count", "Slow Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("slow_rate", "Slow Rate (%)"),
                    new AlarmMetricDefinition("error_count", "Error Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("error_rate", "Error Rate (%)"),
                    new AlarmMetricDefinition("total_count", "Total Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("apdex_score", "Apdex Score")
            )
    ),

    /**
     * Calls this application made to another, summed over the rule's window. Which callee is
     * a filter rather than part of the metric name, because it is a value an operator types
     * and not one of a fixed set: the v1 alarm carried it in the rule's notes field, which
     * meant a rule could only ever watch one.
     */
    APPLICATION_OUT_CALL("Calls To Another Application",
            List.of("callee", "callee_host"),
            List.of(
                    new AlarmMetricDefinition("slow_count", "Slow Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("slow_rate", "Slow Rate (%)"),
                    new AlarmMetricDefinition("error_count", "Error Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("error_rate", "Error Rate (%)"),
                    new AlarmMetricDefinition("total_count", "Total Count", null, Set.of("SUM"))
            )
    ),

    /**
     * What the agents of an application reported about themselves. Every value here is per
     * agent, and the aggregation says how a rule reduces them: MAX with a ceiling threshold
     * reproduces the v1 alarm, which fired when any one agent exceeded. Which agents did is
     * reported as detail beside the value, so the notification names them.
     */
    AGENT_STAT("Agent Stat",
            List.of(),
            List.of(
                    // A per-agent value is reduced by one of these; MAX is what the v1 alarm did.
                    new AlarmMetricDefinition("heap_usage_rate", "Heap Usage Rate (%)",
                            null, Set.of("MAX", "MIN", "AVG")),
                    new AlarmMetricDefinition("jvm_cpu_usage_rate", "JVM CPU Usage Rate (%)",
                            null, Set.of("MAX", "MIN", "AVG")),
                    new AlarmMetricDefinition("system_cpu_usage_rate", "System CPU Usage Rate (%)",
                            null, Set.of("MAX", "MIN", "AVG")),
                    new AlarmMetricDefinition("file_descriptor_count", "Open File Descriptor Count",
                            null, Set.of("MAX", "MIN", "AVG")),
                    // Per connection pool as well as per agent, so the reduction runs over
                    // every pool of every agent and the detail names which one.
                    new AlarmMetricDefinition("datasource_connection_usage_rate",
                            "Connection Pool Usage Rate (%)", null, Set.of("MAX", "MIN", "AVG"))
            )
    ),

    /**
     * What an agent reported about itself as an event rather than as a measurement. Read from
     * the agent event store, which is where the profiler's deadlock monitor writes.
     *
     * <p>The metric carries the NEW_GROUP trigger, so a rule on it takes no operator and no
     * threshold -- the evaluator fires on any value above zero. That is the whole condition an
     * operator wants here: a deadlocked thread does not recover, and there is no count of them
     * worth tolerating. The v1 alarm asked for a threshold and then ignored it, treating any
     * value above zero as "enabled" and anything else as "off"; this says that directly.
     */
    AGENT_EVENT("Agent Event",
            List.of(),
            List.of(
                    new AlarmMetricDefinition("deadlock_count", "Deadlock Detected", "NEW_GROUP")
            )
    ),
    /**
     * Requests per URI template, read from the URI statistics the collector writes to pinot.
     * The value is over every URI the filters keep, and which URIs stood out is reported as
     * detail beside it. Only where the URI statistics are collected does a rule on it see data.
     */
    URI_STAT("URI Stat",
            List.of("uri", "agentId"),
            List.of(
                    new AlarmMetricDefinition("total_count", "Total Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("failure_count", "Failure Count", null, Set.of("SUM")),
                    new AlarmMetricDefinition("failure_rate", "Failure Rate (%)"),
                    new AlarmMetricDefinition("apdex_score", "Apdex Score"),
                    new AlarmMetricDefinition("avg_response_ms", "Average Response Time (ms)"),
                    new AlarmMetricDefinition("max_response_ms", "Max Response Time (ms)", null, Set.of("MAX"))
            )
    );

    private final String label;
    private final List<String> filterKeys;
    private final List<AlarmMetricDefinition> metrics;

    CoreAlarmDataSource(String label, List<String> filterKeys, List<AlarmMetricDefinition> metrics) {
        this.label = label;
        this.filterKeys = List.copyOf(filterKeys);
        this.metrics = List.copyOf(metrics);
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public String category() {
        return APM_CATEGORY;
    }

    @Override
    public List<String> filterKeys() {
        return filterKeys;
    }

    @Override
    public List<AlarmMetricDefinition> metrics() {
        return metrics;
    }

    /**
     * The inspector for the agent data sources, the URL statistic for the URI stats, and the
     * service map for the rest. The URL statistic opens on the agent that an {@code agentId}
     * equality filter of the rule names, so it shows what the rule measured. For a service other
     * than DEFAULT the web drops the application from the map and draws the whole service, and
     * with the service map off the web moves the link to the server map of the application.
     *
     * <p>The URL statistic reads its range with both ends included, so its link ends just before
     * {@code toMs}, the start of the first bucket the alarm left out.
     */
    @Override
    public String detailPath(AlarmRuleV2 rule, long fromMs, long toMs) {
        return switch (this) {
            case AGENT_STAT, AGENT_EVENT -> pagePath("inspector", rule, fromMs, toMs);
            case URI_STAT -> pagePath("urlStatistic", rule, fromMs, toMs - 1) + filteredAgentParam(rule.getFilters());
            case APPLICATION_RESPONSE, APPLICATION_OUT_CALL -> pagePath("serviceMap", rule, fromMs, toMs);
        };
    }

    /** The inspector of one agent of the rule's application, as a path under the web's base URL. */
    public static String agentInspectorPath(AlarmRuleV2 rule, String agentId, long fromMs, long toMs) {
        return pagePath("inspector", rule, fromMs, toMs) + agentParam(agentId);
    }

    private static String filteredAgentParam(List<AlarmFilter> filters) {
        if (filters == null) {
            return "";
        }
        for (AlarmFilter filter : filters) {
            if ("agentId".equals(filter.getKey()) && filter.getOp() == AlarmFilter.Op.EQ
                    && StringUtils.hasText(filter.getValue())) {
                return agentParam(filter.getValue());
            }
        }
        return "";
    }

    private static String agentParam(String agentId) {
        return "&agentId=" + URLEncoder.encode(agentId, StandardCharsets.UTF_8);
    }

    /** One detail line about an agent, linked to its inspector. */
    public static Detail agentLine(AlarmRuleV2 rule, String agentId, String text, long fromMs, long toMs) {
        return new Detail(text, agentId, agentInspectorPath(rule, agentId, fromMs, toMs));
    }

    private static String pagePath(String page, AlarmRuleV2 rule, long fromMs, long toMs) {
        return String.format("/%s/%s/%s?from=%s&to=%s", page,
                AlarmDataSource.serviceSegment(rule.getServiceName()),
                AlarmDataSource.applicationSegment(rule.getApplicationName(), rule.getApplicationType()),
                AlarmDataSource.linkTime(fromMs), AlarmDataSource.linkTime(toMs));
    }
}
