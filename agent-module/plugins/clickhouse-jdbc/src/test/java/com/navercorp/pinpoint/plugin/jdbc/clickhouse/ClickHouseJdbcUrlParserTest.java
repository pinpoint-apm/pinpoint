package com.navercorp.pinpoint.plugin.jdbc.clickhouse;


import com.navercorp.pinpoint.bootstrap.context.DatabaseInfo;
import com.navercorp.pinpoint.common.trace.ServiceType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

/**
 * @author intr3p1d
 */
public class ClickHouseJdbcUrlParserTest {

    private final Logger logger = LogManager.getLogger(getClass());
    private final ClickHouseJdbcUrlParser clickHouseJdbcUrlParser = new ClickHouseJdbcUrlParser();

    private static final ServiceType SERVICE_TYPE = ClickHouseConstants.CLICK_HOUSE;

    @Test
    public void clickHouseParse1() {
        final String jdbcUrl = "jdbc:ch://(https://explorer@play.clickhouse.com:443),"
                + "(https://demo:demo@github.demo.trial.altinity.cloud)"
                + "/default?failover=1&load_balancing_policy=random";
        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse(jdbcUrl);
        Assertions.assertTrue(dbInfo.isParsingComplete());

        Assertions.assertEquals(SERVICE_TYPE, dbInfo.getType());
        Assertions.assertEquals("play.clickhouse.com:443", dbInfo.getHost().get(0));
        Assertions.assertEquals("github.demo.trial.altinity.cloud", dbInfo.getHost().get(1));
        Assertions.assertEquals("default", dbInfo.getDatabaseId());
        Assertions.assertEquals("jdbc:ch://play.clickhouse.com:443,github.demo.trial.altinity.cloud/default", dbInfo.getUrl());
    }

    @Test
    public void clickHouseParse2() {
        final String jdbcUrl = "jdbc:clickhouse://(https://explorer@play.clickhouse.com:443),"
                + "(https://demo:demo@github.demo.trial.altinity.cloud)"
                + "/default?failover=1&load_balancing_policy=random";
        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse(jdbcUrl);
        Assertions.assertTrue(dbInfo.isParsingComplete());

        Assertions.assertEquals(SERVICE_TYPE, dbInfo.getType());
        Assertions.assertEquals("play.clickhouse.com:443", dbInfo.getHost().get(0));
        Assertions.assertEquals("github.demo.trial.altinity.cloud", dbInfo.getHost().get(1));
        Assertions.assertEquals("default", dbInfo.getDatabaseId());
        Assertions.assertEquals("jdbc:clickhouse://play.clickhouse.com:443,github.demo.trial.altinity.cloud/default", dbInfo.getUrl());
    }

    @Test
    public void parseFailTest1() {
        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse(null);
        Assertions.assertFalse(dbInfo.isParsingComplete());

        Assertions.assertEquals(ServiceType.UNKNOWN_DB, dbInfo.getType());
    }


    @Test
    public void parse() {
        final String jdbcUrl = "jdbc:clickhouse:http://localhost:32773/default";

        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse(jdbcUrl);
        Assertions.assertTrue(dbInfo.isParsingComplete());

        Assertions.assertEquals(SERVICE_TYPE, dbInfo.getType());
        Assertions.assertEquals("localhost:32773", dbInfo.getHost().get(0));
        Assertions.assertEquals("default", dbInfo.getDatabaseId());
        Assertions.assertEquals("jdbc:clickhouse:http://localhost:32773/default", dbInfo.getUrl());
    }

    // The URLs of https://clickhouse.com/docs/integrations/language-clients/java/jdbc
    // 0.8+: jdbc:(ch|clickhouse)[:<protocol>]://endpoint[:port][/<database>][?param1=value1&param2=value2][#tag1,tag2,...]
    @Test
    public void parseEndpoint() {
        assertParse("jdbc:clickhouse:http://localhost:8123", "jdbc:clickhouse:http://localhost:8123", "", "localhost:8123");
        assertParse("jdbc:ch:https://your-service.clickhouse.cloud:8443", "jdbc:ch:https://your-service.clickhouse.cloud:8443", "", "your-service.clickhouse.cloud:8443");
        assertParse("jdbc:clickhouse:https://your-service.clickhouse.cloud:8443", "jdbc:clickhouse:https://your-service.clickhouse.cloud:8443", "", "your-service.clickhouse.cloud:8443");
        assertParse("jdbc:ch:http://localhost:8123/", "jdbc:ch:http://localhost:8123", "", "localhost:8123");
        assertParse("jdbc:ch:https://localhost:8443/", "jdbc:ch:https://localhost:8443", "", "localhost:8443");
    }

    @Test
    public void parseDatabase() {
        assertParse("jdbc:ch://my-server:8123/system", "jdbc:ch://my-server:8123/system", "system", "my-server:8123");
        assertParse("jdbc:ch://your-server:8443/system", "jdbc:ch://your-server:8443/system", "system", "your-server:8443");
        assertParse("jdbc:ch://my-server/system", "jdbc:ch://my-server/system", "system", "my-server");
    }

    @Test
    public void parseParameters() {
        assertParse("jdbc:clickhouse:https://localhost:8443?ssl=true", "jdbc:clickhouse:https://localhost:8443", "", "localhost:8443");
        assertParse("jdbc:ch://localhost:8123?jdbc_ignore_unsupported_values=true&socket_timeout=10", "jdbc:ch://localhost:8123", "", "localhost:8123");
        assertParse("jdbc:ch:http://localhost:8123/?user=default&password=password&client_name=my-app-01", "jdbc:ch:http://localhost:8123", "", "localhost:8123");
        assertParse("jdbc:ch://my-server:8443/default?jdbc_ignore_unsupported_values=true&socket_rcvbuf=800000", "jdbc:ch://my-server:8443/default", "default", "my-server:8443");
        assertParse("jdbc:clickhouse://localhost:8123/default?jdbc_metrics_recorder=com.clickhouse.client.api.observability.micrometer.MicrometerMetricsRecorder",
                "jdbc:clickhouse://localhost:8123/default", "default", "localhost:8123");
    }

    @Test
    public void parseParametersWithComma() {
        // ',' in the parameter value is not the endpoint separator
        assertParse("jdbc:ch:https://localhost:8443?http_header_X-CLICKHOUSE-QUOTA=test&http_header_X-CLICKHOUSE-TEST=value1,value2", "jdbc:ch:https://localhost:8443", "", "localhost:8443");
        assertParse("jdbc:ch:http://localhost:8123?custom_http_headers=X-ClickHouse-Quota%3Dtest,X-ClickHouse-Test%3Dtest", "jdbc:ch:http://localhost:8123", "", "localhost:8123");
    }

    @Test
    public void parseCloudParameters() {
        assertParse("jdbc:ch:https://your-service.clickhouse.cloud:8443?http_header_X-CLICKHOUSE-REPLICA-TAG=my-app-session-1",
                "jdbc:ch:https://your-service.clickhouse.cloud:8443", "", "your-service.clickhouse.cloud:8443");
        assertParse("jdbc:ch:https://your-service.clickhouse.cloud:8443?bearer_token=your_jwt_token",
                "jdbc:ch:https://your-service.clickhouse.cloud:8443", "", "your-service.clickhouse.cloud:8443");
    }

    // ~0.7.x: jdbc:(ch|clickhouse)[:<protocol>]://endpoint1[,endpoint2,...][/<database>][?param1=value1&param2=value2][#tag1,tag2,...]
    @Test
    public void parseDefaultProtocolAndPort() {
        assertParse("jdbc:ch://localhost", "jdbc:ch://localhost", "", "localhost");
        assertParse("jdbc:ch:https://localhost", "jdbc:ch:https://localhost", "", "localhost");
        assertParse("jdbc:clickhouse:http://localhost:8443?ssl=true&sslmode=STRICT", "jdbc:clickhouse:http://localhost:8443", "", "localhost:8443");
        assertParse("jdbc:ch:grpc://localhost", "jdbc:ch:grpc://localhost", "", "localhost");
        assertParse("jdbc:clickhouse:grpc://localhost:9100", "jdbc:clickhouse:grpc://localhost:9100", "", "localhost:9100");
    }

    // endpoint1[,endpoint2,...] and [#tag1,tag2,...] are in the URL syntax, the document has no example
    @Test
    public void parseMultipleEndpoints() {
        assertParse("jdbc:ch://server1,server2,server3/database", "jdbc:ch://server1,server2,server3/database", "database", "server1", "server2", "server3");
        assertParse("jdbc:clickhouse:https://server1:8443,server2:8443/database?failover=2", "jdbc:clickhouse:https://server1:8443,server2:8443/database", "database", "server1:8443", "server2:8443");
    }

    @Test
    public void parseTags() {
        assertParse("jdbc:clickhouse:http://localhost:8123/default#tag1,tag2", "jdbc:clickhouse:http://localhost:8123/default", "default", "localhost:8123");
        assertParse("jdbc:clickhouse:http://localhost:8123/default?ssl=true#tag1,tag2", "jdbc:clickhouse:http://localhost:8123/default", "default", "localhost:8123");
        assertParse("jdbc:clickhouse:http://localhost:8123#tag1,tag2", "jdbc:clickhouse:http://localhost:8123", "", "localhost:8123");
    }

    // The URLs of ClickHouseJdbcUrlParserTest of the driver, the document has no credentials in the endpoint
    @Test
    public void parseCredentials() {
        assertParse("jdbc:clickhouse://user:a:passwd@foo.ch/test", "jdbc:clickhouse://foo.ch/test", "test", "foo.ch");
        assertParse("jdbc:clickhouse://me@localhost:1234/mydb?password=123", "jdbc:clickhouse://localhost:1234/mydb", "mydb", "localhost:1234");
        assertParse("jdbc:clickhouse://let%40me%3Ain:let%40me%3Ain@foo.ch", "jdbc:clickhouse://foo.ch", "", "foo.ch");
        assertParse("jdbc:ch:https://:letmein@127.0.0.1:3218/db1", "jdbc:ch:https://127.0.0.1:3218/db1", "db1", "127.0.0.1:3218");
    }

    @Test
    public void parseIpv6() {
        assertParse("jdbc:clickhouse://[::1]:1234", "jdbc:clickhouse://[::1]:1234", "", "[::1]:1234");
        assertParse("jdbc:clickhouse://[::1]/dbdb", "jdbc:clickhouse://[::1]/dbdb", "dbdb", "[::1]");
        assertParse("jdbc:clickhouse:http://[::1]:3218/db1?ssl=true&sslmode=STRICT", "jdbc:clickhouse:http://[::1]:3218/db1", "db1", "[::1]:3218");
        assertParse("jdbc:ch:https://:letmein@[::1]:3218/db1?user=aaa", "jdbc:ch:https://[::1]:3218/db1", "db1", "[::1]:3218");
    }

    @Test
    public void parseFailTest2() {
        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse("jdbc:mysql://localhost:3306/db");
        Assertions.assertFalse(dbInfo.isParsingComplete());
        Assertions.assertEquals(ServiceType.UNKNOWN_DB, dbInfo.getType());

        // no endpoint
        Assertions.assertFalse(clickHouseJdbcUrlParser.parse("jdbc:clickhouse:.").isParsingComplete());
        Assertions.assertFalse(clickHouseJdbcUrlParser.parse("jdbc:clickhouse://").isParsingComplete());
        Assertions.assertFalse(clickHouseJdbcUrlParser.parse("jdbc:clickhouse:///db").isParsingComplete());
    }

    private void assertParse(String jdbcUrl, String normalizedUrl, String databaseId, String... hosts) {
        DatabaseInfo dbInfo = clickHouseJdbcUrlParser.parse(jdbcUrl);
        Assertions.assertTrue(dbInfo.isParsingComplete(), jdbcUrl);

        Assertions.assertEquals(SERVICE_TYPE, dbInfo.getType(), jdbcUrl);
        Assertions.assertEquals(Arrays.asList(hosts), dbInfo.getHost(), jdbcUrl);
        Assertions.assertEquals(databaseId, dbInfo.getDatabaseId(), jdbcUrl);
        Assertions.assertEquals(normalizedUrl, dbInfo.getUrl(), jdbcUrl);
        Assertions.assertEquals(jdbcUrl, dbInfo.getRealUrl(), jdbcUrl);
    }
}
