/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.it.plugin.pinot;

import com.navercorp.pinpoint.bootstrap.plugin.test.Expectations;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.navercorp.pinpoint.it.plugin.utils.AgentPath;
import com.navercorp.pinpoint.it.plugin.utils.PluginITConstants;
import com.navercorp.pinpoint.plugin.pinot.PinotQueryException;
import com.navercorp.pinpoint.test.plugin.api.Dependency;
import com.navercorp.pinpoint.test.plugin.api.ImportPlugin;
import com.navercorp.pinpoint.test.plugin.api.JvmVersion;
import com.navercorp.pinpoint.test.plugin.api.PinpointAgent;
import com.navercorp.pinpoint.test.plugin.api.PluginForkedTest;
import org.apache.pinot.client.Connection;
import org.apache.pinot.client.ConnectionFactory;
import org.apache.pinot.client.JsonAsyncHttpPinotClientTransport;
import org.apache.pinot.client.PinotClientException;
import org.apache.pinot.client.ResultSetGroup;
import org.asynchttpclient.AsyncCompletionHandler;
import org.asynchttpclient.AsyncHandler;
import org.asynchttpclient.DefaultAsyncHttpClient;
import org.asynchttpclient.HttpResponseStatus;
import org.asynchttpclient.Request;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

/**
 * The Pinot client sends its queries with org.asynchttpclient.
 * With both plugins the HTTP event stays in the call tree, but it is not a server map link (ASYNC_HTTP_CLIENT_INTERNAL).
 */
@PluginForkedTest
@PinpointAgent(AgentPath.PATH)
@JvmVersion(11)
@Dependency({"org.apache.pinot:pinot-java-client:[1.0.0],[1.3.0],[1.5.1,1.max]",
        // the transitive jackson artifacts do not match each other without the dependencyManagement of Pinot
        "com.fasterxml.jackson.core:jackson-core:2.21.1",
        "com.fasterxml.jackson.core:jackson-databind:2.21.1",
        "com.fasterxml.jackson.core:jackson-annotations:2.21",
        PluginITConstants.VERSION})
@ImportPlugin({"com.navercorp.pinpoint:pinpoint-pinot-plugin", "com.navercorp.pinpoint:pinpoint-ning-asynchttpclient-plugin"})
public class PinotClientWithHttpClientIT {

    private static FakePinotBroker broker;
    private static Connection connection;

    @BeforeAll
    public static void beforeClass() throws Exception {
        broker = new FakePinotBroker();
        broker.start();
        connection = ConnectionFactory.fromHostList(broker.getHostAndPort());
    }

    @AfterAll
    public static void afterClass() throws Exception {
        if (connection != null) {
            connection.close();
        }
        if (broker != null) {
            broker.stop();
        }
    }

    @Test
    public void execute() throws Exception {
        final String query = "SELECT COUNT(*) FROM " + FakePinotBroker.DEFAULT_TABLE;
        final ResultSetGroup resultSetGroup = connection.execute(query);
        Assertions.assertEquals(42L, resultSetGroup.getResultSet(0).getLong(0));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        final Method executeQuery = JsonAsyncHttpPinotClientTransport.class.getDeclaredMethod("executeQuery", String.class, String.class);
        verifier.verifyTrace(Expectations.event("PINOT_EXECUTE_QUERY", executeQuery, null, broker.getHostAndPort(), broker.getHostAndPort(),
                Expectations.sql(query, null)));
        verifyHttpClient(verifier, 200);
    }

    @Test
    public void executeAsync() throws Exception {
        final String query = "SELECT COUNT(*) FROM " + FakePinotBroker.DEFAULT_TABLE;
        final ResultSetGroup resultSetGroup = connection.executeAsync(query).get();
        Assertions.assertEquals(42L, resultSetGroup.getResultSet(0).getLong(0));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        final Method executeQueryAsync = JsonAsyncHttpPinotClientTransport.class.getDeclaredMethod("executeQueryAsync", String.class, String.class);
        verifier.verifyTrace(Expectations.event("PINOT_EXECUTE_QUERY", executeQueryAsync, null, broker.getHostAndPort(), broker.getHostAndPort(),
                Expectations.sql(query, null)));
        verifyHttpClient(verifier, 200);
    }

    @Test
    public void executeHttpError() throws Exception {
        final String query = "SELECT COUNT(*) FROM " + FakePinotBroker.HTTP500_TABLE;
        PinotClientException exception = null;
        try {
            connection.execute(query);
        } catch (PinotClientException e) {
            exception = e;
        }
        Assertions.assertNotNull(exception);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        final Method executeQuery = JsonAsyncHttpPinotClientTransport.class.getDeclaredMethod("executeQuery", String.class, String.class);
        verifier.verifyTrace(Expectations.event("PINOT_EXECUTE_QUERY", executeQuery, exception, null, broker.getHostAndPort(), broker.getHostAndPort(),
                Expectations.sql(query, null), Expectations.notNull("")));
        verifyHttpClient(verifier, 500);
    }

    @Test
    public void executeBrokerException() throws Exception {
        final String query = "SELECT COUNT(*) FROM " + FakePinotBroker.ERROR_TABLE;
        PinotClientException exception = null;
        try {
            connection.execute(query);
        } catch (PinotClientException e) {
            exception = e;
        }
        Assertions.assertNotNull(exception);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();

        final Method executeQuery = JsonAsyncHttpPinotClientTransport.class.getDeclaredMethod("executeQuery", String.class, String.class);
        final Exception expected = new PinotQueryException("Broker response has processing exceptions");
        verifier.verifyTrace(Expectations.event("PINOT_EXECUTE_QUERY", executeQuery, expected, null, broker.getHostAndPort(), broker.getHostAndPort(),
                Expectations.sql(query, null), Expectations.notNull("")));
        verifyHttpClient(verifier, 200);
    }

    private void verifyHttpClient(PluginTestVerifier verifier, int statusCode) throws Exception {
        final String url = "http://" + broker.getHostAndPort() + "/query/sql";
        // ASYNC_HTTP_CLIENT inside the Pinot event would add the broker to the server map twice
        final Method execute = DefaultAsyncHttpClient.class.getDeclaredMethod("execute", Request.class, AsyncHandler.class);
        verifier.verifyTrace(Expectations.event("ASYNC_HTTP_CLIENT_INTERNAL", execute, null, null, broker.getHostAndPort(),
                Expectations.annotation("http.internal.display", url), Expectations.annotation("http.url", url),
                Expectations.annotation("http.entity", Expectations.anyAnnotationValue())));

        final Method onStatusReceived = AsyncCompletionHandler.class.getMethod("onStatusReceived", HttpResponseStatus.class);
        verifier.verifyTrace(Expectations.event("ASYNC", "Asynchronous Invocation"));
        verifier.verifyTrace(Expectations.event("ASYNC_HTTP_CLIENT_INTERNAL", onStatusReceived, Expectations.annotation("http.status.code", statusCode)));

        final Method onCompleted = AsyncCompletionHandler.class.getMethod("onCompleted");
        verifier.verifyTrace(Expectations.event("ASYNC", "Asynchronous Invocation"));
        verifier.verifyTrace(Expectations.event("ASYNC_HTTP_CLIENT_INTERNAL", onCompleted));

        verifier.verifyTraceCount(0);
    }
}
