/*
 * Copyright 2023 NAVER Corp.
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
 *
 */

package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AdvancedScanResultConsumer;
import org.apache.hadoop.hbase.client.AsyncConnection;
import org.apache.hadoop.hbase.client.AsyncTable;
import org.apache.hadoop.hbase.client.AsyncTableBuilder;
import org.apache.hadoop.hbase.client.ScanResultConsumer;

import java.util.Objects;
import java.util.concurrent.ExecutorService;

/**
 * Creates a new AsyncTable on every call.
 * An AsyncTable is an immutable view of the connection that holds no resource of its own,
 * so there is nothing to gain from caching it.
 */
public class HbaseAsyncTableFactory implements AsyncTableFactory {

    private final AsyncConnection connection;
    private final AsyncTableCustomizer customizer;

    public HbaseAsyncTableFactory(AsyncConnection connection, AsyncTableCustomizer customizer) {
        this.connection = Objects.requireNonNull(connection, "connection");
        this.customizer = Objects.requireNonNull(customizer, "customizer");
    }

    @Override
    public AsyncTable<AdvancedScanResultConsumer> getTable(TableName tableName) {
        AsyncTableBuilder<AdvancedScanResultConsumer> builder = connection.getTableBuilder(tableName);
        this.customizer.customize(builder);
        return builder.build();
    }

    @Override
    public AsyncTable<ScanResultConsumer> getTable(TableName tableName, ExecutorService pool) {
        AsyncTableBuilder<ScanResultConsumer> builder = connection.getTableBuilder(tableName, pool);
        this.customizer.customize(builder);
        return builder.build();
    }

}
