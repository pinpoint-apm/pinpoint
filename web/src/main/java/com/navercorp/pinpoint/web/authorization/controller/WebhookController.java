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

package com.navercorp.pinpoint.web.authorization.controller;

import com.navercorp.pinpoint.common.server.response.Response;
import com.navercorp.pinpoint.common.server.response.Result;
import com.navercorp.pinpoint.common.server.response.SimpleResponse;
import com.navercorp.pinpoint.common.server.webhook.WebhookUrlMask;
import com.navercorp.pinpoint.web.webhook.WebhookModule;
import com.navercorp.pinpoint.web.webhook.facade.WebhookAlarmServiceFacade;
import com.navercorp.pinpoint.web.webhook.model.Webhook;
import com.navercorp.pinpoint.web.webhook.model.WebhookResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping(value = {"/api/webhook", "/api/application/webhook"})
@ConditionalOnProperty(name = WebhookModule.NAME, havingValue = "true", matchIfMissing = true)
public class WebhookController {

    private final WebhookAlarmServiceFacade webhookAlarmServiceFacade;

    public WebhookController(WebhookAlarmServiceFacade webhookAlarmServiceFacade) {
        this.webhookAlarmServiceFacade = Objects.requireNonNull(webhookAlarmServiceFacade, "webhookAlarmServiceFacade");
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission('DEFAULT', #webhook.applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    @PostMapping
    public WebhookResponse insertWebhook(@RequestBody Webhook webhook) {
        requireText(webhook.getApplicationName(), "applicationName");
        requireText(webhook.getUrl(), "webhook.url");
        String webhookId = webhookAlarmServiceFacade.insertWebhook(webhook);
        return new WebhookResponse(Result.SUCCESS, webhookId);
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission('DEFAULT', #webhook.applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    @DeleteMapping
    public Response deleteWebhook(@RequestBody Webhook webhook) {
        requireText(webhook.getApplicationName(), "applicationName");
        requireText(webhook.getWebhookId(), "webhook.id");
        webhookAlarmServiceFacade.deleteWebhook(webhook);
        return SimpleResponse.ok();
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmReadPermission('DEFAULT', #applicationName)")
    @GetMapping
    public List<Webhook> getWebhook(@RequestParam("applicationName") String applicationName,
                                    @RequestParam(value = "ruleId", required = false) String ruleId) {
        requireText(applicationName, "applicationName");
        List<Webhook> webhooks = webhookAlarmServiceFacade.getWebhooks(applicationName, ruleId);
        for (Webhook webhook : webhooks) {
            // Older web UIs saved the url as the alias when the alias was left empty.
            if (Objects.equals(webhook.getAlias(), webhook.getUrl())) {
                webhook.setAlias(null);
            }
            webhook.setUrl(WebhookUrlMask.mask(webhook.getUrl()));
        }
        return webhooks;
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission('DEFAULT', #webhook.applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    @PutMapping
    public Response updateWebhook(@RequestBody Webhook webhook) {
        requireText(webhook.getApplicationName(), "applicationName");
        requireText(webhook.getWebhookId(), "webhook.id");
        webhookAlarmServiceFacade.updateWebhook(webhook);
        return SimpleResponse.ok();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidUrl() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid argument: webhook.url");
    }

    private static void requireText(String value, String name) {
        if (!StringUtils.hasText(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing argument: " + name);
        }
    }
}
