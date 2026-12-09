/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.trace.model;

import com.navercorp.pinpoint.common.server.util.json.Jackson;
import com.navercorp.pinpoint.web.trace.callstacks.Record;
import com.navercorp.pinpoint.web.trace.callstacks.RecordSet;
import org.eclipse.collections.api.factory.Stacks;
import org.eclipse.collections.api.stack.MutableStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Stack;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TraceViewerDataTest {

    @Test
    @Disabled
    void stack() {
        Stack<Record> stack = new Stack<>();

        stack.push(newRecord(1));
        stack.push(newRecord(2));
        stack.push(newRecord(3));
        stack.push(newRecord(4));
        stack.push(newRecord(5));

        int index = indexOf(stack, 2);

        Assertions.assertEquals(3, index);
        Assertions.assertEquals(2, stack.size());
    }

    @Test
    void mutableStack_pop() {
        MutableStack<Record> stack = Stacks.mutable.of();

        stack.push(newRecord(1));
        stack.push(newRecord(2));
        stack.push(newRecord(3));
        stack.push(newRecord(4));
        stack.push(newRecord(5));

        int index = TraceViewerData.pop(stack, 2);

        Assertions.assertEquals(3, index);
        Assertions.assertEquals(2, stack.size());

    }

    @Test
    void mutableStack_pop_notfound() {
        MutableStack<Record> stack = Stacks.mutable.of();

        stack.push(newRecord(1));
        stack.push(newRecord(2));

        int index = TraceViewerData.pop(stack, 10);

        Assertions.assertEquals(-1, index);
        Assertions.assertEquals(2, stack.size());

    }

    @Test
    void traceEvent_serializesArgs() {
        Record record = newRecord(2);
        when(record.getParentId()).thenReturn(1);
        when(record.getApiType()).thenReturn("SPRING_BEAN");
        when(record.getApplicationName()).thenReturn("app");
        TraceViewerData.TraceEvent event = TraceViewerData.TraceEvent.defaultTrace(0, true, record, false);

        JsonMapper mapper = Jackson.newMapper();
        JsonNode args = mapper.valueToTree(event).get("args");

        Assertions.assertNotNull(args, "the flame graph reads args.id and args.parentId of every event");
        Assertions.assertEquals("2", args.get("id").asString());
        Assertions.assertEquals("1", args.get("parentId").asString());
    }

    @Test
    void zeroElapsedMethod_isDrawn() {
        Record root = methodRecord(1, 0, 0, 10);
        Record child = methodRecord(2, 1, 5, 0);

        List<TraceViewerData.TraceEvent> events = newTraceViewerData(root, child).getTraceEvents();

        Assertions.assertEquals(2, events.size(), "a 0ms method call is still drawn in the flame graph");
        Assertions.assertEquals("2", events.get(1).getArgs().get("id"));
        Assertions.assertEquals(0, events.get(1).getDur());
    }

    @Test
    void annotation_isNotDrawn_butQueryIsAttachedToZeroElapsedParent() {
        Record root = methodRecord(1, 0, 0, 10);
        Record child = methodRecord(2, 1, 5, 0);
        Record sql = infoRecord(3, 2, "SQL", "SELECT 1");
        Record args = infoRecord(4, 2, "args", "foo");

        List<TraceViewerData.TraceEvent> events = newTraceViewerData(root, child, sql, args).getTraceEvents();

        Assertions.assertEquals(2, events.size(), "SQL and args records are not drawn");
        TraceViewerData.TraceEvent childEvent = events.get(1);
        Assertions.assertEquals("Database", childEvent.getCat());
        Assertions.assertEquals("SELECT 1", childEvent.getArgs().get("Query"));
    }

    @Test
    void exception_isAttachedToZeroElapsedParent() {
        Record root = methodRecord(1, 0, 0, 10);
        Record child = methodRecord(2, 1, 5, 0);
        Record exception = infoRecord(3, 2, "IOException", "connection reset");
        when(exception.getHasException()).thenReturn(true);

        List<TraceViewerData.TraceEvent> events = newTraceViewerData(root, child, exception).getTraceEvents();

        Assertions.assertEquals(2, events.size(), "the exception is shown on its parent instead of a separate event");
        TraceViewerData.TraceEvent childEvent = events.get(1);
        Assertions.assertEquals("terrible", childEvent.getCname());
        Assertions.assertEquals("IOException", childEvent.getArgs().get("Exception"));
    }

    private TraceViewerData newTraceViewerData(Record... records) {
        RecordSet recordSet = new RecordSet();
        recordSet.setStartTime(0);
        recordSet.setEndTime(10);
        recordSet.setRecordList(List.of(records));
        return new TraceViewerData(recordSet);
    }

    private Record methodRecord(int id, int parentId, long begin, long elapsed) {
        Record r = infoRecord(id, parentId, "method" + id, "");
        when(r.isMethod()).thenReturn(true);
        when(r.getBegin()).thenReturn(begin);
        when(r.getElapsed()).thenReturn(elapsed);
        return r;
    }

    private Record infoRecord(int id, int parentId, String title, String arguments) {
        Record r = newRecord(id);
        when(r.getParentId()).thenReturn(parentId);
        when(r.getTitle()).thenReturn(title);
        when(r.getArguments()).thenReturn(arguments);
        when(r.getApiType()).thenReturn("SPRING_BEAN");
        when(r.getApplicationName()).thenReturn("app");
        return r;
    }

    private Record newRecord(int id) {
        Record r = mock(Record.class);
        when(r.getId()).thenReturn(id);
        return r;
    }


    static int indexOf(Stack<Record> recordTrace, int id) {
        int index = 0;
        for (int i = recordTrace.size() - 1; i >= 0 ; i--) {
            Record record = recordTrace.get(i);
            if (record.getId() == id) {
                recordTrace.setSize(i + 1);
                return index;
            }
            index++;
        }
        return -1;
    }

}