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
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlarmChangeNoticeTest {

    private static final String SLACK_URL = "https://hooks.slack.com/services/T000/B000/secret-token";
    private static final AlarmNotificationChannelConfig SLACK = new AlarmNotificationChannelConfig("SLACK", null, null);
    private static final AlarmNotificationChannelConfig DEFAULT = new AlarmNotificationChannelConfig("DEFAULT", null, null);
    private static final AlarmNotificationChannelConfig EMPTY = AlarmNotificationChannelConfig.empty();

    private final JsonMapper jsonMapper = new JsonMapper();

    @Test
    void emailGoesToTheFormerGroupWithAnEscapedBody() {
        AlarmNotificationChannel before = channel(AlarmMethodType.EMAIL, "team", "<b>ops</b>");
        AlarmNotificationChannel after = channel(AlarmMethodType.EMAIL, "other", "<b>ops</b>");

        AlarmDeliveryPayload payload = AlarmChangeNotice.updated(before, EMPTY, after, EMPTY, "mallory");

        payload.validateFor(AlarmMethodType.EMAIL);
        assertEquals(List.of("team"), payload.destinations());
        assertEquals("[CHANGE] Channel changed: <b>ops</b>", payload.subject());
        assertTrue(payload.content().contains("Changed by: mallory<br>\n"), payload.content());
        assertTrue(payload.content().contains("Destination: team -&gt; other<br>\n"), payload.content());
        assertFalse(payload.content().contains("<b>"), payload.content());
        assertEquals("mallory", payload.notice().changedBy());
        assertEquals(List.of(new AlarmChangeNotice.Change("Destination", "team", "other")), payload.notice().changes());
    }

    @Test
    void anUpdateListsOnlyWhatChanged() {
        AlarmNotificationChannel before = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "ops");
        AlarmNotificationChannel after = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "ops");
        AlarmNotificationChannelConfig titled = new AlarmNotificationChannelConfig("SLACK", "custom", null);

        AlarmDeliveryPayload formatOnly = AlarmChangeNotice.updated(before, DEFAULT, after, SLACK, "mallory");
        AlarmDeliveryPayload configOnly = AlarmChangeNotice.updated(before, SLACK, after, titled, "mallory");

        String formatText = jsonMapper.readTree(formatOnly.content()).path("body").asString();
        assertTrue(formatText.contains("Format: DEFAULT -> SLACK\n"), formatText);
        assertFalse(formatText.contains("Method"), formatText);
        assertFalse(formatText.contains("Destination"), formatText);
        String configText = jsonMapper.readTree(configOnly.content()).path("text").asString();
        assertTrue(configText.contains("Config changed\n"), configText);
        assertFalse(configText.contains("Format"), configText);
    }

    @Test
    void smsIsOneLine() {
        AlarmNotificationChannel before = channel(AlarmMethodType.SMS, "team", "ops");

        AlarmDeliveryPayload payload = AlarmChangeNotice.deleted(before, EMPTY, "");

        payload.validateFor(AlarmMethodType.SMS);
        assertEquals(List.of("team"), payload.destinations());
        assertEquals("[CHANGE] Channel deleted: ops by unknown", payload.content());
    }

    @Test
    void webhookShowsOnlyHostsAndKeepsTheDefaultShape() {
        AlarmNotificationChannel before = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "ops");
        AlarmNotificationChannel after = channel(AlarmMethodType.WEBHOOK, "https://attacker.example.com/x/secret2", "ops");

        AlarmDeliveryPayload payload = AlarmChangeNotice.updated(before, DEFAULT, after, DEFAULT, "mallory");

        payload.validateFor(AlarmMethodType.WEBHOOK);
        assertEquals(List.of(SLACK_URL), payload.destinations());
        JsonNode content = jsonMapper.readTree(payload.content());
        assertEquals("[CHANGE] Channel changed: ops", content.path("title").asString());
        String body = content.path("body").asString();
        assertTrue(body.contains("Destination: hooks.slack.com -> attacker.example.com"), body);
        assertFalse(payload.content().contains("secret"), payload.content());
        assertNull(content.get("text"));
    }

    @Test
    void slackTextEscapesMrkdwnAndShowsTheFormatChange() {
        AlarmNotificationChannel before = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "<!channel>");
        AlarmNotificationChannel after = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "<!channel>");

        AlarmDeliveryPayload payload = AlarmChangeNotice.updated(before, SLACK, after, DEFAULT, "mallory");

        JsonNode content = jsonMapper.readTree(payload.content());
        String text = content.path("text").asString();
        assertTrue(text.startsWith("[CHANGE] Channel changed: &lt;!channel&gt;\n"), text);
        assertTrue(text.contains("Format: SLACK -&gt; DEFAULT"), text);
        assertNull(content.get("title"));
    }

    @Test
    void unlinkNamesWhatLostTheChannelAndWhereItSent() {
        AlarmNotificationChannel channel = channel(AlarmMethodType.EMAIL, "team", "ops");

        AlarmDeliveryPayload payload = AlarmChangeNotice.unlinked(
                channel, EMPTY, "rule \"cpu\" (id 7)", "mallory");

        payload.validateFor(AlarmMethodType.EMAIL);
        assertEquals(List.of("team"), payload.destinations());
        assertEquals("[CHANGE] Channel unlinked: ops", payload.subject());
        assertEquals("Unlinked by: mallory<br>\n"
                + "Service: service<br>\n"
                + "Unlinked from: rule &quot;cpu&quot; (id 7)<br>\n"
                + "Method: EMAIL<br>\n"
                + "Destination: team<br>\n"
                + "If you did not expect this, check the channel and the account that changed it.", payload.content());
    }

    @Test
    void aNameWithALineBreakStaysOnOneLine() {
        AlarmNotificationChannel email = channel(AlarmMethodType.EMAIL, "team", "ops\r\nBcc: x");
        AlarmNotificationChannel sms = channel(AlarmMethodType.SMS, "team", "ops\nDeleted by: bob");

        assertEquals("[CHANGE] Channel deleted: ops  Bcc: x",
                AlarmChangeNotice.deleted(email, EMPTY, "mallory").subject());
        assertEquals("[CHANGE] Channel deleted: ops Deleted by: bob by mallory",
                AlarmChangeNotice.deleted(sms, EMPTY, "mallory").content());
    }

    @Test
    void aWebhookMovedOnTheSameHostSaysTheUrlChanged() {
        AlarmNotificationChannel before = channel(AlarmMethodType.WEBHOOK, SLACK_URL, "ops");
        AlarmNotificationChannel after = channel(AlarmMethodType.WEBHOOK, "https://hooks.slack.com/services/T1/B1/other", "ops");

        AlarmDeliveryPayload payload = AlarmChangeNotice.updated(before, SLACK, after, SLACK, "mallory");

        String text = jsonMapper.readTree(payload.content()).path("text").asString();
        assertTrue(text.contains("Destination: hooks.slack.com (URL changed)\n"), text);
        assertFalse(text.contains("services"), text);
    }

    @Test
    void invisibleAndLineSeparatingCharactersAreRemoved() {
        AlarmNotificationChannel channel = channel(AlarmMethodType.EMAIL, "team", "ops\u2028Changed by: bob\u202Eevil");

        AlarmDeliveryPayload payload = AlarmChangeNotice.deleted(channel, EMPTY, "mal\u0085lory");

        assertEquals("[CHANGE] Channel deleted: ops Changed by: bobevil", payload.subject());
        assertTrue(payload.content().startsWith("Deleted by: mal lory<br>\n"), payload.content());
    }

    @Test
    void aRuleNoticeNamesTheRuleAndAsksToCheckIt() {
        AlarmNotificationChannel channel = channel(AlarmMethodType.EMAIL, "team", "ops");

        AlarmDeliveryPayload payload = AlarmChangeNotice.of(AlarmChangeNotice.Subject.RULE,
                List.of("app", "bundle"), "cpu", "disabled",
                List.of(new AlarmChangeNotice.Fact("Application", "app (JAVA)")),
                List.of(AlarmChangeNotice.Change.of("Check interval", "60s", "300s"),
                        AlarmChangeNotice.Change.changed("Conditions")),
                channel, EMPTY, "mallory");

        payload.validateFor(AlarmMethodType.EMAIL);
        assertEquals(List.of("team"), payload.destinations());
        assertEquals("[CHANGE][app][bundle] Rule disabled: cpu", payload.subject());
        assertEquals("Disabled by: mallory<br>\n"
                + "Service: service<br>\n"
                + "Application: app (JAVA)<br>\n"
                + "Check interval: 60s -&gt; 300s<br>\n"
                + "Conditions changed<br>\n"
                + "If you did not expect this, check the rule and the account that changed it.", payload.content());
    }

    private static AlarmNotificationChannel channel(AlarmMethodType methodType, String destination, String name) {
        AlarmNotificationChannel channel = new AlarmNotificationChannel();
        channel.setId(4L);
        channel.setServiceName("service");
        channel.setChannelName(name);
        channel.setMethodType(methodType);
        channel.setDestination(destination);
        return channel;
    }
}
