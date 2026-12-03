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

package com.navercorp.pinpoint.profiler.instrument.classloading;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The classes of a plugin jar and the classes that must be visible to the target class loader by name.
 *
 * @author jaehong.kim
 */
public class PluginClassIndex {

    private final Set<String> classNames;
    private final Set<String> exposedClassNames;
    private final Set<String> closureClassNames;
    // key : advice class name
    private final Map<String, Set<String>> adviceReferenceMap;

    public PluginClassIndex(Set<String> classNames, Set<String> exposedClassNames) {
        this(classNames, exposedClassNames, Collections.<String>emptySet());
    }

    public PluginClassIndex(Set<String> classNames, Set<String> exposedClassNames, Set<String> closureClassNames) {
        this(classNames, exposedClassNames, closureClassNames, Collections.<String, Set<String>>emptyMap());
    }

    public PluginClassIndex(Set<String> classNames, Set<String> exposedClassNames, Set<String> closureClassNames, Map<String, Set<String>> adviceReferenceMap) {
        this.classNames = Collections.unmodifiableSet(Objects.requireNonNull(classNames, "classNames"));
        this.exposedClassNames = Collections.unmodifiableSet(Objects.requireNonNull(exposedClassNames, "exposedClassNames"));
        this.closureClassNames = Collections.unmodifiableSet(Objects.requireNonNull(closureClassNames, "closureClassNames"));
        this.adviceReferenceMap = Collections.unmodifiableMap(Objects.requireNonNull(adviceReferenceMap, "adviceReferenceMap"));
    }

    /**
     * Every class is exposed. The classes are defined into the target class loader as PlainClassLoaderHandler does.
     */
    public static PluginClassIndex exposeAll(Set<String> classNames) {
        return new PluginClassIndex(classNames, classNames);
    }

    public Set<String> getClassNames() {
        return classNames;
    }

    public Set<String> getExposedClassNames() {
        return exposedClassNames;
    }

    /**
     * The exposed classes other than the accessor, getter and setter.
     * They are exposed because an exposed class or an advice refers to them.
     */
    public Set<String> getClosureClassNames() {
        return closureClassNames;
    }

    /**
     * The exposed classes that the advice(@Aspect) class refers to directly.
     * The body of the advice is copied into the target class, so the target class loader resolves them.
     */
    public Set<String> getAdviceReferences(String adviceClassName) {
        final Set<String> references = adviceReferenceMap.get(adviceClassName);
        if (references == null) {
            return Collections.emptySet();
        }
        return references;
    }

    public boolean contains(String className) {
        return classNames.contains(className);
    }

    public boolean isExposed(String className) {
        return exposedClassNames.contains(className);
    }

    @Override
    public String toString() {
        return "PluginClassIndex{" +
                "classNames=" + classNames.size() +
                ", exposedClassNames=" + exposedClassNames +
                ", closureClassNames=" + closureClassNames.size() +
                '}';
    }
}
