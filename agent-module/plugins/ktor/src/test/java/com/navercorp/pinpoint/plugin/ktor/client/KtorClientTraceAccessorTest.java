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

package com.navercorp.pinpoint.plugin.ktor.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

class KtorClientTraceAccessorTest {

    @Test
    void setGetHolderRoundTrip() {
        TestAccessor accessor = new TestAccessor();
        KtorClientTraceHolder holder = mock(KtorClientTraceHolder.class);

        assertNull(accessor._$PINPOINT$_getKtorClientTrace());

        accessor._$PINPOINT$_setKtorClientTrace(holder);
        assertSame(holder, accessor._$PINPOINT$_getKtorClientTrace());

        accessor._$PINPOINT$_setKtorClientTrace(null);
        assertNull(accessor._$PINPOINT$_getKtorClientTrace());
    }

    private static class TestAccessor implements KtorClientTraceAccessor {
        private KtorClientTraceHolder holder;

        @Override
        public void _$PINPOINT$_setKtorClientTrace(Object holder) {
            this.holder = (KtorClientTraceHolder) holder;
        }

        @Override
        public KtorClientTraceHolder _$PINPOINT$_getKtorClientTrace() {
            return holder;
        }
    }
}
