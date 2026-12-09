package com.navercorp.pinpoint.web.webhook.model;

import com.navercorp.pinpoint.common.server.util.StringPrecondition;

public class Webhook {
    private String webhookId;
    private String alias;
    private String url;
    private String applicationName;

    public Webhook() {}

    public Webhook(String webhookId, String alias, String url, String applicationName) {
        this.webhookId = webhookId;
        this.alias = alias;
        this.url = url;
        this.applicationName = applicationName;
    }

    public String getWebhookId() {
        return webhookId;
    }

    public void setWebhookId(String webhookId) {
        this.webhookId = webhookId;
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public void setApplicationName(String applicationName) {
        this.applicationName = StringPrecondition.requireHasLength(applicationName, "applicationName");
    }

    @Override
    public String toString() {
        return "Webhook{" +
                "webhookId='" + webhookId + '\'' +
                "alias='" + alias + '\'' +
                "url='" + url + '\'' +
                "applicationName='" + applicationName + '\'' +
                '}';
    }
}
