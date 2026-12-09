/*
 * Copyright 2023 NAVER Corp.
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
 *
 */

package com.navercorp.pinpoint.web.webhook.facade;

import com.navercorp.pinpoint.alarm.web.service.AlarmResourceNotFoundException;
import com.navercorp.pinpoint.common.server.webhook.WebhookUrlMask;
import com.navercorp.pinpoint.common.server.webhook.WebhookUrlValidator;
import com.navercorp.pinpoint.web.alarm.AlarmRuleValidator;
import com.navercorp.pinpoint.web.alarm.vo.Rule;
import com.navercorp.pinpoint.web.dao.AlarmDao;
import com.navercorp.pinpoint.web.webhook.model.Webhook;
import com.navercorp.pinpoint.web.webhook.service.WebhookAlarmService;
import com.navercorp.pinpoint.web.webhook.service.WebhookService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Objects;

@Service
public class WebhookAlarmServiceFacadeImpl implements WebhookAlarmServiceFacade {

    private final WebhookAlarmService webhookAlarmService;
    private final WebhookService webhookService;

    private final AlarmDao alarmDao;
    private final AlarmRuleValidator ruleValidator;

    public WebhookAlarmServiceFacadeImpl(WebhookAlarmService webhookAlarmService, WebhookService webhookService,
                                         AlarmDao alarmDao, AlarmRuleValidator ruleValidator) {
        this.webhookAlarmService = Objects.requireNonNull(webhookAlarmService, "webhookAlarmService");
        this.webhookService = Objects.requireNonNull(webhookService, "webhookService");
        this.alarmDao = Objects.requireNonNull(alarmDao, "alarmDao");
        this.ruleValidator = Objects.requireNonNull(ruleValidator, "ruleValidator");
    }

    @Override
    public String insertRuleWithWebhooks(Rule rule, List<String> webhookIds) {
        ruleValidator.validateInsert(rule);
        requireWebhooks(webhookIds, rule.getApplicationName());
        String ruleId = alarmDao.insertRule(rule);

        webhookAlarmService.insertRuleWithWebhooks(ruleId, webhookIds);

        return ruleId;
    }

    @Override
    public void updateRuleWithWebhooks(Rule rule, List<String> webhookIds) {
        ruleValidator.validateUpdate(rule);
        requireWebhooks(webhookIds, rule.getApplicationName());
        alarmDao.updateRule(rule);
        alarmDao.deleteCheckerResult(rule.getRuleId());

        webhookAlarmService.updateRuleWithWebhooks(rule.getRuleId(), webhookIds);
    }

    @Override
    public List<Webhook> getWebhooks(String applicationName, String ruleId) {
        if (StringUtils.hasText(ruleId)) {
            ruleValidator.requireRule(ruleId, applicationName);
            return webhookService.selectWebhookByRuleId(ruleId);
        }
        return webhookService.selectWebhookByApplicationName(applicationName);
    }

    @Override
    public String insertWebhook(Webhook webhook) {
        webhook.setUrl(WebhookUrlValidator.validate(webhook.getUrl()));
        return webhookService.insertWebhook(webhook);
    }

    /**
     * A blank or masked url keeps the stored one: clients only ever see it masked.
     */
    @Override
    public void updateWebhook(Webhook webhook) {
        Webhook storedWebhook = requireWebhook(webhook.getWebhookId(), webhook.getApplicationName());
        String url = keepsStoredUrl(webhook.getUrl()) ? storedWebhook.getUrl() : webhook.getUrl();
        webhook.setUrl(WebhookUrlValidator.validate(url));
        webhookService.updateWebhook(webhook);
    }

    private static boolean keepsStoredUrl(String url) {
        return !StringUtils.hasText(url) || WebhookUrlMask.isMasked(url);
    }

    @Override
    public void deleteWebhook(Webhook webhook) {
        requireWebhook(webhook.getWebhookId(), webhook.getApplicationName());
        webhookService.deleteWebhook(webhook);
    }

    private void requireWebhooks(List<String> webhookIds, String applicationName) {
        for (String webhookId : webhookIds) {
            requireWebhook(webhookId, applicationName);
        }
    }

    private Webhook requireWebhook(String webhookId, String applicationName) {
        Webhook storedWebhook = webhookService.selectWebhook(webhookId);
        if (storedWebhook == null || !Objects.equals(storedWebhook.getApplicationName(), applicationName)) {
            throw new AlarmResourceNotFoundException("Webhook not found");
        }
        return storedWebhook;
    }
}
