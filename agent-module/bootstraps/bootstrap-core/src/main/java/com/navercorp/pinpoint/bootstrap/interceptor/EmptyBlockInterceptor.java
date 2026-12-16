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

package com.navercorp.pinpoint.bootstrap.interceptor;

import com.navercorp.pinpoint.bootstrap.context.TraceBlock;

/**
 * The no-op interceptor of the block shapes. {@link EmptyInterceptor} cannot implement them, because
 * a block {@code before()} differs from the plain one only in its return type.
 */
public class EmptyBlockInterceptor implements BlockStaticAroundInterceptor, BlockAroundInterceptor, BlockAroundInterceptor0, BlockAroundInterceptor1, BlockAroundInterceptor2, BlockAroundInterceptor3, BlockAroundInterceptor4, BlockAroundInterceptor5, BlockApiIdAwareAroundInterceptor {

    public static Interceptor EMPTY = new EmptyBlockInterceptor();

    public static Interceptor empty() {
        return EMPTY;
    }

    private EmptyBlockInterceptor() {
    }

    @Override
    public TraceBlock before(Object target, String className, String methodName, String parameterDescription, Object[] args) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, String className, String methodName, String parameterDescription, Object[] args, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object[] args) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object[] args, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, int apiId, Object[] args) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, int apiId, Object[] args, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object arg0) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object arg0, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object arg0, Object arg1) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object arg0, Object arg1, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object arg0, Object arg1, Object arg2) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object arg0, Object arg1, Object arg2, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object arg0, Object arg1, Object arg2, Object arg3) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object arg0, Object arg1, Object arg2, Object arg3, Object result, Throwable throwable) {
    }

    @Override
    public TraceBlock before(Object target, Object arg0, Object arg1, Object arg2, Object arg3, Object arg4) {
        return null;
    }

    @Override
    public void after(TraceBlock block, Object target, Object arg0, Object arg1, Object arg2, Object arg3, Object arg4, Object result, Throwable throwable) {
    }
}
