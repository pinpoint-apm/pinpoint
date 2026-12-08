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
package com.navercorp.pinpoint.alarm.service;

import com.navercorp.pinpoint.alarm.dao.AlarmChannelBindingDao;
import com.navercorp.pinpoint.alarm.dao.AlarmHistoryV2Dao;
import com.navercorp.pinpoint.alarm.dao.AlarmNotificationOutboxDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleLocalConfigDao;
import com.navercorp.pinpoint.alarm.dao.AlarmRuleV2Dao;
import com.navercorp.pinpoint.alarm.dao.AlarmStateDao;
import com.navercorp.pinpoint.alarm.vo.AlarmApplication;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlarmRuleDeleterTest {

    private final AlarmRuleV2Dao ruleDao = mock(AlarmRuleV2Dao.class);
    private final AlarmHistoryV2Dao historyDao = mock(AlarmHistoryV2Dao.class);
    private final AlarmRuleDeleter deleter = new AlarmRuleDeleter(ruleDao, mock(AlarmRuleLocalConfigDao.class),
            mock(AlarmChannelBindingDao.class), historyDao, mock(AlarmNotificationOutboxDao.class),
            mock(AlarmStateDao.class));

    @Test
    void deleteRule_deletesTheRuleBeforeItsDependants() {
        when(ruleDao.deleteRule(7L)).thenReturn(1);

        assertTrue(deleter.deleteRule(7L));

        InOrder order = inOrder(ruleDao, historyDao);
        order.verify(ruleDao).deleteRule(7L);
        order.verify(historyDao).deleteByRuleId(7L);
    }

    @Test
    void deleteRule_leavesTheDependantsOfARuleAlreadyGone() {
        when(ruleDao.deleteRule(7L)).thenReturn(0);

        assertFalse(deleter.deleteRule(7L));
        verify(historyDao, never()).deleteByRuleId(any());
    }

    @Test
    void deleteRulesByService_runsTheStepBetweenTheRuleRowsAndTheirDependants() {
        when(ruleDao.selectRuleIdsByService("svc")).thenReturn(List.of(11L, 12L));
        Runnable between = mock(Runnable.class);

        deleter.deleteRulesByService("svc", between);

        InOrder order = inOrder(ruleDao, between, historyDao);
        order.verify(ruleDao).deleteByIds(List.of(11L, 12L));
        order.verify(between).run();
        order.verify(historyDao).deleteByRuleIds(List.of(11L, 12L));
    }

    @Test
    void deleteRulesByService_noRules() {
        when(ruleDao.selectRuleIdsByService("svc")).thenReturn(List.of());
        Runnable between = mock(Runnable.class);

        deleter.deleteRulesByService("svc", between);

        verify(between).run();
        verify(ruleDao, never()).deleteByIds(any());
        verify(historyDao, never()).deleteByRuleIds(any());
    }

    @Test
    void deleteRulesByApplication_deletesTheRulesBeforeTheirDependants() {
        when(ruleDao.selectRuleIdsByApplication("svc", "app", "javascript")).thenReturn(List.of(11L, 12L));

        assertEquals(2, deleter.deleteRulesByApplication(new AlarmApplication("svc", "app", "javascript")));

        InOrder order = inOrder(ruleDao, historyDao);
        order.verify(ruleDao).deleteByIds(List.of(11L, 12L));
        order.verify(historyDao).deleteByRuleIds(List.of(11L, 12L));
    }
}
