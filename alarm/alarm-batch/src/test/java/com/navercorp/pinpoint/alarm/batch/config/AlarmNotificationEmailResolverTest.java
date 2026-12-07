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
package com.navercorp.pinpoint.alarm.batch.config;

import com.navercorp.pinpoint.alarm.batch.dao.UserGroupEmailDao;
import com.navercorp.pinpoint.alarm.sender.UserGroupEmailResolver;
import com.navercorp.pinpoint.user.service.UserGroupService;
import com.navercorp.pinpoint.user.util.DefaultUserInfoDecoder;
import com.navercorp.pinpoint.user.util.UserInfoDecoder;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which lookup an email notification resolves its recipients through, and what those addresses
 * look like on the way out.
 *
 * <p>The sender takes the choice as one resolver, so a deployment that has the user module
 * keeps using it and one that does not reads the same rows through the query in this module.
 * Both are present here because a context's bean set is not what this decides on; the two
 * arguments are.
 */
class AlarmNotificationEmailResolverTest {

    private static final UserInfoDecoder EMPTY_DECODER = DefaultUserInfoDecoder.EMPTY_USER_INFO_DECODER;

    private final UserGroupService userGroupService = mock(UserGroupService.class);
    private final UserGroupEmailDao userGroupEmailDao = mock(UserGroupEmailDao.class);

    @Test
    void theUserModuleIsUsedWhenTheContextHasIt() {
        when(userGroupService.selectEmailOfMember("group-a")).thenReturn(List.of("service@pinpoint.example"));

        UserGroupEmailResolver resolver = AlarmNotificationConfiguration.emailResolver(
                userGroupService, userGroupEmailDao, EMPTY_DECODER);

        assertEquals(List.of("service@pinpoint.example"), resolver.resolveEmails("group-a"));
        verify(userGroupService).selectEmailOfMember("group-a");
        verifyNoInteractions(userGroupEmailDao);
    }

    @Test
    void theQueryIsUsedWhenItDoesNot() {
        when(userGroupEmailDao.selectEmailOfMember("group-a")).thenReturn(List.of("query@pinpoint.example"));

        UserGroupEmailResolver resolver = AlarmNotificationConfiguration.emailResolver(
                null, userGroupEmailDao, EMPTY_DECODER);

        assertEquals(List.of("query@pinpoint.example"), resolver.resolveEmails("group-a"));
        verify(userGroupEmailDao).selectEmailOfMember("group-a");
    }

    // The service decodes what it reads, so an installation that stores addresses encoded hands
    // the sender usable ones. The query reads the same column, and a resolver that returned it
    // raw would start up fine and then fail to deliver, which is the harder failure to notice.
    @Test
    void theQueryResultIsDecodedTheWayTheServiceDecodesIt() {
        List<String> stored = List.of("b25lQHBpbnBvaW50LmV4YW1wbGU=", "dHdvQHBpbnBvaW50LmV4YW1wbGU=");
        List<String> decoded = List.of("one@pinpoint.example", "two@pinpoint.example");
        when(userGroupEmailDao.selectEmailOfMember("group-a")).thenReturn(stored);

        UserInfoDecoder decoder = mock(UserInfoDecoder.class);
        when(decoder.decodeEmailList(stored)).thenReturn(decoded);

        UserGroupEmailResolver resolver = AlarmNotificationConfiguration.emailResolver(
                null, userGroupEmailDao, decoder);

        assertEquals(decoded, resolver.resolveEmails("group-a"));
    }

    // The service already decoded its own result, and decoding it a second time would either
    // throw or change a usable address.
    @Test
    void theServiceResultIsNotDecodedAgain() {
        when(userGroupService.selectEmailOfMember("group-a")).thenReturn(List.of("service@pinpoint.example"));

        UserInfoDecoder decoder = mock(UserInfoDecoder.class);

        UserGroupEmailResolver resolver = AlarmNotificationConfiguration.emailResolver(
                userGroupService, userGroupEmailDao, decoder);

        assertEquals(List.of("service@pinpoint.example"), resolver.resolveEmails("group-a"));
        verifyNoInteractions(decoder);
    }

    // A sender that resolves nobody would send to nobody, and the delivery would be recorded as
    // sent. Failing here names the setting instead, at startup.
    @Test
    void aSenderWithNoLookupAtAllFailsInsteadOfResolvingToNobody() {
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> AlarmNotificationConfiguration.emailResolver(null, null, EMPTY_DECODER));

        assertTrue(thrown.getMessage().contains("alarm.email.sender"), thrown.getMessage());
    }
}
