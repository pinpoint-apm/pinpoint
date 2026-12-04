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

package com.navercorp.pinpoint.alarm.web.controller;

import com.navercorp.pinpoint.service.web.resolver.CookieServiceNameExtractor;
import com.navercorp.pinpoint.service.web.resolver.DefaultServiceNameExtractor;
import com.navercorp.pinpoint.service.web.resolver.HeaderServiceNameExtractor;
import com.navercorp.pinpoint.service.web.resolver.QueryParamServiceNameExtractor;
import com.navercorp.pinpoint.service.web.resolver.ServiceParamArgumentResolver;

import java.util.List;

/**
 * The {@code @ServiceParam} resolver wired the way {@code ServiceParamConfiguration} wires it,
 * for standalone MockMvc setups that do not load that configuration.
 */
final class ServiceParamResolvers {

    private ServiceParamResolvers() {
    }

    static ServiceParamArgumentResolver serviceParamResolver() {
        return new ServiceParamArgumentResolver(List.of(
                new QueryParamServiceNameExtractor(),
                new HeaderServiceNameExtractor(),
                new CookieServiceNameExtractor(),
                new DefaultServiceNameExtractor()));
    }
}
