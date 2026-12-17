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
import com.navercorp.pinpoint.common.server.bo.SqlMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.SqlUidMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.StringMetaDataBo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.util.BytesStringStringValue;
import com.navercorp.pinpoint.common.util.IntStringStringValue;
import com.navercorp.pinpoint.web.dao.ApiMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlMetaDataDao;
import com.navercorp.pinpoint.web.dao.SqlUidMetaDataDao;
import com.navercorp.pinpoint.web.dao.StringMetaDataDao;
import com.navercorp.pinpoint.web.trace.security.MetaDataFilter;
import com.navercorp.pinpoint.web.trace.span.Align;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MetaDataPrefetcherTest {

    private static final ServiceUid SERVICE_UID = ServiceUid.DEFAULT;
    private static final String AGENT_ID = "agentId";
    private static final long AGENT_START_TIME = 1000L;

    private SqlMetaDataDao sqlMetaDataDao;
    private SqlUidMetaDataDao sqlUidMetaDataDao;
    private StringMetaDataDao stringMetaDataDao;
    private ApiMetaDataDao apiMetaDataDao;

    @BeforeEach
    void setUp() {
        sqlMetaDataDao = mock(SqlMetaDataDao.class);
        sqlUidMetaDataDao = mock(SqlUidMetaDataDao.class);
        stringMetaDataDao = mock(StringMetaDataDao.class);
        apiMetaDataDao = mock(ApiMetaDataDao.class);

        // not found for every key
        when(sqlMetaDataDao.getSqlMetaData(anyCollection())).thenAnswer(MetaDataPrefetcherTest::emptyResults);
        when(sqlUidMetaDataDao.getSqlUidMetaData(anyCollection())).thenAnswer(MetaDataPrefetcherTest::emptyResults);
        when(stringMetaDataDao.getStringMetaData(anyCollection())).thenAnswer(MetaDataPrefetcherTest::emptyResults);
        when(apiMetaDataDao.getApiMetaData(anyCollection())).thenAnswer(MetaDataPrefetcherTest::emptyResults);
    }

    private static <T> List<List<T>> emptyResults(InvocationOnMock invocation) {
        Collection<?> keys = invocation.getArgument(0);
        List<List<T>> results = new ArrayList<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            results.add(List.of());
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    private static <T> ArgumentCaptor<Collection<T>> newCaptor() {
        return ArgumentCaptor.forClass(Collection.class);
    }

    private MetaDataPrefetcher newPrefetcher(MetaDataFilter metaDataFilter) {
        return new MetaDataPrefetcher(sqlMetaDataDao, sqlUidMetaDataDao, stringMetaDataDao, apiMetaDataDao, Optional.ofNullable(metaDataFilter));
    }

    private PrefetchedMetaData prefetch(MetaDataFilter metaDataFilter, List<Align> aligns) {
        return newPrefetcher(metaDataFilter).prefetch(aligns);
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

    @Test
    void prefetch_empty() {
        PrefetchedMetaData prefetched = prefetch(null, List.of());

        verifyNoInteractions(sqlMetaDataDao, sqlUidMetaDataDao, stringMetaDataDao, apiMetaDataDao);
        assertThat(prefetched.getSqlMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1)).isEmpty();
        assertThat(prefetched.getSqlUidMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, new byte[]{1})).isEmpty();
        assertThat(prefetched.getStringMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1)).isEmpty();
        assertThat(prefetched.getApiMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1)).isEmpty();
    }

    @Test
    void prefetch_sql_deduplicated() {
        SqlMetaDataBo sql1 = new SqlMetaDataBo(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1, "select 1");
        SqlMetaDataBo sql2 = new SqlMetaDataBo(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 2, "select 2");
        when(sqlMetaDataDao.getSqlMetaData(anyCollection())).thenReturn(List.of(List.of(sql1), List.of(sql2)));

        List<Align> aligns = List.of(
                newAlign(10, List.of(sqlIdAnnotation(1))),
                newAlign(10, List.of(sqlIdAnnotation(2))),
                newAlign(10, List.of(sqlIdAnnotation(1))));

        PrefetchedMetaData prefetched = prefetch(null, aligns);

        ArgumentCaptor<Collection<SqlMetaDataDao.SqlMetaDataKey>> captor = newCaptor();
        verify(sqlMetaDataDao).getSqlMetaData(captor.capture());
        // the same key is looked up once, in the order of the first appearance
        assertThat(captor.getValue()).containsExactly(
                new SqlMetaDataDao.SqlMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1),
                new SqlMetaDataDao.SqlMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 2));

        assertThat(prefetched.getSqlMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 1)).containsExactly(sql1);
        assertThat(prefetched.getSqlMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 2)).containsExactly(sql2);
        assertThat(prefetched.getSqlMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 3)).isEmpty();
    }

    @Test
    void prefetch_sqlUid_byContent() {
        byte[] sqlUid = new byte[16];
        sqlUid[0] = 1;
        SqlUidMetaDataBo sqlUidMetaData = new SqlUidMetaDataBo(SERVICE_UID, AGENT_ID, AGENT_START_TIME, sqlUid, "select 1");
        when(sqlUidMetaDataDao.getSqlUidMetaData(anyCollection())).thenReturn(List.of(List.of(sqlUidMetaData)));

        List<Align> aligns = List.of(
                newAlign(10, List.of(sqlUidAnnotation(sqlUid))),
                newAlign(10, List.of(sqlUidAnnotation(sqlUid.clone()))));

        PrefetchedMetaData prefetched = prefetch(null, aligns);

        ArgumentCaptor<Collection<SqlUidMetaDataDao.SqlUidMetaDataKey>> captor = newCaptor();
        verify(sqlUidMetaDataDao).getSqlUidMetaData(captor.capture());
        assertThat(captor.getValue()).hasSize(1);

        // looked up by the content of the uid, not by the array instance
        assertThat(prefetched.getSqlUidMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, sqlUid.clone())).containsExactly(sqlUidMetaData);
    }

    @Test
    void prefetch_sql_filtered() {
        MetaDataFilter metaDataFilter = mock(MetaDataFilter.class);
        Align align = newAlign(10, List.of(sqlIdAnnotation(1), sqlUidAnnotation(new byte[]{1})));
        when(metaDataFilter.filter(align, MetaDataFilter.MetaData.SQL)).thenReturn(true);

        prefetch(metaDataFilter, List.of(align));

        verify(sqlMetaDataDao, never()).getSqlMetaData(anyCollection());
        verify(sqlUidMetaDataDao, never()).getSqlUidMetaData(anyCollection());
    }

    @Test
    void prefetch_exceptionClassName() {
        StringMetaDataBo stringMetaData = new StringMetaDataBo(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 7, "java.lang.RuntimeException");
        when(stringMetaDataDao.getStringMetaData(anyCollection())).thenReturn(List.of(List.of(stringMetaData)));

        Align align = newAlign(10, null);
        when(align.hasException()).thenReturn(true);
        when(align.getExceptionInfo()).thenReturn(new ExceptionInfo(7, "message"));

        Align otelAlign = newAlign(10, null);
        when(otelAlign.hasException()).thenReturn(true);
        when(otelAlign.isOpenTelemetry()).thenReturn(true);

        PrefetchedMetaData prefetched = prefetch(null, List.of(align, otelAlign));

        ArgumentCaptor<Collection<StringMetaDataDao.StringMetaDataKey>> captor = newCaptor();
        verify(stringMetaDataDao).getStringMetaData(captor.capture());
        assertThat(captor.getValue()).containsExactly(
                new StringMetaDataDao.StringMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 7));
        assertThat(prefetched.getStringMetaData(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 7)).containsExactly(stringMetaData);
    }

    @Test
    void prefetch_api() {
        List<Align> aligns = List.of(
                newAlign(10, null),
                newAlign(20, List.of()),
                newAlign(10, null));

        prefetch(null, aligns);

        ArgumentCaptor<Collection<ApiMetaDataDao.ApiMetaDataKey>> captor = newCaptor();
        verify(apiMetaDataDao).getApiMetaData(captor.capture());
        assertThat(captor.getValue()).containsExactly(
                new ApiMetaDataDao.ApiMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 10),
                new ApiMetaDataDao.ApiMetaDataKey(SERVICE_UID, AGENT_ID, AGENT_START_TIME, 20));
    }
}
