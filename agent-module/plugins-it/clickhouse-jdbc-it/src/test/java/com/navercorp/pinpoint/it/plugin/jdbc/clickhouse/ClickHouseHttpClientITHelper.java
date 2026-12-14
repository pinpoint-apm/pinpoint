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
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.DriverProperties;
import com.navercorp.pinpoint.plugin.jdbc.clickhouse.ClickHouseConstants;
import org.junit.jupiter.api.Assertions;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;

/**
 * The driver sends its requests with httpclient5.
 * With both plugins the HTTP events stay in the call tree, but they are not server map links (HTTP_CLIENT_5_INTERNAL).
 */
public class ClickHouseHttpClientITHelper {
    private static final String DB_TYPE = ClickHouseConstants.CLICK_HOUSE.getName();
    private static final String DB_EXECUTE_QUERY = ClickHouseConstants.CLICK_HOUSE_EXECUTE_QUERY.getName();
    private static final String HTTP_CLIENT_INTERNAL = "HTTP_CLIENT_5_INTERNAL";

    private final DriverProperties driverProperties;

    public ClickHouseHttpClientITHelper(DriverProperties driverProperties) {
        this.driverProperties = driverProperties;
    }

    public void testStatement() throws Exception {
        try (Connection conn = connect()) {
            try (Statement statement = conn.createStatement(); ResultSet resultSet = statement.executeQuery("SELECT 1")) {
                Assertions.assertTrue(resultSet.next());
            }
            try (PreparedStatement preparedStatement = conn.prepareStatement("SELECT ?")) {
                preparedStatement.setInt(1, 1);
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    Assertions.assertTrue(resultSet.next());
                }
            }
        }
        verifyHttpClient();
    }

    // The methods that call the server without a JDBC event
    public void testConnectionMethod() throws Exception {
        try (Connection conn = connect()) {
            Assertions.assertTrue(conn.isValid(3));
            Assertions.assertNotNull(conn.getMetaData().getDatabaseProductVersion());
        }
        verifyHttpClient();
    }

    private Connection connect() throws Exception {
        final Driver driver = new ClickHouseDriver();
        final Properties properties = new Properties();
        properties.put("user", driverProperties.getUser());
        properties.put("password", driverProperties.getPassword());
        return driver.connect(driverProperties.getUrl(), properties);
    }

    private void verifyHttpClient() {
        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        verifier.ignoreServiceType(DB_TYPE, DB_EXECUTE_QUERY);
        Assertions.assertTrue(verifier.getTraceCount() > 0, "HTTP client events");
        // HTTP_CLIENT_5 would add the ClickHouse server to the server map twice
        verifier.ignoreServiceType(HTTP_CLIENT_INTERNAL);
        verifier.verifyTraceCount(0);
    }
}
