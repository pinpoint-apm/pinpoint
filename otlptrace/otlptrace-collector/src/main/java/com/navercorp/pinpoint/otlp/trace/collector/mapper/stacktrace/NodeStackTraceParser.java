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

import com.navercorp.pinpoint.common.util.StringUtils;
import org.jspecify.annotations.Nullable;

/**
 * V8 (Node.js / Chromium) {@code error.stack} format:
 * <pre>{@code
 * at handler (/app/routes/user.js:10:15)          — named frame
 * at async UserService.load (/app/svc.js:22:9)    — async frame
 * at Layer.handle [as handle_request] (...)       — aliased frame
 * at /app/index.js:3:1                            — anonymous frame
 * at process.processTicksAndRejections (node:internal/process/task_queues:95:5)
 * }</pre>
 * The location tail is {@code file:line:column}; the column is dropped (Pinpoint frames carry a
 * line number only). Parens without a {@code :line:col} tail (e.g. {@code (native)}) keep the
 * content as the file name with line -1.
 *
 * <p>The two frame shapes are read by index in one pass over the line, so the cost of a line is
 * linear in its length whether or not it is a frame. They accept what these patterns accept and
 * split a line the same way:
 * <pre>{@code
 * ^at\s+(?:async\s+)?(.+?)\s+\((.+)\)$            — function (location)
 * ^at\s+(?:async\s+)?([^()].*?):(\d+):(\d+)$       — file:line:column
 * }</pre>
 */
public class NodeStackTraceParser implements StackTraceParser {

    private static final String AT = "at";
    private static final String ASYNC = "async";

    private static final String ANONYMOUS = "<anonymous>";

    @Override
    public String name() {
        return "node";
    }

    @Override
    public boolean matches(String stackTrace) {
        for (String line : StackTraceLines.trimmed(stackTrace)) {
            if (!line.startsWith("at ")) {
                continue;
            }
            if (bareFrame(line) != null) {
                return true;
            }
            final ParensFrame parens = parensFrame(line);
            if (parens != null && V8Location.isLocation(line, parens.locationStart(), line.length() - 1)) {
                return true;
            }
            // e.g. "at Array.map (<anonymous>)" — a built-in frame without a location tail;
            // keep scanning, a later frame decides.
        }
        return false;
    }

    @Override
    public void parse(String stackTrace, StackFrameSink sink) {
        for (String line : StackTraceLines.trimmed(stackTrace)) {
            if (!line.startsWith("at ")) {
                continue;
            }

            final StackFrame frame = parseLine(line);
            if (frame != null && !sink.add(frame)) {
                return;
            }
        }
    }

    private StackFrame parseLine(String trimmed) {
        final ParensFrame parens = parensFrame(trimmed);
        if (parens != null) {
            final String function = stripAlias(trimmed.substring(parens.functionStart(), parens.functionEnd()));
            final int from = parens.locationStart();
            final int to = trimmed.length() - 1;
            final int separator = V8Location.separator(trimmed, from, to);
            if (separator >= 0) {
                final int column = trimmed.indexOf(':', separator + 1);
                return frame(function, trimmed.substring(from, separator), LineNumbers.parseLineNumber(trimmed, separator + 1, column));
            }
            // e.g. "(native)", "(node:internal/timers)" — no line info
            return frame(function, trimmed.substring(from, to), LineNumbers.UNKNOWN);
        }

        final BareFrame bare = bareFrame(trimmed);
        if (bare != null) {
            final int column = trimmed.indexOf(':', bare.separator() + 1);
            return frame(null, trimmed.substring(bare.fileStart(), bare.separator()),
                    LineNumbers.parseLineNumber(trimmed, bare.separator() + 1, column));
        }
        return null;
    }

    /**
     * {@code line[functionStart..functionEnd)} is the function, {@code line[locationStart..length - 1)}
     * the content of the parentheses that end the line.
     */
    private record ParensFrame(int functionStart, int functionEnd, int locationStart) {
    }

    /**
     * {@code line[fileStart..separator)} is the file, followed by {@code :line:column} up to the end.
     */
    private record BareFrame(int fileStart, int separator) {
    }

    /**
     * Reads {@code at [async] <function> (<location>)}. The function ends at the first "(" that has
     * whitespace before it and at least one character between it and the ")" that ends the line.
     */
    private static @Nullable ParensFrame parensFrame(String line) {
        final int length = line.length();
        final int head = headEnd(line);
        if (head < 0 || line.charAt(length - 1) != ')') {
            return null;
        }
        // the location may not hold a line terminator, so its "(" is at or after the last one
        final int minOpen = LineChars.lastLineTerminator(line, length - 1);

        final int asyncEnd = asyncEnd(line, head);
        if (asyncEnd >= 0) {
            final ParensFrame frame = parensFrame(line, head + ASYNC.length() + 1, asyncEnd, minOpen);
            if (frame != null) {
                return frame;
            }
        }
        return parensFrame(line, AT.length() + 1, head, minOpen);
    }

    /**
     * @param minStart the first index the function may start at; {@code line[minStart..start)} is
     *                 whitespace that the function takes over only when nothing else is left for it
     * @param start    the first non-whitespace character after the prefix
     */
    private static @Nullable ParensFrame parensFrame(String line, int minStart, int start, int minOpen) {
        final int lastOpen = line.length() - 3;
        int firstTerminator = -1;
        for (int open = start; open <= lastOpen; open++) {
            final char c = line.charAt(open);
            if (c == '(' && open >= start + 2 && open >= minOpen && LineChars.isWhitespace(line.charAt(open - 1))) {
                int functionEnd = open - 1;
                while (functionEnd - 1 > start && LineChars.isWhitespace(line.charAt(functionEnd - 1))) {
                    functionEnd--;
                }
                if (firstTerminator >= 0 && firstTerminator < functionEnd) {
                    return null;
                }
                return new ParensFrame(start, functionEnd, open + 1);
            }
            if (firstTerminator < 0 && LineChars.isLineTerminator(c)) {
                firstTerminator = open;
            }
        }
        // "at   (file:1:1)": no function is left, a whitespace character before the "(" stands in for it
        if (start <= lastOpen && start >= minOpen && line.charAt(start) == '(') {
            for (int functionStart = start - 2; functionStart >= minStart; functionStart--) {
                if (!LineChars.isLineTerminator(line.charAt(functionStart))) {
                    return new ParensFrame(functionStart, functionStart + 1, start + 1);
                }
            }
        }
        return null;
    }

    /**
     * Reads {@code at [async] <file>:<line>:<column>}; the file does not start with a parenthesis.
     */
    private static @Nullable BareFrame bareFrame(String line) {
        final int head = headEnd(line);
        if (head < 0) {
            return null;
        }
        final int separator = V8Location.separator(line, AT.length() + 1, line.length());
        if (separator < 0) {
            return null;
        }
        // the file may hold a line terminator as its first character only
        final int minStart = Math.max(LineChars.lastLineTerminator(line, separator), AT.length() + 1);

        final int asyncEnd = asyncEnd(line, head);
        if (asyncEnd >= 0) {
            final int fileStart = fileStart(line, head + ASYNC.length() + 1, asyncEnd, minStart, separator);
            if (fileStart >= 0) {
                return new BareFrame(fileStart, separator);
            }
        }
        final int fileStart = fileStart(line, AT.length() + 1, head, minStart, separator);
        if (fileStart >= 0) {
            return new BareFrame(fileStart, separator);
        }
        return null;
    }

    /**
     * @return {@code start} when a file can start there, else the nearest whitespace character
     * before it that can, else -1
     */
    private static int fileStart(String line, int minStart, int start, int minFileStart, int separator) {
        if (start < separator && start >= minFileStart) {
            final char c = line.charAt(start);
            if (c != '(' && c != ')') {
                return start;
            }
        }
        final int fileStart = Math.min(start, separator) - 1;
        if (fileStart >= minStart && fileStart >= minFileStart) {
            return fileStart;
        }
        return -1;
    }

    /**
     * @return the index of the first non-whitespace character after {@code "at"} and its whitespace,
     * or -1 when the line does not start that way
     */
    private static int headEnd(String line) {
        if (!line.startsWith(AT) || line.length() <= AT.length() || !LineChars.isWhitespace(line.charAt(AT.length()))) {
            return -1;
        }
        final int head = LineChars.skipWhitespace(line, AT.length());
        if (head >= line.length()) {
            return -1;
        }
        return head;
    }

    /**
     * @return the index of the first non-whitespace character after {@code "async"} and its
     * whitespace, or -1 when {@code "async"} with whitespace after it is not at {@code head}
     */
    private static int asyncEnd(String line, int head) {
        if (!line.startsWith(ASYNC, head)) {
            return -1;
        }
        final int from = head + ASYNC.length();
        final int end = LineChars.skipWhitespace(line, from);
        if (end == from || end >= line.length()) {
            return -1;
        }
        return end;
    }

    /** Drops the "[as alias]" decoration V8 appends to re-bound methods. */
    private static String stripAlias(String function) {
        final int alias = function.indexOf(" [as ");
        return alias > 0 ? function.substring(0, alias) : function;
    }

    private static StackFrame frame(String function, String fileName, int lineNumber) {
        final String className;
        final String methodName;
        if (!StringUtils.hasLength(function)) {
            className = ANONYMOUS;
            methodName = ANONYMOUS;
        } else {
            final int lastDot = function.lastIndexOf('.');
            if (lastDot > 0 && lastDot < function.length() - 1) {
                className = function.substring(0, lastDot);
                methodName = function.substring(lastDot + 1);
            } else {
                className = ANONYMOUS;
                methodName = function;
            }
        }
        return new StackFrame(className, fileName, lineNumber, methodName);
    }
}
