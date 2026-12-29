package com.navercorp.pinpoint.common.hbase.config;

import com.navercorp.pinpoint.common.hbase.async.BatchAsyncHbasePutWriter;
import com.navercorp.pinpoint.common.hbase.async.HbasePutWriter;
import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AsyncBufferedMutator;
import org.apache.hadoop.hbase.client.AsyncBufferedMutatorBuilder;
import org.apache.hadoop.hbase.client.AsyncConnection;
import org.apache.hadoop.hbase.client.Mutation;
import org.apache.hadoop.hbase.client.Put;
import org.apache.hadoop.hbase.util.Bytes;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HbasePutWriterConfigurationTest {

    private static final TableName TABLE = TableName.valueOf("table");

    private final Put put = new Put(Bytes.toBytes("row"));

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(HbaseConfig.class, HbasePutWriterConfiguration.class);

    @Test
    void asyncBufferedMutator_sharesMutatorOfTable() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(BatchAsyncHbasePutWriter.class);

            HbasePutWriter putWriter = context.getBean("hbasePutWriter", HbasePutWriter.class);
            HbasePutWriter spanPutWriter = context.getBean("spanPutWriter", HbasePutWriter.class);
            putWriter.put(TABLE, put);
            putWriter.put(TABLE, put);
            spanPutWriter.put(TABLE, put);

            AsyncConnection connection = context.getBean(AsyncConnection.class);
            verify(connection, times(1)).getBufferedMutatorBuilder(TABLE);
            AsyncBufferedMutator mutator = context.getBean(AsyncBufferedMutator.class);
            verify(mutator, times(3)).mutate(put);
        });
    }

    @Test
    void asyncBufferedMutator_bindsProperties() {
        contextRunner
                .withPropertyValues(
                        "hbase.client.put-writer.async-buffered-mutator.writeBufferSize=64KB",
                        "hbase.client.put-writer.async-buffered-mutator.maxMutations=7",
                        "hbase.client.put-writer.async-buffered-mutator.writeBufferPeriodicFlush=30ms")
                .run(context -> {
                    HbasePutWriter putWriter = context.getBean("hbasePutWriter", HbasePutWriter.class);
                    putWriter.put(TABLE, put);

                    AsyncBufferedMutatorBuilder builder = context.getBean(AsyncBufferedMutatorBuilder.class);
                    verify(builder).setWriteBufferSize(64 * 1024);
                    verify(builder).setMaxMutations(7);
                    verify(builder).setWriteBufferPeriodicFlush(Duration.ofMillis(30).toNanos(), TimeUnit.NANOSECONDS);
                });
    }

    @Test
    void asyncBufferedMutator_bindsNumberAsMilliseconds() {
        // the value of a property file written before writeBufferPeriodicFlush became a Duration
        contextRunner
                .withPropertyValues("hbase.client.put-writer.async-buffered-mutator.writeBufferPeriodicFlush=250")
                .run(context -> {
                    HbasePutWriter putWriter = context.getBean("hbasePutWriter", HbasePutWriter.class);
                    putWriter.put(TABLE, put);

                    AsyncBufferedMutatorBuilder builder = context.getBean(AsyncBufferedMutatorBuilder.class);
                    verify(builder).setWriteBufferPeriodicFlush(Duration.ofMillis(250).toNanos(), TimeUnit.NANOSECONDS);
                });
    }

    @Test
    void asyncBufferedMutator_rejectsNumberOfPutsAsWriteBufferSize() {
        // writeBufferSize is a size: 100 is 100 bytes, which would flush every put on its own
        contextRunner
                .withPropertyValues("hbase.client.put-writer.async-buffered-mutator.writeBufferSize=100")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class)
                            .rootCause()
                            .hasMessageContaining("writeBufferSize");
                });
    }

    @Test
    void asyncBufferedMutator_rejectsPeriodicFlushOff() {
        contextRunner
                .withPropertyValues("hbase.client.put-writer.async-buffered-mutator.writeBufferPeriodicFlush=0")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class)
                            .rootCause()
                            .hasMessageContaining("writeBufferPeriodicFlush");
                });
    }

    @Test
    void asyncBufferedMutator_flushesBeforeConnectionClose() {
        contextRunner.run(context -> {
            HbasePutWriter putWriter = context.getBean("hbasePutWriter", HbasePutWriter.class);
            putWriter.put(TABLE, put);

            AsyncBufferedMutator mutator = context.getBean(AsyncBufferedMutator.class);
            AsyncConnection connection = context.getBean(AsyncConnection.class);

            context.close();

            InOrder inOrder = inOrder(mutator, connection);
            inOrder.verify(mutator).close();
            inOrder.verify(connection).close();
        });
    }

    @Configuration
    @EnableConfigurationProperties
    static class HbaseConfig {

        @Bean(destroyMethod = "")
        public AsyncBufferedMutator asyncBufferedMutator() {
            AsyncBufferedMutator mutator = mock(AsyncBufferedMutator.class);
            when(mutator.mutate(any(Mutation.class))).thenReturn(CompletableFuture.completedFuture(null));
            return mutator;
        }

        @Bean(destroyMethod = "")
        public AsyncBufferedMutatorBuilder asyncBufferedMutatorBuilder(AsyncBufferedMutator mutator) {
            AsyncBufferedMutatorBuilder builder = mock(AsyncBufferedMutatorBuilder.class);
            when(builder.build()).thenReturn(mutator);
            return builder;
        }

        // closed by the context like the AsyncConnection of the application
        @Bean
        public AsyncConnection hbaseAsyncConnection(AsyncBufferedMutatorBuilder builder) {
            AsyncConnection connection = mock(AsyncConnection.class);
            when(connection.getBufferedMutatorBuilder(any(TableName.class))).thenReturn(builder);
            return connection;
        }
    }
}
