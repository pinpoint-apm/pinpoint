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

import com.navercorp.pinpoint.it.plugin.utils.AgentPath;
import com.navercorp.pinpoint.it.plugin.utils.PluginITConstants;
import com.navercorp.pinpoint.it.plugin.utils.TestcontainersOption;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.DriverProperties;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.JDBCTestConstants;
import com.navercorp.pinpoint.it.plugin.utils.jdbc.testcontainers.DatabaseContainers;
import com.navercorp.pinpoint.test.plugin.api.Dependency;
import com.navercorp.pinpoint.test.plugin.api.ImportPlugin;
import com.navercorp.pinpoint.test.plugin.api.PinpointAgent;
import com.navercorp.pinpoint.test.plugin.api.PinpointConfig;
import com.navercorp.pinpoint.test.plugin.api.PluginForkedTest;
import com.navercorp.pinpoint.test.plugin.api.SharedDependency;
import com.navercorp.pinpoint.test.plugin.api.SharedTestBeforeAllResult;
import com.navercorp.pinpoint.test.plugin.api.SharedTestLifeCycleClass;
import org.junit.jupiter.api.Test;

import java.util.Properties;

/**
 * 0.5.0 ~ 0.7.x: the driver of the old implementation, httpclient5 is its default HTTP client.
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-clickhouse-jdbc-driver-plugin", "com.navercorp.pinpoint:pinpoint-httpclient5-plugin"})
@Dependency({
        PluginITConstants.VERSION, JDBCTestConstants.VERSION,
        TestcontainersOption.TEST_CONTAINER,
        // 0.7.0: its pom depends on clickhouse-http-client:0.7.0-SNAPSHOT that is not released
        "com.clickhouse:clickhouse-jdbc:[0.5.0,0.7.0),(0.7.0,0.8.0)",
        "com.clickhouse:clickhouse-http-client:0.5.0",
        "net.jpountz.lz4:lz4:1.3.0",
        "org.apache.httpcomponents.client5:httpclient5:5.2.3",
})
@PinpointConfig("pinpoint-clickhouse.config")
@SharedDependency({
        PluginITConstants.VERSION, JDBCTestConstants.VERSION,
        TestcontainersOption.TEST_CONTAINER,
        ClickHouseOption.CLICKHOUSE,
        "com.clickhouse:clickhouse-jdbc:0.9.0",
        "com.clickhouse:clickhouse-http-client:0.9.0",
        "net.jpountz.lz4:lz4:1.3.0",
        "org.apache.httpcomponents.client5:httpclient5:5.2.3",
})
@SharedTestLifeCycleClass(ClickHouseServer.class)
public class ClickHouse_0_5_x_HttpClientIT {

    private static final DriverProperties driverProperties = DatabaseContainers.readSystemProperties();

    @SharedTestBeforeAllResult
    public static void setBeforeAllResult(Properties beforeAllResult) {
    }

    @Test
    public void testStatement() throws Exception {
        new ClickHouseHttpClientITHelper(driverProperties).testStatement();
    }

    @Test
    public void testConnectionMethod() throws Exception {
        new ClickHouseHttpClientITHelper(driverProperties).testConnectionMethod();
    }
}
