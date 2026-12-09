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

package com.pinpoint.test.plugin;

import com.pinpoint.test.common.view.ApiLinkPage;
import com.pinpoint.test.common.view.HrefTag;
import org.apache.pinot.client.Connection;
import org.apache.pinot.client.PreparedStatement;
import org.apache.pinot.client.ResultSetGroup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

@RestController
public class PinotPluginController {

    private static final String SQL = "SELECT count(*) AS cnt FROM %s WHERE applicationName = '%s' AND ts > %d LIMIT 10";

    private final RequestMappingHandlerMapping handlerMapping;
    private final Connection connection;
    private final int brokerPort;

    public PinotPluginController(RequestMappingHandlerMapping handlerMapping, Connection connection,
                                 @Value("${pinot.fake-broker.port}") int brokerPort) {
        this.handlerMapping = Objects.requireNonNull(handlerMapping, "handlerMapping");
        this.connection = Objects.requireNonNull(connection, "connection");
        this.brokerPort = brokerPort;
    }

    @GetMapping("/")
    String welcome() {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = this.handlerMapping.getHandlerMethods();
        List<HrefTag> list = new ArrayList<>();
        for (RequestMappingInfo info : handlerMethods.keySet()) {
            for (String path : info.getDirectPaths()) {
                list.add(HrefTag.of(path));
            }
        }
        list.sort(Comparator.comparing(HrefTag::getPath));
        return new ApiLinkPage("pinot-plugin-testweb")
                .addHrefTag(list)
                .build();
    }

    // Connection.execute(): the transport waits for the response
    @GetMapping("/pinot/sync")
    public String sync() {
        ResultSetGroup result = connection.execute(sql(FakePinotBroker.DEFAULT_TABLE));
        return "sync count=" + result.getResultSet(0).getLong(0, 0);
    }

    @GetMapping("/pinot/sync/slow")
    public String syncSlow() {
        ResultSetGroup result = connection.execute(sql(FakePinotBroker.SLOW_TABLE));
        return "sync slow count=" + result.getResultSet(0).getLong(0, 0);
    }

    // the broker answers 200 with exceptions in the body, Connection throws PinotClientException
    @GetMapping("/pinot/sync/exception")
    public String syncException() {
        try {
            connection.execute(sql(FakePinotBroker.ERROR_TABLE));
            return "no exception";
        } catch (Exception e) {
            return "failed=" + e;
        }
    }

    @GetMapping("/pinot/sync/http500")
    public String syncHttp500() {
        try {
            connection.execute(sql(FakePinotBroker.HTTP500_TABLE));
            return "no exception";
        } catch (Exception e) {
            return "failed=" + e;
        }
    }

    @GetMapping("/pinot/prepared")
    public String prepared() {
        PreparedStatement statement = connection.prepareStatement("SELECT count(*) AS cnt FROM myTable WHERE applicationName = ? AND ts > ? LIMIT 10");
        statement.setString(0, "testapp");
        statement.setLong(1, System.currentTimeMillis());
        ResultSetGroup result = statement.execute();
        return "prepared count=" + result.getResultSet(0).getLong(0, 0);
    }

    // Connection.executeAsync(): the transport returns before the response arrives
    @GetMapping("/pinot/async")
    public String async() throws Exception {
        CompletableFuture<ResultSetGroup> future = connection.executeAsync(sql(FakePinotBroker.DEFAULT_TABLE));
        return "async count=" + future.get().getResultSet(0).getLong(0, 0);
    }

    @GetMapping("/pinot/async/slow")
    public String asyncSlow() throws Exception {
        CompletableFuture<ResultSetGroup> future = connection.executeAsync(sql(FakePinotBroker.SLOW_TABLE));
        return "async slow count=" + future.get().getResultSet(0).getLong(0, 0);
    }

    // executeAsync() does not check the exceptions of the body
    @GetMapping("/pinot/async/exception")
    public String asyncException() throws Exception {
        CompletableFuture<ResultSetGroup> future = connection.executeAsync(sql(FakePinotBroker.ERROR_TABLE));
        return "async exceptions=" + future.get().getExceptions().size();
    }

    // JDBC client: PinotStatement calls the same java client Connection
    @GetMapping("/pinot/jdbc")
    public String jdbc() throws Exception {
        String url = "jdbc:pinot://localhost:" + brokerPort;
        try (java.sql.Connection jdbcConnection = DriverManager.getConnection(url);
             Statement statement = jdbcConnection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql(FakePinotBroker.DEFAULT_TABLE))) {
            resultSet.next();
            return "jdbc count=" + resultSet.getLong(1);
        }
    }

    private static String sql(String table) {
        return String.format(SQL, table, "testapp", System.currentTimeMillis());
    }
}
