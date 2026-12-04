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
import com.navercorp.pinpoint.alarm.web.service.AlarmRuleService;
import com.navercorp.pinpoint.alarm.web.service.AlarmTemplateService;
import com.navercorp.pinpoint.alarm.web.view.AlarmNotificationChannelApiMapper;
import com.navercorp.pinpoint.alarm.web.view.AlarmNotificationChannelRequest;
import tools.jackson.databind.json.JsonMapper;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleChannel;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplate;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplateItem;
import com.navercorp.pinpoint.service.web.vo.ServiceName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AlarmControllerSecurityTest {

    @Mock
    private AlarmRuleService alarmRuleService;

    @Mock
    private AlarmTemplateService templateService;

    @Mock
    private AlarmChannelService channelService;

    private AlarmRuleController ruleController;
    private AlarmTemplateController templateController;
    private AlarmChannelController channelController;

    @BeforeEach
    void setUp() {
        ruleController = new AlarmRuleController(alarmRuleService);
        templateController = new AlarmTemplateController(templateService);
        channelController = new AlarmChannelController(
                channelService, new AlarmNotificationChannelApiMapper(new JsonMapper()));
    }

    @Test
    void mutatingRuleEndpointsRequireAlarmEditPermission() throws Exception {
        assertAlarmEditPermission(AlarmRuleController.class.getMethod("createRule", ServiceName.class, AlarmRuleV2.class));
        assertAlarmEditPermission(AlarmRuleController.class.getMethod("updateRule", Long.class, ServiceName.class, AlarmRuleV2.class));
        assertAlarmEditPermission(AlarmRuleController.class.getMethod(
                "deleteRule", Long.class, ServiceName.class, String.class, String.class));
        assertAlarmEditPermission(AlarmRuleController.class.getMethod(
                "updateEnabled", Long.class, ServiceName.class, String.class, String.class, java.util.Map.class));
    }

    @Test
    void mutatingTemplateEndpointsRequireAlarmEditPermission() throws Exception {
        assertAlarmEditPermission(AlarmTemplateController.class.getMethod(
                "createTemplate", ServiceName.class, String.class, AlarmTemplate.class));
        assertAlarmEditPermission(AlarmTemplateController.class.getMethod(
                "updateTemplate", Long.class, ServiceName.class, String.class, AlarmTemplate.class));
        assertAlarmEditPermission(AlarmTemplateController.class.getMethod(
                "deleteTemplate", Long.class, ServiceName.class, String.class));
        assertAlarmEditPermission(AlarmTemplateController.class.getMethod(
                "applyTemplate", Long.class, ServiceName.class, String.class, String.class));
        assertAlarmEditPermission(AlarmTemplateController.class.getMethod(
                "unapplyTemplate", Long.class, ServiceName.class, String.class, String.class));
    }

    @Test
    void mutatingChannelEndpointsRequireAlarmEditPermission() throws Exception {
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "createChannel", ServiceName.class, String.class, AlarmNotificationChannelRequest.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "updateChannel", Long.class, ServiceName.class, String.class, AlarmNotificationChannelRequest.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "deleteChannel", Long.class, ServiceName.class, String.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "linkRuleChannel", Long.class, Long.class, ServiceName.class, String.class, String.class,
                com.navercorp.pinpoint.alarm.vo.AlarmRuleChannel.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "unlinkRuleChannel", Long.class, Long.class, ServiceName.class, String.class, String.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "linkTemplateChannel", Long.class, Long.class, ServiceName.class, String.class));
        assertAlarmEditPermission(AlarmChannelController.class.getMethod(
                "unlinkTemplateChannel", Long.class, Long.class, ServiceName.class, String.class));
    }

    @Test
    void updateRuleDelegatesOwnershipCheckToService() {
        AlarmRuleV2 rule = rule("service", "app-b");

        ruleController.updateRule(1L, new ServiceName("service"), rule);

        verify(alarmRuleService).updateRule(1L, rule);
    }

    @Test
    void deleteRuleDelegatesOwnershipCheckToService() {
        ruleController.deleteRule(1L, new ServiceName("service"), "app", "javascript");

        verify(alarmRuleService).deleteRule(application("service", "app", "javascript"), org.mockito.ArgumentMatchers.eq(1L));
    }

    @Test
    void updateTemplateDelegatesOwnershipCheckToService() {
        AlarmTemplate request = new AlarmTemplate();
        request.setItems(java.util.List.of(new AlarmTemplateItem()));

        templateController.updateTemplate(10L, new ServiceName("service"), "", request);

        verify(templateService).updateTemplate(argThat(template ->
                Long.valueOf(10L).equals(template.getId())
                        && "service".equals(template.getServiceName())));
    }

    @Test
    void deleteTemplateDelegatesOwnershipCheckToService() {
        templateController.deleteTemplate(10L, new ServiceName("default"), "");

        verify(templateService).deleteTemplate("default", 10L);
    }

    @Test
    void updateChannelDelegatesOwnershipCheckToService() {
        AlarmNotificationChannelRequest request = new AlarmNotificationChannelRequest();

        channelController.updateChannel(4L, new ServiceName("service"), "app", request);

        verify(channelService).updateChannel(
                org.mockito.ArgumentMatchers.eq("service"),
                argThat(channel -> Long.valueOf(4L).equals(channel.getId())
                        && "service".equals(channel.getServiceName())));
    }

    @Test
    void linkRuleChannelDelegatesOwnershipCheckToService() {
        AlarmRuleChannel ruleChannel = new AlarmRuleChannel();

        channelController.linkRuleChannel(1L, 4L, new ServiceName("service"), "app", "javascript", ruleChannel);

        verify(channelService).linkRuleChannel(application("service", "app", "javascript"), org.mockito.ArgumentMatchers.eq(ruleChannel));
    }

    @Test
    void linkTemplateChannelDelegatesOwnershipCheckToService() {
        channelController.linkTemplateChannel(10L, 4L, new ServiceName("service"), "");

        verify(channelService).linkTemplateChannel("service", 10L, 4L);
    }

    @Test
    void getChannelsByTemplateDelegatesOwnershipCheckToService() {
        channelController.getChannelsByTemplate(10L, new ServiceName("default"));

        verify(channelService).getChannelsByTemplateId("default", 10L);
    }

    @Test
    void readEndpointsRequireAlarmReadPermission() throws Exception {
        Class<?>[] controllers = {AlarmRuleController.class, AlarmChannelController.class, AlarmTemplateController.class};
        for (Class<?> controller : controllers) {
            for (Method method : controller.getDeclaredMethods()) {
                if (method.isAnnotationPresent(org.springframework.web.bind.annotation.GetMapping.class)) {
                    PreAuthorize preAuthorize = method.getAnnotation(PreAuthorize.class);
                    assertNotNull(preAuthorize, method + " must be protected by @PreAuthorize");
                    assertTrue(preAuthorize.value().contains("naverPermissionEvaluator.hasAlarmReadPermission"));
                }
            }
        }
    }

    private void assertAlarmEditPermission(Method method) {
        PreAuthorize preAuthorize = method.getAnnotation(PreAuthorize.class);
        assertNotNull(preAuthorize, method + " must be protected by @PreAuthorize");
        assertTrue(preAuthorize.value().contains("naverPermissionEvaluator.hasAlarmPermission"));
        assertTrue(preAuthorize.value().contains("PERMISSION_ALARM_EDIT_ALARM_ONLY_MANAGER"));
    }

    private static AlarmApplication application(String serviceName, String applicationName, String applicationType) {
        return argThat(application -> serviceName.equals(application.getServiceName())
                && applicationName.equals(application.getApplicationName())
                && applicationType.equals(application.getApplicationType()));
    }

    private AlarmRuleV2 rule(String serviceName, String applicationName) {
        AlarmRuleV2 rule = new AlarmRuleV2();
        rule.setServiceName(serviceName);
        rule.setApplicationName(applicationName);
        return rule;
    }
}
