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
 * .NET {@code Exception.ToString()} format:
 * <pre>{@code
 * at Cart.Services.CartService.GetCart(GetCartRequest request) in /app/services/CartService.cs:line 42
 * at lambda_method1(Closure, Object)
 * --- End of stack trace from previous location ---
 * }</pre>
 * Parens hold the parameter list (NOT file info — the JVM parser would misread it as a file
 * name); the optional {@code in file:line N} suffix carries the source location.
 *
 * <p>A frame is read by index in one pass over the line, so the cost of a line is linear in its
 * length whether or not it is a frame. It accepts what this pattern accepts and splits a line the
 * same way:
 * <pre>{@code
 * ^at\s+(.+?)\((.*?)\)(?:\s+in\s+(.+):line\s+(\d+))?$
 * }</pre>
 * The sniffing marker is found the same way, in one pass over the text; it is what
 * {@code \sin\s.+:line\s+\d+} finds.
 */
public class DotNetStackTraceParser implements StackTraceParser {


    private static final String UNKNOWN = "<unknown>";

    private static final String AT = "at";
    private static final String IN = "in";
    private static final String LINE = ":line";

    @Override
    public String name() {
        return "dotnet";
    }

    @Override
    public boolean matches(String stackTrace) {
        // The " in file:line N" suffix is the unambiguous .NET marker; frames without any source
        // info are left to the language attribute (they are shaped too much like JVM frames).
        return hasInLineMarker(stackTrace);
    }

    @Override
    public void parse(String stackTrace, StackFrameSink sink) {
        for (String line : StackTraceLines.trimmed(stackTrace)) {
            if (!line.startsWith("at ")) {
                continue;
            }
            final Frame frame = frame(line);
            if (frame == null) {
                continue;
            }

            final String signature = line.substring(frame.signatureStart(), frame.signatureEnd()).trim();
            if (!StringUtils.hasLength(signature)) {
                continue;
            }
            final String className;
            final String methodName;
            final int lastDot = signature.lastIndexOf('.');
            if (lastDot > 0 && lastDot < signature.length() - 1) {
                className = signature.substring(0, lastDot);
                methodName = signature.substring(lastDot + 1);
            } else {
                className = UNKNOWN;
                methodName = signature;
            }

            final String fileName;
            final int lineNumber;
            if (frame.fileStart() >= 0) {
                fileName = line.substring(frame.fileStart(), frame.fileEnd());
                lineNumber = LineNumbers.parseLineNumber(line, frame.lineNumberStart(), line.length());
            } else {
                fileName = "";
                lineNumber = LineNumbers.UNKNOWN;
            }

            if (!sink.add(new StackFrame(className, fileName, lineNumber, methodName))) {
                return;
            }
        }
    }

    /**
     * Looks for {@code " in <file>:line <number>"} anywhere in the text. The file is at least one
     * character and does not cross a line terminator, so the text is read one terminator-free run
     * at a time: the last {@code ":line <number>"} that starts in the run decides for every
     * {@code " in "} in front of it.
     */
    private static boolean hasInLineMarker(String text) {
        final int length = text.length();
        int runStart = 0;
        while (runStart <= length) {
            int runEnd = runStart;
            while (runEnd < length && !LineChars.isLineTerminator(text.charAt(runEnd))) {
                runEnd++;
            }
            final int lineMarker = lastLineMarker(text, runStart, runEnd);
            // " in " takes 4 characters and the file at least one, which has to be inside the run
            for (int in = Math.max(runStart - 4, 0); in + 5 <= lineMarker; in++) {
                if (text.charAt(in + 1) == 'i' && text.charAt(in + 2) == 'n'
                        && LineChars.isWhitespace(text.charAt(in)) && LineChars.isWhitespace(text.charAt(in + 3))) {
                    return true;
                }
            }
            runStart = runEnd + 1;
        }
        return false;
    }

    /**
     * @return the index of the last {@code ":line"} in {@code text[from..to)} that whitespace and a
     * digit follow, or -1 when there is none
     */
    private static int lastLineMarker(String text, int from, int to) {
        for (int index = to - LINE.length(); index >= from; index--) {
            if (!text.startsWith(LINE, index)) {
                continue;
            }
            final int whitespace = index + LINE.length();
            final int digit = LineChars.skipWhitespace(text, whitespace);
            if (digit > whitespace && digit < text.length()) {
                final char c = text.charAt(digit);
                if (c >= '0' && c <= '9') {
                    return index;
                }
            }
        }
        return -1;
    }

    /**
     * {@code line[signatureStart..signatureEnd)} is the method signature in front of the parameter
     * list. With a source location {@code line[fileStart..fileEnd)} is the file and
     * {@code line[lineNumberStart..length)} the line number; without one the three are -1.
     */
    private record Frame(int signatureStart, int signatureEnd, int fileStart, int fileEnd, int lineNumberStart) {
    }

    /**
     * Reads {@code at <signature>(<parameters>)[ in <file>:line <number>]}. The signature ends at
     * the first "(". A frame whose signature would be whitespace only is not returned, the caller
     * drops it anyway.
     */
    private static @Nullable Frame frame(String line) {
        final int length = line.length();
        if (!line.startsWith(AT) || length <= AT.length() || !LineChars.isWhitespace(line.charAt(AT.length()))) {
            return null;
        }
        final int signatureStart = LineChars.skipWhitespace(line, AT.length());
        final int open = line.indexOf('(', signatureStart + 1);
        if (open < 0) {
            return null;
        }

        if (line.charAt(length - 1) == ')') {
            // no source location: the parameter list runs up to the ")" that ends the line
            if (LineChars.lastLineTerminator(line, length - 1) >= signatureStart) {
                return null;
            }
            return new Frame(signatureStart, open, -1, -1, -1);
        }

        // ":line <number>" ends the line, so the file ends at one fixed index
        final int lineNumberStart = trailingDigitsStart(line);
        if (lineNumberStart == length) {
            return null;
        }
        int fileEnd = lineNumberStart;
        while (fileEnd > 0 && LineChars.isWhitespace(line.charAt(fileEnd - 1))) {
            fileEnd--;
        }
        if (fileEnd == lineNumberStart) {
            return null;
        }
        fileEnd -= LINE.length();
        if (fileEnd <= open || !line.startsWith(LINE, fileEnd)) {
            return null;
        }

        // the file may not hold a line terminator, so it starts after the last one
        final int minFileStart = LineChars.lastLineTerminator(line, fileEnd) + 1;
        // the parameter list ends at the first ")" that " in <file>" follows
        for (int close = line.indexOf(')', open + 1); close >= 0 && close < fileEnd; close = line.indexOf(')', close + 1)) {
            final int fileStart = fileStart(line, close + 1, fileEnd);
            if (fileStart < minFileStart) {
                continue;
            }
            if (hasLineTerminator(line, signatureStart, close)) {
                return null;
            }
            return new Frame(signatureStart, open, fileStart, fileEnd, lineNumberStart);
        }
        return null;
    }

    /**
     * @param from the index after a ")"
     * @return the start of the file when {@code line[from..fileEnd)} is whitespace, {@code "in"},
     * whitespace and a file, else -1
     */
    private static int fileStart(String line, int from, int fileEnd) {
        final int in = LineChars.skipWhitespace(line, from);
        if (in == from || !line.startsWith(IN, in)) {
            return -1;
        }
        final int afterIn = in + IN.length();
        int fileStart = LineChars.skipWhitespace(line, afterIn);
        if (fileStart == afterIn || fileStart > fileEnd) {
            return -1;
        }
        if (fileStart == fileEnd) {
            // nothing but whitespace is left: the last whitespace character stands in for the file
            fileStart--;
            if (fileStart == afterIn) {
                return -1;
            }
        }
        return fileStart;
    }

    private static boolean hasLineTerminator(String line, int from, int to) {
        for (int i = from; i < to; i++) {
            if (LineChars.isLineTerminator(line.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the index where the digits that end the line start, or {@code line.length()} when the
     * line does not end with a digit
     */
    private static int trailingDigitsStart(String line) {
        int index = line.length();
        while (index > 0) {
            final char c = line.charAt(index - 1);
            if (c < '0' || c > '9') {
                break;
            }
            index--;
        }
        return index;
    }
}
