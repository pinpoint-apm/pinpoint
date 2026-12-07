/*
 * Copyright 2017 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.hikaricp;

import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.monitor.DataSourceMonitor;
import com.navercorp.pinpoint.common.trace.ServiceType;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * @author Taejin Koo
 */
public class HikariCpDataSourceMonitor implements DataSourceMonitor {

    private final PluginLogger logger = PluginLogManager.getLogger(getClass());

    private final String jdbcUrl;

    private final MethodHandle getActiveConnections;
    private final MethodHandle getTotalConnections;

    private volatile boolean closed = false;

    public HikariCpDataSourceMonitor(Object object, String jdbcUrl) {
        this.jdbcUrl = jdbcUrl;

        try {
            this.getActiveConnections = getIntMethod(object, "getActiveConnections");
            this.getTotalConnections = getIntMethod(object, "getTotalConnections");
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private static MethodHandle getIntMethod(Object object, String methodName) throws ReflectiveOperationException {
        // The lookup fails unless the method returns int. The receiver is bound, so the handle takes no argument.
        MethodType intGetter = MethodType.methodType(int.class);
        MethodHandle virtual = MethodHandles.lookup().findVirtual(object.getClass(), methodName, intGetter);
        return virtual.bindTo(object);
    }

    @Override
    public ServiceType getServiceType() {
        return HikariCpConstants.SERVICE_TYPE;
    }

    @Override
    public String getUrl() {
        return jdbcUrl;
    }

    @Override
    public int getActiveConnectionSize() {
        try {
            return (int) getActiveConnections.invokeExact();
        } catch (Throwable e) {
            logger.info("failed while executing getActiveConnectionSize()");
        }
        return -1;
    }

    @Override
    public int getMaxConnectionSize() {
        try {
            return (int) getTotalConnections.invokeExact();
        } catch (Throwable e) {
            logger.info("failed while executing getMaxConnectionSize()");
        }
        return -1;
    }

    @Override
    public boolean isDisabled() {
        return closed;
    }

    public void close() {
        closed = true;
    }

}
