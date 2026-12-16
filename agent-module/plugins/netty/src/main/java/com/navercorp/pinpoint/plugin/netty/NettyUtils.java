/*
 * Copyright 2017 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.netty;

import com.navercorp.pinpoint.bootstrap.plugin.util.SocketAddressUtils;
import com.navercorp.pinpoint.common.plugin.util.HostAndPort;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * @author Taejin Koo
 */
public final class NettyUtils {

    // The hostname the address was created with, or the IP address if it has none. No DNS lookup.
    public static String getEndPoint(SocketAddress socketAddress) {
        if (socketAddress instanceof InetSocketAddress) {
            final InetSocketAddress inetSocketAddress = (InetSocketAddress) socketAddress;
            final String hostName = SocketAddressUtils.getHostString(inetSocketAddress);
            return HostAndPort.toHostAndPortString(hostName, inetSocketAddress.getPort());
        }

        return NettyConstants.UNKNOWN_ADDRESS;
    }

}
