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
    // key : the accessor or the advice that breaks the rule
    private final Map<String, Set<String>> violationMap;
    private final Set<String> adviceViolationClassNames;

    public PluginClassIndex(Set<String> classNames, Set<String> exposedClassNames) {
        this(classNames, exposedClassNames, Collections.<String, Set<String>>emptyMap(), Collections.<String>emptySet());
    }

    public PluginClassIndex(Set<String> classNames, Set<String> exposedClassNames, Map<String, Set<String>> violationMap, Set<String> adviceViolationClassNames) {
        this.classNames = Collections.unmodifiableSet(Objects.requireNonNull(classNames, "classNames"));
        this.exposedClassNames = Collections.unmodifiableSet(Objects.requireNonNull(exposedClassNames, "exposedClassNames"));
        this.violationMap = Collections.unmodifiableMap(Objects.requireNonNull(violationMap, "violationMap"));
        this.adviceViolationClassNames = Collections.unmodifiableSet(Objects.requireNonNull(adviceViolationClassNames, "adviceViolationClassNames"));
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
     * The accessor, getter, setter and advice(@Aspect) classes that refer to a class of the plugin jar that is not exposed.
     * The target class loader cannot resolve the class, so they are not applied to the target class.
     */
    public Map<String, Set<String>> getViolationMap() {
        return violationMap;
    }

    /**
     * The classes that the target class loader cannot see. It is empty, if the class keeps the rule.
     */
    public Set<String> getViolations(String className) {
        final Set<String> references = violationMap.get(className);
        if (references == null) {
            return Collections.emptySet();
        }
        return references;
    }

    /**
     * The advice(@Aspect) class that must not be copied into the target class.
     */
    public boolean isAdviceViolation(String className) {
        return adviceViolationClassNames.contains(className);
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
                ", violationMap=" + violationMap +
                '}';
    }
}
