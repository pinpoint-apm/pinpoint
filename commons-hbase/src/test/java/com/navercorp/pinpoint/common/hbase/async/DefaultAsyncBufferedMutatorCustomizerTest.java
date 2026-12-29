package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.client.AsyncBufferedMutatorBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DefaultAsyncBufferedMutatorCustomizerTest {

    @Test
    void customize_default() {
        AsyncBufferedMutatorBuilder builder = mock(AsyncBufferedMutatorBuilder.class);

        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();

        customizer.customize(builder);

        verify(builder).setWriteBufferSize(128 * 1024);
        verify(builder).setMaxMutations(100);
        verify(builder).setWriteBufferPeriodicFlush(Duration.ofMillis(100).toNanos(), TimeUnit.NANOSECONDS);
    }

    @Test
    void customize() {
        AsyncBufferedMutatorBuilder builder = mock(AsyncBufferedMutatorBuilder.class);

        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();
        customizer.setWriteBufferSize(DataSize.ofKilobytes(64));
        customizer.setMaxMutations(200);
        customizer.setWriteBufferPeriodicFlush(Duration.ofMillis(400));

        customizer.customize(builder);

        verify(builder).setWriteBufferSize(64 * 1024);
        verify(builder).setMaxMutations(200);
        verify(builder).setWriteBufferPeriodicFlush(Duration.ofMillis(400).toNanos(), TimeUnit.NANOSECONDS);
    }

    @Test
    void setWriteBufferSize_rejectsSizeBelowMinimum() {
        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();

        // a number of puts given as the size: every put would be flushed on its own
        assertThatThrownBy(() -> customizer.setWriteBufferSize(DataSize.ofBytes(100)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> customizer.setWriteBufferSize(DataSize.ofBytes(1023)))
                .isInstanceOf(IllegalArgumentException.class);

        customizer.setWriteBufferSize(DataSize.ofKilobytes(1));
    }

    @Test
    void setMaxMutations_rejectsNonPositive() {
        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();

        assertThatThrownBy(() -> customizer.setMaxMutations(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> customizer.setMaxMutations(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void setWriteBufferPeriodicFlush_rejectsNonPositive() {
        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();

        // 0 or a negative value turns the periodic flush of AsyncBufferedMutator off
        assertThatThrownBy(() -> customizer.setWriteBufferPeriodicFlush(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> customizer.setWriteBufferPeriodicFlush(Duration.ofMillis(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void customize_keepsPeriodicFlushBelowMillisecond() {
        AsyncBufferedMutatorBuilder builder = mock(AsyncBufferedMutatorBuilder.class);

        DefaultAsyncBufferedMutatorCustomizer customizer = new DefaultAsyncBufferedMutatorCustomizer();
        customizer.setWriteBufferPeriodicFlush(Duration.ofNanos(500_000));

        customizer.customize(builder);

        // 0 in milliseconds would turn the periodic flush off
        verify(builder).setWriteBufferPeriodicFlush(500_000, TimeUnit.NANOSECONDS);
    }

}
