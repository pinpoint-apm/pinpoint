/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.trace.service;

import com.navercorp.pinpoint.common.server.bo.ApiMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.SqlMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.SqlUidMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.StringMetaDataBo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao.ApiMetaDataKey;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao.SqlMetaDataKey;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao.StringMetaDataKey;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;

/**
 * Request-scoped view over metadata prefetched by {@link MetaDataPrefetcher#prefetch(List)}.
 * A missing key resolves to an empty list, matching the single-row DAO semantics.
 */
public final class MetaDataAccessor {
    private final MetaDataTable<UidLookupKey, SqlUidMetaDataBo> sqlUidMetaData;
    private final MetaDataTable<SqlMetaDataKey, SqlMetaDataBo> sqlMetaData;
    private final MetaDataTable<StringMetaDataKey, StringMetaDataBo> stringMetaData;
    private final MetaDataTable<ApiMetaDataKey, ApiMetaDataBo> apiMetaData;

    MetaDataAccessor(MetaDataTable<UidLookupKey, SqlUidMetaDataBo> sqlUidMetaData,
                     MetaDataTable<SqlMetaDataKey, SqlMetaDataBo> sqlMetaData,
                     MetaDataTable<StringMetaDataKey, StringMetaDataBo> stringMetaData,
                     MetaDataTable<ApiMetaDataKey, ApiMetaDataBo> apiMetaData) {
        this.sqlUidMetaData = Objects.requireNonNull(sqlUidMetaData, "sqlUidMetaData");
        this.sqlMetaData = Objects.requireNonNull(sqlMetaData, "sqlMetaData");
        this.stringMetaData = Objects.requireNonNull(stringMetaData, "stringMetaData");
        this.apiMetaData = Objects.requireNonNull(apiMetaData, "apiMetaData");
    }

    public List<SqlUidMetaDataBo> getSqlUidMetaData(ServiceUid serviceUid, String agentId, long time, byte[] sqlUid) {
        return sqlUidMetaData.get(new UidLookupKey(serviceUid, agentId, time, ByteBuffer.wrap(sqlUid)));
    }

    public List<SqlMetaDataBo> getSqlMetaData(ServiceUid serviceUid, String agentId, long time, int sqlId) {
        return sqlMetaData.get(new SqlMetaDataKey(serviceUid, agentId, time, sqlId));
    }

    public List<StringMetaDataBo> getStringMetaData(ServiceUid serviceUid, String agentId, long time, int stringId) {
        return stringMetaData.get(new StringMetaDataKey(serviceUid, agentId, time, stringId));
    }

    public List<ApiMetaDataBo> getApiMetaData(ServiceUid serviceUid, String agentId, long time, int apiId) {
        return apiMetaData.get(new ApiMetaDataKey(serviceUid, agentId, time, apiId));
    }

    // SqlUidMetaDataKey holds a byte[], the uid is wrapped for the content based equality
    record UidLookupKey(ServiceUid serviceUid, String agentId, long agentStartTime, ByteBuffer sqlUid) {
    }
}
