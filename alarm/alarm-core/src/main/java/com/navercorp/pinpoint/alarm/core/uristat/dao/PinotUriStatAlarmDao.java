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
package com.navercorp.pinpoint.alarm.core.uristat.dao;

import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatAlarmQuery;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatLine;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatLineQuery;
import com.navercorp.pinpoint.alarm.core.uristat.vo.UriStatTotals;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.resilience.annotation.Retryable;

import java.util.List;
import java.util.Objects;

/**
 * Reads the URI stats the collector writes to pinot. The statements are in the same mapper
 * directory as the agent stat ones, so the session factory that loads those loads these.
 */
@Retryable(maxRetries = 2, includes = Exception.class)
public class PinotUriStatAlarmDao {

    private static final String NAMESPACE = PinotUriStatAlarmDao.class.getName() + ".";

    private final SqlSessionTemplate syncTemplate;

    public PinotUriStatAlarmDao(SqlSessionTemplate syncTemplate) {
        this.syncTemplate = Objects.requireNonNull(syncTemplate, "syncTemplate");
    }

    public UriStatTotals selectTotals(UriStatAlarmQuery query) {
        return syncTemplate.selectOne(NAMESPACE + "selectTotals", query);
    }

    public List<UriStatLine> selectLines(UriStatLineQuery query) {
        return syncTemplate.selectList(NAMESPACE + "selectLines", query);
    }
}
