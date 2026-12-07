/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.batch.config;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.repository.ExecutionContextSerializer;
import org.springframework.batch.core.repository.dao.DefaultExecutionContextSerializer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetaDataBatchConfigurationTest {

    private static final String KEY = "key";

    @Test
    void defaultFilterRejectsCustomClass() throws IOException {
        ExecutionContextSerializer serializer = MetaDataBatchConfiguration.executionContextSerializer(List.of());
        byte[] serialized = serialize(serializer, new CustomValue("a"));

        assertThatThrownBy(() -> serializer.deserialize(new ByteArrayInputStream(serialized)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void allowedClassIsDeserialized() throws IOException {
        ExecutionContextSerializer serializer = MetaDataBatchConfiguration.executionContextSerializer(
                List.of(" " + CustomValue.class.getName() + " ", ""));
        byte[] serialized = serialize(serializer, new CustomValue("a"));

        Map<String, Object> context = serializer.deserialize(new ByteArrayInputStream(serialized));

        assertThat(context.get(KEY)).isEqualTo(new CustomValue("a"));
    }

    @Test
    void allowedClassDoesNotOpenOtherClasses() throws IOException {
        ExecutionContextSerializer serializer = MetaDataBatchConfiguration.executionContextSerializer(
                List.of(CustomValue.class.getName()));
        byte[] serialized = serialize(serializer, new OtherValue("a"));

        assertThatThrownBy(() -> serializer.deserialize(new ByteArrayInputStream(serialized)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void defaultTypesStayAllowed() throws IOException {
        ExecutionContextSerializer serializer = MetaDataBatchConfiguration.executionContextSerializer(
                List.of(CustomValue.class.getName()));
        byte[] serialized = serialize(serializer, 1L);

        Map<String, Object> context = serializer.deserialize(new ByteArrayInputStream(serialized));

        assertThat(context.get(KEY)).isEqualTo(1L);
    }

    @Test
    void serialFilterPatternKeepsDefaultsLast() {
        String pattern = MetaDataBatchConfiguration.serialFilterPattern(List.of("com.example.Foo", " com.example.Bar "));

        assertThat(pattern).isEqualTo("com.example.Foo;com.example.Bar;" + DefaultExecutionContextSerializer.DEFAULT_FILTER_PATTERN);
    }

    @Test
    void serialFilterPatternOfNoClassIsTheDefault() {
        assertThat(MetaDataBatchConfiguration.serialFilterPattern(List.of()))
                .isEqualTo(DefaultExecutionContextSerializer.DEFAULT_FILTER_PATTERN);
    }

    @Test
    void serialFilterPatternAcceptsClassNamesOnly() {
        assertThatThrownBy(() -> MetaDataBatchConfiguration.serialFilterPattern(List.of("com.example.*")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MetaDataBatchConfiguration.serialFilterPattern(List.of("com.example.Foo;*")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MetaDataBatchConfiguration.serialFilterPattern(List.of("!java.lang.String")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] serialize(ExecutionContextSerializer serializer, Object value) throws IOException {
        Map<String, Object> context = new HashMap<>();
        context.put(KEY, value);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        serializer.serialize(context, out);
        return out.toByteArray();
    }

    record CustomValue(String value) implements Serializable {
    }

    record OtherValue(String value) implements Serializable {
    }
}
