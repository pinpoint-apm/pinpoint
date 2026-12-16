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
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao.ApiMetaDataKey;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao.SqlMetaDataKey;
import com.navercorp.pinpoint.web.dao.SqlUidMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlUidMetaDataDao.SqlUidMetaDataKey;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao.StringMetaDataKey;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter.MetaData;
import com.navercorp.pinpoint.web.trace.service.MetaDataAccessor.UidLookupKey;
import com.navercorp.pinpoint.web.trace.span.Align;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.Collections;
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

    /**
     * Collects the lookups of the aligns, then loads them in a single batch per metadata type.
     */
    public MetaDataAccessor prefetch(List<Align> aligns) {
        final MetaDataQueries queries = collect(aligns);
        return prefetch(queries);
    }

    MetaDataQueries collect(List<Align> aligns) {
        Objects.requireNonNull(aligns, "aligns");

        final MetaDataQueries queries = new MetaDataQueries();
        for (Align align : aligns) {
            collect(queries, align);
        }
        return queries;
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
        if (metaDataFilter == null) {
            return false;
        }
        return metaDataFilter.filter(align, MetaData.SQL);
    }

    MetaDataAccessor prefetch(MetaDataQueries queries) {
        Objects.requireNonNull(queries, "queries");

        return new MetaDataAccessor(
                batchSqlUidMetaData(queries.getSqlUidQueries()),
                batch(queries.getSqlQueries(), sqlMetaDataDao::getSqlMetaData),
                batch(queries.getStringQueries(), stringMetaDataDao::getStringMetaData),
                batch(queries.getApiQueries(), apiMetaDataDao::getApiMetaData));
    }

    private MetaDataTable<UidLookupKey, SqlUidMetaDataBo> batchSqlUidMetaData(Map<UidLookupKey, SqlUidMetaDataDao.SqlUidMetaDataKey> queries) {
        if (queries.isEmpty()) {
            return MetaDataTable.empty();
        }
        List<List<SqlUidMetaDataBo>> results = sqlUidMetaDataDao.getSqlUidMetaData(queries.values());
        return MetaDataTable.zip(queries.keySet(), results);
    }

    private static <K, V> MetaDataTable<K, V> batch(Collection<K> keys, Function<Collection<K>, List<List<V>>> loader) {
        if (keys.isEmpty()) {
            return MetaDataTable.empty();
        }
        List<List<V>> results = loader.apply(keys);
        return MetaDataTable.zip(keys, results);
    }

    /**
     * The metadata lookups of a single prefetch, deduplicated by the lookup key.
     */
    static final class MetaDataQueries {
        // insertion-ordered so the DAO input stays aligned with the lookup keys.
        // SqlUidMetaDataKey holds a byte[] and cannot be a lookup key
        private final Map<UidLookupKey, SqlUidMetaDataKey> sqlUidQueries = new LinkedHashMap<>();
        // the DAO key is the lookup key
        private final Set<SqlMetaDataKey> sqlQueries = new LinkedHashSet<>();
        private final Set<StringMetaDataKey> stringQueries = new LinkedHashSet<>();
        private final Set<ApiMetaDataKey> apiQueries = new LinkedHashSet<>();

        void addSqlUid(ServiceUid serviceUid, String agentId, long agentStartTime, byte[] sqlUid) {
            sqlUidQueries.putIfAbsent(
                    new UidLookupKey(serviceUid, agentId, agentStartTime, ByteBuffer.wrap(sqlUid)),
                    new SqlUidMetaDataKey(serviceUid, agentId, agentStartTime, sqlUid));
        }

        void addSql(ServiceUid serviceUid, String agentId, long agentStartTime, int sqlId) {
            sqlQueries.add(new SqlMetaDataKey(serviceUid, agentId, agentStartTime, sqlId));
        }

        void addString(ServiceUid serviceUid, String agentId, long agentStartTime, int stringId) {
            stringQueries.add(new StringMetaDataKey(serviceUid, agentId, agentStartTime, stringId));
        }

        void addApi(ServiceUid serviceUid, String agentId, long agentStartTime, int apiId) {
            apiQueries.add(new ApiMetaDataKey(serviceUid, agentId, agentStartTime, apiId));
        }

        Map<UidLookupKey, SqlUidMetaDataKey> getSqlUidQueries() {
            return sqlUidQueries;
        }

        Set<SqlMetaDataKey> getSqlQueries() {
            return Collections.unmodifiableSet(sqlQueries);
        }

        Set<StringMetaDataKey> getStringQueries() {
            return Collections.unmodifiableSet(stringQueries);
        }

        Set<ApiMetaDataKey> getApiQueries() {
            return Collections.unmodifiableSet(apiQueries);
        }
    }
}
