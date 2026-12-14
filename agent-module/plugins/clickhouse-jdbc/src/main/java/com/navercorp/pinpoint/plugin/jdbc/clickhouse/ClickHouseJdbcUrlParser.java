/*
 * Copyright 2014 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.jdbc.clickhouse;

import com.navercorp.pinpoint.bootstrap.context.DatabaseInfo;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.DefaultDatabaseInfo;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.JdbcUrlParserV2;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.UnKnownDatabaseInfo;
import com.navercorp.pinpoint.common.trace.ServiceType;

import java.util.ArrayList;
import java.util.List;

/**
 * @author emeroad
 */
public class ClickHouseJdbcUrlParser implements JdbcUrlParserV2 {

    // 0.4.0 or later
    // jdbc:(ch|clickhouse)[:protocol]://endpoint[,endpoint][/database][?parameters][#tags]
    static final String URL_PREFIX = "jdbc:clickhouse:";
    static final String URL_SHORT_PREFIX = "jdbc:ch:";
    private static final String ENDPOINT_SEPARATOR = "//";

    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());

    @Override
    public DatabaseInfo parse(String jdbcUrl) {
        if (jdbcUrl == null) {
            logger.info("jdbcUrl must not be null");
            return UnKnownDatabaseInfo.INSTANCE;
        }
        if (!jdbcUrl.startsWith(URL_PREFIX) && !jdbcUrl.startsWith(URL_SHORT_PREFIX)) {
            logger.info("jdbcUrl has invalid prefix.(url:{}, prefix:{})", jdbcUrl, URL_PREFIX);
            return UnKnownDatabaseInfo.INSTANCE;
        }

        DatabaseInfo result = null;
        try {
            result = parse0(jdbcUrl);
        } catch (Exception e) {
            logger.info("ClickHouseJdbcUrl parse error. url: {}, Caused: {}", jdbcUrl, e.getMessage(), e);
            result = UnKnownDatabaseInfo.createUnknownDataBase(ClickHouseConstants.CLICK_HOUSE, ClickHouseConstants.CLICK_HOUSE_EXECUTE_QUERY, jdbcUrl);
        }
        return result;
    }

    private DatabaseInfo parse0(String jdbcUrl) {
        // jdbc:(ch|clickhouse)[:protocol]://endpoint[,endpoint][/database][?parameters][#tags]
        // endpoint: [protocol://]host[:port][/database][?parameters][#tags]
        // protocol: (grpc|grpcs|http|https|tcp|tcps)
        final int separator = jdbcUrl.indexOf(ENDPOINT_SEPARATOR);
        if (separator == -1) {
            throw new IllegalArgumentException("'//' not found");
        }
        final int endpointBegin = separator + ENDPOINT_SEPARATOR.length();
        final int endpointEnd = indexOfEndpointEnd(jdbcUrl, endpointBegin);

        // 1.2.3.4:5678 In case of replication driver could have multiple values
        final List<String> hostList = parseHost(jdbcUrl.substring(endpointBegin, endpointEnd));
        if (hostList.isEmpty()) {
            throw new IllegalArgumentException("host not found");
        }
        final String databaseId = parseDatabase(jdbcUrl, endpointEnd);

        // Only the hosts and the database, the credentials and the parameters must not be recorded
        final StringBuilder normalizedUrl = new StringBuilder(jdbcUrl.length());
        normalizedUrl.append(jdbcUrl, 0, endpointBegin);
        for (int i = 0; i < hostList.size(); i++) {
            if (i > 0) {
                normalizedUrl.append(',');
            }
            normalizedUrl.append(hostList.get(i));
        }
        if (!databaseId.isEmpty()) {
            normalizedUrl.append('/').append(databaseId);
        }
        return new DefaultDatabaseInfo(ClickHouseConstants.CLICK_HOUSE, ClickHouseConstants.CLICK_HOUSE_EXECUTE_QUERY, jdbcUrl, normalizedUrl.toString(), hostList, databaseId);
    }

    // The endpoints end at the first '/', '?' or '#' that is not in the parentheses
    private int indexOfEndpointEnd(String jdbcUrl, int begin) {
        int depth = 0;
        for (int i = begin; i < jdbcUrl.length(); i++) {
            final char ch = jdbcUrl.charAt(i);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
            } else if (depth <= 0 && isEndpointEnd(ch)) {
                return i;
            }
        }
        return jdbcUrl.length();
    }

    private boolean isEndpointEnd(char ch) {
        return ch == '/' || ch == '?' || ch == '#';
    }

    private List<String> parseHost(String endpoints) {
        final List<String> hostList = new ArrayList<>(2);
        int depth = 0;
        int begin = 0;
        for (int i = 0; i < endpoints.length(); i++) {
            final char ch = endpoints.charAt(i);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
            } else if (depth <= 0 && ch == ',') {
                addHost(hostList, endpoints.substring(begin, i));
                begin = i + 1;
            }
        }
        addHost(hostList, endpoints.substring(begin));
        return hostList;
    }

    private void addHost(List<String> hostList, String endpoint) {
        final String host = toHost(endpoint);
        if (!host.isEmpty()) {
            hostList.add(host);
        }
    }

    // [(][protocol://][user[:password]@]host[:port][/database][?parameters][#tags][)]
    private String toHost(String endpoint) {
        String host = endpoint.trim();
        if (host.startsWith("(") && host.endsWith(")")) {
            host = host.substring(1, host.length() - 1);
        }
        final int protocol = host.indexOf("://");
        if (protocol != -1) {
            host = host.substring(protocol + 3);
        }
        for (int i = 0; i < host.length(); i++) {
            if (isEndpointEnd(host.charAt(i))) {
                host = host.substring(0, i);
                break;
            }
        }
        final int credentials = host.lastIndexOf('@');
        if (credentials != -1) {
            host = host.substring(credentials + 1);
        }
        return host;
    }

    private String parseDatabase(String jdbcUrl, int endpointEnd) {
        if (endpointEnd >= jdbcUrl.length() || jdbcUrl.charAt(endpointEnd) != '/') {
            return "";
        }
        final int begin = endpointEnd + 1;
        for (int i = begin; i < jdbcUrl.length(); i++) {
            final char ch = jdbcUrl.charAt(i);
            if (ch == '?' || ch == '#') {
                return jdbcUrl.substring(begin, i);
            }
        }
        return jdbcUrl.substring(begin);
    }

    @Override
    public ServiceType getServiceType() {
        return ClickHouseConstants.CLICK_HOUSE;
    }

}
