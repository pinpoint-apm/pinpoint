package com.navercorp.pinpoint.web.dao;

import com.navercorp.pinpoint.common.server.bo.SqlUidMetaDataBo;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public interface SqlUidMetaDataDao {
    List<SqlUidMetaDataBo> getSqlUidMetaData(ServiceUid serviceUid, String agentId, long time, byte[] sqlUid);

    /**
     * Batch variant of {@link #getSqlUidMetaData(ServiceUid, String, long, byte[])}.
     * The returned list is in the iteration order of {@code keys}; a key with no matching
     * row yields an empty list at the same position.
     */
    List<List<SqlUidMetaDataBo>> getSqlUidMetaData(Collection<SqlUidMetaDataKey> keys);

    /**
     * Compares the {@code sqlUid} by its content, so that the key can be used as a lookup key.
     */
    record SqlUidMetaDataKey(ServiceUid serviceUid, String agentId, long agentStartTime, byte[] sqlUid) {

        public SqlUidMetaDataKey {
            Objects.requireNonNull(serviceUid, "serviceUid");
            Objects.requireNonNull(agentId, "agentId");
            Objects.requireNonNull(sqlUid, "sqlUid");
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            SqlUidMetaDataKey that = (SqlUidMetaDataKey) o;
            return agentStartTime == that.agentStartTime && Arrays.equals(sqlUid, that.sqlUid) && agentId.equals(that.agentId) && serviceUid.equals(that.serviceUid);
        }

        @Override
        public int hashCode() {
            int result = serviceUid.hashCode();
            result = 31 * result + agentId.hashCode();
            result = 31 * result + Long.hashCode(agentStartTime);
            result = 31 * result + Arrays.hashCode(sqlUid);
            return result;
        }

        @Override
        public String toString() {
            return "SqlUidMetaDataKey{" +
                    "serviceUid=" + serviceUid +
                    ", agentId='" + agentId + '\'' +
                    ", agentStartTime=" + agentStartTime +
                    ", sqlUid=" + Arrays.toString(sqlUid) +
                    '}';
        }
    }
}
