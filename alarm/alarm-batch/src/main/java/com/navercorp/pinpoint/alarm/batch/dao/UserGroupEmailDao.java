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
package com.navercorp.pinpoint.alarm.batch.dao;

import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Reads the email addresses of the members of a user group.
 *
 * <p>The user tables belong to the web, and this process runs without the user module, so the
 * one lookup an email notification needs is declared here rather than reached through
 * {@code UserGroupService}. The statement is the one the web's UserGroupMapper runs for the
 * same purpose and stays identical to it, so a group resolves to the same members whichever
 * process sends its alarm. The addresses are decoded the same way too: the caller passes these
 * results through the context's {@code UserInfoDecoder}, as the service does, and an
 * installation that keeps the default decoder uses them as they are stored.
 */
public interface UserGroupEmailDao {

    List<String> selectEmailOfMember(@Param("userGroupId") String userGroupId);
}
