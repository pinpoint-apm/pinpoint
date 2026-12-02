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
package com.navercorp.pinpoint.alarm.sender;

import com.navercorp.pinpoint.alarm.vo.TestAlarmDataSource;
import com.navercorp.pinpoint.alarm.service.AlarmDataSourceRegistry;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryKey;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Detail;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.Details;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult.QueriedRange;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition;
import com.navercorp.pinpoint.alarm.vo.AlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmMetricDefinition;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmSeverity;
import org.junit.jupiter.api.Test;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlarmMessageFormatterTest {

    private final AlarmMessageFormatter formatter =
            new AlarmMessageFormatter(templateEngine(), AlarmMessageFormatter.toLogoPngBase64("dGVzdC1sb2dv"), null,
                    new AlarmDataSourceRegistry(List.of(new TestAlarmDataSource.Provider())));
    private final AlarmMessageFormatter linkFormatter =
            new AlarmMessageFormatter(templateEngine(), "", "https://pinpoint.example.com/",
                    new AlarmDataSourceRegistry(List.of(new TestAlarmDataSource.Provider())));

    private static TemplateEngine templateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCacheable(true);
        TemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    @Test
    void changeNoticeRendersItsValuesEscaped() {
        AlarmChangeNotice notice = new AlarmChangeNotice(AlarmChangeNotice.Subject.RULE, "<b>cpu</b>", "changed",
                List.of(new AlarmChangeNotice.Fact("Application", "app (JAVA)")),
                List.of(AlarmChangeNotice.Change.of("Check interval", "60s", "300s"),
                        AlarmChangeNotice.Change.changed("Conditions"),
                        new AlarmChangeNotice.Change("Item \"x\"", null, "removed")),
                "<i>mallory</i>", 0L);

        String html = formatter.formatChangeNoticeHtml(notice);

        assertThat(html)
                .contains("Rule changed: &lt;b&gt;cpu&lt;/b&gt;", "When this rule fires has changed.",
                        "app (JAVA)", "60s", "300s", ">changed<", ">removed<", ">-<", "&lt;i&gt;mallory&lt;/i&gt;",
                        "If you did not expect this, check the rule and the account that changed it.",
                        "data:image/png;base64,dGVzdC1sb2dv")
                .doesNotContain("<b>cpu", "<i>mallory");
    }

    @Test
    void emailsTakeTheirColorsFromThePalette() {
        AlarmRuleV2 rule = createRule();

        String alarm = formatter.formatHtmlBody(rule, null, metricResults(rule, 127.0));
        String notice = formatter.formatChangeNoticeHtml(new AlarmChangeNotice(AlarmChangeNotice.Subject.RULE, "cpu",
                "deleted", List.of(), List.of(), "mallory", 0L));

        assertThat(alarm).contains(AlarmEmailPalette.WEB.primary(), AlarmEmailPalette.WEB.critical())
                .doesNotContain("th:style", "${p.");
        assertThat(notice).contains(AlarmEmailPalette.WEB.primary(), AlarmEmailPalette.WEB.change())
                .doesNotContain("th:style", "${p.");
    }

    @Test
    void defaultTitleNamesTheApplication() {
        AlarmRuleV2 rule = createRule();
        String title = formatter.formatTitle(rule, null, metricResults(rule, 127.0));

        assertEquals("[CRITICAL][test-app] Test Alarm", title);
    }

    @Test
    void defaultTitleNamesTheBundleWhenTheRuleCameFromOne() {
        AlarmRuleV2 rule = createRule();
        rule.setTemplateName("default bundle");
        String title = formatter.formatTitle(rule, null, metricResults(rule, 127.0));

        assertEquals("[CRITICAL][test-app][default bundle] Test Alarm", title);
    }

    @Test
    void defaultTitleDropsTheBundleSegmentForAStandaloneRule() {
        AlarmRuleV2 rule = createRule();
        rule.setTemplateName("   ");
        String title = formatter.formatTitle(rule, null, metricResults(rule, 127.0));

        // No bundle: the segment goes away rather than rendering an empty bracket pair.
        assertEquals("[CRITICAL][test-app] Test Alarm", title);
    }

    @Test
    void customTitle() {
        AlarmRuleV2 rule = createRule();
        String title = formatter.formatTitle(rule, "ALERT: ${name}", metricResults(rule, 127.0));

        assertEquals("ALERT: Test Alarm", title);
    }

    @Test
    void defaultBody_containsAllFields() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 127.0));

        assertThat(body).contains("test-service", "test-app", "AGENT_STAT", "error_count", "127");
    }

    @Test
    void defaultBody_usesMetricNameOnly() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 3.0));

        assertThat(body)
                .contains("deadlock_count: 3")
                .doesNotContain("condition:", "trigger=", "window=", "aggregation=", "null");
    }

    @Test
    void customMetricsTemplate_usesMetricNameOnly() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, "${metrics}", metricResults(rule, 3.0));

        assertEquals("deadlock_count=3", body);
    }

    @Test
    void customTemplate() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatBody(rule,
                "${metric} is ${value} on ${application_name}",
                metricResults(rule, 127.0));

        assertEquals("error_count is 127 on test-app", body);
    }

    @Test
    void thresholdFromLeafCondition() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatBody(rule, "threshold: ${op} ${threshold}",
                metricResults(rule, 127.0));

        assertEquals("threshold: >= 50", body);
    }

    @Test
    void defaultHtmlBody_rendersTemplate() {
        AlarmRuleV2 rule = createRule();

        String html = formatter.formatHtmlBody(rule, null, metricResults(rule, 127.0));

        assertThat(html)
                .contains("Test Alarm", "CRITICAL", "test-service", "error_count", "127",
                        "&gt;= 50", "(window: 300s)")
                // logo img rendered from the data URI, with brand alt text
                .contains("<img", "PINPOINT")
                // template fully processed — no leftover thymeleaf attributes
                .doesNotContain("th:text", "th:if", "th:each");
    }

    @Test
    void defaultHtmlBody_blankLogo_fallsBackToBrandText() {
        AlarmMessageFormatter noLogoFormatter = new AlarmMessageFormatter(templateEngine(), "", null, new AlarmDataSourceRegistry(List.of(new TestAlarmDataSource.Provider())));
        AlarmRuleV2 rule = createRule();

        String html = noLogoFormatter.formatHtmlBody(rule, null, metricResults(rule, 127.0));

        assertThat(html)
                .contains(">PINPOINT<")
                .doesNotContain("<img");
    }

    @Test
    void defaultHtmlBody_newGroupRule_hidesConditionColumn() {
        AlarmRuleV2 rule = createNewGroupRule();

        String html = formatter.formatHtmlBody(rule, null, metricResults(rule, 3.0));

        assertThat(html)
                .contains("deadlock_count", "3")
                .doesNotContain("(window:", "null");
    }

    private AlarmRuleV2 createRule() {
        AlarmRuleV2 rule = new AlarmRuleV2();
        rule.setName("Test Alarm");
        rule.setSeverity(AlarmSeverity.CRITICAL);
        rule.setDataSource(TestAlarmDataSource.AGENT_STAT.name());
        rule.setServiceName("test-service");
        rule.setApplicationName("test-app");

        AlarmCondition leaf = new AlarmCondition();
        leaf.setType(AlarmCondition.Type.LEAF);
        leaf.setMetric("error_count");
        leaf.setOp(AlarmCondition.ComparisonOp.GTE);
        leaf.setThreshold(50.0);
        leaf.setWindowSec(300);
        leaf.setAggregation(AlarmCondition.Aggregation.COUNT);
        rule.setConditions(leaf);

        return rule;
    }

    private AlarmRuleV2 createNewGroupRule() {
        AlarmRuleV2 rule = new AlarmRuleV2();
        rule.setName("Test Alarm");
        rule.setSeverity(AlarmSeverity.CRITICAL);
        rule.setDataSource(TestAlarmDataSource.AGENT_STAT.name());
        rule.setServiceName("test-service");
        rule.setApplicationName("test-app");

        AlarmCondition leaf = new AlarmCondition();
        leaf.setType(AlarmCondition.Type.LEAF);
        leaf.setMetric("deadlock_count");
        leaf.setTrigger(AlarmCondition.Trigger.NEW_GROUP);
        leaf.setOp(AlarmCondition.ComparisonOp.GTE);
        leaf.setThreshold(1.0);
        leaf.setWindowSec(3600);
        rule.setConditions(leaf);

        return rule;
    }

    @Test
    void defaultBody_newGroupRule_listsNewErrorGroups() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 2.0,
                List.of("TypeError: undefined is not a function", "ReferenceError: foo is not defined")));

        assertThat(body)
                .contains("    - TypeError: undefined is not a function")
                .contains("    - ReferenceError: foo is not defined")
                .doesNotContain("and 0 more");
    }

    @Test
    void defaultBody_moreNewGroupsThanDescribed_reportsTheRemainder() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 12.0,
                List.of("TypeError: undefined is not a function"), 11));

        assertThat(body).contains("    ... and 11 more");
    }

    // The value is not a line count: three deadlocked agents summed up in one line are not
    // "one shown, two more".
    @Test
    void defaultBody_oneSummaryLine_reportsNoRemainder() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 3.0,
                List.of("deadlocked thread detected on 3 of 10 agents")));

        assertThat(body).contains("    - deadlocked thread detected on 3 of 10 agents")
                .doesNotContain("more");
    }

    @Test
    void defaultBody_measuredValue_reportsNoRemainder() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 92.5,
                List.of("max 92.50 over 3 agents")));

        assertThat(body).contains("    - max 92.50 over 3 agents").doesNotContain("more");
    }

    @Test
    void numbersRenderWithAtMostTwoDecimals() {
        assertEquals("40.99", AlarmMessageFormatter.formatNumber(40.98925754941743));
        assertEquals("7", AlarmMessageFormatter.formatNumber(7.0));
        assertEquals("0.5", AlarmMessageFormatter.formatNumber(0.5));
        assertEquals("", AlarmMessageFormatter.formatNumber(null));
    }

    @Test
    void defaultBody_longMessage_isTruncated() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, null, metricResults(rule, 1.0,
                List.of("TypeError: " + "x".repeat(500))));

        assertThat(body).contains("...").doesNotContain("x".repeat(200));
    }

    @Test
    void smsBody_multiByteMessages_staysWithinTheLmsByteLimit() {
        AlarmRuleV2 rule = createNewGroupRule();
        List<String> details = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            details.add("에러" + i + ": " + "메시지".repeat(100));
        }

        String smsBody = formatter.formatSmsBody(rule, null, metricResults(rule, 10.0, details));
        String body = formatter.formatBody(rule, null, metricResults(rule, 10.0, details));

        assertThat(smsBody.getBytes(StandardCharsets.UTF_8).length).isLessThan(2000);
        assertThat(smsBody).contains("more");
        // the same content without the SMS budget keeps every group
        assertThat(body).doesNotContain("more");
    }

    @Test
    void defaultHtmlBody_newGroupRule_listsNewErrorGroups() {
        AlarmRuleV2 rule = createNewGroupRule();
        String html = formatter.formatHtmlBody(rule, null, metricResults(rule, 3.0,
                List.of("TypeError: undefined is not a function"), 1234));

        assertThat(html)
                .contains("TypeError: undefined is not a function")
                .contains("... and 1,234 more");
        // without a link the line wraps, so its whole text stays readable
        assertThat(html).contains("overflow-wrap:anywhere").doesNotContain("text-overflow:ellipsis");
    }

    @Test
    void customDetailsTemplate_rendersDetailLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatBody(rule, "${details}", metricResults(rule, 1.0,
                List.of("TypeError: undefined is not a function")));

        assertEquals("- TypeError: undefined is not a function", body);
    }

    @Test
    void detailLines_neverCarryControlCharacters() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = metricResults(rule, 1.0,
                List.of("Error: boom\n\u2022 \ud83c\udf10 Service: forged"));

        assertThat(formatter.formatBody(rule, null, results))
                .contains("    - Error: boom \u2022 \ud83c\udf10 Service: forged");
    }

    @Test
    void longMessage_isNotTruncatedInsideASurrogatePair() {
        AlarmRuleV2 rule = createNewGroupRule();
        // PLAIN_DETAIL_MAX_CHARS is 100, so the pair straddles the cut at 99/100
        String detail = "x".repeat(99) + "\ud83d\ude80" + "y".repeat(50);

        String body = formatter.formatBody(rule, null, metricResults(rule, 1.0, List.of(detail)));

        assertThat(body).doesNotContain("\ud83d");
    }

    @Test
    void webhookBody_slack_usesMrkdwnAndSeverityHeadline() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setSeverity(AlarmSeverity.WARNING);
        String body = formatter.formatWebhookBody(rule, null, metricResults(rule, 1.0,
                List.of("TypeError: x is not a function")), true);

        assertThat(body)
                .startsWith("⚠️ *[WARNING]* *[test-app]* Test Alarm")
                .contains("• 🌐 *Service:* test-service")
                .contains("• 🔍 *Conditions:*")
                .contains("    └ `deadlock_count` : 1")
                .contains("        • TypeError: x is not a function");
    }

    @Test
    void webhookBody_default_keepsLayoutWithoutMarkup() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setSeverity(AlarmSeverity.WARNING);
        String body = formatter.formatWebhookBody(rule, null, metricResults(rule, 1.0), false);

        assertThat(body)
                // the DEFAULT payload carries the headline in its own title field
                .startsWith("• 🌐 Service: test-service")
                .doesNotContain("[WARNING]", "Test Alarm")
                .contains("    └ deadlock_count : 1")
                .doesNotContain("*", "`");
    }

    @Test
    void webhookBody_critical_usesCriticalHeadline() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatWebhookBody(rule, null, metricResults(rule, 127.0), true);

        assertThat(body)
                .startsWith("🚨 *[CRITICAL]* *[test-app]* Test Alarm")
                .contains("    └ `error_count` : 127 (&gt;= 50, window: 300s)");
    }

    @Test
    void webhookBody_customTemplate_isRenderedAsIs() {
        AlarmRuleV2 rule = createRule();
        String body = formatter.formatWebhookBody(rule, "${metrics}", metricResults(rule, 127.0), true);

        assertEquals("error_count=127", body);
    }

    @Test
    void webhookBody_slack_escapesMrkdwnInDetailLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatWebhookBody(rule, null, metricResults(rule, 1.0,
                List.of("Error: <https://evil.example|click here> & <!channel>")), true);

        assertThat(body)
                .contains("        \u2022 Error: &lt;https://evil.example|click here&gt; "
                        + "&amp; &lt;!channel&gt;")
                .doesNotContain("<https://evil.example", "<!channel>");
    }

    @Test
    void detailLine_slackLinksTheLineWithTheIdInFront() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = linkFormatter.formatWebhookBody(rule, null,
                linkedDetail(rule, new Detail("TypeError: <x>", "e1", "/errors/g1")), true);

        assertThat(body).contains("        \u2022 <https://pinpoint.example.com/errors/g1|[e1] TypeError: &lt;x&gt;>");
    }

    @Test
    void detailLine_plainWebhookPutsTheLinkOnItsOwnLine() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = linkFormatter.formatWebhookBody(rule, null,
                linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1")), false);

        assertThat(body).contains("[e1] TypeError\n          https://pinpoint.example.com/errors/g1\n");
    }

    @Test
    void detailLine_emailLinksTheLineWithTheIdInFront() {
        AlarmRuleV2 rule = createNewGroupRule();
        String html = linkFormatter.formatHtmlBody(rule, null,
                linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1")));

        assertThat(html).containsSubsequence("title=\"[e1] TypeError\"", "text-overflow:ellipsis",
                "- <a", "href=\"https://pinpoint.example.com/errors/g1\"", ">[e1]</span>", "TypeError</a>");
    }

    @Test
    void detailLine_customWebhookTemplateCarriesTheIdAndTheLink() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = linkFormatter.formatWebhookBody(rule, "${details}",
                linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1")), false);

        assertEquals("- [e1] TypeError\n  https://pinpoint.example.com/errors/g1", body);
    }

    @Test
    void detailLine_idIsKeptWhenALongTextIsCut() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = linkFormatter.formatWebhookBody(rule, "${details}",
                linkedDetail(rule, new Detail("x".repeat(500), "e1", null)), false);

        assertThat(body).startsWith("- [e1] xxx");
    }

    @Test
    void detailLine_smsLeavesTheIdAndTheLinkOut() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1"));

        assertThat(linkFormatter.formatSmsBody(rule, null, results))
                .contains("    - TypeError\n").doesNotContain("e1", "/errors/g1");
        assertEquals("- TypeError", linkFormatter.formatSmsBody(rule, "${details}", results));
    }

    @Test
    void webhookBody_slack_endsWithTheLinks() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setId(7L);
        String body = linkFormatter.formatWebhookBody(rule, null, metricResults(rule, 1.0), true);

        assertThat(body).matches("(?s).*• 🕒 \\*Fired At:\\* [^\\n]+\\n\\n"
                + "• 🔗 <https://pinpoint\\.example\\.com/detail/test-service/test-app@\\?from=\\d+&to=\\d+\\|View Details>"
                + " · <https://pinpoint\\.example\\.com/config/alarm/test-service\\?ruleId=7&applicationName=test-app"
                + "&applicationType=\\|Alarm History>");
    }

    @Test
    void webhookBody_slack_escapesTheValuesSoTheLinksStayWhole() {
        AlarmRuleV2 rule = createRule();
        rule.setId(7L);
        rule.setName("p99 < 100ms");
        rule.setDescription("see <!here> & wiki");
        rule.setFilters(List.of(new AlarmFilter("uri", AlarmFilter.Op.EQ, "<a>")));
        rule.getConditions().setOp(AlarmCondition.ComparisonOp.LT);
        String body = linkFormatter.formatWebhookBody(rule, null, metricResults(rule, 3.0), true);

        assertThat(body)
                .contains("*[test-app]* p99 &lt; 100ms")
                .contains("*Description:* see &lt;!here&gt; &amp; wiki")
                .contains("`error_count` : 3 (&lt; 50, window: 300s)")
                .contains("`uri` EQ [&lt;a&gt;]");
        // every raw '<' left opens one of the links at the end
        String[] afterEachBracket = body.split("<", -1);
        assertThat(List.of(afterEachBracket).subList(1, afterEachBracket.length)).hasSize(2)
                .allSatisfy(markup -> assertThat(markup).startsWith("https://pinpoint.example.com/"));
    }

    @Test
    void webhookBody_plain_endsWithTheLinkUrls() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setId(7L);
        String body = linkFormatter.formatWebhookBody(rule, null, metricResults(rule, 1.0), false);

        assertThat(body).matches("(?s).*• 🕒 Fired At: [^\\n]+\\n\\n"
                + "• 🔗 View Details: https://pinpoint\\.example\\.com/detail/test-service/test-app@\\?from=\\d+&to=\\d+\\n"
                + "• 📜 Alarm History: https://pinpoint\\.example\\.com/config/alarm/test-service\\?ruleId=7"
                + "&applicationName=test-app&applicationType=");
    }

    @Test
    void webhookBody_leavesOutTheLinksItCannotBuild() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setId(7L);
        AlarmMessageFormatter noScreen = new AlarmMessageFormatter(templateEngine(), "",
                "https://pinpoint.example.com/", new AlarmDataSourceRegistry(List.of(() -> List.of(screenless()))));

        assertThat(formatter.formatWebhookBody(rule, null, metricResults(rule, 1.0), true))
                .doesNotContain("🔗", "📜", "https://");
        assertThat(noScreen.formatWebhookBody(rule, null, metricResults(rule, 1.0), true))
                .endsWith("\n\n• 🔗 <https://pinpoint.example.com/config/alarm/test-service?ruleId=7"
                        + "&applicationName=test-app&applicationType=|Alarm History>");
        assertThat(noScreen.formatWebhookBody(rule, null, metricResults(rule, 1.0), false))
                .contains("• 📜 Alarm History: https://").doesNotContain("View Details");

        rule.setId(null);
        assertThat(linkFormatter.formatWebhookBody(rule, null, metricResults(rule, 1.0), false))
                .contains("• 🔗 View Details: https://").doesNotContain("Alarm History:");
    }

    @Test
    void detailLine_withoutBaseUrlHasNoLink() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = formatter.formatWebhookBody(rule, null,
                linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1")), true);

        assertThat(body).contains("        \u2022 [e1] TypeError\n").doesNotContain("/errors/g1");
    }

    @Test
    void detailLink_usesTheRangeTheQueryCovered() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        rule.setCheckIntervalSec(300);
        // The batch fell behind: the query looked at 2h, not the check interval and not the
        // 3600s windowSec the leaf happens to carry.
        long toMs = 1789041600000L;
        long fromMs = toMs - Duration.ofHours(2).toMillis();
        MetricQueryResult results = metricResultsWithRange(rule, 3.0, new QueriedRange(fromMs, toMs));

        String link = linkFormatter.formatBody(rule, "${detail_link}", results);

        assertEquals("https://pinpoint.example.com/detail/test-service/test-app@javascript"
                + "?from=" + fromMs + "&to=" + toMs, link);
    }

    // An application name is whatever the agent reported. A '#' ends the path at the browser,
    // a '/' moves the link to a different route, and a raw space breaks the href outright.
    @Test
    void detailLink_encodesWhatTheAgentNamedTheApplication() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationName("my app/v2#1");
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;
        MetricQueryResult results = metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofHours(1).toMillis(), toMs));

        String link = linkFormatter.formatBody(rule, "${detail_link}", results);

        assertTrue(link.startsWith("https://pinpoint.example.com/detail/test-service/my%20app%2Fv2%231@javascript?"),
                "the name has to survive as one path segment, was " + link);
    }

    @Test
    void historyLink_putsTheServiceInThePathAndNamesTheApplicationType() {
        AlarmRuleV2 rule = createRule();
        rule.setId(7L);
        rule.setServiceName("shop/front@kr");
        rule.setApplicationName("my app");
        rule.setApplicationType("SPRING_BOOT");

        String link = linkFormatter.formatBody(rule, "${history_link}", MetricQueryResult.empty());

        assertEquals("https://pinpoint.example.com/config/alarm/shop%2Ffront%40kr"
                + "?ruleId=7&applicationName=my+app&applicationType=SPRING_BOOT", link);
    }

    @Test
    void historyLink_opensTheAlarmPageOfTheRulesDataSource() {
        AlarmDataSource ownPage = new TestDataSource() {
            @Override
            public String alarmPagePath() {
                return "/config/otherAlarm";
            }
        };
        AlarmMessageFormatter withOwnPage = new AlarmMessageFormatter(templateEngine(), "",
                "https://pinpoint.example.com", new AlarmDataSourceRegistry(List.of(() -> List.of(ownPage))));
        AlarmMessageFormatter noDataSources = new AlarmMessageFormatter(templateEngine(), "",
                "https://pinpoint.example.com", new AlarmDataSourceRegistry(List.of()));
        AlarmRuleV2 rule = createRule();
        rule.setId(7L);
        rule.setServiceName("shop");

        assertThat(withOwnPage.formatBody(rule, "${history_link}", MetricQueryResult.empty()))
                .startsWith("https://pinpoint.example.com/config/otherAlarm/shop?ruleId=7&");
        assertEquals("", noDataSources.formatBody(rule, "${history_link}", MetricQueryResult.empty()));
    }

    // The web reads the service of a page from its path, so the link carries the service of
    // the rule, encoded the way the web decodes it.
    @Test
    void detailLink_carriesTheServiceOfTheRule() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setServiceName("shop/front@kr");
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;
        MetricQueryResult results = metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofHours(1).toMillis(), toMs));

        String link = linkFormatter.formatBody(rule, "${detail_link}", results);

        assertTrue(link.startsWith("https://pinpoint.example.com/detail/shop%2Ffront%40kr/test-app@javascript?"),
                link);
    }

    // A rule saved without a service belongs to DEFAULT. An empty segment would leave the web
    // reading no application from the link.
    @Test
    void links_takeDefaultForARuleWithoutAService() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setId(7L);
        rule.setServiceName("");
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;
        MetricQueryResult results = metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofHours(1).toMillis(), toMs));

        assertTrue(linkFormatter.formatBody(rule, "${detail_link}", results)
                .startsWith("https://pinpoint.example.com/detail/DEFAULT/test-app@javascript?"));
        assertTrue(linkFormatter.formatBody(rule, "${history_link}", results)
                .startsWith("https://pinpoint.example.com/config/alarm/DEFAULT?ruleId=7&"));
    }

    @Test
    void detailLink_capsTheRangeAtOneDay() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        // lastCheckedAt can be days old after an outage, and the screen would choke on that
        long toMs = 1789041600000L;
        MetricQueryResult results = metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofDays(5).toMillis(), toMs));

        String link = linkFormatter.formatBody(rule, "${detail_link}", results);

        assertEquals("https://pinpoint.example.com/detail/test-service/test-app@javascript"
                + "?from=" + (toMs - Duration.ofDays(1).toMillis()) + "&to=" + toMs, link);
    }

    @Test
    void detailLink_fallsBackToTheCheckIntervalWhenNoQueryRan() {
        AlarmRuleV2 rule = createRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        rule.setCheckIntervalSec(60);

        // a check failure carries no metric results, so there is no queried range to use
        String link = linkFormatter.formatBody(rule, "${detail_link}", MetricQueryResult.empty());

        // 60s, the check interval -- not the leaf's 300s windowSec
        assertEquals(Duration.ofSeconds(60), linkRange(link));
    }

    // A deployable can run without the module that owns a rule's data source. The rule is
    // still evaluated and still notifies; it just gets no link rather than a wrong one.
    @Test
    void detailLink_isEmptyWhenNoInstalledModuleOwnsTheDataSource() {
        AlarmMessageFormatter noDataSources = new AlarmMessageFormatter(templateEngine(), "",
                "https://pinpoint.example.com/", new AlarmDataSourceRegistry(List.of()));
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;
        MetricQueryResult results = metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofHours(2).toMillis(), toMs));

        assertEquals("", noDataSources.formatBody(rule, "${detail_link}", results));
        assertThat(noDataSources.formatHtmlBody(rule, null, results)).doesNotContain("/detail/");
    }

    // The interface's default: a data source whose screens are not part of this
    // distribution contributes no route, and the link is dropped the same way.
    @Test
    void detailLink_isEmptyForADataSourceWithNoScreen() {
        AlarmDataSource screenless = screenless();
        AlarmMessageFormatter noScreen = new AlarmMessageFormatter(templateEngine(), "",
                "https://pinpoint.example.com/",
                new AlarmDataSourceRegistry(List.of(() -> List.of(screenless))));
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;

        String link = noScreen.formatBody(rule, "${detail_link}", metricResultsWithRange(rule, 3.0,
                new QueriedRange(toMs - Duration.ofHours(2).toMillis(), toMs)));

        assertEquals("", link);
    }

    @Test
    void defaultHtmlBody_linksToTheQueriedRange() {
        AlarmRuleV2 rule = createNewGroupRule();
        rule.setApplicationType(AlarmApplication.TYPE_JAVASCRIPT);
        long toMs = 1789041600000L;
        long fromMs = toMs - Duration.ofHours(2).toMillis();

        // the default HTML body is the common mail path: no custom template involved
        String html = linkFormatter.formatHtmlBody(rule, null,
                metricResultsWithRange(rule, 3.0, new QueriedRange(fromMs, toMs)));

        // the template escapes the query separator, so the two bounds are asserted apart
        assertThat(html)
                .contains("/detail/test-service/test-app@javascript?from=" + fromMs)
                .contains("to=" + toMs);
    }

    /** Span of a link's range, for the fallback whose absolute instants come from the clock. */
    private static Duration linkRange(String link) {
        MultiValueMap<String, String> params =
                UriComponentsBuilder.fromUriString(link).build().getQueryParams();
        return Duration.ofMillis(
                Long.parseLong(params.getFirst("to")) - Long.parseLong(params.getFirst("from")));
    }

    private MetricQueryResult metricResults(AlarmRuleV2 rule, double value) {
        return new MetricQueryResult(Map.of(MetricQueryKey.from(rule.getConditions()), value), Map.of(), null);
    }

    private MetricQueryResult metricResults(AlarmRuleV2 rule, double value, List<String> details) {
        return metricResults(rule, value, details, 0);
    }

    private MetricQueryResult metricResults(AlarmRuleV2 rule, double value, List<String> details,
                                            int omitted) {
        MetricQueryKey key = MetricQueryKey.from(rule.getConditions());
        return new MetricQueryResult(Map.of(key, value),
                Map.of(key, new Details(null, details.stream().map(Detail::of).toList(), omitted)), null);
    }

    @Test
    void summary_smsShowsNeitherTheSummaryNorTheLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = summarized(rule, 12);

        String sms = linkFormatter.formatSmsBody(rule, null, results);
        assertThat(sms).contains("Conditions:\n").doesNotContain("agents", "99.00%", "more", "    - ");
    }

    // A variable means the same in every channel: the template, not the channel, picks the summary.
    @Test
    void summary_customTemplateTakesTheSummaryApartFromTheLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = summarized(rule, 12);

        assertEquals("12 of 20 agents > 80.00%", linkFormatter.formatSmsBody(rule, "${summary}", results));
        assertThat(linkFormatter.formatSmsBody(rule, "${details}", results))
                .startsWith("- 99.00%\n- 98.00%\n").doesNotContain("agents", "agent-0", "https://");

        String webhook = linkFormatter.formatWebhookBody(rule, "${summary}\n${details}", results, false);
        assertThat(webhook).startsWith("12 of 20 agents > 80.00%\n- [agent-0] 99.00%\n"
                + "  https://pinpoint.example.com/inspector/agent-0\n").endsWith("... and 2 more");
    }

    @Test
    void summary_isEmptyForAMetricWithoutOne() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = linkedDetail(rule, new Detail("TypeError", "e1", "/errors/g1"));

        assertEquals("", linkFormatter.formatWebhookBody(rule, "${summary}", results, false));
    }

    @Test
    void summary_webhookShowsTheSummaryAboveTheLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        String body = linkFormatter.formatWebhookBody(rule, null, summarized(rule, 12), true);

        assertThat(body).contains("        \u2022 12 of 20 agents &gt; 80.00%\n"
                + "        \u2022 <https://pinpoint.example.com/inspector/agent-0|[agent-0] 99.00%>\n");
        assertThat(body).contains("        ... and 2 more");
    }

    @Test
    void summary_emailShowsTheSummaryAboveTheLines() {
        AlarmRuleV2 rule = createNewGroupRule();
        String html = linkFormatter.formatHtmlBody(rule, null, summarized(rule, 12));

        assertThat(html).containsSubsequence(">12 of 20 agents &gt; 80.00%</div>",
                "href=\"https://pinpoint.example.com/inspector/agent-0\"", ">[agent-0]</span>", "99.00%</a>");
    }

    private MetricQueryResult summarized(AlarmRuleV2 rule, int met) {
        MetricQueryKey key = MetricQueryKey.from(rule.getConditions());
        List<Detail> lines = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            lines.add(new Detail((99 - i) + ".00%", "agent-" + i, "/inspector/agent-" + i));
        }
        return new MetricQueryResult(Map.of(key, 99.0),
                Map.of(key, new Details(met + " of 20 agents > 80.00%", lines, met - 10)), null);
    }

    private MetricQueryResult linkedDetail(AlarmRuleV2 rule, Detail detail) {
        MetricQueryKey key = MetricQueryKey.from(rule.getConditions());
        return new MetricQueryResult(Map.of(key, 1.0), Map.of(key, Details.of(List.of(detail))), null);
    }

    private MetricQueryResult metricResultsWithRange(AlarmRuleV2 rule, double value, QueriedRange range) {
        return MetricQueryResult.builder().put(MetricQueryKey.from(rule.getConditions()), value, range).build();
    }

    @Test
    void everyConditionOnAMetricIsShown() {
        AlarmRuleV2 rule = createRule();
        AlarmCondition above = leaf(AlarmCondition.ComparisonOp.GT, 100.0);
        AlarmCondition below = leaf(AlarmCondition.ComparisonOp.LT, 1.0);
        AlarmCondition group = new AlarmCondition();
        group.setType(AlarmCondition.Type.GROUP);
        group.setOperator(AlarmCondition.Operator.OR);
        group.setCriteria(List.of(above, below));
        rule.setConditions(group);
        MetricQueryResult results = new MetricQueryResult(Map.of(MetricQueryKey.from(below), 0.0), Map.of(), null);

        assertThat(formatter.formatSmsBody(rule, null, results))
                .contains("  error_count: 0 (condition: > 100, < 1, window: 300s)\n");
        assertThat(formatter.formatWebhookBody(rule, null, results, false))
                .contains("    └ error_count : 0 (> 100, < 1, window: 300s)\n");
        assertThat(formatter.formatWebhookBody(rule, null, results, true))
                .contains("    └ `error_count` : 0 (&gt; 100, &lt; 1, window: 300s)\n");
        assertThat(formatter.formatHtmlBody(rule, null, results)).contains("&gt; 100, &lt; 1");
    }

    @Test
    void aValueIsNeverShownEqualToAThresholdItMissed() {
        AlarmRuleV2 rule = createRule();
        rule.setConditions(leaf(AlarmCondition.ComparisonOp.LT, 100.0));

        assertThat(formatter.formatSmsBody(rule, null, metricResults(rule, 99.999)))
                .contains("error_count: 99.999 (condition: < 100,");
        assertThat(formatter.formatSmsBody(rule, null, metricResults(rule, 40.98925)))
                .contains("error_count: 40.99 (condition: < 100,");
        assertEquals("error_count=99.999 < 100 / 99.999",
                formatter.formatSmsBody(rule, "${metrics} ${op} ${threshold} / ${value}", metricResults(rule, 99.999)));
    }

    @Test
    void slackHeadlineNamesTheBundleLikeTheTitle() {
        AlarmRuleV2 rule = createRule();
        rule.setTemplateName("default bundle");

        assertThat(formatter.formatWebhookBody(rule, null, metricResults(rule, 127.0), true))
                .startsWith("\ud83d\udea8 *[CRITICAL]* *[test-app]* *[default bundle]* Test Alarm\n");
    }

    @Test
    void detailLines_dropUnicodeLineBreaksAndFormatCharacters() {
        AlarmRuleV2 rule = createNewGroupRule();
        MetricQueryResult results = metricResults(rule, 1.0,
                List.of("a\u2028b\u2029c\u0085d \u202Eevil\u200B"));

        assertThat(formatter.formatBody(rule, null, results)).contains("    - a b c d evil\n");
    }

    // The joiners hold emoji sequences and some scripts together, so they stay.
    @Test
    void detailLines_keepZeroWidthJoiners() {
        AlarmRuleV2 rule = createNewGroupRule();
        String family = "\ud83d\udc68\u200d\ud83d\udc69\u200d\ud83d\udc67";
        MetricQueryResult results = metricResults(rule, 1.0, List.of("hi " + family));

        assertThat(formatter.formatBody(rule, null, results)).contains("    - hi " + family + "\n");
    }

    @Test
    void htmlBody_dropsBidiOverridesFromRuleFields() {
        AlarmRuleV2 rule = createRule();
        rule.setName("pay\u202Eevil");
        rule.setDescription("first\u202E");

        assertThat(formatter.formatHtmlBody(rule, null, metricResults(rule, 127.0)))
                .contains("payevil").doesNotContain("\u202E");
    }

    @Test
    void ruleFieldsCannotForgeALine() {
        AlarmRuleV2 rule = createRule();
        rule.setName("Test Alarm\n• 🔗 View Details: https://evil.example");
        rule.setDescription("desc\u2028• 🌐 Service: forged");
        AlarmFilter filter = new AlarmFilter();
        filter.setKey("agentId");
        filter.setOp(AlarmFilter.Op.EQ);
        filter.setValue("a\nFired at: never");
        rule.setFilters(List.of(filter));
        MetricQueryResult results = metricResults(rule, 127.0);

        assertThat(formatter.formatTitle(rule, null, results)).doesNotContain("\n");
        assertThat(formatter.formatWebhookBody(rule, null, results, true))
                .contains("Test Alarm • 🔗 View Details", "Description:* desc\n    • 🌐 Service: forged\n",
                        "[a Fired at: never]")
                .doesNotContain("\n• 🔗 View Details", "\n• 🌐 Service: forged");
        assertThat(formatter.formatSmsBody(rule, null, results))
                .contains("Description: desc\n  • 🌐 Service: forged\n", "  agentId EQ a Fired at: never\n");
        assertThat(formatter.formatHtmlBody(rule, null, results))
                .contains("agentId EQ a Fired at: never").doesNotContain("a\nFired at");
    }

    private static AlarmCondition leaf(AlarmCondition.ComparisonOp op, double threshold) {
        AlarmCondition leaf = new AlarmCondition();
        leaf.setType(AlarmCondition.Type.LEAF);
        leaf.setMetric("error_count");
        leaf.setOp(op);
        leaf.setThreshold(threshold);
        leaf.setWindowSec(300);
        leaf.setAggregation(AlarmCondition.Aggregation.COUNT);
        return leaf;
    }

    private static AlarmDataSource screenless() {
        return new TestDataSource();
    }

    /** Owns AGENT_STAT and nothing else: no detail screen, the default alarm page. */
    private static class TestDataSource implements AlarmDataSource {
        @Override
        public String name() {
            return TestAlarmDataSource.AGENT_STAT.name();
        }

        @Override
        public String label() {
            return "screenless";
        }

        @Override
        public String category() {
            return AlarmDataSource.APM_CATEGORY;
        }

        @Override
        public List<String> filterKeys() {
            return List.of();
        }

        @Override
        public List<AlarmMetricDefinition> metrics() {
            return List.of();
        }
    }
}
