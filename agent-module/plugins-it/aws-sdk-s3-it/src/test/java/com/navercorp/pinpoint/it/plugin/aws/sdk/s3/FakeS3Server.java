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
package com.navercorp.pinpoint.it.plugin.aws.sdk.s3;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Answers HeadBucket (HEAD /{bucket}) of the S3 API, path style.
 * The bucket name selects the behavior: BUCKET is found, any other bucket is 404.
 */
public class FakeS3Server {

    static final String BUCKET = "bucket";
    static final String MISSING_BUCKET = "missing";

    private static final String HOST = "localhost";

    private final HttpServer server;

    public FakeS3Server() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(HOST, 0), 0);
        this.server.createContext("/", new BucketHandler());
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

    public String getUrl() {
        return "http://" + getHostAndPort();
    }

    private static class BucketHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            final String path = exchange.getRequestURI().getPath();
            int status = 404;
            if (path.equals("/" + BUCKET) || path.startsWith("/" + BUCKET + "/")) {
                status = 200;
            }
            exchange.getResponseHeaders().add("x-amz-request-id", "FAKE");
            // A reused connection could fail and make the SDK retry
            exchange.getResponseHeaders().add("Connection", "close");
            // HEAD has no body
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        }
    }
}
