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
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryKey;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Detail;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Details;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition.ComparisonOp;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmMetricDefinition;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.pinot.tenant.SimpleTenantProvider;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UriStatMetricQueryServiceTest {

    private final PinotUriStatAlarmDao dao = mock(PinotUriStatAlarmDao.class);
    private final UriStatMetricQueryService service = new UriStatMetricQueryService(dao,
            new SimpleTenantProvider("tenant"), rule -> new Application(rule.getApplicationName(), ServiceType.TEST_STAND_ALONE));

    @Test
    void everyMetricOfTheCatalogIsItsValueOverEveryUri() {
        totals(new UriStatTotals(100, 4, 55, 19, 900, 2));
        List<String> catalog = CoreAlarmDataSource.URI_STAT.metrics().stream().map(AlarmMetricDefinition::value).toList();

        MetricQueryResult result = query(catalog.stream().map(metric -> leaf(metric, 1)).toList(), List.of());

        assertEquals(catalog, result.values().keySet().stream().map(MetricQueryKey::metric).toList(),
                "a metric of the catalog the service does not know is left out of every rule");
        assertEquals(List.of(100.0, 4.0, 4.0, 55.0, 19.0, 900.0), List.copyOf(result.values().values()));
    }

    @Test
    void noRequestIsAZeroCountButNoResponseTime() {
        totals(new UriStatTotals(0, 0, Double.NaN, Double.NaN, Double.NEGATIVE_INFINITY, 0));

        MetricQueryResult result = query(List.of(leaf("total_count", 1), leaf("failure_rate", 1),
                leaf("avg_response_ms", 1)), List.of());

        assertEquals(List.of(0.0), List.copyOf(result.values().values()));
    }

    @Test
    void aConditionAsksForTheUrisThatMetItFurthestFirst() {
        totals(new UriStatTotals(30, 0, 0, 1000, 4000, 3));
        lines(new UriStatLine("/slower", 2000, 2, 0, 0), new UriStatLine("/slow", 900, 2, 0, 0));

        Details details = onlyDetails(query(List.of(leaf("avg_response_ms", 500)), List.of()));

        assertEquals("2 of 3 URIs > 500ms", details.summary());
        assertEquals(List.of("/slower", "/slow"), details.lines().stream().map(Detail::id).toList());
        assertEquals("2000ms", details.lines().get(0).text());
        UriStatLineQuery sent = sentLineQuery();
        assertEquals("avg_response_ms", sent.getMetric());
        assertEquals(">", sent.getOpSymbol());
        assertEquals(500, sent.getThreshold());
        assertFalse(sent.isAscending());
    }

    @Test
    void aBelowConditionAsksForTheLowestFirst() {
        totals(new UriStatTotals(30, 0, 40, 0, 0, 3));
        lines();

        Details details = onlyDetails(query(List.of(leaf("apdex_score", ComparisonOp.LT, 50, 300)), List.of()));

        assertEquals("0 of 3 URIs < 50", details.summary());
        assertTrue(sentLineQuery().isAscending());
    }

    @Test
    void aValueJustPastTheThresholdDoesNotPrintAsTheThreshold() {
        totals(new UriStatTotals(10, 0, 0, 500.004, 0, 1));
        lines(new UriStatLine("/edge", 500.004, 1, 0, 0));

        Details details = onlyDetails(query(List.of(leaf("avg_response_ms", 500)), List.of()));

        assertEquals("1 of 1 URI > 500ms", details.summary());
        assertEquals("500.004ms", details.lines().get(0).text());
    }

    @Test
    void aCountAsksForTheBusiestUrisWhetherOrNotOneAloneMetTheThreshold() {
        totals(new UriStatTotals(100, 0, 0, 0, 0, 3));
        lines(new UriStatLine("/b", 60, 2, 0, 0), new UriStatLine("/a", 40, 2, 0, 0));

        Details details = onlyDetails(query(List.of(leaf("total_count", 90)), List.of()));

        assertEquals("3 URIs", details.summary());
        assertEquals(List.of("/b", "/a"), details.lines().stream().map(Detail::id).toList());
        UriStatLineQuery sent = sentLineQuery();
        assertEquals(">", sent.getOpSymbol());
        assertEquals(0, sent.getThreshold());
        assertFalse(sent.isAscending());
    }

    @Test
    void theLinesStopAtTheCapAndTheRestAreCounted() {
        totals(new UriStatTotals(100, 0, 0, 0, 0, 15));
        List<UriStatLine> capped = new ArrayList<>();
        for (int i = 0; i < MetricQueryResult.Builder.MAX_LINES; i++) {
            capped.add(new UriStatLine("/u" + i, 20 - i, 15, 0, 0));
        }
        when(dao.selectLines(any())).thenReturn(capped);

        Details details = onlyDetails(query(List.of(leaf("total_count", 1)), List.of()));

        assertEquals(MetricQueryResult.Builder.MAX_LINES, sentLineQuery().getLimit());
        assertEquals(MetricQueryResult.Builder.MAX_LINES, details.lines().size());
        assertEquals(5, details.omitted());
    }

    @Test
    void oneTotalsReadServesEveryLeafOfTheSameWindow() {
        totals(new UriStatTotals(1, 0, 1, 1, 1, 1));
        lines();

        query(List.of(leaf("total_count", 1), leaf("apdex_score", 1), leaf("max_response_ms", 1)), List.of());

        verify(dao, times(1)).selectTotals(any());
    }

    @Test
    void theQueryNamesTheRulesApplicationAndItsFilters() {
        totals(new UriStatTotals(10, 0, 0, 0, 0, 1));
        lines();

        query(List.of(leaf("total_count", 1)), List.of(
                new AlarmFilter("uri", AlarmFilter.Op.CONTAINS, "/api/v1.0"),
                new AlarmFilter("agentId", AlarmFilter.Op.EQ, "agent-1")));

        ArgumentCaptor<UriStatAlarmQuery> captor = ArgumentCaptor.forClass(UriStatAlarmQuery.class);
        verify(dao).selectTotals(captor.capture());
        UriStatAlarmQuery sent = captor.getValue();
        assertEquals("tenant", sent.getTenantId());
        assertEquals("service", sent.getServiceName());
        assertEquals("app", sent.getApplicationName());
        List<UriStatAlarmQuery.Filter> filters = List.of(
                new UriStatAlarmQuery.Filter("uri", AlarmFilter.Op.CONTAINS, "/api/v1.0"),
                new UriStatAlarmQuery.Filter("agentId", AlarmFilter.Op.EQ, "agent-1"));
        assertEquals(filters, sent.getFilters());
        assertEquals(filters, sentLineQuery().getFilters());
    }

    @Test
    void leavesSharingAKeyReportNoDetails() {
        totals(new UriStatTotals(20, 0, 0, 4550, 0, 2));

        Details details = onlyDetails(query(List.of(
                leaf("avg_response_ms", ComparisonOp.GT, 500, 300),
                leaf("avg_response_ms", ComparisonOp.GT, 50, 300)), List.of()));

        assertEquals(Details.NONE, details);
        verify(dao, never()).selectLines(any());
    }

    @Test
    void eachWindowIsReadOnceAndTheRangeCoversTheWidest() {
        totals(new UriStatTotals(1, 0, 0, 0, 0, 1));
        lines();

        MetricQueryResult result = query(List.of(
                leaf("total_count", ComparisonOp.GT, 1, 300),
                leaf("failure_count", ComparisonOp.GT, 1, 600),
                leaf("max_response_ms", ComparisonOp.GT, 1, 300)), List.of());

        ArgumentCaptor<UriStatAlarmQuery> captor = ArgumentCaptor.forClass(UriStatAlarmQuery.class);
        verify(dao, times(2)).selectTotals(captor.capture());
        List<Long> spans = captor.getAllValues().stream().map(q -> q.getTo() - q.getFrom()).toList();
        assertEquals(List.of(300_000L, 600_000L), spans);
        assertEquals(600_000L, result.range().toMs() - result.range().fromMs());
    }

    @Test
    void aRuleOnAnApplicationTheInstallationDoesNotKnowFailsRatherThanReadingZero() {
        UriStatMetricQueryService unresolved = new UriStatMetricQueryService(dao, new SimpleTenantProvider("tenant"),
                rule -> {
                    throw new IllegalStateException("unknown service");
                });

        assertThrows(IllegalStateException.class,
                () -> unresolved.query(rule(), List.of(leaf("total_count", 1)), List.of(), null));
        verify(dao, never()).selectTotals(any());
    }

    @Test
    void aFailedLineReadStillReportsTheValue() {
        totals(new UriStatTotals(30, 0, 0, 612.47, 0, 14118));
        when(dao.selectLines(any())).thenThrow(new IllegalStateException("multi-stage timeout"));

        MetricQueryResult result = query(List.of(leaf("avg_response_ms", 500)), List.of());

        assertEquals(List.of(612.47), List.copyOf(result.values().values()));
        Details details = onlyDetails(result);
        assertEquals(Details.NONE, details);
    }

    @Test
    void aFilterOnAColumnThatIsNotAFilterKeyIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> new UriStatAlarmQuery.Filter("tenantId", AlarmFilter.Op.EQ, "other"));
    }

    @Test
    void theRangeEndsOnABucketBoundaryBehindTheBucketsStillLanding() {
        totals(new UriStatTotals(1, 0, 0, 0, 0, 1));
        lines();
        long before = System.currentTimeMillis();

        query(List.of(leaf("total_count", 1)), List.of());

        ArgumentCaptor<UriStatAlarmQuery> captor = ArgumentCaptor.forClass(UriStatAlarmQuery.class);
        verify(dao).selectTotals(captor.capture());
        long to = captor.getValue().getTo();
        assertEquals(0, to % 30_000);
        assertTrue(to <= System.currentTimeMillis() - 60_000 && to > before - 90_000, "to=" + to + ", now=" + before);
        assertEquals(300_000L, to - captor.getValue().getFrom());
    }

    @Test
    void aLeafThatDidNotFireDoesNotReadItsUris() {
        totals(new UriStatTotals(30, 0, 0, 120, 0, 3));

        Details details = onlyDetails(query(List.of(leaf("avg_response_ms", 500)), List.of()));

        assertEquals(Details.NONE, details);
        verify(dao, never()).selectLines(any());
    }

    @Test
    void aLeafThatFiredDoesNotReadItsUrisWhenTheRuleDoesNot() {
        totals(new UriStatTotals(30, 3, 0, 0, 0, 3));

        query(List.of(leaf("failure_rate", 5), leaf("total_count", 100)), List.of());

        verify(dao, never()).selectLines(any());
    }

    @Test
    void anOrRuleReadsTheUrisOfTheLeafThatFired() {
        totals(new UriStatTotals(30, 3, 0, 0, 0, 3));
        lines(new UriStatLine("/broken", 100, 2, 3, 3));
        List<AlarmCondition> leaves = List.of(leaf("failure_rate", 5), leaf("total_count", 100));
        AlarmRuleV2 rule = rule();
        rule.setConditions(group(AlarmCondition.Operator.OR, leaves));

        service.query(rule, leaves, List.of(), null);

        assertEquals("failure_rate", sentLineQuery().getMetric());
    }

    @Test
    void aCountNamesItsUrisWhicheverOfItsLeavesFired() {
        totals(new UriStatTotals(50, 0, 0, 0, 0, 2));
        lines(new UriStatLine("/a", 30, 2, 0, 0));
        List<AlarmCondition> leaves = List.of(leaf("total_count", 100), leaf("total_count", 10));
        AlarmRuleV2 rule = rule();
        rule.setConditions(group(AlarmCondition.Operator.OR, leaves));

        Details details = onlyDetails(service.query(rule, leaves, List.of(), null));

        assertEquals(List.of("/a"), details.lines().stream().map(Detail::id).toList());
    }

    @Test
    void aFailureCountSaysHowManyOfTheUrisFailed() {
        totals(new UriStatTotals(14118, 37, 0, 0, 0, 14118));
        lines(new UriStatLine("/broken", 30, 2, 0, 0), new UriStatLine("/flaky", 7, 2, 0, 0));

        Details details = onlyDetails(query(List.of(leaf("failure_count", 10)), List.of()));

        assertEquals("2 of 14118 URIs failed", details.summary());
    }

    @Test
    void aFailureRateLineCarriesItsCounts() {
        totals(new UriStatTotals(1000, 62, 0, 0, 0, 120));
        lines(new UriStatLine("/api/health/debug", 100, 2, 1, 1), new UriStatLine("/api/pay", 12.5, 2, 50, 400));

        Details details = onlyDetails(query(List.of(leaf("failure_rate", 5)), List.of()));

        assertEquals("2 of 120 URIs > 5%", details.summary());
        assertEquals(List.of("100% (1 of 1)", "12.5% (50 of 400)"),
                details.lines().stream().map(Detail::text).toList());
    }

    @Test
    void anUnknownMetricIsLeftOut() {
        totals(new UriStatTotals(1, 0, 0, 0, 0, 1));

        assertTrue(query(List.of(leaf("heap_usage_rate", 1)), List.of()).isEmpty());
    }

    @Test
    void theRuleLinksToTheUrlStatisticOfItsApplicationOverTheRange() {
        String path = service.getDataSource().detailPath(rule(), 0, 60_000);

        assertTrue(path.startsWith("/urlStatistic/service/app@?from="), path);
        assertTrue(path.contains("&to="), path);
        assertEquals(CoreAlarmDataSource.AGENT_STAT.detailPath(rule(), 0, 59_999).replace("/inspector/", "/urlStatistic/"), path);
    }

    private void totals(UriStatTotals totals) {
        when(dao.selectTotals(any())).thenReturn(totals);
    }

    private void lines(UriStatLine... lines) {
        when(dao.selectLines(any())).thenReturn(List.of(lines));
    }

    private UriStatLineQuery sentLineQuery() {
        ArgumentCaptor<UriStatLineQuery> captor = ArgumentCaptor.forClass(UriStatLineQuery.class);
        verify(dao).selectLines(captor.capture());
        return captor.getValue();
    }

    private MetricQueryResult query(List<AlarmCondition> leaves, List<AlarmFilter> filters) {
        AlarmRuleV2 rule = rule();
        rule.setConditions(group(AlarmCondition.Operator.AND, leaves));
        return service.query(rule, leaves, filters, null);
    }

    private static AlarmCondition group(AlarmCondition.Operator operator, List<AlarmCondition> criteria) {
        AlarmCondition group = new AlarmCondition();
        group.setType(AlarmCondition.Type.GROUP);
        group.setOperator(operator);
        group.setCriteria(criteria);
        return group;
    }

    private static Details onlyDetails(MetricQueryResult result) {
        MetricQueryKey key = result.values().keySet().iterator().next();
        return result.details(key);
    }

    private static AlarmRuleV2 rule() {
        AlarmRuleV2 rule = new AlarmRuleV2();
        rule.setId(1L);
        rule.setServiceName("service");
        rule.setApplicationName("app");
        rule.setCheckIntervalSec(60);
        return rule;
    }

    private static AlarmCondition leaf(String metric, double threshold) {
        return leaf(metric, ComparisonOp.GT, threshold, 300);
    }

    private static AlarmCondition leaf(String metric, ComparisonOp op, double threshold, int windowSec) {
        AlarmCondition leaf = new AlarmCondition();
        leaf.setType(AlarmCondition.Type.LEAF);
        leaf.setMetric(metric);
        leaf.setOp(op);
        leaf.setThreshold(threshold);
        leaf.setWindowSec(windowSec);
        return leaf;
    }
}
