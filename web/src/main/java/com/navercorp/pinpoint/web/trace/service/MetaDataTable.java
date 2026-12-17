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

package com.navercorp.pinpoint.web.trace.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Metadata rows of a single metadata type, resolved by the lookup key.
 * A missing key resolves to an empty list, matching the single-row DAO semantics.
 *
 * @param <K> lookup key
 * @param <V> metadata
 */
final class MetaDataTable<K, V> {
    private static final MetaDataTable<?, ?> EMPTY = new MetaDataTable<>(Map.of());

    private final Map<K, List<V>> rows;

    private MetaDataTable(Map<K, List<V>> rows) {
        this.rows = Objects.requireNonNull(rows, "rows");
    }

    @SuppressWarnings("unchecked")
    static <K, V> MetaDataTable<K, V> empty() {
        return (MetaDataTable<K, V>) EMPTY;
    }

    /**
     * @param keys   lookup keys
     * @param values one result per key, in the iteration order of the keys
     */
    static <K, V> MetaDataTable<K, V> zip(Collection<K> keys, List<List<V>> values) {
        if (keys.size() != values.size()) {
            throw new IllegalStateException("batch metadata result size mismatch keys:" + keys.size() + " values:" + values.size());
        }
        final Map<K, List<V>> rows = new HashMap<>(keys.size());
        int index = 0;
        for (K key : keys) {
            rows.put(key, values.get(index++));
        }
        return new MetaDataTable<>(rows);
    }

    List<V> get(K key) {
        return rows.getOrDefault(key, List.of());
    }
}
