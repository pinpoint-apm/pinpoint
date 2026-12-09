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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Answers the broker query API (POST /query/sql) and the controller broker list with fixed JSON.
 * The marker in the SQL text selects the behavior: SLOW_TABLE, ERROR_TABLE, HTTP500_TABLE.
 */
public class FakePinotBroker {

    static final String DEFAULT_TABLE = "myTable";
    static final String SLOW_TABLE = "slowTable";
    static final String ERROR_TABLE = "errorTable";
    static final String HTTP500_TABLE = "http500Table";

    private static final String RESULT = "{\"resultTable\":{\"dataSchema\":{\"columnNames\":[\"cnt\"],\"columnDataTypes\":[\"LONG\"]},"
            + "\"rows\":[[42]]},\"exceptions\":[],\"numDocsScanned\":42,\"totalDocs\":42,\"timeUsedMs\":3}";
    private static final String EXCEPTIONS = "{\"exceptions\":[{\"errorCode\":190,\"message\":\"TableDoesNotExistError\"}],"
            + "\"numDocsScanned\":0,\"totalDocs\":0,\"timeUsedMs\":1}";

    private final int port;
    private final HttpServer server;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    public FakePinotBroker(int port) throws IOException {
        this.port = port;
        this.server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
        this.server.setExecutor(executor);
        this.server.createContext("/query/sql", new QueryHandler());
        this.server.createContext("/", new BrokerListHandler());
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
        executor.shutdown();
    }

    private static void write(HttpExchange exchange, int status, String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private class QueryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            final String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (request.contains(HTTP500_TABLE)) {
                write(exchange, 500, "{\"error\":\"fake broker failure\"}");
                return;
            }
            if (request.contains(ERROR_TABLE)) {
                write(exchange, 200, EXCEPTIONS);
                return;
            }
            if (request.contains(SLOW_TABLE)) {
                try {
                    Thread.sleep(300L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            write(exchange, 200, RESULT);
        }
    }

    // the JDBC driver asks the controller for the brokers: per table (/tables/livebrokers) or per tenant
    private class BrokerListHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            final String broker = "[{\"port\":" + port + ",\"host\":\"localhost\",\"instanceName\":\"Broker_localhost_" + port + "\"}]";
            if (exchange.getRequestURI().getPath().contains("livebrokers")) {
                write(exchange, 200, "{\"" + DEFAULT_TABLE + "\":" + broker + ",\"" + SLOW_TABLE + "\":" + broker
                        + ",\"" + ERROR_TABLE + "\":" + broker + ",\"" + HTTP500_TABLE + "\":" + broker + "}");
                return;
            }
            write(exchange, 200, broker);
        }
    }
}
