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
import com.navercorp.pinpoint.alarm.dao.AlarmRuleV2Dao;
import com.navercorp.pinpoint.alarm.sender.AlarmNotificationChannelConfig;
import com.navercorp.pinpoint.alarm.sender.AlarmNotificationChannelConfigParser;
import com.navercorp.pinpoint.alarm.sender.WebhookAlarmSender;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelBinding;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelOwnerType;
import com.navercorp.pinpoint.alarm.vo.AlarmMethodType;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplate;
import com.navercorp.pinpoint.common.server.webhook.WebhookUrlMask;
import com.navercorp.pinpoint.service.service.ServiceRegistryService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Notification channels and what they are attached to.
 * <p>
 * A channel is a service-wide resource; what varies is the owner it binds to — a
 * standalone rule, or a bundle header that lends the channel to every rule stamped from
 * it. Both bindings live here because the checks they share (the channel belongs to this
 * service, its destination still resolves) are the same on either side.
 */
@Service
public class AlarmChannelService {

    private final AlarmNotificationChannelDao channelDao;
    private final AlarmChannelBindingDao channelBindingDao;
    private final AlarmRuleV2Dao ruleDao;
    private final AlarmNotificationChannelConfigParser channelConfigParser;
    private final AlarmBundleLocks locks;
    private final UserGroupMembershipValidator membershipValidator;
    private final AlarmChangeNoticeService notices;
    private final ServiceRegistryService serviceRegistryService;

    public AlarmChannelService(AlarmNotificationChannelDao channelDao,
                               AlarmChannelBindingDao channelBindingDao,
                               AlarmRuleV2Dao ruleDao,
                               AlarmNotificationChannelConfigParser channelConfigParser,
                               AlarmBundleLocks locks,
                               UserGroupMembershipValidator membershipValidator,
                               AlarmChangeNoticeService notices,
                               ServiceRegistryService serviceRegistryService) {
        this.channelDao = Objects.requireNonNull(channelDao, "channelDao");
        this.channelBindingDao = Objects.requireNonNull(channelBindingDao, "channelBindingDao");
        this.ruleDao = Objects.requireNonNull(ruleDao, "ruleDao");
        this.channelConfigParser = Objects.requireNonNull(channelConfigParser, "channelConfigParser");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.membershipValidator = Objects.requireNonNull(membershipValidator, "membershipValidator");
        this.notices = Objects.requireNonNull(notices, "notices");
        this.serviceRegistryService = Objects.requireNonNull(serviceRegistryService, "serviceRegistryService");
    }

    // ---- Channel CRUD ----

    public List<AlarmNotificationChannel> getChannelsByServiceName(String serviceName) {
        AlarmOwnerships.verifyServiceName(serviceName);
        return channelDao.selectByServiceName(serviceName);
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public AlarmNotificationChannel createChannel(AlarmNotificationChannel channel) {
        AlarmOwnerships.verifyServiceName(channel.getServiceName());
        validateChannelDestination(channel);
        validateChannelMembership(channel);
        parseConfig(channel);
        serviceRegistryService.requireService(channel.getServiceName());
        channelDao.insert(channel);
        return channel;
    }

    public AlarmNotificationChannel getChannel(String serviceName, Long id) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmNotificationChannel channel = AlarmOwnerships.requireChannel(channelDao.selectById(id), id);
        AlarmOwnerships.verifyChannel(channel, serviceName);
        return channel;
    }

    public List<AlarmNotificationChannel> getChannelsByRuleId(Long ruleId, AlarmApplication application) {
        AlarmRuleV2 rule = AlarmOwnerships.requireRule(ruleDao.selectRuleById(ruleId), ruleId);
        AlarmOwnerships.verifyRule(rule, application);
        return channelDao.selectByRuleId(ruleId);
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void updateChannel(String serviceName, AlarmNotificationChannel channel) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmNotificationChannel currentChannel = getChannelForUpdate(channel.getId());
        AlarmOwnerships.verifyChannel(currentChannel, serviceName);
        channel.setServiceName(serviceName);
        keepStoredWebhookUrl(channel, currentChannel);
        validateChannelDestination(channel);
        if (channel.getMethodType() != currentChannel.getMethodType()
                || !Objects.equals(channel.getDestination(), currentChannel.getDestination())) {
            validateChannelMembership(channel);
        }
        AlarmNotificationChannelConfig config = parseConfig(channel);
        channelDao.update(channel);
        notices.notifyChannelUpdated(currentChannel, channel, config);
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void deleteChannel(String serviceName, Long id) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmNotificationChannel currentChannel = AlarmOwnerships.requireChannel(channelDao.selectById(id), id);
        AlarmOwnerships.verifyChannel(currentChannel, serviceName);
        if (channelDao.delete(id) == 0) {
            throw new AlarmResourceNotFoundException("Channel not found: " + id);
        }
        channelBindingDao.deleteByChannelId(id);
        notices.notifyChannelDeleted(currentChannel);
    }

    // User group deletion listeners run after commit, so alarm cleanup needs its own transaction.
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void deleteChannelsByUserGroupId(String userGroupId) {
        if (!StringUtils.hasText(userGroupId)) {
            return;
        }
        // The read takes no lock, so the delete re-checks the destination.
        List<Long> deletedIds = new ArrayList<>();
        for (AlarmNotificationChannel channel : channelDao.selectByUserGroupDestination(userGroupId)) {
            if (channelDao.deleteUserGroupChannel(channel.getId(), userGroupId) > 0) {
                deletedIds.add(channel.getId());
            }
        }
        deletedIds.forEach(channelBindingDao::deleteByChannelId);
    }

    /**
     * Deletes every channel row before any binding: a link locks the channel row and then inserts
     * a binding, so the other order would deadlock with it.
     */
    void removeChannels(List<Long> ids) {
        ids.forEach(channelDao::delete);
        ids.forEach(channelBindingDao::deleteByChannelId);
    }

    // ---- Template-Channel mapping ----

    public List<AlarmNotificationChannel> getChannelsByTemplateId(String serviceName, Long templateId) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmTemplate template = locks.requireTemplate(templateId);
        AlarmOwnerships.verifyTemplate(template, serviceName);
        List<Long> channelIds = channelBindingDao.selectByOwner(AlarmChannelOwnerType.TEMPLATE, templateId).stream()
                .map(AlarmChannelBinding::getChannelId)
                .toList();
        if (channelIds.isEmpty()) {
            return List.of();
        }
        Map<Long, AlarmNotificationChannel> channelMap = channelDao.selectByIdsWithUsage(channelIds).stream()
                .collect(Collectors.toMap(AlarmNotificationChannel::getId, Function.identity()));
        return channelIds.stream()
                .map(channelMap::get)
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void linkTemplateChannel(String serviceName, Long templateId, Long channelId) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmTemplate template = locks.requireTemplateForUpdate(templateId);
        AlarmOwnerships.verifyTemplate(template, serviceName);
        AlarmNotificationChannel channel = getChannelForUpdate(channelId);
        validateChannelService(serviceName, channel);
        validateChannelDestination(channel);
        channelBindingDao.insert(new AlarmChannelBinding(
                AlarmChannelOwnerType.TEMPLATE,
                templateId,
                channelId
        ));
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void unlinkTemplateChannel(String serviceName, Long templateId, Long channelId) {
        AlarmOwnerships.verifyServiceName(serviceName);
        AlarmTemplate template = locks.requireTemplate(templateId);
        AlarmOwnerships.verifyTemplate(template, serviceName);
        AlarmNotificationChannel channel = AlarmOwnerships.requireChannel(channelDao.selectById(channelId), channelId);
        AlarmOwnerships.verifyChannel(channel, serviceName);
        if (channelBindingDao.delete(AlarmChannelOwnerType.TEMPLATE, templateId, channelId) > 0) {
            notices.notifyChannelUnlinkedFromTemplate(channel, template);
        }
    }

    // ---- Rule-Channel mapping ----

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void linkRuleChannel(AlarmApplication application, AlarmRuleChannel ruleChannel) {
        AlarmOwnerships.verifyServiceName(application.getServiceName());
        AlarmRuleV2 rule = locks.getRuleForUpdate(ruleChannel.getRuleId());
        AlarmOwnerships.verifyRule(rule, application);
        if (rule.getTemplateItemId() != null) {
            throw new IllegalArgumentException("Template-linked rule channels cannot be customized: ruleId="
                    + ruleChannel.getRuleId());
        }
        AlarmNotificationChannel channel = getChannelForUpdate(ruleChannel.getChannelId());
        validateChannelService(rule.getServiceName(), channel);
        validateChannelDestination(channel);
        channelBindingDao.insert(new AlarmChannelBinding(
                AlarmChannelOwnerType.RULE,
                ruleChannel.getRuleId(),
                ruleChannel.getChannelId()
        ));
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void unlinkRuleChannel(AlarmApplication application, Long ruleId, Long channelId) {
        AlarmOwnerships.verifyServiceName(application.getServiceName());
        AlarmRuleV2 rule = AlarmOwnerships.requireRule(ruleDao.selectRuleById(ruleId), ruleId);
        AlarmOwnerships.verifyRule(rule, application);
        AlarmNotificationChannel channel = AlarmOwnerships.requireChannel(channelDao.selectById(channelId), channelId);
        AlarmOwnerships.verifyChannel(channel, application.getServiceName());
        if (rule.getTemplateItemId() != null) {
            throw new IllegalArgumentException("Template-linked rule channels cannot be customized: ruleId=" + ruleId);
        }
        if (channelBindingDao.delete(AlarmChannelOwnerType.RULE, ruleId, channelId) > 0) {
            notices.notifyChannelUnlinkedFromRule(channel, ruleId);
        }
    }

    private AlarmNotificationChannel getChannelForUpdate(Long id) {
        AlarmNotificationChannel channel = channelDao.selectByIdForUpdate(id);
        if (channel == null) {
            throw new AlarmResourceNotFoundException("Channel not found: " + id);
        }
        return channel;
    }

    private void validateChannelService(String ownerServiceName, AlarmNotificationChannel channel) {
        AlarmOwnerships.verifyChannel(channel, ownerServiceName);
    }

    private void validateChannelDestination(AlarmNotificationChannel channel) {
        validateUserGroupDestination(channel);
        validateWebhookUrl(channel);
    }

    private AlarmNotificationChannelConfig parseConfig(AlarmNotificationChannel channel) {
        return channelConfigParser.parse(channel.getMethodType(), channel.getConfig());
    }

    private void validateUserGroupDestination(AlarmNotificationChannel channel) {
        if (!isUserGroupDestination(channel)) {
            return;
        }
        String userGroupId = channel.getDestination();
        if (userGroupId == null || !channelDao.existsUserGroup(userGroupId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User group not found: " + userGroupId);
        }
    }

    private void validateChannelMembership(AlarmNotificationChannel channel) {
        if (isUserGroupDestination(channel)) {
            membershipValidator.validate(channel.getDestination());
        }
    }

    private static void keepStoredWebhookUrl(AlarmNotificationChannel channel, AlarmNotificationChannel current) {
        if (channel.getMethodType() == AlarmMethodType.WEBHOOK && current.getMethodType() == AlarmMethodType.WEBHOOK
                && (!StringUtils.hasText(channel.getDestination()) || WebhookUrlMask.isMasked(channel.getDestination()))) {
            channel.setDestination(current.getDestination());
        }
    }

    private static boolean isUserGroupDestination(AlarmNotificationChannel channel) {
        return AlarmMethodType.EMAIL == channel.getMethodType() || AlarmMethodType.SMS == channel.getMethodType();
    }

    /**
     * Stores the normalized URL so that what is validated here is what gets sent later.
     */
    private static void validateWebhookUrl(AlarmNotificationChannel channel) {
        if (AlarmMethodType.WEBHOOK != channel.getMethodType()) {
            return;
        }
        String url = channel.getDestination();
        if (url == null) {
            throw new IllegalArgumentException("Webhook destination must be a valid HTTP or HTTPS URL");
        }
        channel.setDestination(WebhookAlarmSender.validateWebhookUrl(url));
    }
}
