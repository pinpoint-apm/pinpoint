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

import com.clickhouse.jdbc.ClickHouseDataSource;
import com.clickhouse.jdbc.ClickHouseDriver;
import com.navercorp.pinpoint.bootstrap.context.DatabaseInfo;
import com.navercorp.pinpoint.bootstrap.plugin.test.Expectations;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.DriverProperties;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.JDBCApi;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.ClickHouseConstants;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.ClickHouseJdbcUrlParser;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * The connections that are not created by the driver class of the JDBC API:
 * ClickHouseDriver that delegates to another driver, and ClickHouseDataSource.
 */
public class ClickHouseConnectionITHelper {

    private static final String SQL = "SELECT now()";
    private static final String DB_TYPE = ClickHouseConstants.CLICK_HOUSE.getName();
    private static final String DB_EXECUTE_QUERY = ClickHouseConstants.CLICK_HOUSE_EXECUTE_QUERY.getName();

    // 0.8.0+
    private static final String DRIVER_V2 = "com.clickhouse.jdbc.Driver";
    private static final String CONNECTION_V2 = "com.clickhouse.jdbc.ConnectionImpl";
    // 0.7.2+
    private static final String DATA_SOURCE_V1 = "com.clickhouse.jdbc.DataSourceV1";

    private final DriverProperties driverProperties;
    private final JDBCApi jdbcApi;
    private final String jdbcUrl;
    private final String databaseAddress;
    private final String databaseName;

    public ClickHouseConnectionITHelper(DriverProperties driverProperties, JDBCApi jdbcApi) {
        this.driverProperties = driverProperties;
        this.jdbcApi = jdbcApi;
        this.jdbcUrl = driverProperties.getUrl();
        DatabaseInfo databaseInfo = new ClickHouseJdbcUrlParser().parse(jdbcUrl);
        this.databaseAddress = databaseInfo.getHost().get(0);
        this.databaseName = databaseInfo.getDatabaseId();
    }

    public void testDriverConnect() throws Exception {
        Driver driver = new ClickHouseDriver();
        try (Connection connection = driver.connect(jdbcUrl, newProperties())) {
            query(connection);
        }

        // ClickHouseDriver of 0.7.2+ delegates to another driver, only the outermost connect() is recorded
        Method connect = ClickHouseDriver.class.getMethod("connect", String.class, Properties.class);
        verify(connect, true);
    }

    public void testDataSource() throws Exception {
        DataSource dataSource = new ClickHouseDataSource(jdbcUrl, newProperties());
        final boolean v2;
        try (Connection connection = dataSource.getConnection()) {
            v2 = isV2(connection);
            query(connection);
        }

        verifyDataSource(v2, "getConnection");
    }

    public void testDataSourceWithUser() throws Exception {
        DataSource dataSource = new ClickHouseDataSource(jdbcUrl);
        final boolean v2;
        try (Connection connection = dataSource.getConnection(driverProperties.getUser(), driverProperties.getPassword())) {
            v2 = isV2(connection);
            query(connection);
        }

        verifyDataSource(v2, "getConnection", String.class, String.class);
    }

    private boolean isV2(Connection connection) {
        return CONNECTION_V2.equals(connection.getClass().getName());
    }

    private void verifyDataSource(boolean v2, String name, Class<?>... parameterTypes) throws Exception {
        if (v2) {
            // 0.8.0+: the data source creates the connection by Driver.connect()
            Class<?> driverV2 = Class.forName(DRIVER_V2, false, ClickHouseDriver.class.getClassLoader());
            verify(driverV2.getMethod("connect", String.class, Properties.class), true);
            return;
        }
        // ~0.7.x: the data source creates the connection by itself
        Class<?> dataSourceV1 = findClass(DATA_SOURCE_V1);
        if (dataSourceV1 == null) {
            dataSourceV1 = ClickHouseDataSource.class;
        }
        verify(dataSourceV1.getMethod(name, parameterTypes), false);
    }

    private void verify(Method connect, boolean urlArgument) {
        PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        if (urlArgument) {
            verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName, Expectations.cachedArgs(jdbcUrl)));
        } else {
            verifier.verifyTrace(Expectations.event(DB_TYPE, connect, null, databaseAddress, databaseName));
        }

        Method executeQuery = jdbcApi.getStatement().getExecuteQuery();
        verifier.verifyTrace(Expectations.event(DB_EXECUTE_QUERY, executeQuery, null, databaseAddress, databaseName, Expectations.sql(SQL, null)));

        verifier.verifyTraceCount(0);
    }

    private Class<?> findClass(String name) {
        try {
            return Class.forName(name, false, ClickHouseDriver.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private Properties newProperties() {
        Properties properties = new Properties();
        properties.put("user", driverProperties.getUser());
        properties.put("password", driverProperties.getPassword());
        return properties;
    }

    private void query(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery(SQL)) {
                resultSet.next();
            }
        }
    }
}
