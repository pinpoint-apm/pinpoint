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

package com.navercorp.pinpoint.plugin.grpc.interceptor.server;

import com.navercorp.pinpoint.plugin.grpc.GrpcConstants;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;

public class GrpcServerStreamRequestTest {

    // an address created with a hostname keeps the hostname instead of the resolved IP address
    @Test
    public void shouldKeepHostNameWhenCreatedWithHostName() {
        InetSocketAddress address = new InetSocketAddress("localhost", 8080);

        Assertions.assertEquals("localhost:8080", GrpcServerStreamRequest.getSocketAddressAsString(address));
    }

    // an unresolved address has no IP address, only the hostname
    @Test
    public void shouldUseHostNameWhenUnresolved() {
        InetSocketAddress address = InetSocketAddress.createUnresolved("unresolved.host", 8080);

        Assertions.assertTrue(address.isUnresolved());
        Assertions.assertEquals("unresolved.host:8080", GrpcServerStreamRequest.getSocketAddressAsString(address));
    }

    // an address created from an IP address has no hostname, so the IP address is used. No reverse lookup.
    @Test
    public void shouldUseIpAddressWhenCreatedWithIpAddress() throws UnknownHostException {
        InetAddress ip = InetAddress.getByAddress(new byte[]{10, 1, 2, 3});
        InetSocketAddress address = new InetSocketAddress(ip, 8080);

        Assertions.assertEquals("10.1.2.3:8080", GrpcServerStreamRequest.getSocketAddressAsString(address));
    }

    @Test
    public void shouldReturnUnknownWhenNotInetSocketAddress() {
        Assertions.assertEquals(GrpcConstants.UNKNOWN_ADDRESS, GrpcServerStreamRequest.getSocketAddressAsString(null));
    }
}
