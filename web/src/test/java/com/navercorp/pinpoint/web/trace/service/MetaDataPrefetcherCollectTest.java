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
package com.navercorp.pinpoint.web.trace.service;

import com.navercorp.pinpoint.common.server.bo.AnnotationBo;
import com.navercorp.pinpoint.common.server.bo.ExceptionInfo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.util.BytesStringStringValue;
import com.navercorp.pinpoint.common.util.IntStringStringValue;
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao;
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao.ApiMetaDataKey;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao.SqlMetaDataKey;
import com.navercorp.pinpoint.web.dao.SqlUidMetaDataDao;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao.StringMetaDataKey;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter;
import com.navercorp.pinpoint.web.trace.service.MetaDataPrefetcher.MetaDataQueries;
import com.navercorp.pinpoint.web.trace.span.Align;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MetaDataPrefetcherCollectTest {

    private static final ServiceUid SERVICE_UID = ServiceUid.DEFAULT;
    private static final String AGENT_ID = "agentId";
    private static final long AGENT_START_TIME = 1000L;

    // the DAOs are not used by collect()
    private final MetaDataPrefetcher prefetcher = newPrefetcher(Optional.empty());

    private static MetaDataPrefetcher newPrefetcher(Optional<MetaDataFilter> metaDataFilter) {
        return new MetaDataPrefetcher(mock(SqlMetaDataDao.class), mock(SqlUidMetaDataDao.class),
                mock(StringMetaDataDao.class), mock(ApiMetaDataDao.class), metaDataFilter);
    }

    private Align newAlign(int apiId, List<AnnotationBo> annotationBoList) {
        Align align = mock(Align.class);
        when(align.getServiceUid()).thenReturn(SERVICE_UID);
        when(align.getAgentId()).thenReturn(AGENT_ID);
        when(align.getAgentStartTime()).thenReturn(AGENT_START_TIME);
        when(align.getApiId()).thenReturn(apiId);
        when(align.getAnnotationBoList()).thenReturn(annotationBoList);
        return align;
    }

    private AnnotationBo sqlIdAnnotation(int sqlId) {
        return AnnotationBo.of(AnnotationKey.SQL_ID.getCode(), new IntStringStringValue(sqlId, null, null));
    }

    private AnnotationBo sqlUidAnnotation(byte[] sqlUid) {
        return AnnotationBo.of(AnnotationKey.SQL_UID.getCode(), new BytesStringStringValue(sqlUid, null, null));
    }

    private static SqlMetaDataKey sqlKey(int sqlId) {
        return new SqlMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, sqlId);
    }

    private static ApiMetaDataKey apiKey(int apiId) {
        return new ApiMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, apiId);
    }

    @Test
    void collect_empty() {
        MetaDataQueries queries = prefetcher.collect(List.of());

        assertThat(queries.getSqlQueries()).isEmpty();
        assertThat(queries.getSqlUidQueries()).isEmpty();
        assertThat(queries.getStringQueries()).isEmpty();
        assertThat(queries.getApiQueries()).isEmpty();
    }

    @Test
    void collect_sql_deduplicated() {
        MetaDataQueries queries = prefetcher.collect(List.of(
                newAlign(10, List.of(sqlIdAnnotation(1))),
                newAlign(10, List.of(sqlIdAnnotation(2))),
                newAlign(10, List.of(sqlIdAnnotation(1)))));

        // the same key is collected once, in the order of the first appearance
        assertThat(queries.getSqlQueries()).containsExactly(sqlKey(1), sqlKey(2));
        assertThat(queries.getSqlUidQueries()).isEmpty();
    }

    @Test
    void collect_sqlUid_byContent() {
        byte[] sqlUid = new byte[16];
        sqlUid[0] = 1;

        MetaDataQueries queries = prefetcher.collect(List.of(
                newAlign(10, List.of(sqlUidAnnotation(sqlUid))),
                newAlign(10, List.of(sqlUidAnnotation(sqlUid.clone())))));

        // deduplicated by the content of the uid, not by the array instance
        assertThat(queries.getSqlUidQueries()).hasSize(1);
        assertThat(queries.getSqlQueries()).isEmpty();
    }

    @Test
    void collect_sql_filtered() {
        MetaDataFilter metaDataFilter = mock(MetaDataFilter.class);
        Align align = newAlign(10, List.of(sqlIdAnnotation(1), sqlUidAnnotation(new byte[]{1})));
        when(metaDataFilter.filter(align, MetaDataFilter.MetaData.SQL)).thenReturn(true);

        MetaDataQueries queries = newPrefetcher(Optional.of(metaDataFilter)).collect(List.of(align));

        assertThat(queries.getSqlQueries()).isEmpty();
        assertThat(queries.getSqlUidQueries()).isEmpty();
        // the api lookup is not filtered
        assertThat(queries.getApiQueries()).containsExactly(apiKey(10));
    }

    @Test
    void collect_exceptionClassName() {
        Align align = newAlign(10, null);
        when(align.hasException()).thenReturn(true);
        when(align.getExceptionInfo()).thenReturn(new ExceptionInfo(7, "message"));

        Align otelAlign = newAlign(10, null);
        when(otelAlign.hasException()).thenReturn(true);
        when(otelAlign.isOpenTelemetry()).thenReturn(true);

        MetaDataQueries queries = prefetcher.collect(List.of(align, otelAlign));

        // only the non-OTel span resolves the exception class name via StringMetaData
        assertThat(queries.getStringQueries()).containsExactly(
                new StringMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 7));
    }

    @Test
    void collect_api() {
        MetaDataQueries queries = prefetcher.collect(List.of(
                newAlign(10, null),
                newAlign(20, List.of()),
                newAlign(10, null)));

        assertThat(queries.getApiQueries()).containsExactly(apiKey(10), apiKey(20));
    }
}
