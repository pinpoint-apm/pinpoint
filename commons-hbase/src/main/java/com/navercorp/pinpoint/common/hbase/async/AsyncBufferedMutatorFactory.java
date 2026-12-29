package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AsyncBufferedMutator;

import java.util.concurrent.ExecutorService;

/**
 * Creates a new {@link AsyncBufferedMutator} on every call.
 * The caller owns the mutator: keep it to share its buffer, and close it to flush the buffer.
 */
public interface AsyncBufferedMutatorFactory {

    AsyncBufferedMutator getBufferedMutator(TableName tableName, ExecutorService pool);

    AsyncBufferedMutator getBufferedMutator(TableName tableName);
}
