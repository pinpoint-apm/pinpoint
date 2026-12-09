package com.navercorp.pinpoint.web.dao;

import com.navercorp.pinpoint.common.server.bo.SqlUidMetaDataBo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;

import java.util.Collection;
import java.util.List;

public interface SqlUidMetaDataDao {
    List<SqlUidMetaDataBo> getSqlUidMetaData(ServiceUid serviceUid, String agentId, long time, byte[] sqlUid);

    /**
     * Batch variant of {@link #getSqlUidMetaData(ServiceUid, String, long, byte[])}.
     * The returned list is in the iteration order of {@code keys}; a key with no matching
     * row yields an empty list at the same position.
     */
    List<List<SqlUidMetaDataBo>> getSqlUidMetaData(Collection<SqlUidMetaDataKey> keys);

    record SqlUidMetaDataKey(ServiceUid serviceUid, String agentId, long agentStartTime, byte[] sqlUid) {
    }
}
