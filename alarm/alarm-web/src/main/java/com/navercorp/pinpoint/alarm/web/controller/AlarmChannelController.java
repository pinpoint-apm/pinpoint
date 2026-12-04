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
package com.navercorp.pinpoint.alarm.web.controller;

import com.navercorp.pinpoint.alarm.web.service.AlarmChannelService;
import com.navercorp.pinpoint.alarm.web.view.AlarmNotificationChannelApiMapper;
import com.navercorp.pinpoint.alarm.web.view.AlarmNotificationChannelRequest;
import com.navercorp.pinpoint.alarm.web.view.AlarmNotificationChannelResponse;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleChannel;
import com.navercorp.pinpoint.service.web.resolver.ServiceParam;
import com.navercorp.pinpoint.service.web.vo.ServiceName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * A channel belongs to the service, and {@link ServiceParam} resolves that service.
 * <p>
 * The {@code applicationName} parameter of the write endpoints is not stored. The
 * permission checker reads it only for the DEFAULT service, which has no user group of
 * its own and falls back to the manager of that application. Every other service reads
 * its own user group and ignores the parameter.
 * <p>
 * TODO: replace the permission checker and remove the parameter when the service feature
 * is released!!
 */
@RestController
@RequestMapping("/api/alarm/channel")
@Validated
public class AlarmChannelController {

    private final AlarmChannelService channelService;
    private final AlarmNotificationChannelApiMapper channelApiMapper;

    public AlarmChannelController(AlarmChannelService channelService,
                                  AlarmNotificationChannelApiMapper channelApiMapper) {
        this.channelService = Objects.requireNonNull(channelService, "channelService");
        this.channelApiMapper = Objects.requireNonNull(channelApiMapper, "channelApiMapper");
    }

    /**
     * Fills in the serviceName of the {@link AlarmApplication} the read endpoints bind,
     * so that reads resolve it the same way the writes do -- through {@link ServiceParam}.
     * <p>
     * A {@code ?serviceName=} parameter also binds onto the attribute. Both take the
     * query parameter first, so the bound value and this value agree.
     */
    @ModelAttribute
    AlarmApplication alarmApplication(
            @ServiceParam ServiceName serviceName) {
        AlarmApplication application = new AlarmApplication();
        application.setServiceName(serviceName.getName());
        return application;
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmReadPermission(#serviceName.getName(), null)")
    @GetMapping
    public List<AlarmNotificationChannelResponse> getChannels(
            @ServiceParam ServiceName serviceName) {
        return channelApiMapper.toResponses(channelService.getChannelsByServiceName(serviceName.getName()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public AlarmNotificationChannelResponse createChannel(
            @ServiceParam ServiceName serviceName,
            @RequestParam(required = false, defaultValue = "") String applicationName,
            @RequestBody @Valid AlarmNotificationChannelRequest request) {
        return channelApiMapper.toResponse(
                channelService.createChannel(channelApiMapper.toModel(serviceName.getName(), request)));
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmReadPermission(#serviceName.getName(), null)")
    @GetMapping("/{id}")
    public AlarmNotificationChannelResponse getChannel(
            @PathVariable Long id,
            @ServiceParam ServiceName serviceName) {
        return channelApiMapper.toResponse(channelService.getChannel(serviceName.getName(), id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void updateChannel(
            @PathVariable Long id,
            @ServiceParam ServiceName serviceName,
            @RequestParam(required = false, defaultValue = "") String applicationName,
            @RequestBody @Valid AlarmNotificationChannelRequest request) {
        AlarmNotificationChannel channel = channelApiMapper.toModel(serviceName.getName(), request);
        channel.setId(id);
        channelService.updateChannel(serviceName.getName(), channel);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void deleteChannel(
            @PathVariable Long id,
            @ServiceParam ServiceName serviceName,
            @RequestParam(required = false, defaultValue = "") String applicationName) {
        channelService.deleteChannel(serviceName.getName(), id);
    }

    // ---- Rule-Channel mapping ----

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmReadPermission(#application.serviceName, #application.applicationName)")
    @GetMapping("/rule/{ruleId}")
    public List<AlarmNotificationChannelResponse> getChannelsByRule(
            @PathVariable Long ruleId,
            @Valid @ModelAttribute AlarmApplication application) {
        return channelApiMapper.toResponses(
                channelService.getChannelsByRuleId(ruleId, application));
    }

    @PostMapping("/rule/{ruleId}/{channelId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void linkRuleChannel(@PathVariable Long ruleId,
                                 @PathVariable Long channelId,
                                 @ServiceParam ServiceName serviceName,
                                 @RequestParam("applicationName") @NotBlank String applicationName,
                                 @RequestParam("applicationType") @NotBlank String applicationType,
                                 @RequestBody(required = false) AlarmRuleChannel ruleChannel) {
        if (ruleChannel == null) {
            ruleChannel = new AlarmRuleChannel();
        }
        ruleChannel.setRuleId(ruleId);
        ruleChannel.setChannelId(channelId);
        channelService.linkRuleChannel(new AlarmApplication(serviceName.getName(), applicationName, applicationType), ruleChannel);
    }

    @DeleteMapping("/rule/{ruleId}/{channelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void unlinkRuleChannel(@PathVariable Long ruleId,
                                   @PathVariable Long channelId,
                                   @ServiceParam ServiceName serviceName,
                                   @RequestParam("applicationName") @NotBlank String applicationName,
                                   @RequestParam("applicationType") @NotBlank String applicationType) {
        channelService.unlinkRuleChannel(new AlarmApplication(serviceName.getName(), applicationName, applicationType),
                ruleId, channelId);
    }

    @PreAuthorize("@naverPermissionEvaluator.hasAlarmReadPermission(#serviceName.getName(), null)")
    @GetMapping("/template/{templateId}")
    public List<AlarmNotificationChannelResponse> getChannelsByTemplate(
            @PathVariable Long templateId,
            @ServiceParam ServiceName serviceName) {
        return channelApiMapper.toResponses(
                channelService.getChannelsByTemplateId(serviceName.getName(), templateId));
    }

    @PostMapping("/template/{templateId}/{channelId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void linkTemplateChannel(@PathVariable Long templateId,
                                    @PathVariable Long channelId,
                                    @ServiceParam ServiceName serviceName,
                                    @RequestParam(value = "applicationName", required = false, defaultValue = "") String applicationName) {
        channelService.linkTemplateChannel(serviceName.getName(), templateId, channelId);
    }

    @DeleteMapping("/template/{templateId}/{channelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@naverPermissionEvaluator.hasAlarmPermission(#serviceName.getName(), #applicationName, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER)")
    public void unlinkTemplateChannel(@PathVariable Long templateId,
                                      @PathVariable Long channelId,
                                      @ServiceParam ServiceName serviceName,
                                      @RequestParam(value = "applicationName", required = false, defaultValue = "") String applicationName) {
        channelService.unlinkTemplateChannel(serviceName.getName(), templateId, channelId);
    }
}
