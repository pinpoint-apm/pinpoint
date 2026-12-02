/*
 * Copyright 2026 NAVER Corp.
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
 */
package com.navercorp.pinpoint.alarm.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AlarmNumberUtilsTest {

    @Test
    void twoDecimalsAtMostWithoutTrailingZeros() {
        assertEquals("40.99", AlarmNumberUtils.format(40.98925754941743));
        assertEquals("7", AlarmNumberUtils.format(7.0));
        assertEquals("0.5", AlarmNumberUtils.format(0.5));
        assertEquals("500.01", AlarmNumberUtils.format(500.005));
        assertEquals("", AlarmNumberUtils.format(null));
        assertEquals("NaN", AlarmNumberUtils.format(Double.NaN));
    }

    @Test
    void aWiderScaleKeepsTheDigitsThatTellTwoValuesApart() {
        assertEquals("80.004", AlarmNumberUtils.format(80.004, 3));
    }

    @Test
    void aValueThatWouldReadAsItsThresholdGetsTheDecimalsToTellThemApart() {
        assertEquals("99.999", AlarmNumberUtils.format(99.9991, 100.0));
        assertEquals("500.004", AlarmNumberUtils.format(500.004, 500.0));
        assertEquals("612.47", AlarmNumberUtils.format(612.4712, 500.0));
        assertEquals("500", AlarmNumberUtils.format(500.0, 500.0));
        assertEquals("7", AlarmNumberUtils.format(7.0, null));
    }
}
