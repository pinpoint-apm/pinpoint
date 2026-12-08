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

import com.navercorp.pinpoint.alarm.web.model.EffectiveAlarmRule;
import com.navercorp.pinpoint.alarm.dao.AlarmChannelBindingDao;
import com.navercorp.pinpoint.alarm.dao.AlarmHistoryV2Dao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleLocalConfigDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleV2Dao;
import com.navercorp.pinpoint.alarm.dao.AlarmStateDao;
import com.navercorp.pinpoint.alarm.dao.AlarmTemplateDao;
import com.navercorp.pinpoint.alarm.dao.AlarmTemplateItemDao;
import com.navercorp.pinpoint.alarm.sender.AlarmChangeNotice;
import com.navercorp.pinpoint.alarm.service.AlarmRuleDeleter;
import com.navercorp.pinpoint.alarm.service.AlarmRuleResolutionContext;
import com.navercorp.pinpoint.alarm.service.EffectiveAlarmRuleResolver;
import com.navercorp.pinpoint.alarm.vo.AlarmChannelOwnerType;
import com.navercorp.pinpoint.alarm.vo.AlarmHistoryV2;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleDetails;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleLocalConfig;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmState;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplate;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplateItem;
import com.navercorp.pinpoint.common.server.util.json.JsonRuntimeException;
import com.navercorp.pinpoint.service.service.ServiceRegistryService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Individual rules: the row the evaluation batch reads, and the local overrides layered
 * on top of it.
 * <p>
 * A rule is either standalone -- carrying its own config -- or stamped from a bundle
 * item, in which case the config is inherited and only the differences live in
 * {@code alarm_rule_local_config}. Both shapes go through the same writes here, which is
 * why validation and the inherit/override decision are delegated rather than branched on
 * in each method.
 */
@Service
public class AlarmRuleService {

    private static final Logger logger = LogManager.getLogger(AlarmRuleService.class);

    private final AlarmRuleV2Dao ruleDao;
    private final AlarmApplicationResolver applicationResolver;
    private final AlarmRuleLocalConfigDao localConfigDao;
    private final AlarmTemplateDao templateDao;
    private final AlarmTemplateItemDao templateItemDao;
    private final AlarmChannelBindingDao channelBindingDao;
    private final AlarmHistoryV2Dao historyDao;
    private final AlarmStateDao stateDao;
    private final EffectiveAlarmRuleResolver effectiveRuleResolver;
    private final AlarmBundleLocks locks;
    private final AlarmConfigValidator configValidator;
    private final AlarmRuleStamper ruleStamper;
    private final AlarmRuleDeleter ruleDeleter;
    private final AlarmChangeNoticeService notices;
    private final ServiceRegistryService serviceRegistryService;

    public AlarmRuleService(AlarmRuleV2Dao ruleDao,
                            AlarmRuleLocalConfigDao localConfigDao,
                            AlarmTemplateDao templateDao,
                            AlarmTemplateItemDao templateItemDao,
                            AlarmChannelBindingDao channelBindingDao,
                            AlarmHistoryV2Dao historyDao,
                            AlarmStateDao stateDao,
                            EffectiveAlarmRuleResolver effectiveRuleResolver,
                            AlarmApplicationResolver applicationResolver,
                            AlarmBundleLocks locks,
                            AlarmConfigValidator configValidator,
                            AlarmRuleStamper ruleStamper,
                            AlarmRuleDeleter ruleDeleter,
                            AlarmChangeNoticeService notices,
                            ServiceRegistryService serviceRegistryService) {
        this.ruleDao = Objects.requireNonNull(ruleDao, "ruleDao");
        this.applicationResolver = Objects.requireNonNull(applicationResolver, "applicationResolver");
        this.localConfigDao = Objects.requireNonNull(localConfigDao, "localConfigDao");
        this.templateDao = Objects.requireNonNull(templateDao, "templateDao");
        this.templateItemDao = Objects.requireNonNull(templateItemDao, "templateItemDao");
        this.channelBindingDao = Objects.requireNonNull(channelBindingDao, "channelBindingDao");
        this.historyDao = Objects.requireNonNull(historyDao, "historyDao");
        this.stateDao = Objects.requireNonNull(stateDao, "stateDao");
        this.effectiveRuleResolver = Objects.requireNonNull(effectiveRuleResolver, "effectiveRuleResolver");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.configValidator = Objects.requireNonNull(configValidator, "configValidator");
        this.ruleStamper = Objects.requireNonNull(ruleStamper, "ruleStamper");
        this.ruleDeleter = Objects.requireNonNull(ruleDeleter, "ruleDeleter");
        this.notices = Objects.requireNonNull(notices, "notices");
        this.serviceRegistryService = Objects.requireNonNull(serviceRegistryService, "serviceRegistryService");
    }

    // ---- Rule CRUD ----

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public AlarmRuleV2 createRule(AlarmRuleV2 rule) {
        AlarmOwnerships.verifyServiceName(rule.getServiceName());
        serviceRegistryService.requireService(rule.getServiceName());
        verifyApplication(rule);
        rule.setConditions(AlarmConfigValidator.normalizeConditions(rule.getConditions()));
        locks.lockBundleHeadersOfItems(rule.getServiceName(), rule.getTemplateItemId());
        AlarmTemplateItem templateItem = locks.resolveTemplateItemUnderLock(rule);
        configValidator.validateRuleConfig(rule, templateItem);
        validateCategory(rule);
        configValidator.roundUpIntervals(rule);
        ruleStamper.insertWithInitialState(rule);
        saveLocalConfig(rule);
        return rule;
    }

    public EffectiveAlarmRule getEffectiveRule(Long id, AlarmApplication application) {
        AlarmRuleDetails details = ruleDao.selectRuleDetailsById(id);
        if (details == null) {
            throw new AlarmResourceNotFoundException("Rule not found: " + id);
        }
        AlarmRuleV2 rule = AlarmOwnerships.requireRule(details.getRule(), id);
        AlarmOwnerships.verifyRule(rule, application);
        return new EffectiveAlarmRule(effectiveRule(details), details.getLocalConfig(), details.getTemplateItem());
    }

    public List<AlarmRuleV2> getRulesByApplication(AlarmApplication application) {
        return ruleDao.selectRulesByApplication(application.getServiceName(),
                application.getApplicationName(), application.getApplicationType());
    }

    @Transactional(transactionManager = "transactionManager", readOnly = true,
            isolation = Isolation.REPEATABLE_READ)
    public List<AlarmRuleV2> getEffectiveRulesByApplication(AlarmApplication application) {
        List<AlarmRuleV2> rules = getRulesByApplication(application);
        AlarmRuleResolutionContext context =
                AlarmRuleResolutionContext.load(rules, localConfigDao, templateItemDao, templateDao);
        return rules.stream()
                .map(rule -> effectiveRule(rule, context))
                .toList();
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void updateRule(Long id, AlarmRuleV2 rule) {
        AlarmOwnerships.verifyServiceName(rule.getServiceName());
        // A rule update can move between bundles, so both headers are locked before the rule row.
        AlarmRuleV2 currentRule = locks.lockRuleAfterBundleHeaders(id, rule.getServiceName(),
                locked -> AlarmOwnerships.verifyRule(locked, applicationOf(rule)),
                rule.getTemplateItemId());
        rule.setId(id);
        List<AlarmNotificationChannel> recipients = notices.recipientsOfRule(id);
        RuleNotice before = recipients.isEmpty() ? null : ruleNotice(currentRule);
        verifyApplication(rule);
        rule.setConditions(AlarmConfigValidator.normalizeConditions(rule.getConditions()));
        AlarmTemplateItem templateItem = locks.resolveTemplateItemUnderLock(rule);
        configValidator.validateRuleConfig(rule, templateItem);
        validateCategory(rule);
        configValidator.roundUpIntervals(rule);
        ruleDao.updateRule(rule);
        AlarmRuleLocalConfig localConfig = saveLocalConfig(rule);
        if (rule.getTemplateItemId() != null) {
            channelBindingDao.deleteByOwner(AlarmChannelOwnerType.RULE, rule.getId());
        }
        if (before == null) {
            return;
        }
        if (before.resolved() == null) {
            sendNotice(recipients, before, "changed", List.of());
            return;
        }
        AlarmTemplate template = templateItem == null ? null : locks.requireTemplate(templateItem.getTemplateId());
        AlarmRuleV2 after = effectiveRuleResolver.resolve(rule, templateItem, template, localConfig);
        List<AlarmChangeNotice.Change> changes = notices.firingChanges(before.resolved(), after);
        if (!changes.isEmpty()) {
            sendNotice(recipients, before, "changed", changes);
        }
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void updateEnabled(AlarmApplication application, Long id, boolean enabled) {
        AlarmOwnerships.verifyServiceName(application.getServiceName());
        AlarmRuleV2 locked = locks.lockRuleAfterBundleHeaders(id, application.getServiceName(),
                rule -> AlarmOwnerships.verifyRule(rule, application));
        if (!enabled && locked.isEnabled()) {
            List<AlarmNotificationChannel> recipients = notices.recipientsOfRule(id);
            if (!recipients.isEmpty()) {
                sendNotice(recipients, ruleNotice(locked), "disabled", List.of());
            }
        }
        ruleDao.updateEnabled(id, enabled);
        AlarmState state = stateDao.selectByRuleId(id);
        if (state == null) {
            state = new AlarmState(id);
        }
        state.setNextCheckAt(enabled ? LocalDateTime.now(ZoneOffset.UTC) : null);
        if (enabled && !locked.isEnabled()) {
            // Only where the rule was off: a metric that reads from the last check would
            // otherwise report what happened while it was. Said of a rule already on, the
            // same call would drop the span since its last check instead.
            state.setLastCheckedAt(null);
        }
        stateDao.upsert(state);
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void deleteRule(AlarmApplication application, Long id) {
        AlarmOwnerships.verifyServiceName(application.getServiceName());
        AlarmRuleV2 rule = AlarmOwnerships.requireRule(ruleDao.selectRuleById(id), id);
        AlarmOwnerships.verifyRule(rule, application);
        List<AlarmNotificationChannel> recipients = notices.recipientsOfRule(id);
        RuleNotice before = recipients.isEmpty() ? null : ruleNotice(rule);
        if (!ruleDeleter.deleteRule(id)) {
            throw new AlarmResourceNotFoundException("Rule not found: " + id);
        }
        if (before != null) {
            sendNotice(recipients, before, "deleted", List.of());
        }
    }

    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void deleteRulesByApplication(AlarmApplication application) {
        if (application == null) {
            return;
        }
        ruleDeleter.deleteRulesByApplication(application);
    }

    // ---- Rule state & history ----

    public AlarmState getRuleState(Long ruleId, AlarmApplication application) {
        requireRuleForApplication(ruleId, application);
        return stateDao.selectByRuleId(ruleId);
    }

    public List<AlarmHistoryV2> getRuleHistory(Long ruleId, AlarmApplication application, int limit) {
        requireRuleForApplication(ruleId, application);
        return historyDao.selectByRuleId(ruleId, limit);
    }


    private AlarmRuleV2 requireRuleForApplication(Long ruleId, AlarmApplication application) {
        AlarmRuleV2 rule = AlarmOwnerships.requireRule(ruleDao.selectRuleById(ruleId), ruleId);
        AlarmOwnerships.verifyRule(rule, application);
        return rule;
    }

    private void verifyApplication(AlarmRuleV2 rule) {
        AlarmApplication application = applicationOf(rule);
        applicationResolver.verifyExists(application);
    }

    // A template-linked rule already carries its item's data source (resolveTemplateItemUnderLock).
    private void validateCategory(AlarmRuleV2 rule) {
        configValidator.validateCategory(applicationResolver.categoryOf(rule.getApplicationType()),
                rule.getDataSource());
    }

    private static AlarmApplication applicationOf(AlarmRuleV2 rule) {
        return new AlarmApplication(rule.getServiceName(), rule.getApplicationName(),
                rule.getApplicationType());
    }

    /**
     * @param resolved null when the stored config no longer resolves or reads
     */
    private record RuleNotice(AlarmRuleV2 row, String name, String templateName, AlarmRuleV2 resolved) {
    }

    /**
     * A rule whose stored config no longer resolves (IllegalArgumentException) or reads
     * (JsonRuntimeException) must still be deleted, disabled or fixed.
     */
    private RuleNotice ruleNotice(AlarmRuleV2 row) {
        AlarmRuleDetails details;
        try {
            details = ruleDao.selectRuleDetailsById(row.getId());
        } catch (JsonRuntimeException e) {
            logger.warn("Stored config of rule {} does not read; the notice names it by id", row.getId(), e);
            return new RuleNotice(row, null, null, null);
        }
        String templateName = details.getTemplate() == null ? null : details.getTemplate().getName();
        try {
            AlarmRuleV2 resolved = effectiveRule(details);
            return new RuleNotice(row, resolved.getName(), templateName, resolved);
        } catch (IllegalArgumentException e) {
            return new RuleNotice(row, storedName(details), templateName, null);
        }
    }

    private static String storedName(AlarmRuleDetails details) {
        AlarmRuleLocalConfig localConfig = details.getLocalConfig();
        if (localConfig != null && localConfig.getName() != null) {
            return localConfig.getName();
        }
        AlarmTemplateItem templateItem = details.getTemplateItem();
        return templateItem == null ? null : templateItem.getName();
    }

    private AlarmRuleV2 effectiveRule(AlarmRuleDetails details) {
        return effectiveRuleResolver.resolve(
                details.getRule(), details.getTemplateItem(), details.getTemplate(), details.getLocalConfig());
    }

    private void sendNotice(List<AlarmNotificationChannel> recipients, RuleNotice rule, String action,
                            List<AlarmChangeNotice.Change> changes) {
        AlarmRuleV2 row = rule.row();
        List<String> scope = new ArrayList<>();
        scope.add(row.getApplicationName());
        if (StringUtils.hasText(rule.templateName())) {
            scope.add(rule.templateName());
        }
        List<AlarmChangeNotice.Fact> facts = new ArrayList<>();
        facts.add(new AlarmChangeNotice.Fact("Rule", AlarmChangeNoticeService.nameOrId(rule.name(), row.getId())));
        facts.add(new AlarmChangeNotice.Fact("Application",
                row.getApplicationName() + " (" + row.getApplicationType() + ")"));
        if (StringUtils.hasText(rule.templateName())) {
            facts.add(new AlarmChangeNotice.Fact("Template", rule.templateName()));
        }
        notices.send(recipients, AlarmChangeNotice.Subject.RULE, scope,
                AlarmChangeNoticeService.nameElseId(rule.name(), row.getId()), action, facts, changes);
    }

    private AlarmRuleV2 effectiveRule(AlarmRuleV2 rule, AlarmRuleResolutionContext context) {
        AlarmTemplateItem templateItem = context.itemOf(rule);
        return effectiveRuleResolver.resolve(rule, templateItem, context.templateOf(templateItem),
                context.localConfigOf(rule));
    }

    private AlarmRuleLocalConfig saveLocalConfig(AlarmRuleV2 rule) {
        AlarmRuleLocalConfig config = new AlarmRuleLocalConfig();
        config.setRuleId(rule.getId());
        config.setName(rule.getName());
        config.setDescription(rule.getDescription());
        config.setSeverity(rule.getSeverity());
        config.setCheckIntervalSec(rule.getCheckIntervalSec());
        config.setActionIntervalSec(rule.getActionIntervalSec());
        config.setConditions(rule.getConditions());
        config.setFilters(rule.getFilters());
        if (rule.getTemplateItemId() != null && config.isEmpty()) {
            localConfigDao.delete(rule.getId());
            return null;
        }
        localConfigDao.upsert(config);
        return config;
    }
}
