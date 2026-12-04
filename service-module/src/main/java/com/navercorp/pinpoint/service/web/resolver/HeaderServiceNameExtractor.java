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

package com.navercorp.pinpoint.service.web.resolver;

import com.navercorp.pinpoint.common.profiler.logging.ThrottledLogger;
import com.navercorp.pinpoint.service.web.vo.ServiceConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.Duration;

/**
 * Reads the serviceName from the {@code pServiceName} header.
 * <p>
 * The header is deprecated in favor of the {@code serviceName} query parameter.
 * It is still read so that existing callers keep working, and a throttled warning
 * names the request that relied on it, so that the remaining callers can be found
 * before the header is removed.
 *
 * @author minwoo.jung
 */
public class HeaderServiceNameExtractor implements ServiceNameExtractor {

    private final Logger logger = LogManager.getLogger(this.getClass());
    private final ThrottledLogger throttledLogger = ThrottledLogger.getUncountedIntervalLogger(logger, Duration.ofMinutes(5));

    @Override
    public String extract(HttpServletRequest request) {
        String serviceName = request.getHeader(ServiceConstants.KEY);
        if (serviceName != null && !serviceName.isBlank()) {
            // Extractors run in order, so a value here means the query parameter was absent.
            throttledLogger.warn("Deprecated header is used. Use the query parameter instead. header={}, queryParameter={}, uri={}",
                    ServiceConstants.KEY, ServiceConstants.QUERY_PARAM_KEY, request.getRequestURI());
        }
        return serviceName;
    }
}
