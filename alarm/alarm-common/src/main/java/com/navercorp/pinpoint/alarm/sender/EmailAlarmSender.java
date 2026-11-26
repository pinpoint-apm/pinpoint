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
import com.navercorp.pinpoint.alarm.vo.AlarmMethodType;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationOutbox;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;

/**
 * Renders the message when the outbox row is created and resolves the group's email addresses
 * when it is sent, so a group edited in between reaches the members it has at delivery.
 * A group that resolves to nobody is a delivered notification with no addressee, not a
 * failure to retry. A change notice is the exception: its HTML is rendered when it is sent.
 */
public class EmailAlarmSender implements AlarmSender {

    private final Logger logger = LogManager.getLogger(this.getClass());
    private final UserGroupEmailResolver emailResolver;
    private final EmailDispatcher emailDispatcher;
    private final AlarmMessageFormatter messageFormatter;

    public EmailAlarmSender(UserGroupEmailResolver emailResolver,
                             EmailDispatcher emailDispatcher,
                             AlarmMessageFormatter messageFormatter) {
        this.emailResolver = Objects.requireNonNull(emailResolver, "emailResolver");
        this.emailDispatcher = Objects.requireNonNull(emailDispatcher, "emailDispatcher");
        this.messageFormatter = Objects.requireNonNull(messageFormatter, "messageFormatter");
    }

    @Override
    public AlarmMethodType getMethodType() {
        return AlarmMethodType.EMAIL;
    }

    @Override
    public AlarmDeliveryPayload prepare(AlarmRuleV2 rule,
                                        AlarmNotificationChannel channel,
                                        AlarmNotificationChannelConfig channelConfig,
                                        MetricQueryResult metricResults) {
        // Not resolved here on purpose: who receives this is decided at send time, so a
        // group that is empty now must still enqueue. Gating on it would drop the delivery
        // before a member joins, and leave the event with no delivery result to audit.
        String subject = messageFormatter.formatTitle(rule, channelConfig.title(), metricResults);
        String htmlBody = messageFormatter.formatHtmlBody(rule, channelConfig.template(), metricResults);
        return AlarmDeliveryPayload.forEmail(subject, htmlBody, List.of(channel.getDestination()));
    }

    @Override
    public void send(AlarmNotificationOutbox delivery, AlarmDeliveryPayload payload) {
        String destinationRef = payload.destinations().isEmpty() ? null : payload.destinations().get(0);
        List<String> emails = destinationRef != null ? emailResolver.resolveEmails(destinationRef) : List.of();

        if (CollectionUtils.isEmpty(emails)) {
            logger.warn("User group resolved to no email recipients: delivery_id={}", delivery.getId());
            return;
        }

        try {
            emailDispatcher.send(emails, payload.subject(), content(delivery, payload));
            logger.info("Sent Email alarm: delivery_id={}, recipients={}", delivery.getId(), emails.size());
        } catch (Exception e) {
            logger.error("Failed to send Email alarm: delivery_id={}", delivery.getId(), e);
            throw new AlarmSendException("Failed to send Email alarm: delivery_id=" + delivery.getId(), e);
        }
    }

    /**
     * A notice that does not render still goes out, as the text stored with it.
     */
    private String content(AlarmNotificationOutbox delivery, AlarmDeliveryPayload payload) {
        if (payload.notice() == null) {
            return payload.content();
        }
        try {
            return messageFormatter.formatChangeNoticeHtml(payload.notice());
        } catch (RuntimeException e) {
            logger.warn("Failed to render the change notice, sending its text: delivery_id={}", delivery.getId(), e);
            return payload.content();
        }
    }
}
