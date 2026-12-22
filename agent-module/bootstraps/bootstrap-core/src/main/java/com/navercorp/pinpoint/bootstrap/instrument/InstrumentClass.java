/*
 * Copyright 2014 NAVER Corp.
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

package com.navercorp.pinpoint.bootstrap.instrument;

import com.navercorp.pinpoint.bootstrap.interceptor.Interceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.ExecutionPolicy;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;

import java.util.List;

/**
 * @author emeroad
 * @author netspider
 */
public interface InstrumentClass {

    boolean isInterface();

    String getName();

    String getSuperClass();

    String[] getInterfaces();
    
    InstrumentMethod getConstructor(String... parameterTypes);

    List<InstrumentMethod> getDeclaredConstructors();

    List<InstrumentMethod> getDeclaredMethods();

    List<InstrumentMethod> getDeclaredMethods(MethodFilter filter);

    InstrumentMethod getDeclaredMethod(String name, String... parameterTypes);

    @Deprecated
    InstrumentMethod getLambdaMethod(String... parameterTypes);

    List<InstrumentClass> getNestedClasses(ClassFilter filter);    
    
    ClassLoader getClassLoader();


    boolean isInterceptable();
    
    boolean hasConstructor(String... parameterTypes);

    boolean hasDeclaredMethod(String methodName, String... parameterTypes);
    
    boolean hasMethod(String methodName, String... parameterTypes);
    
    boolean hasEnclosingMethod(String methodName, String... parameterTypes);
    
    boolean hasField(String name, String type);
    
    boolean hasField(String name);

    /**
     * Copies the methods of the advice class({@link com.navercorp.pinpoint.bootstrap.instrument.aspect.Aspect}) into this class.
     * <p>
     * The body of the advice runs as a part of this class, so the class loader of this class resolves
     * every type that the advice refers to. The advice must not refer to another class of the plugin jar.
     * It can refer to a JDK type, a type of the target library and a type of pinpoint-bootstrap.
     * An advice that breaks the rule is not applied, if the plugin classes are loaded by a class loader of their own.
     */
    void weave(String adviceClassName) throws InstrumentException;


    /**
     * Adds a field, an accessor interface and its getter/setter methods to this class.
     * <p>
     * This class implements the accessor interface, so the class loader of this class resolves
     * every type that the interface refers to. The interface must not refer to another class of the plugin jar.
     * Use a type that the class loader of this class sees as the field type:
     * a JDK type, a type of the target library, a type of pinpoint-bootstrap or {@link Object}.
     * <pre>
     * // not allowed. FooHolder is a class of the plugin jar
     * void _$PINPOINT$_setFooHolder(FooHolder holder);
     * // allowed. The interceptor casts the value to FooHolder
     * void _$PINPOINT$_setFooHolder(Object holder);
     * </pre>
     * An interface that breaks the rule is not applied, if the plugin classes are loaded by a class loader of their own.
     * <p>
     * Idempotent - members already declared in this class are skipped so that re-instrumentation
     * (e.g. a CGLIB proxy that copied the injected members of an instrumented class, or duplicate
     * injection by multiple plugins) does not produce a duplicate declaration({@link ClassFormatError}).
     * Members declared only in a super class are still added.
     */
    void addField(Class<?> accessorClass) throws InstrumentException;


    /**
     * Adds a getter interface and its getter method for an existing field to this class.
     * The interface must not refer to another class of the plugin jar - see {@link #addField(Class)}.
     * Idempotent - see {@link #addField(Class)}.
     */
    void addGetter(Class<?> getterClass, String fieldName) throws InstrumentException;


    /**
     * Adds a setter interface and its setter method for an existing field to this class.
     * The interface must not refer to another class of the plugin jar - see {@link #addField(Class)}.
     * Idempotent - see {@link #addField(Class)}.
     */
    void addSetter(Class<?> setterClass, String fieldName) throws InstrumentException;

    void addSetter(Class<?> setterClass, String fieldName, boolean removeFinal) throws InstrumentException;




    //------------- Plugin V2 API ------------------
    int addInterceptor(Class<? extends Interceptor> interceptorClass) throws InstrumentException;


    int addInterceptor(Class<? extends Interceptor> interceptorClass, Object[] constructorArgs) throws InstrumentException;


    int addInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass) throws InstrumentException;

    int addInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass, Object[] constructorArgs) throws InstrumentException;

    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, String scopeName) throws InstrumentException;

    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, InterceptorScope scope) throws InstrumentException;


    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, String scopeName, ExecutionPolicy executionPolicy) throws InstrumentException;

    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, InterceptorScope scope, ExecutionPolicy executionPolicy) throws InstrumentException;


    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, String scopeName) throws InstrumentException;

    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, InterceptorScope interceptorScope) throws InstrumentException;


    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, String scopeName, ExecutionPolicy executionPolicy) throws InstrumentException;

    int addScopedInterceptor(Class<? extends Interceptor> interceptorClass, InterceptorScope interceptorScope, ExecutionPolicy executionPolicy) throws InstrumentException;


    int addScopedInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass, String scopeName, ExecutionPolicy executionPolicy) throws InstrumentException;

    int addScopedInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass, InterceptorScope interceptorScope, ExecutionPolicy executionPolicy) throws InstrumentException;

    int addScopedInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, String scopeName, ExecutionPolicy executionPolicy) throws InstrumentException;

    int addScopedInterceptor(MethodFilter filter, Class<? extends Interceptor> interceptorClass, Object[] constructorArgs, InterceptorScope scope, ExecutionPolicy executionPolicy) throws InstrumentException;

    /**
     * You should check that class already have Declared method.
     * If class already have method, this method throw exception. 
     */
    InstrumentMethod addDelegatorMethod(String methodName, String... paramTypes) throws InstrumentException;
    
    byte[] toBytecode() throws InstrumentException;
}
