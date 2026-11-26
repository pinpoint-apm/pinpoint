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

import com.navercorp.pinpoint.alarm.vo.AlarmMethodType;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Tells the recipients of a channel that a change to the channel, or to a rule or template
 * that sends to it, may stop its alarms. The email renders it when it is sent. The webhook,
 * and the email when that render fails, use its text. The SMS uses only the title.
 *
 * @param name      after the colon of the title, or null for none
 * @param action    past tense, such as "deleted"
 * @param changedAt epoch millis
 */
public record AlarmChangeNotice(Subject subject,
                                String name,
                                String action,
                                List<Fact> facts,
                                List<Change> changes,
                                String changedBy,
                                long changedAt) {

    public enum Subject {
        CHANNEL, RULE, TEMPLATE;

        private String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        private String label() {
            return StringUtils.capitalize(word());
        }
    }

    public record Fact(String label, String value) {
        public Fact {
            value = clean(value);
        }

        String text() {
            return label + ": " + value;
        }
    }

    /**
     * @param before null when only the after value, or only that it changed, is shown
     * @param after  null for "changed"
     */
    public record Change(String item, String before, String after) {
        public Change {
            item = clean(item);
            before = clean(before);
            after = clean(after);
        }

        public static Change of(String item, Object before, Object after) {
            return new Change(item, String.valueOf(before), String.valueOf(after));
        }

        public static Change changed(String item) {
            return new Change(item, null, null);
        }

        String text() {
            if (before != null) {
                return item + ": " + before + " -> " + after;
            }
            return after != null ? item + ": " + after : item + " changed";
        }
    }

    public AlarmChangeNotice {
        name = clean(name);
        facts = facts == null ? List.of() : List.copyOf(facts);
        changes = changes == null ? List.of() : List.copyOf(changes);
        changedBy = StringUtils.hasText(changedBy) ? clean(changedBy) : "unknown";
    }

    public String heading() {
        return subject.label() + " " + action + (name != null ? ": " + name : "");
    }

    public String summary() {
        return switch (subject) {
            case CHANNEL -> switch (action) {
                case "unlinked" -> "This channel no longer gets the alarms of the rule or template below.";
                case "deleted" -> "This channel no longer gets alarms.";
                default -> "Where or how this channel sends alarms has changed.";
            };
            case RULE -> switch (action) {
                case "deleted", "disabled" -> "This rule no longer sends alarms.";
                default -> "When this rule fires has changed.";
            };
            case TEMPLATE -> switch (action) {
                case "deleted" -> "The rules of this template no longer send alarms.";
                case "removed" -> "The rules of this template no longer send alarms for the application below.";
                default -> "When the rules of this template fire has changed.";
            };
        };
    }

    public String footer() {
        return "If you did not expect this, check the " + subject.word() + " and the account that changed it.";
    }

    /**
     * The body of the webhook, and of the email when its render fails.
     */
    public String text() {
        StringBuilder body = new StringBuilder()
                .append(StringUtils.capitalize(action)).append(" by: ").append(changedBy).append('\n');
        for (Fact fact : facts) {
            body.append(fact.text()).append('\n');
        }
        for (Change change : changes) {
            body.append(change.text()).append('\n');
        }
        return body.append(footer()).toString();
    }

    public static AlarmDeliveryPayload updated(AlarmNotificationChannel before,
                                               AlarmNotificationChannelConfig beforeConfig,
                                               AlarmNotificationChannel after,
                                               AlarmNotificationChannelConfig afterConfig,
                                               String changedBy) {
        List<Change> changes = new ArrayList<>();
        if (before.getMethodType() != after.getMethodType()) {
            changes.add(Change.of("Method", before.getMethodType(), after.getMethodType()));
        }
        if (!Objects.equals(before.getDestination(), after.getDestination())) {
            changes.add(destinationChange(before, after));
        }
        if (!Objects.equals(beforeConfig.format(), afterConfig.format())) {
            changes.add(Change.of("Format", format(beforeConfig), format(afterConfig)));
        } else if (!beforeConfig.equals(afterConfig)) {
            changes.add(Change.changed("Config"));
        }
        return of(Subject.CHANNEL, List.of(), before.getChannelName(), "changed", List.of(), changes, before,
                beforeConfig, changedBy);
    }

    public static AlarmDeliveryPayload deleted(AlarmNotificationChannel before,
                                               AlarmNotificationChannelConfig beforeConfig,
                                               String changedBy) {
        return of(Subject.CHANNEL, List.of(), before.getChannelName(), "deleted", methodAndDestination(before),
                List.of(), before, beforeConfig, changedBy);
    }

    /**
     * @param unlinkedFrom the rule or template that lost the channel, such as {@code rule "cpu" (id 7)}
     */
    public static AlarmDeliveryPayload unlinked(AlarmNotificationChannel channel,
                                                AlarmNotificationChannelConfig config,
                                                String unlinkedFrom,
                                                String changedBy) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Unlinked from", unlinkedFrom));
        facts.addAll(methodAndDestination(channel));
        return of(Subject.CHANNEL, List.of(), channel.getChannelName(), "unlinked", facts, List.of(), channel,
                config, changedBy);
    }

    /**
     * The title follows the alarm title, with CHANGE in place of the severity:
     * {@code [CHANGE][application][template] Rule deleted: name}.
     *
     * @param scope     the bracketed parts after CHANGE, such as the application and the template
     * @param name      after the colon, or null for none
     * @param action    past tense, such as "deleted"
     * @param facts     what the change is about, left out of the SMS
     * @param changes   what changed, left out of the SMS
     * @param recipient the channel told, as it was before the change
     */
    public static AlarmDeliveryPayload of(Subject subject,
                                          List<String> scope,
                                          String name,
                                          String action,
                                          List<Fact> facts,
                                          List<Change> changes,
                                          AlarmNotificationChannel recipient,
                                          AlarmNotificationChannelConfig recipientConfig,
                                          String changedBy) {
        List<Fact> allFacts = new ArrayList<>();
        if (StringUtils.hasText(recipient.getServiceName())) {
            allFacts.add(new Fact("Service", recipient.getServiceName()));
        }
        allFacts.addAll(facts);
        AlarmChangeNotice notice = new AlarmChangeNotice(subject, name, action, allFacts, changes, changedBy,
                System.currentTimeMillis());
        StringBuilder titleText = new StringBuilder("[CHANGE]");
        for (String part : scope) {
            titleText.append('[').append(part).append(']');
        }
        titleText.append(' ').append(notice.heading());
        String title = clean(titleText.toString());
        String destination = recipient.getDestination();
        return switch (recipient.getMethodType()) {
            case EMAIL -> AlarmDeliveryPayload.forEmail(
                    title, AlarmMessageFormatter.htmlLines(notice.text()), List.of(destination), notice);
            case SMS -> AlarmDeliveryPayload.forSms(
                    title + " by " + notice.changedBy(), List.of(destination));
            case WEBHOOK -> AlarmDeliveryPayload.forWebhook(
                    webhookContent(recipientConfig, title, notice.text()), destination);
        };
    }

    private static String webhookContent(AlarmNotificationChannelConfig config, String title, String body) {
        boolean slack = WebhookAlarmSender.isSlack(config.format());
        return WebhookAlarmSender.buildPayload(slack,
                AlarmMessageFormatter.escapeMrkdwn(title, slack),
                AlarmMessageFormatter.escapeMrkdwn(body, slack));
    }

    /**
     * Only the host of a webhook: providers such as Slack put the credential in the path.
     */
    private static String destination(AlarmNotificationChannel channel) {
        if (channel.getMethodType() == AlarmMethodType.WEBHOOK) {
            return WebhookAlarmSender.host(channel.getDestination());
        }
        return channel.getDestination();
    }

    /**
     * Two webhook urls on one host differ only in the path, which the notice does not show.
     */
    private static Change destinationChange(AlarmNotificationChannel before, AlarmNotificationChannel after) {
        String from = destination(before);
        String to = destination(after);
        if (Objects.equals(from, to)) {
            return new Change("Destination", null, to + " (URL changed)");
        }
        return Change.of("Destination", from, to);
    }

    private static List<Fact> methodAndDestination(AlarmNotificationChannel channel) {
        return List.of(new Fact("Method", String.valueOf(channel.getMethodType())),
                new Fact("Destination", destination(channel)));
    }

    private static String format(AlarmNotificationChannelConfig config) {
        return config.format() == null ? "none" : config.format();
    }

    private static String clean(String text) {
        return text == null ? null : AlarmMessageFormatter.stripControlChars(text);
    }
}
