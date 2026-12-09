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

import com.navercorp.pinpoint.common.server.bo.AnnotationBo;
import com.navercorp.pinpoint.common.server.bo.SqlUidMetaDataBo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.server.util.AnnotationUtils;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.util.AnnotationKeyUtils;
import com.navercorp.pinpoint.common.util.BytesStringStringValue;
import com.navercorp.pinpoint.common.util.IntStringStringValue;
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlUidMetaDataDao;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter.MetaData;
import com.navercorp.pinpoint.web.trace.service.MetaDataAccessor.UidLookupKey;
import com.navercorp.pinpoint.web.trace.span.Align;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Collects every SQL/SQL-UID/String/API metadata lookup needed to resolve the given aligns and
 * loads them in a single batch per metadata type, instead of issuing one HBase Get per align.
 * The annotation callbacks of {@link SpanServiceImpl} then read the resolved metadata from the returned
 * {@link MetaDataAccessor} rather than calling the DAOs one row at a time (N+1).
 * <p>
 * The collecting conditions must match the lookups of the callbacks,
 * a lookup that is not collected here resolves to an empty list.
 */
@Component
public class MetaDataPrefetcher {

    private final SqlMetaDataDao sqlMetaDataDao;
    private final SqlUidMetaDataDao sqlUidMetaDataDao;
    private final StringMetaDataDao stringMetaDataDao;
    private final ApiMetaDataDao apiMetaDataDao;

    private final MetaDataFilter metaDataFilter;

    public MetaDataPrefetcher(SqlMetaDataDao sqlMetaDataDao,
                              SqlUidMetaDataDao sqlUidMetaDataDao,
                              StringMetaDataDao stringMetaDataDao,
                              ApiMetaDataDao apiMetaDataDao,
                              Optional<MetaDataFilter> metaDataFilter) {
        this.sqlMetaDataDao = Objects.requireNonNull(sqlMetaDataDao, "sqlMetaDataDao");
        this.sqlUidMetaDataDao = Objects.requireNonNull(sqlUidMetaDataDao, "sqlUidMetaDataDao");
        this.stringMetaDataDao = Objects.requireNonNull(stringMetaDataDao, "stringMetaDataDao");
        this.apiMetaDataDao = Objects.requireNonNull(apiMetaDataDao, "apiMetaDataDao");
        this.metaDataFilter = Objects.requireNonNull(metaDataFilter, "metaDataFilter").orElse(null);
    }

    public MetaDataAccessor prefetch(List<Align> aligns) {
        Objects.requireNonNull(aligns, "aligns");

        final MetaDataQueries queries = new MetaDataQueries();
        for (Align align : aligns) {
            collect(queries, align);
        }
        return new MetaDataAccessor(
                batchSqlUidMetaData(queries.sqlUidQueries),
                batch(queries.sqlQueries, sqlMetaDataDao::getSqlMetaData),
                batch(queries.stringQueries, stringMetaDataDao::getStringMetaData),
                batch(queries.apiQueries, apiMetaDataDao::getApiMetaData));
    }

    private void collect(MetaDataQueries queries, Align align) {
        final ServiceUid serviceUid = align.getServiceUid();
        final String agentId = align.getAgentId();
        final long agentStartTime = align.getAgentStartTime();

        final List<AnnotationBo> annotationBoList = align.getAnnotationBoList();
        if (annotationBoList != null && !isSqlMetaDataFiltered(align)) {
            AnnotationBo sqlUidAnnotation = AnnotationUtils.findAnnotation(annotationBoList, AnnotationKey.SQL_UID.getCode());
            if (sqlUidAnnotation != null) {
                final byte[] sqlUid = ((BytesStringStringValue) sqlUidAnnotation.getValue()).getBytesValue();
                queries.addSqlUid(serviceUid, agentId, agentStartTime, sqlUid);
            }

            AnnotationBo sqlIdAnnotation = AnnotationUtils.findAnnotation(annotationBoList, AnnotationKey.SQL_ID.getCode());
            if (sqlIdAnnotation != null) {
                final int sqlId = ((IntStringStringValue) sqlIdAnnotation.getValue()).getIntValue();
                queries.addSql(serviceUid, agentId, agentStartTime, sqlId);
            }
        }

        if (annotationBoList != null) {
            List<AnnotationBo> cachedStringAnnotations = AnnotationUtils.findAnnotations(annotationBoList,
                    e -> AnnotationKeyUtils.isCachedArgsKey(e.getKey()));
            for (AnnotationBo annotationBo : cachedStringAnnotations) {
                queries.addString(serviceUid, agentId, agentStartTime, (Integer) annotationBo.getValue());
            }
        }

        // exception class name is resolved via StringMetaData (legacy, non-OTel spans only)
        if (align.hasException() && !align.isOpenTelemetry()) {
            queries.addString(serviceUid, agentId, agentStartTime, align.getExceptionInfo().id());
        }

        // Dynamic API metadata: collect a key whenever
        // SpanServiceImpl#transitionDynamicApiId would hit the accessor. Only the annotation-backed apiId==0 case
        // short-circuits before the lookup, so it is the sole exclusion here.
        final int apiId = align.getApiId();
        if (apiId != 0 || annotationBoList == null || AnnotationUtils.findApiAnnotation(annotationBoList) == null) {
            queries.addApi(serviceUid, agentId, agentStartTime, apiId);
        }
    }

    private boolean isSqlMetaDataFiltered(Align align) {
        return metaDataFilter != null && metaDataFilter.filter(align, MetaData.SQL);
    }

    private Map<UidLookupKey, List<SqlUidMetaDataBo>> batchSqlUidMetaData(Map<UidLookupKey, SqlUidMetaDataDao.SqlUidMetaDataKey> queries) {
        if (queries.isEmpty()) {
            return Map.of();
        }
        List<List<SqlUidMetaDataBo>> results = sqlUidMetaDataDao.getSqlUidMetaData(queries.values());
        return zip(queries.keySet(), results);
    }

    private static <K, V> Map<K, List<V>> batch(Collection<K> keys, Function<Collection<K>, List<List<V>>> loader) {
        if (keys.isEmpty()) {
            return Map.of();
        }
        List<List<V>> results = loader.apply(keys);
        return zip(keys, results);
    }

    // keys and values must be in the same iteration order
    private static <K, V> Map<K, List<V>> zip(Collection<K> keys, List<List<V>> values) {
        if (keys.size() != values.size()) {
            throw new IllegalStateException("batch metadata result size mismatch keys:" + keys.size() + " values:" + values.size());
        }
        Map<K, List<V>> map = new HashMap<>(keys.size());
        int index = 0;
        for (K key : keys) {
            map.put(key, values.get(index++));
        }
        return map;
    }

    /**
     * The lookups of a single prefetch, deduplicated by the lookup key.
     */
    private static final class MetaDataQueries {
        // insertion-ordered so the DAO input stays aligned with the lookup keys.
        // SqlUidMetaDataKey holds a byte[] and cannot be a lookup key
        private final Map<UidLookupKey, SqlUidMetaDataDao.SqlUidMetaDataKey> sqlUidQueries = new LinkedHashMap<>();
        // the DAO key is the lookup key
        private final Set<SqlMetaDataDao.SqlMetaDataKey> sqlQueries = new LinkedHashSet<>();
        private final Set<StringMetaDataDao.StringMetaDataKey> stringQueries = new LinkedHashSet<>();
        private final Set<ApiMetaDataDao.ApiMetaDataKey> apiQueries = new LinkedHashSet<>();

        void addSqlUid(ServiceUid serviceUid, String agentId, long agentStartTime, byte[] sqlUid) {
            sqlUidQueries.putIfAbsent(
                    new UidLookupKey(serviceUid, agentId, agentStartTime, ByteBuffer.wrap(sqlUid)),
                    new SqlUidMetaDataDao.SqlUidMetaDataKey(serviceUid, agentId, agentStartTime, sqlUid));
        }

        void addSql(ServiceUid serviceUid, String agentId, long agentStartTime, int sqlId) {
            sqlQueries.add(new SqlMetaDataDao.SqlMetaDataKey(serviceUid, agentId, agentStartTime, sqlId));
        }

        void addString(ServiceUid serviceUid, String agentId, long agentStartTime, int stringId) {
            stringQueries.add(new StringMetaDataDao.StringMetaDataKey(serviceUid, agentId, agentStartTime, stringId));
        }

        void addApi(ServiceUid serviceUid, String agentId, long agentStartTime, int apiId) {
            apiQueries.add(new ApiMetaDataDao.ApiMetaDataKey(serviceUid, agentId, agentStartTime, apiId));
        }
    }
}
