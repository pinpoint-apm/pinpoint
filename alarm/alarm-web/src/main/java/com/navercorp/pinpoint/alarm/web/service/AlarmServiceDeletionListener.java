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

import com.navercorp.pinpoint.alarm.dao.AlarmNotificationChannelDao;
import com.navercorp.pinpoint.alarm.dao.AlarmTemplateDao;
import com.navercorp.pinpoint.alarm.service.AlarmRuleDeleter;
import com.navercorp.pinpoint.alarm.vo.AlarmTemplate;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.service.service.ServiceDeletionListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Deletes the alarm data of a deleted service. It takes rows in the order the other writers
 * do: templates lowest id first, then rules, then channels, then bindings.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AlarmServiceDeletionListener implements ServiceDeletionListener {
    private final AlarmTemplateDao templateDao;
    private final AlarmRuleDeleter ruleDeleter;
    private final AlarmNotificationChannelDao channelDao;
    private final AlarmTemplateService templateService;
    private final AlarmChannelService channelService;

    public AlarmServiceDeletionListener(AlarmTemplateDao templateDao,
                                        AlarmRuleDeleter ruleDeleter,
                                        AlarmNotificationChannelDao channelDao,
                                        AlarmTemplateService templateService,
                                        AlarmChannelService channelService) {
        this.templateDao = Objects.requireNonNull(templateDao, "templateDao");
        this.ruleDeleter = Objects.requireNonNull(ruleDeleter, "ruleDeleter");
        this.channelDao = Objects.requireNonNull(channelDao, "channelDao");
        this.templateService = Objects.requireNonNull(templateService, "templateService");
        this.channelService = Objects.requireNonNull(channelService, "channelService");
    }

    @Override
    @Transactional(transactionManager = "transactionManager", rollbackFor = Exception.class)
    public void onServiceDelete(Service service) {
        String serviceName = service.getServiceName();
        templateDao.selectByService(serviceName).stream()
                .map(AlarmTemplate::getId)
                .sorted()
                .forEach(templateService::markTemplateDeleted);
        ruleDeleter.deleteRulesByService(serviceName,
                () -> channelService.removeChannels(channelDao.selectIdsByServiceName(serviceName)));
    }
}
