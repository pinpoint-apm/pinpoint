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
import com.navercorp.pinpoint.alarm.vo.AlarmChannelOwnerType;

import java.util.List;
import java.util.Objects;

/**
 * Removes a rule together with everything that points at it.
 * <p>
 * Every path deletes the rule row first and its dependants after it, the order the evaluation
 * batch locks them in. A path that took the same rows in the opposite order could deadlock
 * with the batch.
 */
public class AlarmRuleDeleter {

    private final AlarmRuleV2Dao ruleDao;
    private final AlarmRuleLocalConfigDao localConfigDao;
    private final AlarmChannelBindingDao channelBindingDao;
    private final AlarmHistoryV2Dao historyDao;
    private final AlarmNotificationOutboxDao outboxDao;
    private final AlarmStateDao stateDao;

    public AlarmRuleDeleter(AlarmRuleV2Dao ruleDao,
                            AlarmRuleLocalConfigDao localConfigDao,
                            AlarmChannelBindingDao channelBindingDao,
                            AlarmHistoryV2Dao historyDao,
                            AlarmNotificationOutboxDao outboxDao,
                            AlarmStateDao stateDao) {
        this.ruleDao = Objects.requireNonNull(ruleDao, "ruleDao");
        this.localConfigDao = Objects.requireNonNull(localConfigDao, "localConfigDao");
        this.channelBindingDao = Objects.requireNonNull(channelBindingDao, "channelBindingDao");
        this.historyDao = Objects.requireNonNull(historyDao, "historyDao");
        this.outboxDao = Objects.requireNonNull(outboxDao, "outboxDao");
        this.stateDao = Objects.requireNonNull(stateDao, "stateDao");
    }

    /**
     * @return false when the rule was already gone
     */
    public boolean deleteRule(Long id) {
        if (ruleDao.deleteRule(id) == 0) {
            return false;
        }
        outboxDao.deleteByRuleId(id);
        historyDao.deleteByRuleId(id);
        channelBindingDao.deleteByOwner(AlarmChannelOwnerType.RULE, id);
        localConfigDao.delete(id);
        stateDao.deleteByRuleId(id);
        return true;
    }

    /**
     * Resolves the rule ids once without a lock, then deletes by those ids.
     */
    public int deleteRulesByApplication(AlarmApplication application) {
        List<Long> ruleIds = ruleDao.selectRuleIdsByApplication(application.getServiceName(),
                application.getApplicationName(), application.getApplicationType());
        deleteRuleRows(ruleIds);
        deleteDependants(ruleIds);
        return ruleIds.size();
    }

    /**
     * Deletes the rules of every application of one service. {@code betweenRowsAndDependants}
     * runs after the rule rows go and before their dependants do.
     */
    public void deleteRulesByService(String serviceName, Runnable betweenRowsAndDependants) {
        List<Long> ruleIds = ruleDao.selectRuleIdsByService(serviceName);
        deleteRuleRows(ruleIds);
        betweenRowsAndDependants.run();
        deleteDependants(ruleIds);
    }

    private void deleteRuleRows(List<Long> ruleIds) {
        if (!ruleIds.isEmpty()) {
            ruleDao.deleteByIds(ruleIds);
        }
    }

    private void deleteDependants(List<Long> ruleIds) {
        if (ruleIds.isEmpty()) {
            return;
        }
        outboxDao.deleteByRuleIds(ruleIds);
        historyDao.deleteByRuleIds(ruleIds);
        channelBindingDao.deleteRuleBindingsByRuleIds(ruleIds);
        localConfigDao.deleteByRuleIds(ruleIds);
        stateDao.deleteByRuleIds(ruleIds);
    }

    /**
     * How many rules {@link #deleteRulesByApplication} would delete. The delete is permanent and
     * nothing restores it, so a dry run reports the count before anyone runs the real one.
     */
    public int countRulesByApplication(AlarmApplication application) {
        return ruleDao.selectRuleIdsByApplication(application.getServiceName(),
                application.getApplicationName(), application.getApplicationType()).size();
    }
}
