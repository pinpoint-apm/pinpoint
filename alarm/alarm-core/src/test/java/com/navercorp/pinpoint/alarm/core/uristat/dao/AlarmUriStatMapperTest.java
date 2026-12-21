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
package com.navercorp.pinpoint.alarm.core.uristat.dao;

import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatAlarmQuery;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatLineQuery;
import com.navercorp.pinpoint.alarm.core.vo.CoreAlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition.ComparisonOp;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmMetricDefinition;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The statements as pinot receives them: every filter operator has to turn into a predicate,
 * since one that does not is dropped from the WHERE and the rule is evaluated over every URI.
 */
class AlarmUriStatMapperTest {

    private static final String NAMESPACE = PinotUriStatAlarmDao.class.getName() + ".";
    private static final UriStatAlarmQuery NO_FILTER =
            new UriStatAlarmQuery("tenant", "service", "app", 1000L, 2000L, List.of());

    @Test
    void everyFilterOperatorBecomesAPredicateOnItsColumn() throws Exception {
        UriStatAlarmQuery query = new UriStatAlarmQuery("tenant", "service", "app", 1000L, 2000L, List.of(
                new UriStatAlarmQuery.Filter("uri", AlarmFilter.Op.EQ, "/a"),
                new UriStatAlarmQuery.Filter("agentId", AlarmFilter.Op.NEQ, "agent-1"),
                new UriStatAlarmQuery.Filter("uri", AlarmFilter.Op.CONTAINS, "/api"),
                new UriStatAlarmQuery.Filter("uri", AlarmFilter.Op.NOT_CONTAINS, "health"),
                new UriStatAlarmQuery.Filter("uri", AlarmFilter.Op.STARTS_WITH, "/v2")));
        assertEquals(AlarmFilter.Op.values().length, query.getFilters().size(),
                "one filter per operator, so a new operator needs a case here and in the mapper");
        String predicates = "AND uri = ? AND agentId != ? AND STRPOS(uri, ?) >= 0 AND STRPOS(uri, ?) < 0 AND STRPOS(uri, ?) = 0";

        BoundSql totals = boundSql("selectTotals", query);
        assertTrue(text(totals).contains(predicates), text(totals));
        assertEquals(List.of("tenant", "service", "app", 1000L, 2000L, "/a", "agent-1", "/api", "health", "/v2"),
                parameters(totals));

        BoundSql lines = boundSql("selectLines", new UriStatLineQuery(query, "total_count", ComparisonOp.GT, 0, 10));
        assertTrue(text(lines).contains(predicates), text(lines));
        assertEquals(List.of("tenant", "service", "app", 1000L, 2000L, "/a", "agent-1", "/api", "health", "/v2", 0.0, 10),
                parameters(lines));
    }

    @Test
    void everyMetricOfTheCatalogHasAValuePerUri() throws Exception {
        Pattern value = Pattern.compile("SELECT uri, (\\S.*?) AS metricValue");
        for (AlarmMetricDefinition metric : CoreAlarmDataSource.URI_STAT.metrics()) {
            String text = text(boundSql("selectLines",
                    new UriStatLineQuery(NO_FILTER, metric.value(), ComparisonOp.GT, 1, 10)));
            Matcher matcher = value.matcher(text);
            assertTrue(matcher.find() && !matcher.group(1).isBlank(), metric.value() + ": " + text);
        }
    }

    @Test
    void theLinesCompareAndRankByTheCondition() throws Exception {
        String above = text(boundSql("selectLines", new UriStatLineQuery(NO_FILTER, "avg_response_ms", ComparisonOp.GTE, 500, 10)));
        assertTrue(above.contains("WHERE metricValue >= ? ORDER BY metricValue DESC LIMIT ?"), above);

        String below = text(boundSql("selectLines", new UriStatLineQuery(NO_FILTER, "apdex_score", ComparisonOp.LT, 50, 10)));
        assertTrue(below.contains("WHERE metricValue < ? ORDER BY metricValue ASC LIMIT ?"), below);
    }

    private static BoundSql boundSql(String statement, Object query) throws Exception {
        Configuration config = new Configuration();
        ClassPathResource mapper = new ClassPathResource("alarm/core/mapper/AlarmUriStatMapper.xml");
        try (InputStream stream = mapper.getInputStream()) {
            new XMLMapperBuilder(stream, config, mapper.getDescription(), config.getSqlFragments()).parse();
        }
        return config.getMappedStatement(NAMESPACE + statement).getBoundSql(query);
    }

    private static String text(BoundSql sql) {
        return sql.getSql().replaceAll("\\s+", " ");
    }

    private static List<Object> parameters(BoundSql sql) {
        Configuration config = new Configuration();
        return sql.getParameterMappings().stream()
                .map(ParameterMapping::getProperty)
                .map(property -> sql.hasAdditionalParameter(property)
                        ? sql.getAdditionalParameter(property)
                        : config.newMetaObject(sql.getParameterObject()).getValue(property))
                .toList();
    }
}
