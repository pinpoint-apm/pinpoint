/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.plugin.anthropic;

import com.anthropic.core.http.StreamResponse;

import java.util.Iterator;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Replaces the {@code $this_map} of the outermost StreamResponse wrapper, the stream that the wrapper maps, so that
 * what the SDK throws while it reads the stream passes through {@link AnthropicStreamState#onError}: an I/O failure, an SSE
 * error event, a event that an inner wrapper cannot map. They are thrown under the wrapper's {@code $transform},
 * which therefore never sees them. The end of the stream passes through {@link AnthropicStreamState#onClose}.
 * <p>
 * The elements, the exceptions and close() are the delegate's. Only reading the next element is observed: an exception
 * of the caller's own code that consumes the stream is thrown above this stream, and is not the call's.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class FailureObservingStreamResponse implements StreamResponse<Object> {
    private final StreamResponse delegate;
    private final AnthropicStreamState state;

    public FailureObservingStreamResponse(StreamResponse delegate, AnthropicStreamState state) {
        this.delegate = delegate;
        this.state = state;
    }

    @Override
    public Stream<Object> stream() {
        final Stream<Object> source = delegate.stream();
        final Iterator<Object> elements = new FailureObservingIterator(source.iterator(), state);
        // as the SDK makes a stream of its sequence: ordered, of unknown size, sequential. Closing it closes the source.
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(elements, Spliterator.ORDERED), false)
                .onClose(source::close);
    }

    @Override
    public void close() {
        delegate.close();
    }

    private static final class FailureObservingIterator implements Iterator<Object> {
        private final Iterator<Object> delegate;
        private final AnthropicStreamState state;

        private FailureObservingIterator(Iterator<Object> delegate, AnthropicStreamState state) {
            this.delegate = delegate;
            this.state = state;
        }

        @Override
        public boolean hasNext() {
            final boolean hasNext;
            try {
                hasNext = delegate.hasNext();
            } catch (Throwable th) {
                // rethrown as it is: the SDK's Kotlin code throws checked exceptions (an IOException) undeclared
                state.onError(th);
                throw th;
            }
            if (!hasNext) {
                // the end of the stream ends the call as closing it does: message_stop may never have come
                state.onClose();
            }
            return hasNext;
        }

        @Override
        public Object next() {
            try {
                return delegate.next();
            } catch (Throwable th) {
                state.onError(th);
                throw th;
            }
        }
    }
}
