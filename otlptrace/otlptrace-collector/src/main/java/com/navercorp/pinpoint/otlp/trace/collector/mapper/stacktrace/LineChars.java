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

package com.navercorp.pinpoint.otlp.trace.collector.mapper.stacktrace;

/**
 * Character classes for the frame scanners that read a line by index. They mirror what the regex
 * based parsers accepted: {@code \s} for whitespace and the characters that {@code .} does not match.
 */
final class LineChars {

    private LineChars() {
    }

    /**
     * @return whether {@code c} is what the regex {@code \s} accepts
     */
    static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    /**
     * @return whether {@code c} is a line terminator, which the regex {@code .} does not match
     */
    static boolean isLineTerminator(char c) {
        return c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029';
    }

    /**
     * @return the index of the first non-whitespace character at or after {@code from}, or
     * {@code line.length()} when only whitespace follows
     */
    static int skipWhitespace(String line, int from) {
        int index = from;
        while (index < line.length() && isWhitespace(line.charAt(index))) {
            index++;
        }
        return index;
    }

    /**
     * @return the index of the last line terminator in {@code line[0..to)}, or -1 when there is none
     */
    static int lastLineTerminator(String line, int to) {
        for (int i = to - 1; i >= 0; i--) {
            if (isLineTerminator(line.charAt(i))) {
                return i;
            }
        }
        return -1;
    }
}
