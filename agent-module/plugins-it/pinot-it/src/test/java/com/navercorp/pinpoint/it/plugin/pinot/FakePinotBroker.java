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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Answers the broker query API (POST /query/sql) with fixed JSON.
 * The table name in the SQL text selects the behavior: ERROR_TABLE, HTTP500_TABLE.
 */
public class FakePinotBroker {

    static final String DEFAULT_TABLE = "myTable";
    static final String ERROR_TABLE = "errorTable";
    static final String HTTP500_TABLE = "http500Table";

    private static final String HOST = "localhost";
    private static final String RESULT = "{\"resultTable\":{\"dataSchema\":{\"columnNames\":[\"cnt\"],\"columnDataTypes\":[\"LONG\"]},"
            + "\"rows\":[[42]]},\"exceptions\":[],\"numDocsScanned\":42,\"totalDocs\":42,\"timeUsedMs\":3}";
    private static final String EXCEPTIONS = "{\"exceptions\":[{\"errorCode\":190,\"message\":\"TableDoesNotExistError\"}],"
            + "\"numDocsScanned\":0,\"totalDocs\":0,\"timeUsedMs\":1}";

    private final HttpServer server;

    public FakePinotBroker() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(HOST, 0), 0);
        this.server.createContext("/query/sql", new QueryHandler());
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public String getHostAndPort() {
        return HOST + ":" + server.getAddress().getPort();
    }

    private static class QueryHandler implements HttpHandler {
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
            write(exchange, 200, RESULT);
        }

        private void write(HttpExchange exchange, int status, String body) throws IOException {
            final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }
}
