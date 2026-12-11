/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package com.navercorp.pinpoint.user.dao.mysql;

import com.navercorp.pinpoint.user.vo.User;
import com.navercorp.pinpoint.user.vo.UserGroup;
import com.navercorp.pinpoint.user.vo.UserGroupMember;
import com.navercorp.pinpoint.user.vo.UserPhoneInfo;
import org.apache.ibatis.type.TypeAliasRegistry;

/**
 * The type aliases the user mappers name, for every session factory that loads them.
 */
public final class UserMyBatisTypeAliases {

    private UserMyBatisTypeAliases() {
    }

    public static void register(TypeAliasRegistry typeAliasRegistry) {
        typeAliasRegistry.registerAlias(UserGroup.class);
        typeAliasRegistry.registerAlias(UserGroupMember.class);
        typeAliasRegistry.registerAlias(User.class);
        typeAliasRegistry.registerAlias(UserPhoneInfo.class);
    }
}
