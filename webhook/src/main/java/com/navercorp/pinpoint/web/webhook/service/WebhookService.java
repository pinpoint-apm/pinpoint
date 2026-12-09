package com.navercorp.pinpoint.web.webhook.service;

import com.navercorp.pinpoint.web.webhook.model.Webhook;

import java.util.List;

public interface WebhookService {

    String insertWebhook(Webhook webhook);

    void deleteWebhook(Webhook webhook);

    void updateWebhook(Webhook webhook);

    void deleteWebhookByApplicationName(String applicationName);

    List<Webhook> selectWebhookByApplicationName(String applicationName);

    List<Webhook> selectWebhookByRuleId(String ruleId);

    Webhook selectWebhook(String webhookId);
}
