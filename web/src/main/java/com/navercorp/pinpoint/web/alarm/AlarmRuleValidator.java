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

package com.navercorp.pinpoint.web.alarm;

import com.navercorp.pinpoint.alarm.web.service.AlarmResourceNotFoundException;
import com.navercorp.pinpoint.alarm.web.service.UserGroupMembershipValidator;
import com.navercorp.pinpoint.web.alarm.vo.Rule;
import com.navercorp.pinpoint.web.dao.AlarmDao;

import java.util.Objects;

public class AlarmRuleValidator {

    private final AlarmDao alarmDao;
    private final UserGroupMembershipValidator membershipValidator;

    public AlarmRuleValidator(AlarmDao alarmDao, UserGroupMembershipValidator membershipValidator) {
        this.alarmDao = Objects.requireNonNull(alarmDao, "alarmDao");
        this.membershipValidator = Objects.requireNonNull(membershipValidator, "membershipValidator");
    }

    public void validateInsert(Rule rule) {
        validateRecipients(null, rule);
    }

    public void validateUpdate(Rule rule) {
        validateRecipients(requireRule(rule.getRuleId(), rule.getApplicationName()), rule);
    }

    /**
     * A rule of another application is reported as missing, so the response does not reveal that it exists.
     */
    public Rule requireRule(String ruleId, String applicationName) {
        Rule storedRule = alarmDao.selectRuleByRuleId(ruleId);
        if (storedRule == null || !Objects.equals(storedRule.getApplicationName(), applicationName)) {
            throw new AlarmResourceNotFoundException("Rule not found");
        }
        return storedRule;
    }

    private void validateRecipients(Rule before, Rule after) {
        if (reachesNewRecipients(before, after)) {
            membershipValidator.validate(after.getUserGroupId());
        }
    }

    static boolean reachesNewRecipients(Rule before, Rule after) {
        if (!after.isSmsSend() && !after.isEmailSend()) {
            return false;
        }
        if (before == null || !Objects.equals(before.getUserGroupId(), after.getUserGroupId())) {
            return true;
        }
        return (after.isSmsSend() && !before.isSmsSend()) || (after.isEmailSend() && !before.isEmailSend());
    }
}
