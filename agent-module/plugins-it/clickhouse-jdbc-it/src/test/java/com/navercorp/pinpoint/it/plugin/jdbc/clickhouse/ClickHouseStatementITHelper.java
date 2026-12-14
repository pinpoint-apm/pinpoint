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
package com.navercorp.pinpoint.it.plugin.jdbc.clickhouse;

import com.clickhouse.jdbc.ClickHouseDriver;
import com.navercorp.pinpoint.bootstrap.context.DatabaseInfo;
import com.navercorp.pinpoint.bootstrap.plugin.test.Expectations;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.common.profiler.sql.DefaultSqlNormalizer;
import com.navercorp.pinpoint.common.profiler.sql.NormalizedSql;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.DriverProperties;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.JDBCApi;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.ClickHouseConstants;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.ClickHouseJdbcUrlParser;
import org.junit.jupiter.api.Assertions;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Properties;

/**
 * The statement methods that the driver class of the JDBC API does not declare:
 * PreparedStatement.executeUpdate() of 0.4.0 ~ 0.7.x is declared in AbstractPreparedStatement,
 * executeBatch() of 0.4.0 ~ 0.7.x is declared in ClickHouseStatementImpl.
 * The driver of 0.8.0 ~ 0.8.5 does not implement executeLargeUpdate().
 */
public class ClickHouseStatementITHelper {

    private static final String INSERT = "INSERT INTO account (id, name) VALUES (?, ?)";
    private static final String INSERT_LITERAL = "INSERT INTO account (id, name) VALUES (2, 'maru')";
    private static final String INSERT_FORMAT = "INSERT INTO account FORMAT CSV";
    private static final String DB_TYPE = ClickHouseConstants.CLICK_HOUSE.getName();
    private static final String DB_EXECUTE_QUERY = ClickHouseConstants.CLICK_HOUSE_EXECUTE_QUERY.getName();

    private final DriverProperties driverProperties;
    private final JDBCApi jdbcApi;
    private final String jdbcUrl;
    private final String databaseAddress;
    private final String databaseName;

    public ClickHouseStatementITHelper(DriverProperties driverProperties, JDBCApi jdbcApi) {
        this.driverProperties = driverProperties;
        this.jdbcApi = jdbcApi;
        this.jdbcUrl = driverProperties.getUrl();
        DatabaseInfo databaseInfo = new ClickHouseJdbcUrlParser().parse(jdbcUrl);
        this.databaseAddress = databaseInfo.getHost().get(0);
        this.databaseName = databaseInfo.getDatabaseId();
    }

    public void testPreparedStatementExecuteUpdate() throws Exception {
        final Method executeUpdate;
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
                statement.setLong(1, 1L);
                statement.setString(2, "maru");
                statement.executeUpdate();
                executeUpdate = statement.getClass().getMethod("executeUpdate");
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        Method prepareStatement = jdbcApi.getConnection().getPrepareStatement();
        verifier.verifyTrace(Expectations.event(DB_TYPE, prepareStatement, null, databaseAddress, databaseName, Expectations.sql(INSERT, null)));

        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeUpdate, null, databaseAddress, databaseName, Expectations.sql(INSERT, null, "1, maru")));

        verifier.verifyTraceCount(0);
    }

    public void testPreparedStatementExecuteLargeUpdate() throws Exception {
        final Method executeLargeUpdate;
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
                statement.setLong(1, 5L);
                statement.setString(2, "maru");
                statement.executeLargeUpdate();
                executeLargeUpdate = statement.getClass().getMethod("executeLargeUpdate");
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        Method prepareStatement = jdbcApi.getConnection().getPrepareStatement();
        verifier.verifyTrace(Expectations.event(DB_TYPE, prepareStatement, null, databaseAddress, databaseName, Expectations.sql(INSERT, null)));

        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeLargeUpdate, null, databaseAddress, databaseName, Expectations.sql(INSERT, null, "5, maru")));

        verifier.verifyTraceCount(0);
    }

    public void testStatementExecuteLargeUpdate() throws Exception {
        final Method executeLargeUpdate;
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            try (Statement statement = connection.createStatement()) {
                statement.executeLargeUpdate(INSERT_LITERAL);
                executeLargeUpdate = statement.getClass().getMethod("executeLargeUpdate", String.class);
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        NormalizedSql normalizedSql = new DefaultSqlNormalizer().normalizeSql(INSERT_LITERAL);
        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeLargeUpdate, null, databaseAddress, databaseName,
                Expectations.sql(normalizedSql.getNormalizedSql(), normalizedSql.getParseParameter())));

        verifier.verifyTraceCount(0);
    }

    // 0.4.0 ~ 0.7.x: StreamBasedPreparedStatement is created for the insert that has the format and no values
    public void testStreamBasedPreparedStatement() throws Exception {
        final Method executeUpdate;
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            try (PreparedStatement statement = connection.prepareStatement(INSERT_FORMAT)) {
                Assertions.assertEquals("com.clickhouse.jdbc.internal.StreamBasedPreparedStatement", statement.getClass().getName());
                statement.setBinaryStream(1, new ByteArrayInputStream("6,maru\n".getBytes(StandardCharsets.UTF_8)));
                statement.executeUpdate();
                executeUpdate = statement.getClass().getMethod("executeUpdate");
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        Method prepareStatement = jdbcApi.getConnection().getPrepareStatement();
        verifier.verifyTrace(Expectations.event(DB_TYPE, prepareStatement, null, databaseAddress, databaseName, Expectations.sql(INSERT_FORMAT, null)));

        // the bind value of the stream is its class name, the content is not recorded
        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeUpdate, null, databaseAddress, databaseName, Expectations.sql(INSERT_FORMAT, null, "java.io.ByteArrayInputStream")));

        verifier.verifyTraceCount(0);
    }

    public void testPreparedStatementExecuteBatch() throws Exception {
        testPreparedStatementExecuteBatch(new Properties());
    }

    // 0.9.0+: WriterStatementImpl is created for the simple insert
    public void testWriterStatementExecuteBatch() throws Exception {
        Properties properties = new Properties();
        properties.put("beta.row_binary_for_simple_insert", "true");
        testPreparedStatementExecuteBatch(properties);
    }

    private void testPreparedStatementExecuteBatch(Properties driverOptions) throws Exception {
        final Method executeBatch;
        Driver driver = new ClickHouseDriver();
        Properties properties = newProperties();
        properties.putAll(driverOptions);
        try (Connection connection = driver.connect(jdbcUrl, properties)) {
            try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
                statement.setLong(1, 3L);
                statement.setString(2, "maru");
                statement.addBatch();
                statement.setLong(1, 4L);
                statement.setString(2, "moon");
                statement.addBatch();
                statement.executeBatch();
                executeBatch = statement.getClass().getMethod("executeBatch");
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        Method prepareStatement = jdbcApi.getConnection().getPrepareStatement();
        verifier.verifyTrace(Expectations.event(DB_TYPE, prepareStatement, null, databaseAddress, databaseName, Expectations.sql(INSERT, null)));

        // one event for the batch, the bind values of the rows are not recorded
        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeBatch, null, databaseAddress, databaseName, Expectations.sql(INSERT, null)));

        verifier.verifyTraceCount(0);
    }

    public void testStatementExecuteBatch() throws Exception {
        final Method executeBatch;
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            try (Statement statement = connection.createStatement()) {
                statement.addBatch(INSERT_LITERAL);
                statement.addBatch(INSERT_LITERAL);
                statement.executeBatch();
                executeBatch = statement.getClass().getMethod("executeBatch");
            }
        }

        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));

        // one event for the batch, the statements of the batch are not recorded
        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeBatch, null, databaseAddress, databaseName));

        verifier.verifyTraceCount(0);
    }

    private Properties newProperties() {
        Properties properties = new Properties();
        properties.put("user", driverProperties.getUser());
        properties.put("password", driverProperties.getPassword());
        return properties;
    }
}
