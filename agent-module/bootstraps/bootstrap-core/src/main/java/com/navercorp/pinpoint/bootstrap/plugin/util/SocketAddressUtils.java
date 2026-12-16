/*
 * Copyright 2018 NAVER Corp.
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

package com.navercorp.pinpoint.bootstrap.plugin.util;

import java.net.InetAddress;
import java.net.InetSocketAddress;

/**
 * @author HyunGil Jeong
 */
public final class SocketAddressUtils {

    private SocketAddressUtils() {}

    /**
     * Returns the hostname the given {@link InetSocketAddress} was created with, or the String form of
     * the IP address if it does not have one. Returns {@code null} if the given address is {@code null}.
     *
     * <p>This <b>does not</b> trigger a DNS lookup, unlike {@link InetSocketAddress#getHostName()}.
     *
     * @param inetSocketAddress the socket address in which to retrieve the hostname from
     * @return  the hostname or the String representation of the address, or {@code null} if the given
     *          address is {@code null}.
     *
     * @see java.net.InetSocketAddress#getHostString()
     */
    public static String getHostString(InetSocketAddress inetSocketAddress) {
        if (inetSocketAddress == null) {
            return null;
        }
        return inetSocketAddress.getHostString();
    }

    /**
     * @deprecated Use {@link #getHostString(InetSocketAddress)}.
     */
    @Deprecated
    public static String getHostNameFirst(InetSocketAddress inetSocketAddress) {
        return getHostString(inetSocketAddress);
    }

    /**
     * @deprecated Use {@link #getHostString(InetSocketAddress)}. It returns {@code null} only if the
     *             given address is {@code null}.
     */
    @Deprecated
    public static String getHostNameFirst(InetSocketAddress inetSocketAddress, String defaultHostName) {
        final String hostName = getHostString(inetSocketAddress);
        if (hostName == null) {
            return defaultHostName;
        }
        return hostName;
    }

    /**
     * Returns the String form of the IP address of the given {@link InetSocketAddress}, or the hostname
     * if it has not been resolved. Returns {@code null} if the given address is {@code null}.
     *
     * <p>This <b>does not</b> trigger a DNS lookup.
     *
     * @deprecated Use {@link #getHostString(InetSocketAddress)}. It keeps the hostname the address was
     *             created with instead of replacing it with the IP address.
     */
    @Deprecated
    public static String getAddressFirst(InetSocketAddress inetSocketAddress) {
        if (inetSocketAddress == null) {
            return null;
        }
        InetAddress inetAddress = inetSocketAddress.getAddress();
        if (inetAddress != null) {
            return inetAddress.getHostAddress();
        }
        // The address is unresolved, so only the hostname is left. getHostString() never triggers a DNS lookup.
        return inetSocketAddress.getHostString();
    }

    /**
     * @deprecated Use {@link #getHostString(InetSocketAddress)}. It returns {@code null} only if the
     *             given address is {@code null}.
     */
    @Deprecated
    public static String getAddressFirst(InetSocketAddress inetSocketAddress, String defaultAddress) {
        String address = getAddressFirst(inetSocketAddress);
        if (address == null) {
            return defaultAddress;
        }
        return address;
    }
}
