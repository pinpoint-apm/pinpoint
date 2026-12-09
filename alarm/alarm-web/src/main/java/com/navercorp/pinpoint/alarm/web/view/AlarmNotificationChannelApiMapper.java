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
package com.navercorp.pinpoint.alarm.web.view;

import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.navercorp.pinpoint.common.server.webhook.WebhookUrlMask;
import com.navercorp.pinpoint.alarm.vo.AlarmMethodType;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class AlarmNotificationChannelApiMapper {

    private final JsonMapper jsonMapper;

    public AlarmNotificationChannelApiMapper(JsonMapper jsonMapper) {
        this.jsonMapper = Objects.requireNonNull(jsonMapper, "jsonMapper");
    }

    public AlarmNotificationChannel toModel(String serviceName, AlarmNotificationChannelRequest request) {
        Objects.requireNonNull(request, "request");
        AlarmNotificationChannel channel = new AlarmNotificationChannel();
        channel.setServiceName(serviceName);
        channel.setChannelName(request.getChannelName());
        channel.setMethodType(request.getMethodType());
        channel.setDestination(request.getDestination());
        channel.setConfig(toConfigString(request.getConfig()));
        return channel;
    }

    public AlarmNotificationChannelResponse toResponse(AlarmNotificationChannel channel) {
        Objects.requireNonNull(channel, "channel");
        return new AlarmNotificationChannelResponse(
                channel.getId(),
                channel.getServiceName(),
                channel.getChannelName(),
                channel.getMethodType(),
                destination(channel),
                toConfigJson(channel.getConfig()),
                channel.getUpdatedAt(),
                channel.getWebhookAlias(),
                WebhookUrlMask.mask(channel.getWebhookUrl()),
                channel.getTemplateCount(),
                channel.getAffectedRuleCount(),
                channel.getEnabledAffectedRuleCount(),
                channel.getRecipientCount()
        );
    }

    public List<AlarmNotificationChannelResponse> toResponses(List<AlarmNotificationChannel> channels) {
        return channels.stream()
                .map(this::toResponse)
                .toList();
    }

    private String toConfigString(JsonNode config) {
        if (config == null || config.isNull()) {
            return null;
        }
        requireObject(config);
        return config.toString();
    }

    private JsonNode toConfigJson(String config) {
        if (!StringUtils.hasText(config)) {
            return null;
        }
        try {
            JsonNode parsed = jsonMapper.readTree(config);
            if (parsed == null || !parsed.isObject()) {
                throw new IllegalStateException("Stored channel config must be a JSON object");
            }
            return parsed;
        } catch (JacksonException e) {
            throw new IllegalStateException("Stored channel config is not valid JSON", e);
        }
    }

    private static void requireObject(JsonNode config) {
        if (config == null || !config.isObject()) {
            throw new IllegalArgumentException("config must be a JSON object");
        }
    }

    private static String destination(AlarmNotificationChannel channel) {
        if (channel.getMethodType() == AlarmMethodType.WEBHOOK) {
            return WebhookUrlMask.mask(channel.getDestination());
        }
        return channel.getDestination();
    }
}
