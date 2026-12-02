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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;

/**
 * How an alarm prints a number, in the message and in its detail lines alike.
 */
public final class AlarmNumberUtils {

    private static final int DEFAULT_SCALE = 2;
    /** Past this a difference between a value and a threshold is double noise, not data. */
    private static final int MAX_SCALE = 10;

    private AlarmNumberUtils() {
    }

    /** Two decimals at most and no trailing zeros: 7.0 reads 7, 40.98925 reads 40.99. */
    public static String format(Double value) {
        return format(value, DEFAULT_SCALE);
    }

    public static String format(Double value, int scale) {
        if (value == null) {
            return "";
        }
        if (!Double.isFinite(value)) {
            return String.valueOf(value);
        }
        return round(value, scale).stripTrailingZeros().toPlainString();
    }

    /** The value with as many decimals as it takes not to read as the threshold it differs from. */
    public static String format(double value, Double threshold) {
        return format(value, displayScale(value, threshold == null ? List.of() : List.of(threshold)));
    }

    /**
     * Two decimals, or more when that many would print the value as one of the thresholds it
     * differs from: 99.9991 against 100 reads 99.999, not 100.
     */
    public static int displayScale(Double value, Collection<Double> thresholds) {
        int scale = DEFAULT_SCALE;
        if (value == null || !Double.isFinite(value)) {
            return scale;
        }
        for (Double threshold : thresholds) {
            if (threshold == null || !Double.isFinite(threshold) || threshold.equals(value)) {
                continue;
            }
            while (scale < MAX_SCALE && round(value, scale).compareTo(round(threshold, scale)) == 0) {
                scale++;
            }
        }
        return scale;
    }

    private static BigDecimal round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}
