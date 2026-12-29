package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AdvancedScanResultConsumer;
import org.apache.hadoop.hbase.client.AsyncConnection;
import org.apache.hadoop.hbase.client.AsyncTable;
import org.apache.hadoop.hbase.client.AsyncTableBuilder;
import org.apache.hadoop.hbase.client.ScanResultConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HbaseAsyncTableFactoryTest {

    private static final TableName TABLE = TableName.valueOf("table");

    @SuppressWarnings("unchecked")
    @Test
    void getTable() {
        AsyncTable<AdvancedScanResultConsumer> table = mock(AsyncTable.class);
        AsyncTableBuilder<AdvancedScanResultConsumer> builder = mock(AsyncTableBuilder.class);
        when(builder.build()).thenReturn(table);
        AsyncConnection connection = mock(AsyncConnection.class);
        when(connection.getTableBuilder(TABLE)).thenReturn(builder);
        AsyncTableCustomizer customizer = mock(AsyncTableCustomizer.class);

        AsyncTableFactory factory = new HbaseAsyncTableFactory(connection, customizer);

        assertThat(factory.getTable(TABLE)).isSameAs(table);
        verify(customizer).customize(builder);
    }

    @SuppressWarnings("unchecked")
    @Test
    void getTable_pool() {
        ExecutorService pool = mock(ExecutorService.class);
        AsyncTable<ScanResultConsumer> table = mock(AsyncTable.class);
        AsyncTableBuilder<ScanResultConsumer> builder = mock(AsyncTableBuilder.class);
        when(builder.build()).thenReturn(table);
        AsyncConnection connection = mock(AsyncConnection.class);
        when(connection.getTableBuilder(TABLE, pool)).thenReturn(builder);
        AsyncTableCustomizer customizer = mock(AsyncTableCustomizer.class);

        AsyncTableFactory factory = new HbaseAsyncTableFactory(connection, customizer);

        assertThat(factory.getTable(TABLE, pool)).isSameAs(table);
        verify(customizer).customize(builder);
    }

    @SuppressWarnings("unchecked")
    @Test
    void getTable_createsTableOnEveryCall() {
        AsyncTable<AdvancedScanResultConsumer> table = mock(AsyncTable.class);
        AsyncConnection connection = mockConnection(table);

        AsyncTableFactory factory = new HbaseAsyncTableFactory(connection, new DefaultAsyncTableCustomizer());
        factory.getTable(TABLE);
        factory.getTable(TABLE);

        verify(connection, times(2)).getTableBuilder(TABLE);
    }

    /**
     * The factory must work in a context where caching is enabled without any cache bean of its own,
     * and factories of different connections must not hand out each other's table.
     */
    @Test
    void getTable_cachingContext() {
        new ApplicationContextRunner()
                .withUserConfiguration(CachingContext.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AsyncTableFactory factoryA = context.getBean("factoryA", AsyncTableFactory.class);
                    AsyncTableFactory factoryB = context.getBean("factoryB", AsyncTableFactory.class);

                    assertThat(factoryA.getTable(TABLE)).isSameAs(context.getBean("tableA"));
                    assertThat(factoryB.getTable(TABLE)).isSameAs(context.getBean("tableB"));
                });
    }

    @SuppressWarnings("unchecked")
    private static AsyncConnection mockConnection(AsyncTable<AdvancedScanResultConsumer> table) {
        AsyncTableBuilder<AdvancedScanResultConsumer> builder = mock(AsyncTableBuilder.class);
        when(builder.build()).thenReturn(table);
        AsyncConnection connection = mock(AsyncConnection.class);
        when(connection.getTableBuilder(TABLE)).thenReturn(builder);
        return connection;
    }

    @Configuration
    @EnableCaching
    static class CachingContext {

        @Bean
        public CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }

        @SuppressWarnings("unchecked")
        @Bean
        public AsyncTable<AdvancedScanResultConsumer> tableA() {
            return mock(AsyncTable.class);
        }

        @SuppressWarnings("unchecked")
        @Bean
        public AsyncTable<AdvancedScanResultConsumer> tableB() {
            return mock(AsyncTable.class);
        }

        @Bean
        public AsyncConnection connectionA(@Qualifier("tableA") AsyncTable<AdvancedScanResultConsumer> table) {
            return mockConnection(table);
        }

        @Bean
        public AsyncConnection connectionB(@Qualifier("tableB") AsyncTable<AdvancedScanResultConsumer> table) {
            return mockConnection(table);
        }

        @Bean
        public AsyncTableFactory factoryA(@Qualifier("connectionA") AsyncConnection connection) {
            return new HbaseAsyncTableFactory(connection, new DefaultAsyncTableCustomizer());
        }

        @Bean
        public AsyncTableFactory factoryB(@Qualifier("connectionB") AsyncConnection connection) {
            return new HbaseAsyncTableFactory(connection, new DefaultAsyncTableCustomizer());
        }
    }
}
