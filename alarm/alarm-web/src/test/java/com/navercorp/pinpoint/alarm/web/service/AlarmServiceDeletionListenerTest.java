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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlarmServiceDeletionListenerTest {

    private final AlarmTemplateDao templateDao = mock(AlarmTemplateDao.class);
    private final AlarmRuleDeleter ruleDeleter = mock(AlarmRuleDeleter.class);
    private final AlarmNotificationChannelDao channelDao = mock(AlarmNotificationChannelDao.class);
    private final AlarmTemplateService templateService = mock(AlarmTemplateService.class);
    private final AlarmChannelService channelService = mock(AlarmChannelService.class);

    private final AlarmServiceDeletionListener listener = new AlarmServiceDeletionListener(
            templateDao, ruleDeleter, channelDao, templateService, channelService);

    @Test
    void deletesTemplatesLowestIdFirstThenRulesWithChannelsBetweenRowsAndDependants() {
        when(templateDao.selectByService("svc")).thenReturn(List.of(template(9L), template(3L)));
        when(channelDao.selectIdsByServiceName("svc")).thenReturn(List.of(4L));

        listener.onServiceDelete(new Service("svc", 1));

        ArgumentCaptor<Runnable> between = ArgumentCaptor.forClass(Runnable.class);
        InOrder order = inOrder(ruleDeleter, templateService);
        order.verify(templateService).markTemplateDeleted(3L);
        order.verify(templateService).markTemplateDeleted(9L);
        order.verify(ruleDeleter).deleteRulesByService(eq("svc"), between.capture());
        verify(channelService, never()).removeChannels(any());
        between.getValue().run();
        verify(channelService).removeChannels(List.of(4L));
    }

    private static AlarmTemplate template(Long id) {
        AlarmTemplate template = new AlarmTemplate();
        template.setId(id);
        template.setServiceName("svc");
        return template;
    }
}
