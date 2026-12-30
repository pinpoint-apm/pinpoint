package com.navercorp.pinpoint.common.profiler.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class TransactionIdV2Test {

    // base64url of the bytes 0x00 ~ 0x0f
    private static final String ENCODED = "AAECAwQFBgcICQoLDA0ODw";
    private static final long HIGH = 0x0001020304050607L;
    private static final long LOW = 0x08090a0b0c0d0e0fL;

    @Test
    public void v1Format() {
        TransactionId transactionId = new TransactionIdV2(HIGH, LOW);

        Assertions.assertEquals(ENCODED, transactionId.getAgentId());
        Assertions.assertEquals(2, transactionId.getAgentStartTime());
        Assertions.assertEquals(0, transactionId.getTransactionSequence());
        Assertions.assertEquals(ENCODED + "^2^0", transactionId.getId());
        Assertions.assertEquals(ENCODED + "^2^0", TransactionIdUtils.formatString(transactionId));
    }

    @Test
    public void isReservedVersion() {
        Assertions.assertFalse(TransactionIdV2.isReservedVersion(-1));
        Assertions.assertFalse(TransactionIdV2.isReservedVersion(0));
        Assertions.assertTrue(TransactionIdV2.isReservedVersion(1));
        Assertions.assertTrue(TransactionIdV2.isReservedVersion(2));
        Assertions.assertTrue(TransactionIdV2.isReservedVersion(255));
        Assertions.assertFalse(TransactionIdV2.isReservedVersion(256));
        Assertions.assertFalse(TransactionIdV2.isReservedVersion(System.currentTimeMillis()));
    }

    @Test
    public void equals_all16Bytes() {
        Assertions.assertEquals(new TransactionIdV2(HIGH, LOW), new TransactionIdV2(HIGH, LOW));
        Assertions.assertNotEquals(new TransactionIdV2(HIGH, LOW), new TransactionIdV2(HIGH + 1, LOW));
        Assertions.assertNotEquals(new TransactionIdV2(HIGH, LOW), new TransactionIdV2(HIGH, LOW + 1));
    }

    @Test
    public void parse_v2() {
        TransactionId transactionId = TransactionIdUtils.parseTransactionId(ENCODED + "^2^0");

        Assertions.assertEquals(new TransactionIdV2(HIGH, LOW), transactionId);
        TransactionIdV2 v2 = (TransactionIdV2) transactionId;
        Assertions.assertEquals(HIGH, v2.getHigh());
        Assertions.assertEquals(LOW, v2.getLow());
    }

    @Test
    public void parse_v2_sequenceIsNotPartOfId() {
        TransactionId transactionId = TransactionIdUtils.parseTransactionId(ENCODED + "^2^7");

        Assertions.assertEquals(new TransactionIdV2(HIGH, LOW), transactionId);
        Assertions.assertEquals(ENCODED + "^2^0", transactionId.getId());
    }

    @Test
    public void parse_v1_agentIdOf22Chars() {
        // the agentId has the shape of a V2 id, the agentStartTime decides the version
        TransactionId transactionId = TransactionIdUtils.parseTransactionId(ENCODED + "^1700000000000^3");
        Assertions.assertEquals(TransactionIdV1.class, transactionId.getClass());

        TransactionId startTimeZero = TransactionIdUtils.parseTransactionId(ENCODED + "^0^3");
        Assertions.assertEquals(TransactionIdV1.class, startTimeZero.getClass());
    }

    @Test
    public void parse_v2_malformed() {
        // rejected, not handled as V1
        assertRejected("agentId^2^0");
        // not a base64url char
        assertRejected("AAECAwQFBgcICQoLDA0OD.^2^0");
        // not canonical: 'x' has the same upper 2 bits as 'w', the lower 4 bits are unused
        assertRejected("AAECAwQFBgcICQoLDA0ODx^2^0");
    }

    @Test
    public void parse_unknownVersion() {
        assertRejected(ENCODED + "^1^0");
        assertRejected(ENCODED + "^3^0");
        assertRejected(ENCODED + "^255^0");
        assertRejected("agentId^100^1");
    }

    private void assertRejected(String transactionId) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> TransactionIdUtils.parseTransactionId(transactionId));
    }
}
