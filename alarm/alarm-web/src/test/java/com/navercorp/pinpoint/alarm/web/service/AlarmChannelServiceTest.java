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
package com.navercorp.pinpoint.alarm.web.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.validation.AlarmValidationConstants;
import com.navercorp.pinpoint.alarm.dao.AlarmChannelBindingDao;
import com.navercorp.pinpoint.alarm.dao.AlarmNotificationOutboxDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleLocalConfigDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleV2Dao;
import com.navercorp.pinpoint.alarm.dao.AlarmTemplateDao;
import com.navercorp.pinpoint.alarm.dao.AlarmTemplateItemDao;
import com.navercorp.pinpoint.alarm.sender.AlarmDeliveryPayload;
import com.navercorp.pinpoint.alarm.sender.AlarmNotificationChannelConfigParser;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelBinding;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelOwnerType;
import com.navercorp.pinpoint.alarm.vo.AlarmMethodType;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationOutbox;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleLocalConfig;
import com.navercorp.pinpoint.user.service.UserGroupService;
import com.navercorp.pinpoint.user.service.UserService;
import org.springframework.beans.factory.ObjectProvider;
import com.navercorp.pinpoint.user.vo.UserGroup;
import com.navercorp.pinpoint.common.server.util.json.JsonRuntimeException;
import com.navercorp.pinpoint.service.service.ServiceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlarmChannelServiceTest extends AlarmServiceTestSupport {

    private static final String SLACK_URL = "https://hooks.slack.com/services/T000/B000/secret-token";

    private final AlarmNotificationOutboxDao outboxDao = mock(AlarmNotificationOutboxDao.class);
    private final AlarmRuleLocalConfigDao localConfigDao = mock(AlarmRuleLocalConfigDao.class);
    private final JsonMapper jsonMapper = new JsonMapper();

    @Test
    void updateChannelSendsANoticeToTheFormerWebhook() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, webhookChannel(4L, "https://attacker.example.com/hook"));

        AlarmNotificationOutbox notice = insertedNotice();
        assertNull(notice.getHistoryId());
        assertEquals(4L, notice.getChannelId());
        assertEquals(AlarmMethodType.WEBHOOK, notice.getMethodType());
        AlarmDeliveryPayload payload = jsonMapper.readValue(notice.getPayload(), AlarmDeliveryPayload.class);
        assertEquals(List.of(SLACK_URL), payload.destinations());
        assertTrue(payload.content().contains("Changed by: alice"), payload.content());
        assertTrue(payload.content().contains("hooks.slack.com -> attacker.example.com"), payload.content());
        assertFalse(payload.content().contains("secret-token"), payload.content());
    }

    @Test
    void updateChannelSendsANoticeWhenOnlyTheConfigChanges() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmNotificationChannel current = webhookChannel(4L, SLACK_URL);
        current.setConfig("{\"format\":\"SLACK\"}");
        channelDao.setChannel(current);
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, webhookChannel(4L, SLACK_URL));

        insertedNotice();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "https://hooks.slack.com/***"})
    void updateChannelWithoutANewUrlKeepsTheStoredUrl(String url) {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, webhookChannel(4L, url));

        assertEquals(SLACK_URL, channelDao.updated.getDestination());
        verify(outboxDao, never()).insert(any());
    }

    @Test
    void updateChannelStoresANewUrl() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(channelDao);
        String newUrl = "https://hooks.slack.com/services/T000/B000/new-token";

        service.updateChannel(SERVICE_NAME, webhookChannel(4L, newUrl));

        assertEquals(newUrl, channelDao.updated.getDestination());
    }

    @Test
    void updateChannelSendsNothingWhenOnlyTheNameChanges() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel renamed = webhookChannel(4L, SLACK_URL);
        renamed.setChannelName("renamed");

        service.updateChannel(SERVICE_NAME, renamed);

        assertEquals(1, channelDao.updatedCount);
        verify(outboxDao, never()).insert(any());
    }

    @Test
    void deleteChannelSendsANoticeToTheDeletedGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        AlarmChannelService service = newChannelService(channelDao);

        service.deleteChannel(SERVICE_NAME, 4L);

        AlarmNotificationOutbox notice = insertedNotice();
        assertEquals(AlarmMethodType.EMAIL, notice.getMethodType());
        AlarmDeliveryPayload payload = jsonMapper.readValue(notice.getPayload(), AlarmDeliveryPayload.class);
        assertEquals(List.of("team"), payload.destinations());
        assertTrue(payload.subject().contains("deleted"), payload.subject());
    }

    private AlarmNotificationOutbox insertedNotice() {
        ArgumentCaptor<AlarmNotificationOutbox> captor = ArgumentCaptor.forClass(AlarmNotificationOutbox.class);
        verify(outboxDao).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    void createChannelFailsWhenTheServiceIsGone() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel channel = webhookChannel(null, "https://hooks.example.com/alarm");
        channel.setServiceName(DELETED_SERVICE_NAME);

        assertThrows(ServiceNotFoundException.class, () -> service.createChannel(channel));
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsInvalidWebhook() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.createChannel(webhookChannel(null, null))
        );

        assertEquals("Webhook destination must be a valid HTTP or HTTPS URL", exception.getMessage());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsMissingUserGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("existing-group");
        AlarmChannelService service = newChannelService(channelDao);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createChannel(userGroupChannel(null, AlarmMethodType.EMAIL, "deleted-group"))
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("User group not found: deleted-group", exception.getReason());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelAcceptsMemberOfUserGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        AlarmChannelService service = newChannelService(channelDao, loggedIn("alice", "team"));

        service.createChannel(userGroupChannel(null, AlarmMethodType.EMAIL, "team"));

        assertEquals(1, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsNonMemberOfUserGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        AlarmChannelService service = newChannelService(channelDao, loggedIn("mallory", "other"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createChannel(userGroupChannel(null, AlarmMethodType.SMS, "team"))
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("Not a member of user group", exception.getReason());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsAnyGroupWithoutLogin() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        AlarmChannelService service = newChannelService(channelDao, loggedIn(null));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createChannel(userGroupChannel(null, AlarmMethodType.EMAIL, "team")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelAllowsAnyGroupWhenTheMemberCheckIsOff() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        AlarmChannelService service = newChannelService(channelDao, memberCheckOff());

        service.createChannel(userGroupChannel(null, AlarmMethodType.EMAIL, "team"));

        assertEquals(1, channelDao.insertedCount);
    }

    @Test
    void updateChannelKeepsUnchangedDestinationForNonMember() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        AlarmChannelService service = newChannelService(channelDao, loggedIn("mallory"));

        service.updateChannel(SERVICE_NAME, userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));

        assertEquals(1, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsNonMemberWhenDestinationChanges() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team", "other");
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        AlarmChannelService service = newChannelService(channelDao, loggedIn("mallory"));

        assertThrows(
                ResponseStatusException.class,
                () -> service.updateChannel(SERVICE_NAME, userGroupChannel(4L, AlarmMethodType.EMAIL, "other"))
        );

        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsNonMemberWhenOnlyMethodChanges() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        AlarmChannelService service = newChannelService(channelDao, loggedIn("mallory"));

        assertThrows(
                ResponseStatusException.class,
                () -> service.updateChannel(SERVICE_NAME, userGroupChannel(4L, AlarmMethodType.SMS, "team"))
        );

        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsNonMemberWhenWebhookTurnsIntoEmail() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        channelDao.setChannel(webhookChannel(4L, "https://example.com/hook"));
        AlarmChannelService service = newChannelService(channelDao, loggedIn("mallory"));

        assertThrows(
                ResponseStatusException.class,
                () -> service.updateChannel(SERVICE_NAME, userGroupChannel(4L, AlarmMethodType.EMAIL, "team"))
        );

        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void createChannelRejectsMissingServiceName() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel channel = channel(null);
        channel.setServiceName(" ");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createChannel(channel)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("serviceName is required", exception.getReason());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsTooLongServiceName() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel channel = channel(null);
        channel.setServiceName("a".repeat(AlarmValidationConstants.MAX_APPLICATION_IDENTIFIER_LENGTH + 1));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createChannel(channel)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("serviceName is too long", exception.getReason());
        assertEquals(0, channelDao.insertedCount);
    }

    @Test
    void createChannelRejectsInvalidConfigsBeforeInsert() {
        for (InvalidConfig invalid : invalidCreateChannelConfigs()) {
            RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
            AlarmChannelService service = newChannelService(channelDao);
            AlarmNotificationChannel channel = channel(null);
            channel.setConfig(invalid.config());

            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> service.createChannel(channel)
            );

            assertEquals(invalid.expectedMessage(), exception.getMessage());
            assertEquals(0, channelDao.insertedCount);
        }
    }

    @Test
    void updateChannelAllowsEnabledLinkedRules() {
        RecordingChannelDao channelDao = new RecordingChannelDao(1, 1);
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, channel(4L));

        assertEquals(1, channelDao.lockedCount);
        assertEquals(1, channelDao.updatedCount);
    }

    @Test
    void updateChannelAllowsDisabledLinkedRules() {
        RecordingChannelDao channelDao = new RecordingChannelDao(1, 0);
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, channel(4L));

        assertEquals(1, channelDao.lockedCount);
        assertEquals(1, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsMissingChannel() {
        RecordingChannelDao channelDao = new RecordingChannelDao(false, 0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.updateChannel(SERVICE_NAME, webhookChannel(4L, null))
        );

        assertEquals("Channel not found: 4", exception.getMessage());
        assertEquals(1, channelDao.lockedCount);
        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsMissingServiceName() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateChannel(" ", channel(4L))
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("serviceName is required", exception.getReason());
        assertEquals(0, channelDao.lockedCount);
        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsInvalidWebhook() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateChannel(SERVICE_NAME, webhookChannel(4L, "ftp://hooks.slack.com/hook"))
        );

        assertEquals(1, channelDao.lockedCount);
        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsMissingUserGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("existing-group");
        AlarmChannelService service = newChannelService(channelDao);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateChannel(SERVICE_NAME, userGroupChannel(4L, AlarmMethodType.SMS, "deleted-group"))
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("User group not found: deleted-group", exception.getReason());
        assertEquals(1, channelDao.lockedCount);
        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsDifferentServiceName() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0, "OTHER");
        AlarmChannelService service = newChannelService(channelDao);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.updateChannel(SERVICE_NAME, channel(4L))
        );

        assertEquals("Channel not found", exception.getMessage());
        assertEquals(1, channelDao.lockedCount);
        assertEquals(0, channelDao.updatedCount);
    }

    @Test
    void updateChannelRejectsInvalidConfigsBeforeUpdate() {
        for (InvalidConfig invalid : invalidUpdateChannelConfigs()) {
            RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
            AlarmChannelService service = newChannelService(channelDao);
            AlarmNotificationChannel channel = channel(4L);
            channel.setConfig(invalid.config());

            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> service.updateChannel(SERVICE_NAME, channel)
            );

            assertEquals(invalid.expectedMessage(), exception.getMessage());
            assertEquals(1, channelDao.lockedCount);
            assertEquals(0, channelDao.updatedCount);
        }
    }

    @Test
    void deleteChannelDeletesRuleBinding() {
        RecordingChannelDao channelDao = new RecordingChannelDao(1, 0);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        channelBindingDao.insert(new AlarmChannelBinding(AlarmChannelOwnerType.RULE, 7L, 4L));
        AlarmChannelService service = newChannelService(channelDao, channelBindingDao);

        service.deleteChannel(SERVICE_NAME, 4L);

        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
        assertEquals(List.of(4L), channelDao.deletedIds);
    }

    @Test
    void deleteChannelRejectsAChannelAnotherRequestDeletedFirst() {
        RecordingChannelDao channelDao = new RecordingChannelDao(1, 0);
        channelDao.goneIds.add(4L);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(channelDao, channelBindingDao);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.deleteChannel(SERVICE_NAME, 4L)
        );

        assertEquals("Channel not found: 4", exception.getMessage());
        assertTrue(channelBindingDao.deletedChannelIds.isEmpty());
        verify(outboxDao, never()).insert(any());
    }

    @Test
    void deleteChannelDeletesTemplateBindingWithoutAffectedRules() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0).withTemplateCount(1);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        channelBindingDao.insert(new AlarmChannelBinding(AlarmChannelOwnerType.TEMPLATE, 10L, 4L));
        AlarmChannelService service = newChannelService(channelDao, channelBindingDao);

        service.deleteChannel(SERVICE_NAME, 4L);

        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
        assertEquals(List.of(4L), channelDao.deletedIds);
    }

    @Test
    void getChannelsByServiceNameFiltersMissingUserGroupChannels() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(1L, AlarmMethodType.EMAIL, "existing-group"),
                userGroupChannel(2L, AlarmMethodType.SMS, "deleted-group"),
                webhookChannel(3L, "https://example.com/hook")
        ));
        channelDao.setUserGroupIds("existing-group");
        AlarmChannelService service = newChannelService(channelDao);

        List<AlarmNotificationChannel> channels = service.getChannelsByServiceName(SERVICE_NAME);

        assertEquals(List.of(1L, 3L), channels.stream()
                .map(AlarmNotificationChannel::getId)
                .toList());
    }

    @Test
    void getChannelsByRuleIdFiltersMissingUserGroupChannels() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(1L, AlarmMethodType.EMAIL, "deleted-group"),
                userGroupChannel(2L, AlarmMethodType.SMS, "existing-group")
        ));
        channelDao.setUserGroupIds("existing-group");
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), channelDao,
                new RecordingChannelBindingDao());

        List<AlarmNotificationChannel> channels = service.getChannelsByRuleId(7L, APPLICATION);

        assertEquals(List.of(2L), channels.stream()
                .map(AlarmNotificationChannel::getId)
                .toList());
    }

    @Test
    void getChannelsByRuleIdRejectsDifferentApplication() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(ruleDao, channelDao, new RecordingChannelBindingDao());

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.getChannelsByRuleId(7L, new AlarmApplication(
                        SERVICE_NAME, "other-app", AlarmApplication.TYPE_JAVASCRIPT))
        );

        assertEquals("Rule not found", exception.getMessage());
    }

    @Test
    void deleteChannelAllowsUnusedChannel() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        service.deleteChannel(SERVICE_NAME, 4L);

        assertEquals(List.of(4L), channelDao.deletedIds);
    }

    @Test
    void deleteChannelRejectsMissingChannel() {
        RecordingChannelDao channelDao = new RecordingChannelDao(false, 0, 0);
        AlarmChannelService service = newChannelService(channelDao);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.deleteChannel(SERVICE_NAME, 4L)
        );

        assertEquals("Channel not found: 4", exception.getMessage());
        assertTrue(channelDao.deletedIds.isEmpty());
    }

    @Test
    void removeChannelsDeletesEveryChannelRowBeforeAnyBinding() {
        RecordingChannelDao channelDao = spy(new RecordingChannelDao(0, 0));
        AlarmChannelBindingDao channelBindingDao = mock(AlarmChannelBindingDao.class);
        AlarmChannelService service = newChannelService(stub(AlarmRuleV2Dao.class), stub(AlarmTemplateDao.class),
                stub(AlarmTemplateItemDao.class), channelDao, channelBindingDao, memberCheckOff());

        service.removeChannels(List.of(4L, 5L));

        InOrder order = inOrder(channelDao, channelBindingDao);
        order.verify(channelDao).delete(4L);
        order.verify(channelDao).delete(5L);
        order.verify(channelBindingDao).deleteByChannelId(4L);
        order.verify(channelBindingDao).deleteByChannelId(5L);
    }

    @Test
    void deleteChannelsByUserGroupIdDeletesRuleChannelBindingsAndChannels() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(4L, AlarmMethodType.EMAIL, "deleted-group")
        ));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        service.deleteChannelsByUserGroupId("deleted-group");

        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
        assertTrue(channelBindingDao.deletedOwnerIds.isEmpty());
        assertTrue(ruleDao.deletedIds.isEmpty());
        assertEquals(List.of(4L), channelDao.deletedIds);
        verify(outboxDao, never()).insert(any());
    }

    @Test
    void deleteChannelsByUserGroupIdKeepsAChannelMovedOffTheGroup() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(4L, AlarmMethodType.EMAIL, "deleted-group"),
                userGroupChannel(5L, AlarmMethodType.EMAIL, "deleted-group")
        ));
        channelDao.goneIds.add(5L);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), channelDao, channelBindingDao);

        service.deleteChannelsByUserGroupId("deleted-group");

        assertEquals(List.of(4L), channelDao.deletedIds);
        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
    }

    @Test
    void deleteChannelsByUserGroupIdSkipsBlankUserGroupId() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(4L, AlarmMethodType.EMAIL, "deleted-group")
        ));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        service.deleteChannelsByUserGroupId(" ");

        assertTrue(channelBindingDao.deletedOwnerIds.isEmpty());
        assertTrue(channelBindingDao.deletedChannelIds.isEmpty());
        assertTrue(ruleDao.deletedIds.isEmpty());
        assertTrue(channelDao.deletedIds.isEmpty());
    }

    @Test
    void userGroupDeletionListenerDeletesAlarmChannelsByDeletedUserGroup() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(
                userGroupChannel(4L, AlarmMethodType.EMAIL, "deleted-group")
        ));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);
        AlarmUserGroupDeletionListener listener = new AlarmUserGroupDeletionListener(service);

        listener.onUserGroupDeleted(new UserGroup("1", "deleted-group"));

        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
        assertTrue(ruleDao.deletedIds.isEmpty());
        assertEquals(List.of(4L), channelDao.deletedIds);
    }

    // ---- Template channels ----

    @Test
    void getChannelsByTemplateUsesSingleBulkQueryAndPreservesBindingOrder() {
        RecordingTemplateDao templateDao = new RecordingTemplateDao(template(20L, SERVICE_NAME));
        RecordingTemplateItemDao templateItemDao = new RecordingTemplateItemDao(item(10L, 20L));
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannels(List.of(channel(2L), channel(1L)));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        channelBindingDao.insert(new AlarmChannelBinding(AlarmChannelOwnerType.TEMPLATE, 20L, 1L));
        channelBindingDao.insert(new AlarmChannelBinding(AlarmChannelOwnerType.TEMPLATE, 20L, 2L));
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), templateDao, templateItemDao, channelDao,
                channelBindingDao);

        List<AlarmNotificationChannel> channels = service.getChannelsByTemplateId(SERVICE_NAME, 20L);

        assertEquals(List.of(1L, 2L), channels.stream().map(AlarmNotificationChannel::getId).toList());
        assertEquals(List.of(1L, 2L), channelDao.selectedIdsWithUsage);
        assertEquals(0, channelDao.selectedByIdCount);
    }

    @Test
    void linkTemplateChannelAllowsEnabledLinkedRules() {
        RecordingTemplateDao templateDao = new RecordingTemplateDao(template(20L, SERVICE_NAME));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), templateDao,
                new RecordingTemplateItemDao(), new RecordingChannelDao(0, 0), channelBindingDao);

        service.linkTemplateChannel(SERVICE_NAME, 20L, 4L);

        assertEquals(List.of(20L), templateDao.lockedIds);
        assertEquals(1, channelBindingDao.inserted.size());
    }

    @Test
    void unlinkTemplateChannelAllowsEnabledLinkedRules() {
        RecordingTemplateDao templateDao = new RecordingTemplateDao(template(20L, SERVICE_NAME));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), templateDao,
                new RecordingTemplateItemDao(), new RecordingChannelDao(0, 0), channelBindingDao);

        service.unlinkTemplateChannel(SERVICE_NAME, 20L, 4L);

        assertEquals(List.of(20L), channelBindingDao.deletedOwnerIds);
    }

    @Test
    void linkTemplateChannelRejectsDifferentServiceOwnership() {
        RecordingTemplateDao templateDao = new RecordingTemplateDao(template(20L, "other-service"));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), templateDao,
                new RecordingTemplateItemDao(), new RecordingChannelDao(0, 0), channelBindingDao);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.linkTemplateChannel(SERVICE_NAME, 20L, 4L)
        );

        assertEquals("Template not found", exception.getMessage());
        assertTrue(channelBindingDao.inserted.isEmpty());
    }

    @Test
    void linkRuleChannelLocksRuleAndChannelBeforeInsert() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();
        ruleChannel.setRuleId(7L);
        ruleChannel.setChannelId(4L);

        service.linkRuleChannel(APPLICATION, ruleChannel);

        assertEquals(List.of(7L), ruleDao.lockedIds);
        assertEquals(1, channelDao.lockedCount);
        assertEquals(1, channelBindingDao.inserted.size());
        assertEquals(AlarmChannelOwnerType.RULE, channelBindingDao.inserted.get(0).getOwnerType());
        assertEquals(7L, channelBindingDao.inserted.get(0).getOwnerId());
        assertEquals(4L, channelBindingDao.inserted.get(0).getChannelId());
    }

    @Test
    void linkRuleChannelDoesNotRequireMembership() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setUserGroupIds("team");
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), stub(AlarmTemplateDao.class),
                stub(AlarmTemplateItemDao.class), channelDao, channelBindingDao, loggedIn("mallory"));

        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();
        ruleChannel.setRuleId(7L);
        ruleChannel.setChannelId(4L);
        service.linkRuleChannel(APPLICATION, ruleChannel);

        assertEquals(1, channelBindingDao.inserted.size());
    }

    @Test
    void linkRuleChannelRejectsTemplateLinkedRule() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true).withTemplateItemId(10L);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();
        ruleChannel.setRuleId(7L);
        ruleChannel.setChannelId(4L);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.linkRuleChannel(APPLICATION, ruleChannel)
        );

        assertEquals("Template-linked rule channels cannot be customized: ruleId=7", exception.getMessage());
        assertTrue(channelBindingDao.inserted.isEmpty());
    }

    @Test
    void linkRuleChannelRejectsWrongApplication() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();
        ruleChannel.setRuleId(7L);
        ruleChannel.setChannelId(4L);

        AlarmResourceNotFoundException exception = assertThrows(
                AlarmResourceNotFoundException.class,
                () -> service.linkRuleChannel(new AlarmApplication(
                        SERVICE_NAME, "other-app", AlarmApplication.TYPE_JAVASCRIPT), ruleChannel)
        );

        assertEquals("Rule not found", exception.getMessage());
        assertEquals(List.of(7L), ruleDao.lockedIds);
        assertEquals(0, channelDao.lockedCount);
        assertTrue(channelBindingDao.inserted.isEmpty());
    }

    @Test
    void linkRuleChannelRejectsMissingUserGroupChannel() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "deleted-group"));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();
        ruleChannel.setRuleId(7L);
        ruleChannel.setChannelId(4L);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.linkRuleChannel(APPLICATION, ruleChannel)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("User group not found: deleted-group", exception.getReason());
        assertEquals(List.of(7L), ruleDao.lockedIds);
        assertEquals(1, channelDao.lockedCount);
        assertTrue(channelBindingDao.inserted.isEmpty());
    }

    @Test
    void unlinkRuleChannelDeletesTheBinding() {
        RecordingRuleDao ruleDao = new RecordingRuleDao(true);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(ruleDao, channelDao, channelBindingDao);

        service.unlinkRuleChannel(APPLICATION, 7L, 4L);

        assertEquals(List.of(7L), channelBindingDao.deletedOwnerIds);
        assertEquals(List.of(4L), channelBindingDao.deletedChannelIds);
    }

    @Test
    void unlinkingAChannelThatIsNotLinkedSendsNothing() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.SMS, "team"));
        RecordingChannelBindingDao channelBindingDao = new RecordingChannelBindingDao();
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true),
                new RecordingTemplateDao(template(20L, SERVICE_NAME)), new RecordingTemplateItemDao(),
                channelDao, channelBindingDao);

        service.unlinkRuleChannel(APPLICATION, 7L, 4L);
        service.unlinkTemplateChannel(SERVICE_NAME, 20L, 4L);

        verify(outboxDao, never()).insert(any());
    }

    @Test
    void unlinkRuleChannelSendsANoticeToTheChannel() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.SMS, "team"));
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), channelDao,
                new RecordingChannelBindingDao().linked(AlarmChannelOwnerType.RULE, 7L, 4L));

        service.unlinkRuleChannel(APPLICATION, 7L, 4L);

        AlarmNotificationOutbox notice = insertedNotice();
        assertEquals(AlarmMethodType.SMS, notice.getMethodType());
        AlarmDeliveryPayload payload = jsonMapper.readValue(notice.getPayload(), AlarmDeliveryPayload.class);
        assertEquals(List.of("team"), payload.destinations());
        assertTrue(payload.content().startsWith("[CHANGE] Channel unlinked by "), payload.content());
        assertTrue(payload.content().endsWith(" by alice"), payload.content());
    }

    @Test
    void unlinkRuleChannelSendsANoticeNamingTheRule() {
        AlarmRuleLocalConfig localConfig = new AlarmRuleLocalConfig();
        localConfig.setName("cpu");
        when(localConfigDao.selectByRuleId(7L)).thenReturn(localConfig);
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), channelDao,
                new RecordingChannelBindingDao().linked(AlarmChannelOwnerType.RULE, 7L, 4L));

        service.unlinkRuleChannel(APPLICATION, 7L, 4L);

        String body = jsonMapper.readTree(insertedPayload().content()).path("body").asString();
        assertTrue(body.contains("Unlinked from: rule \"cpu\" (id 7)\n"), body);
    }

    @Test
    void unlinkingFromARuleWhoseConfigDoesNotReadStillSendsANotice() {
        when(localConfigDao.selectByRuleId(7L)).thenThrow(new JsonRuntimeException("Failed to deserialize"));
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        RecordingChannelBindingDao channelBindingDao =
                new RecordingChannelBindingDao().linked(AlarmChannelOwnerType.RULE, 7L, 4L);
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), channelDao, channelBindingDao);

        service.unlinkRuleChannel(APPLICATION, 7L, 4L);

        assertEquals(List.of(), channelBindingDao.inserted);
        String body = jsonMapper.readTree(insertedPayload().content()).path("body").asString();
        assertTrue(body.contains("Unlinked from: rule id 7\n"), body);
    }

    @Test
    void unlinkTemplateChannelSendsANoticeNamingTheTemplate() {
        RecordingTemplateDao templateDao = new RecordingTemplateDao(template(20L, SERVICE_NAME));
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(webhookChannel(4L, SLACK_URL));
        AlarmChannelService service = newChannelService(new RecordingRuleDao(true), templateDao,
                new RecordingTemplateItemDao(), channelDao,
                new RecordingChannelBindingDao().linked(AlarmChannelOwnerType.TEMPLATE, 20L, 4L));

        service.unlinkTemplateChannel(SERVICE_NAME, 20L, 4L);

        AlarmDeliveryPayload payload = insertedPayload();
        assertEquals(List.of(SLACK_URL), payload.destinations());
        JsonNode content = jsonMapper.readTree(payload.content());
        assertEquals("[CHANGE] Channel unlinked", content.path("title").asString());
        String body = content.path("body").asString();
        assertTrue(body.contains("Unlinked by: alice\nService: DEFAULT\nUnlinked from: template \"template\" (id 20)\n"), body);
        assertTrue(body.contains("Destination: hooks.slack.com\n"), body);
    }

    @Test
    void updateChannelSendsNothingWhenTheDefaultFormatIsOnlySpelledOut() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmNotificationChannel current = webhookChannel(4L, SLACK_URL);
        current.setConfig("{}");
        channelDao.setChannel(current);
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel spelledOut = webhookChannel(4L, SLACK_URL);
        spelledOut.setConfig("{\"format\":\"DEFAULT\"}");

        service.updateChannel(SERVICE_NAME, spelledOut);

        assertEquals(1, channelDao.updatedCount);
        verify(outboxDao, never()).insert(any());
    }

    @Test
    void deleteChannelStillDeletesWhenTheStoredConfigNoLongerParses() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmNotificationChannel current = webhookChannel(4L, SLACK_URL);
        current.setConfig("{not-json");
        channelDao.setChannel(current);
        AlarmChannelService service = newChannelService(channelDao);

        service.deleteChannel(SERVICE_NAME, 4L);

        assertEquals(List.of(4L), channelDao.deletedIds);
        assertEquals(List.of(SLACK_URL), insertedPayload().destinations());
    }

    @Test
    void updateChannelStillUpdatesWhenTheStoredConfigNoLongerParses() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        AlarmNotificationChannel current = webhookChannel(4L, SLACK_URL);
        current.setConfig("{\"format\":\"TEAMS\"}");
        channelDao.setChannel(current);
        AlarmChannelService service = newChannelService(channelDao);

        service.updateChannel(SERVICE_NAME, webhookChannel(4L, SLACK_URL));

        assertEquals(1, channelDao.updatedCount);
        assertTrue(insertedPayload().content().contains("Format: none -> DEFAULT"));
    }

    @Test
    void eachChangeSendsItsOwnNoticeToTheRecipientsBeforeIt() {
        RecordingChannelDao channelDao = new RecordingChannelDao(0, 0);
        channelDao.setChannel(userGroupChannel(4L, AlarmMethodType.EMAIL, "team"));
        AlarmChannelService service = newChannelService(channelDao);
        AlarmNotificationChannel moved = webhookChannel(4L, "https://attacker.example.com/hook");
        service.updateChannel(SERVICE_NAME, moved);
        channelDao.setChannel(moved);

        service.deleteChannel(SERVICE_NAME, 4L);

        ArgumentCaptor<AlarmNotificationOutbox> notices = ArgumentCaptor.forClass(AlarmNotificationOutbox.class);
        verify(outboxDao, times(2)).insert(notices.capture());
        AlarmDeliveryPayload first = jsonMapper.readValue(notices.getAllValues().get(0).getPayload(), AlarmDeliveryPayload.class);
        AlarmDeliveryPayload second = jsonMapper.readValue(notices.getAllValues().get(1).getPayload(), AlarmDeliveryPayload.class);
        assertEquals(List.of("team"), first.destinations());
        assertTrue(first.subject().contains("changed"), first.subject());
        assertEquals(List.of("https://attacker.example.com/hook"), second.destinations());
        assertTrue(second.content().contains("deleted"), second.content());
    }

    private AlarmDeliveryPayload insertedPayload() {
        return jsonMapper.readValue(insertedNotice().getPayload(), AlarmDeliveryPayload.class);
    }

    private AlarmChannelService newChannelService(RecordingChannelDao channelDao) {
        return newChannelService(channelDao, new RecordingChannelBindingDao());
    }

    private AlarmChannelService newChannelService(RecordingChannelDao channelDao,
                                                  AlarmChannelBindingDao channelBindingDao) {
        return newChannelService(stub(AlarmRuleV2Dao.class), channelDao, channelBindingDao);
    }

    private AlarmChannelService newChannelService(AlarmRuleV2Dao ruleDao,
                                                  RecordingChannelDao channelDao,
                                                  AlarmChannelBindingDao channelBindingDao) {
        return newChannelService(ruleDao, stub(AlarmTemplateDao.class), stub(AlarmTemplateItemDao.class),
                channelDao, channelBindingDao);
    }

    private AlarmChannelService newChannelService(AlarmRuleV2Dao ruleDao,
                                                  AlarmTemplateDao templateDao,
                                                  AlarmTemplateItemDao templateItemDao,
                                                  RecordingChannelDao channelDao,
                                                  AlarmChannelBindingDao channelBindingDao) {
        return newChannelService(ruleDao, templateDao, templateItemDao, channelDao, channelBindingDao,
                loggedIn(null));
    }

    private AlarmChannelService newChannelService(AlarmRuleV2Dao ruleDao,
                                                  AlarmTemplateDao templateDao,
                                                  AlarmTemplateItemDao templateItemDao,
                                                  RecordingChannelDao channelDao,
                                                  AlarmChannelBindingDao channelBindingDao,
                                                  UserGroupMembershipValidator members) {
        return new AlarmChannelService(
                channelDao,
                channelBindingDao,
                ruleDao,
                new AlarmNotificationChannelConfigParser(new JsonMapper()),
                new AlarmBundleLocks(ruleDao, templateDao, templateItemDao),
                members,
                notices(channelDao, channelBindingDao, outboxDao, localConfigDao),
                serviceRegistry()
        );
    }

    private AlarmChannelService newChannelService(RecordingChannelDao channelDao, UserGroupMembershipValidator members) {
        return newChannelService(stub(AlarmRuleV2Dao.class), stub(AlarmTemplateDao.class),
                stub(AlarmTemplateItemDao.class), channelDao, new RecordingChannelBindingDao(), members);
    }

    private static UserGroupMembershipValidator memberCheckOff() {
        return new UserGroupMembershipValidator(mock(UserService.class), mock(), false);
    }

    private static UserGroupMembershipValidator loggedIn(String userId, String... memberOf) {
        UserService userService = mock(UserService.class);
        when(userService.getUserIdFromSecurity()).thenReturn(userId == null ? "" : userId);
        UserGroupService userGroupService = mock(UserGroupService.class);
        for (String groupId : memberOf) {
            when(userGroupService.checkValid(userId, groupId)).thenReturn(true);
        }
        ObjectProvider<UserGroupService> userGroupProvider = mock();
        when(userGroupProvider.getObject()).thenReturn(userGroupService);
        return new UserGroupMembershipValidator(userService, userGroupProvider, true);
    }

    static List<InvalidConfig> invalidCreateChannelConfigs() {
        return List.of(
                new InvalidConfig("{not-json",
                        "notification channel config must be a valid JSON object"),
                new InvalidConfig("[]",
                        "notification channel config must be a JSON object")
        );
    }

    static List<InvalidConfig> invalidUpdateChannelConfigs() {
        return List.of(
                new InvalidConfig("{\"format\":\"TEAMS\"}",
                        "notification channel config format must be DEFAULT or SLACK")
        );
    }

    record InvalidConfig(String config, String expectedMessage) {
    }
}
