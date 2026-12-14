/*
 * Copyright 2014 NAVER Corp.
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
package com.navercorp.pinpoint.plugin.jdbc.clickhouse;

import com.navercorp.pinpoint.bootstrap.instrument.InstrumentClass;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentException;
import com.navercorp.pinpoint.bootstrap.instrument.InstrumentMethod;
import com.navercorp.pinpoint.bootstrap.instrument.MethodFilter;
import com.navercorp.pinpoint.bootstrap.instrument.MethodFilters;
import com.navercorp.pinpoint.bootstrap.instrument.Instrumentor;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallback;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallbackParameters;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformCallbackParametersBuilder;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplate;
import com.navercorp.pinpoint.bootstrap.instrument.transformer.TransformTemplateAware;
import com.navercorp.pinpoint.bootstrap.interceptor.Interceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.ExecutionPolicy;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPlugin;
import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPluginSetupContext;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.BindValueAccessor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.DatabaseInfoAccessor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.JdbcAutoCommitConfig;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.JdbcUrlParserV2;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.ParsingResultAccessor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.PreparedStatementBindingMethodFilter;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.ConnectionCloseInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.PreparedStatementBindVariableInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.StatementCreateInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.TransactionCommitInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.TransactionRollbackInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.TransactionSetAutoCommitInterceptor;
import com.navercorp.pinpoint.bootstrap.plugin.util.InstrumentUtils;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.field.getter.UrlGetter;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseDataSourceGetConnectionInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseDestinationScopeInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseDriverConnectInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHousePreparedStatementCreateInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHousePreparedStatementExecuteQueryInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseStatementExecuteBatchInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseStatementExecuteQueryInterceptor;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor.ClickHouseStatementExecuteUpdateInterceptor;

import java.security.ProtectionDomain;
import java.util.List;
import java.util.Objects;

import static com.navercorp.pinpoint.common.util.VarArgs.va;

/**
 * @author Jongho Moon
 * @author HyunGil Jeong
 */
public class ClickHousePlugin implements ProfilerPlugin, TransformTemplateAware {

    private static final String CLICK_HOUSE_SCOPE = ClickHouseConstants.CLICK_HOUSE_SCOPE;

    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());
    private TransformTemplate transformTemplate;
    private final JdbcUrlParserV2 jdbcUrlParser = new ClickHouseJdbcUrlParser();

    @Override
    public void setup(ProfilerPluginSetupContext context) {
        JdbcAutoCommitConfig config = ClickHouseConfig.of(context.getConfig());
        if (!config.isPluginEnable()) {
            logger.info("{} disabled", this.getClass().getSimpleName());
            return;
        }
        logger.info("{} config:{}", this.getClass().getSimpleName(), config);

        context.addJdbcUrlParser(jdbcUrlParser);

        addConnectionTransformer(config);
        addDriverTransformer();
        addDataSourceTransformer();
        addStatementTransformer();
        addPreparedStatementTransformer(config);

    }

    private void addConnectionTransformer(final JdbcAutoCommitConfig config) {
        TransformCallbackParameters parameters = TransformCallbackParametersBuilder.newBuilder()
                .addJdbcConfig(config)
                .build();
        // 0.4.0 ~ 0.7.x
        transformTemplate.transform("com.clickhouse.jdbc.internal.ClickHouseConnectionImpl", ConnectionTransform.class, parameters);
        // 0.8.0
        transformTemplate.transform("com.clickhouse.jdbc.ConnectionImpl", ConnectionTransform.class, parameters);
    }

    public static class ConnectionTransform implements TransformCallback {

        private final JdbcAutoCommitConfig config;

        public ConnectionTransform(JdbcAutoCommitConfig config) {
            this.config = Objects.requireNonNull(config, "config");
        }

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            if (!target.isInterceptable()) {
                return null;
            }

            target.addField(DatabaseInfoAccessor.class);

            // close
            InstrumentUtils.findMethod(target, "close")
                    .addScopedInterceptor(ConnectionCloseInterceptor.class, CLICK_HOUSE_SCOPE);

            // createStatement
            final Class<? extends Interceptor> statementCreate = StatementCreateInterceptor.class;
            InstrumentUtils.findMethod(target, "createStatement", "int", "int", "int")
                    .addScopedInterceptor(statementCreate, CLICK_HOUSE_SCOPE);
            // preparedStatement
            final Class<? extends Interceptor> preparedStatementCreate = ClickHousePreparedStatementCreateInterceptor.class;
            InstrumentUtils.findMethod(target, "prepareStatement", "java.lang.String", "int", "int", "int")
                    .addScopedInterceptor(preparedStatementCreate, CLICK_HOUSE_SCOPE);

            // The methods that call the server without a JDBC event
            // getServerVersion(): 0.9.0 or later, DatabaseMetaData reads the version with it
            for (String methodName : new String[]{"isValid", "getServerVersion"}) {
                for (InstrumentMethod method : target.getDeclaredMethods(MethodFilters.name(methodName))) {
                    method.addScopedInterceptor(ClickHouseDestinationScopeInterceptor.class, CLICK_HOUSE_SCOPE);
                }
            }

            // prepareCall not implemented in ClickHouse

            if (config.isProfileSetAutoCommit()) {
                InstrumentUtils.findMethod(target, "setAutoCommit", "boolean")
                        .addScopedInterceptor(TransactionSetAutoCommitInterceptor.class, CLICK_HOUSE_SCOPE);
            }
            if (config.isProfileCommit()) {
                InstrumentUtils.findMethod(target, "commit")
                        .addScopedInterceptor(TransactionCommitInterceptor.class, CLICK_HOUSE_SCOPE);
            }

            if (config.isProfileRollback()) {
                InstrumentUtils.findMethod(target, "rollback")
                        .addScopedInterceptor(TransactionRollbackInterceptor.class, CLICK_HOUSE_SCOPE);
            }

            return target.toBytecode();
        }
    }

    private void addDriverTransformer() {

        // 0.4.0 ~ 0.7.1: the driver, 0.7.2+: delegates to DriverV1 or Driver
        transformTemplate.transform("com.clickhouse.jdbc.ClickHouseDriver", DriverTransform.class);
        // 0.7.2+
        transformTemplate.transform("com.clickhouse.jdbc.DriverV1", DriverTransform.class);
        // 0.8.0
        transformTemplate.transform("com.clickhouse.jdbc.Driver", DriverTransform.class);
    }

    public static class DriverTransform implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            InstrumentUtils.findMethod(target, "connect", "java.lang.String", "java.util.Properties")
                    // BOUNDARY: ClickHouseDriver delegates to DriverV1 or Driver since 0.7.2, only the outermost connect() is recorded
                    .addScopedInterceptor(ClickHouseDriverConnectInterceptor.class, va(ClickHouseConstants.CLICK_HOUSE, true), CLICK_HOUSE_SCOPE, ExecutionPolicy.BOUNDARY);

            return target.toBytecode();
        }
    }

    private void addDataSourceTransformer() {
        // 0.4.0 ~ 0.7.1: the data source, 0.7.2+: delegates to DataSourceV1 or DataSourceImpl
        transformTemplate.transform("com.clickhouse.jdbc.ClickHouseDataSource", DataSourceTransform.class);
        // 0.7.2+
        transformTemplate.transform("com.clickhouse.jdbc.DataSourceV1", DataSourceTransform.class);
    }

    public static class DataSourceTransform implements TransformCallback {

        private static final String URL_FIELD = "url";

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            // These data sources create the connection without Driver.connect().
            // ClickHouseDataSource of 0.7.2+ has no url, it delegates to a data source that is recorded by itself.
            if (!target.hasField(URL_FIELD, "java.lang.String")) {
                return null;
            }
            target.addGetter(UrlGetter.class, URL_FIELD);

            // skips the bridge getConnection():java.sql.Connection the compiler adds next to getConnection():ClickHouseConnection
            final MethodFilter getConnection = MethodFilters.chain(MethodFilters.name("getConnection"), MethodFilters.modifierNot(MethodFilters.SYNTHETIC));
            for (InstrumentMethod method : target.getDeclaredMethods(getConnection)) {
                method.addScopedInterceptor(ClickHouseDataSourceGetConnectionInterceptor.class, CLICK_HOUSE_SCOPE, ExecutionPolicy.BOUNDARY);
            }

            return target.toBytecode();
        }
    }

    private void addPreparedStatementTransformer(final JdbcAutoCommitConfig config) {
        TransformCallbackParameters parameters = TransformCallbackParametersBuilder.newBuilder()
                .addJdbcConfig(config)
                .build();
        // 0.4.0 ~ 0.7.x
        transformTemplate.transform("com.clickhouse.jdbc.internal.AbstractPreparedStatement", AbstractPreparedStatementTransform.class, parameters);
        transformTemplate.transform("com.clickhouse.jdbc.internal.SqlBasedPreparedStatement", PreparedStatementTransform.class, parameters);

        transformTemplate.transform("com.clickhouse.jdbc.internal.InputBasedPreparedStatement", PreparedStatementTransform.class, parameters);
        transformTemplate.transform("com.clickhouse.jdbc.internal.TableBasedPreparedStatement", PreparedStatementTransform.class, parameters);
        transformTemplate.transform("com.clickhouse.jdbc.internal.StreamBasedPreparedStatement", PreparedStatementTransform.class, parameters);

        // 0.8.0
        transformTemplate.transform("com.clickhouse.jdbc.PreparedStatementImpl", PreparedStatementTransform.class, parameters);
        // 0.9.0, beta.row_binary_for_simple_insert
        transformTemplate.transform("com.clickhouse.jdbc.WriterStatementImpl", PreparedStatementTransform.class, parameters);
    }

    public static class PreparedStatementTransform implements TransformCallback {
        private final JdbcAutoCommitConfig config;

        public PreparedStatementTransform(JdbcAutoCommitConfig config) {
            this.config = Objects.requireNonNull(config, "config");
        }

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            target.addField(DatabaseInfoAccessor.class);
            target.addField(ParsingResultAccessor.class);
            target.addField(BindValueAccessor.class);

            int maxBindValueSize = config.getMaxSqlBindValueSize();

            final Class<? extends Interceptor> preparedStatementInterceptor = ClickHousePreparedStatementExecuteQueryInterceptor.class;
            InstrumentMethod executeMethod = target.getDeclaredMethod("execute");
            if (executeMethod != null) {
                executeMethod.addScopedInterceptor(preparedStatementInterceptor, va(maxBindValueSize), CLICK_HOUSE_SCOPE);
            }
            InstrumentMethod executeQueryMethod = target.getDeclaredMethod("executeQuery");
            if (executeQueryMethod != null) {
                executeQueryMethod.addScopedInterceptor(preparedStatementInterceptor, va(maxBindValueSize), CLICK_HOUSE_SCOPE);
            }
            InstrumentMethod executeUpdateMethod = target.getDeclaredMethod("executeUpdate");
            if (executeUpdateMethod != null) {
                executeUpdateMethod.addScopedInterceptor(preparedStatementInterceptor, va(maxBindValueSize), CLICK_HOUSE_SCOPE);
            }
            InstrumentMethod executeLargeUpdateMethod = target.getDeclaredMethod("executeLargeUpdate");
            if (executeLargeUpdateMethod != null) {
                executeLargeUpdateMethod.addScopedInterceptor(preparedStatementInterceptor, va(maxBindValueSize), CLICK_HOUSE_SCOPE);
            }
            // 0.8.0: 0.4.0 ~ 0.7.x declare them in the super classes
            addExecuteBatchInterceptor(target);

            if (config.isTraceSqlBindValue()) {
                final PreparedStatementBindingMethodFilter excludes = PreparedStatementBindingMethodFilter.excludes("setRowId", "setNClob", "setSQLXML");
                final List<InstrumentMethod> declaredMethods = target.getDeclaredMethods(excludes);
                for (InstrumentMethod method : declaredMethods) {
                    method.addScopedInterceptor(PreparedStatementBindVariableInterceptor.class, CLICK_HOUSE_SCOPE, ExecutionPolicy.BOUNDARY);
                }
            }

            return target.toBytecode();
        }
    }


    // 0.4.0 ~ 0.7.x: executeUpdate() is the final method of AbstractPreparedStatement, the sub classes do not declare it.
    // executeLargeBatch() of the prepared statements is declared in it too.
    // The fields are added to the sub classes by PreparedStatementTransform.
    public static class AbstractPreparedStatementTransform implements TransformCallback {

        private final JdbcAutoCommitConfig config;

        public AbstractPreparedStatementTransform(JdbcAutoCommitConfig config) {
            this.config = Objects.requireNonNull(config, "config");
        }

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            InstrumentMethod executeUpdateMethod = target.getDeclaredMethod("executeUpdate");
            if (executeUpdateMethod != null) {
                executeUpdateMethod.addScopedInterceptor(ClickHousePreparedStatementExecuteQueryInterceptor.class, va(config.getMaxSqlBindValueSize()), CLICK_HOUSE_SCOPE);
            }
            // executeLargeBatch(), executeBatch() is declared in ClickHouseStatementImpl
            addExecuteBatchInterceptor(target);

            return target.toBytecode();
        }
    }

    private void addStatementTransformer() {

        // 0.4.0 ~ 0.7.x
        transformTemplate.transform("com.clickhouse.jdbc.internal.ClickHouseStatementImpl", StatementTransformer.class);
        // 0.8.0
        transformTemplate.transform("com.clickhouse.jdbc.StatementImpl", StatementTransformer.class);
    }

    public static class StatementTransformer implements TransformCallback {

        @Override
        public byte[] doInTransform(Instrumentor instrumentor, ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) throws InstrumentException {
            InstrumentClass target = instrumentor.getInstrumentClass(loader, className, classfileBuffer);

            if (!target.isInterceptable()) {
                return null;
            }

            target.addField(DatabaseInfoAccessor.class);

            final Class<? extends Interceptor> executeQueryInterceptor = ClickHouseStatementExecuteQueryInterceptor.class;
            InstrumentUtils.findMethod(target, "executeQuery", "java.lang.String")
                    .addScopedInterceptor(executeQueryInterceptor, CLICK_HOUSE_SCOPE);

            final Class<? extends Interceptor> executeUpdateInterceptor = ClickHouseStatementExecuteUpdateInterceptor.class;
            InstrumentUtils.findMethod(target, "executeUpdate", "java.lang.String")
                    .addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            InstrumentUtils.findMethod(target, "executeUpdate", "java.lang.String", "int")
                    .addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            InstrumentUtils.findMethod(target, "execute", "java.lang.String")
                    .addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            InstrumentUtils.findMethod(target, "execute", "java.lang.String", "int")
                    .addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            InstrumentMethod executeLargeUpdateMethod = target.getDeclaredMethod("executeLargeUpdate", "java.lang.String");
            if (executeLargeUpdateMethod != null) {
                executeLargeUpdateMethod.addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            }
            InstrumentMethod executeLargeUpdateMethod2 = target.getDeclaredMethod("executeLargeUpdate", "java.lang.String", "int");
            if (executeLargeUpdateMethod2 != null) {
                executeLargeUpdateMethod2.addScopedInterceptor(executeUpdateInterceptor, CLICK_HOUSE_SCOPE);
            }
            addExecuteBatchInterceptor(target);

            return target.toBytecode();
        }
    }

    // One event for the batch: the statements that the driver executes in the batch are in the same scope
    private static void addExecuteBatchInterceptor(InstrumentClass target) throws InstrumentException {
        InstrumentMethod executeBatchMethod = target.getDeclaredMethod("executeBatch");
        if (executeBatchMethod != null) {
            executeBatchMethod.addScopedInterceptor(ClickHouseStatementExecuteBatchInterceptor.class, CLICK_HOUSE_SCOPE);
        }
        InstrumentMethod executeLargeBatchMethod = target.getDeclaredMethod("executeLargeBatch");
        if (executeLargeBatchMethod != null) {
            executeLargeBatchMethod.addScopedInterceptor(ClickHouseStatementExecuteBatchInterceptor.class, CLICK_HOUSE_SCOPE);
        }
    }

    @Override
    public void setTransformTemplate(TransformTemplate transformTemplate) {
        this.transformTemplate = transformTemplate;
    }
}
