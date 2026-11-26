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

import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationOutbox;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EmailAlarmSenderTest {

    // Who receives it is decided at send time, so an empty group must still enqueue --
    // otherwise a member joining before dispatch has nothing left to deliver, and the
    // event carries no delivery result to audit.
    @Test
    void prepareEnqueuesEvenWhenTheGroupIsEmptyNow() {
        UserGroupEmailResolver resolver = mock(UserGroupEmailResolver.class);
        EmailDispatcher dispatcher = mock(EmailDispatcher.class);
        AlarmMessageFormatter messageFormatter = mock(AlarmMessageFormatter.class);
        EmailAlarmSender sender = new EmailAlarmSender(resolver, dispatcher, messageFormatter);
        AlarmRuleV2 rule = new AlarmRuleV2();
        AlarmNotificationChannel channel = new AlarmNotificationChannel();
        channel.setDestination("group-empty");
        MetricQueryResult metricResults = MetricQueryResult.empty();
        when(resolver.resolveEmails("group-empty")).thenReturn(List.of());
        when(messageFormatter.formatTitle(rule, null, metricResults)).thenReturn("title");
        when(messageFormatter.formatHtmlBody(rule, null, metricResults)).thenReturn("body");

        AlarmDeliveryPayload payload = sender.prepare(
                rule, channel, AlarmNotificationChannelConfig.empty(), metricResults);

        assertNotNull(payload, "an empty group must not drop the delivery");
        assertEquals(List.of("group-empty"), payload.destinations());
    }

    @Test
    void prepareUsesCustomTitleAndTemplateAndRemovesSubjectLineBreaks() {
        UserGroupEmailResolver emailResolver = mock(UserGroupEmailResolver.class);
        EmailDispatcher emailDispatcher = mock(EmailDispatcher.class);
        AlarmMessageFormatter messageFormatter = mock(AlarmMessageFormatter.class);
        EmailAlarmSender sender = new EmailAlarmSender(emailResolver, emailDispatcher, messageFormatter);
        AlarmRuleV2 rule = new AlarmRuleV2();
        AlarmNotificationChannel channel = new AlarmNotificationChannel();
        channel.setDestination("group-email");
        AlarmNotificationChannelConfig config = new AlarmNotificationChannelConfig(
                null, "custom-title", "custom-template");
        MetricQueryResult metricResults = MetricQueryResult.empty();
        when(emailResolver.resolveEmails("group-email")).thenReturn(List.of("user@example.test"));
        when(messageFormatter.formatTitle(rule, "custom-title", metricResults))
                .thenReturn("rendered\r\nsubject");
        when(messageFormatter.formatHtmlBody(rule, "custom-template", metricResults))
                .thenReturn("<p>rendered-body</p>");

        AlarmDeliveryPayload payload = sender.prepare(rule, channel, config, metricResults);

        assertEquals(AlarmDeliveryPayload.forEmail(
                "rendered subject",
                "<p>rendered-body</p>",
                List.of("group-email")), payload);
        assertFalse(payload.subject().contains("\r"));
        assertFalse(payload.subject().contains("\n"));
        verify(messageFormatter).formatTitle(rule, "custom-title", metricResults);
        verify(messageFormatter).formatHtmlBody(rule, "custom-template", metricResults);
        verifyNoInteractions(emailDispatcher);
    }

    @Test
    void sendUsesPreparedContentWithoutReformatting() throws Exception {
        UserGroupEmailResolver emailResolver = mock(UserGroupEmailResolver.class);
        EmailDispatcher emailDispatcher = mock(EmailDispatcher.class);
        AlarmMessageFormatter messageFormatter = mock(AlarmMessageFormatter.class);
        EmailAlarmSender sender = new EmailAlarmSender(emailResolver, emailDispatcher, messageFormatter);
        when(emailResolver.resolveEmails("group-email")).thenReturn(List.of("user@example.test"));
        AlarmNotificationOutbox delivery = new AlarmNotificationOutbox();
        delivery.setId(9001L);
        AlarmDeliveryPayload payload = AlarmDeliveryPayload.forEmail(
                "persisted-subject",
                "<p>persisted-body</p>",
                List.of("group-email"));

        sender.send(delivery, payload);

        verify(emailDispatcher).send(
                List.of("user@example.test"),
                "persisted-subject",
                "<p>persisted-body</p>");
    }

    @Test
    void sendRendersANoticeAndFallsBackToItsTextWhenTheRenderFails() throws Exception {
        UserGroupEmailResolver emailResolver = mock(UserGroupEmailResolver.class);
        EmailDispatcher emailDispatcher = mock(EmailDispatcher.class);
        AlarmMessageFormatter messageFormatter = mock(AlarmMessageFormatter.class);
        EmailAlarmSender sender = new EmailAlarmSender(emailResolver, emailDispatcher, messageFormatter);
        when(emailResolver.resolveEmails("group-email")).thenReturn(List.of("user@example.test"));
        AlarmNotificationOutbox delivery = new AlarmNotificationOutbox();
        delivery.setId(9002L);
        AlarmChangeNotice notice = new AlarmChangeNotice(AlarmChangeNotice.Subject.RULE, "cpu", "deleted",
                List.of(), List.of(), "mallory", 0L);
        AlarmDeliveryPayload payload = AlarmDeliveryPayload.forEmail(
                "subject", "fallback", List.of("group-email"), notice);

        when(messageFormatter.formatChangeNoticeHtml(notice)).thenReturn("<p>rendered</p>");
        sender.send(delivery, payload);
        when(messageFormatter.formatChangeNoticeHtml(notice)).thenThrow(new IllegalStateException("broken"));
        sender.send(delivery, payload);

        verify(emailDispatcher).send(List.of("user@example.test"), "subject", "<p>rendered</p>");
        verify(emailDispatcher).send(List.of("user@example.test"), "subject", "fallback");
    }
}
