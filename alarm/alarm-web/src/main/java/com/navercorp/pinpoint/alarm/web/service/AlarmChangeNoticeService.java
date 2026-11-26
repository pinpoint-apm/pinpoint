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

import com.navercorp.pinpoint.alarm.dao.AlarmChannelBindingDao;
import com.navercorp.pinpoint.alarm.dao.AlarmNotificationChannelDao;
import com.navercorp.pinpoint.alarm.dao.AlarmNotificationOutboxDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleLocalConfigDao;
import com.navercorp.pinpoint.alarm.sender.AlarmChangeNotice;
import com.navercorp.pinpoint.alarm.sender.AlarmDeliveryPayload;
import com.navercorp.pinpoint.alarm.sender.AlarmNotificationChannelConfig;
import com.navercorp.pinpoint.alarm.sender.AlarmNotificationChannelConfigParser;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelBinding;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelOwnerType;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationOutbox;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleLocalConfig;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplate;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplateItem;
import com.navercorp.pinpoint.common.server.util.json.JsonRuntimeException;
import com.navercorp.pinpoint.user.service.UserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Puts a notice in the outbox for each channel that stops getting alarms, or gets other ones,
 * because of a change. It is sent in the transaction of the change.
 * <p>
 * The delete of an application, a service or a user group sends no notice. It can remove many
 * rules at once, and a notice for each would flood the recipients.
 */
@Service
class AlarmChangeNoticeService {

    private static final Logger logger = LogManager.getLogger(AlarmChangeNoticeService.class);

    private final AlarmNotificationChannelDao channelDao;
    private final AlarmChannelBindingDao channelBindingDao;
    private final AlarmNotificationChannelConfigParser channelConfigParser;
    private final AlarmNotificationOutboxDao outboxDao;
    private final AlarmRuleLocalConfigDao localConfigDao;
    private final UserService userService;
    private final JsonMapper jsonMapper;
    private final ObjectWriter payloadWriter;

    AlarmChangeNoticeService(AlarmNotificationChannelDao channelDao,
                             AlarmChannelBindingDao channelBindingDao,
                             AlarmNotificationChannelConfigParser channelConfigParser,
                             AlarmNotificationOutboxDao outboxDao,
                             AlarmRuleLocalConfigDao localConfigDao,
                             UserService userService,
                             JsonMapper jsonMapper) {
        this.channelDao = Objects.requireNonNull(channelDao, "channelDao");
        this.channelBindingDao = Objects.requireNonNull(channelBindingDao, "channelBindingDao");
        this.channelConfigParser = Objects.requireNonNull(channelConfigParser, "channelConfigParser");
        this.outboxDao = Objects.requireNonNull(outboxDao, "outboxDao");
        this.localConfigDao = Objects.requireNonNull(localConfigDao, "localConfigDao");
        this.userService = Objects.requireNonNull(userService, "userService");
        this.jsonMapper = Objects.requireNonNull(jsonMapper, "jsonMapper");
        this.payloadWriter = jsonMapper.writerFor(AlarmDeliveryPayload.class);
    }

    /**
     * The channels the rule sends to now: its own, or those of its template.
     */
    List<AlarmNotificationChannel> recipientsOfRule(Long ruleId) {
        return channelDao.selectByRuleId(ruleId);
    }

    List<AlarmNotificationChannel> recipientsOfTemplate(Long templateId) {
        List<Long> channelIds = channelBindingDao.selectByOwner(AlarmChannelOwnerType.TEMPLATE, templateId).stream()
                .map(AlarmChannelBinding::getChannelId)
                .toList();
        return channelIds.isEmpty() ? List.of() : channelDao.selectByIds(channelIds);
    }

    /**
     * The name of a standalone rule. The rule row does not hold it.
     * Null when its stored config does not read, so a notice still goes out with the id.
     */
    private String ruleName(Long ruleId) {
        try {
            AlarmRuleLocalConfig config = localConfigDao.selectByRuleId(ruleId);
            return config == null ? null : config.getName();
        } catch (JsonRuntimeException e) {
            logger.warn("Stored config of rule {} does not read; the notice names it by id", ruleId, e);
            return null;
        }
    }

    void send(List<AlarmNotificationChannel> recipients,
              AlarmChangeNotice.Subject subject,
              List<String> scope,
              String name,
              String action,
              List<AlarmChangeNotice.Fact> facts,
              List<AlarmChangeNotice.Change> changes) {
        String changedBy = changedBy();
        for (AlarmNotificationChannel recipient : recipients) {
            enqueue(recipient, AlarmChangeNotice.of(subject, scope, name, action, facts, changes,
                    recipient, storedConfig(recipient), changedBy));
        }
    }

    /**
     * Only when what the channel sends, or where, changes.
     */
    void notifyChannelUpdated(AlarmNotificationChannel before,
                              AlarmNotificationChannel after,
                              AlarmNotificationChannelConfig afterConfig) {
        AlarmNotificationChannelConfig beforeConfig = storedConfig(before);
        if (before.getMethodType() == after.getMethodType()
                && Objects.equals(before.getDestination(), after.getDestination())
                && beforeConfig.equals(afterConfig)) {
            return;
        }
        enqueue(before, AlarmChangeNotice.updated(before, beforeConfig, after, afterConfig, changedBy()));
    }

    void notifyChannelDeleted(AlarmNotificationChannel before) {
        enqueue(before, AlarmChangeNotice.deleted(before, storedConfig(before), changedBy()));
    }

    void notifyChannelUnlinkedFromRule(AlarmNotificationChannel channel, Long ruleId) {
        notifyChannelUnlinked(channel, "rule " + nameOrId(ruleName(ruleId), ruleId));
    }

    void notifyChannelUnlinkedFromTemplate(AlarmNotificationChannel channel, AlarmTemplate template) {
        notifyChannelUnlinked(channel, "template " + nameOrId(template.getName(), template.getId()));
    }

    private void notifyChannelUnlinked(AlarmNotificationChannel channel, String unlinkedFrom) {
        enqueue(channel, AlarmChangeNotice.unlinked(channel, storedConfig(channel), unlinkedFrom, changedBy()));
    }

    /**
     * Goes to what the channel was, so the recipients who lose its alarms are the ones told.
     */
    private void enqueue(AlarmNotificationChannel before, AlarmDeliveryPayload payload) {
        outboxDao.insert(AlarmNotificationOutbox.channelNotice(before.getId(), before.getMethodType(),
                payloadWriter.writeValueAsString(payload), LocalDateTime.now(ZoneOffset.UTC)));
    }

    private String changedBy() {
        return userService.getUserIdFromSecurity();
    }

    /**
     * A stored config that no longer parses must not block deleting or fixing the channel.
     */
    private AlarmNotificationChannelConfig storedConfig(AlarmNotificationChannel channel) {
        try {
            return channelConfigParser.parse(channel.getMethodType(), channel.getConfig());
        } catch (IllegalArgumentException e) {
            return AlarmNotificationChannelConfig.empty();
        }
    }

    /**
     * What changed in when the rule fires and where it sends. Name, description and severity
     * do not count.
     */
    List<AlarmChangeNotice.Change> firingChanges(AlarmRuleV2 before, AlarmRuleV2 after) {
        List<AlarmChangeNotice.Change> changes = new ArrayList<>();
        if (!Objects.equals(before.getTemplateItemId(), after.getTemplateItemId())) {
            changes.add(AlarmChangeNotice.Change.of("Template item", templateItem(before), templateItem(after)));
        }
        changes.addAll(firingChanges(
                new Firing(before.getDataSource(), before.getCheckIntervalSec(), before.getActionIntervalSec(),
                        before.getConditions(), before.getFilters()),
                new Firing(after.getDataSource(), after.getCheckIntervalSec(), after.getActionIntervalSec(),
                        after.getConditions(), after.getFilters())));
        return changes;
    }

    List<AlarmChangeNotice.Change> firingChanges(AlarmTemplateItem before, AlarmTemplateItem after) {
        return firingChanges(
                new Firing(before.getDataSource(), before.getCheckIntervalSec(), before.getActionIntervalSec(),
                        before.getConditions(), before.getFilters()),
                new Firing(after.getDataSource(), after.getCheckIntervalSec(), after.getActionIntervalSec(),
                        after.getConditions(), after.getFilters()));
    }

    private record Firing(String dataSource, Integer checkIntervalSec, Integer actionIntervalSec,
                          AlarmCondition conditions, List<AlarmFilter> filters) {
    }

    private List<AlarmChangeNotice.Change> firingChanges(Firing before, Firing after) {
        List<AlarmChangeNotice.Change> changes = new ArrayList<>();
        if (!Objects.equals(before.dataSource(), after.dataSource())) {
            changes.add(AlarmChangeNotice.Change.of("Data source", before.dataSource(), after.dataSource()));
        }
        if (!Objects.equals(before.checkIntervalSec(), after.checkIntervalSec())) {
            changes.add(AlarmChangeNotice.Change.of("Check interval",
                    before.checkIntervalSec() + "s", after.checkIntervalSec() + "s"));
        }
        if (!Objects.equals(before.actionIntervalSec(), after.actionIntervalSec())) {
            changes.add(AlarmChangeNotice.Change.of("Action interval",
                    before.actionIntervalSec() + "s", after.actionIntervalSec() + "s"));
        }
        // Neither class has equals; the JSON form is what is stored and evaluated.
        if (!Objects.equals(jsonMapper.valueToTree(before.conditions()), jsonMapper.valueToTree(after.conditions()))) {
            changes.add(AlarmChangeNotice.Change.changed("Conditions"));
        }
        if (!Objects.equals(jsonMapper.valueToTree(Objects.requireNonNullElse(before.filters(), List.of())),
                jsonMapper.valueToTree(Objects.requireNonNullElse(after.filters(), List.of())))) {
            changes.add(AlarmChangeNotice.Change.changed("Filters"));
        }
        return changes;
    }

    private static String templateItem(AlarmRuleV2 rule) {
        return rule.getTemplateItemId() == null ? "none" : nameOrId(rule.getTemplateItemName(), rule.getTemplateItemId());
    }

    static String nameElseId(String name, Long id) {
        return StringUtils.hasText(name) ? name : "id " + id;
    }

    static String nameOrId(String name, Long id) {
        return StringUtils.hasText(name) ? "\"" + name + "\" (id " + id + ")" : "id " + id;
    }
}
