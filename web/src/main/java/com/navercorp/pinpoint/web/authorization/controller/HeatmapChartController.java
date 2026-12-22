/*
 * Copyright 2025 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.web.authorization.controller;

import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.common.timeseries.time.ForwardRangeValidator;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.time.RangeValidator;
import com.navercorp.pinpoint.common.timeseries.time.Timestamp;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindowSampler;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindowSlotCentricSampler;
import com.navercorp.pinpoint.service.service.ServiceModelResolver;
import com.navercorp.pinpoint.service.web.resolver.ServiceParam;
import com.navercorp.pinpoint.service.web.vo.ServiceName;
import com.navercorp.pinpoint.web.heatmap.service.EmptyHeatmapService;
import com.navercorp.pinpoint.web.heatmap.service.HeatmapChartService;
import com.navercorp.pinpoint.web.heatmap.view.HeatMapDataView;
import com.navercorp.pinpoint.web.heatmap.vo.HeatMapData;
import com.navercorp.pinpoint.web.security.ServerMapDataFilter;
import com.navercorp.pinpoint.web.util.ApplicationValidator;
import com.navercorp.pinpoint.web.validation.NullOrNotBlank;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * @author minwoo-jung
 */

@RestController
@RequestMapping("/api/heatmap")
@Validated
public class HeatmapChartController {

    private static final int MAX_TIMESLOT_COUNT = 60;

    private final TimeWindowSampler DEFAULT_TIME_WINDOW_SAMPLER = new TimeWindowSlotCentricSampler(10000L, MAX_TIMESLOT_COUNT);
    private final HeatmapChartService heatmapChartService;
    private final boolean agentTableEnabled;
    private final boolean linkEnabled;
    // serve application heatmap from the agent table instead of the application table
    private final boolean applicationUseAgentTable;
    private final ServiceModelResolver serviceModelResolver;
    private final ApplicationValidator applicationValidator;
    @Nullable
    private final ServerMapDataFilter serverMapDataFilter;
    // link resolution reads the server map tables
    private final RangeValidator linkRangeValidator;

    public HeatmapChartController(Optional<HeatmapChartService> heatmapChartService,
                                  ServiceModelResolver serviceModelResolver,
                                  ApplicationValidator applicationValidator,
                                  @Nullable ServerMapDataFilter serverMapDataFilter,
                                  @Value("${pinpoint.web.heatmap.agent.enabled:false}") boolean agentTableEnabled,
                                  @Value("${pinpoint.web.heatmap.application.use-agent-table:false}") boolean applicationUseAgentTable,
                                  @Value("${pinpoint.web.heatmap.link.enabled:false}") boolean linkEnabled,
                                  @Value("${web.servermap.api.period.max:2}") int linkPeriodMaxDay) {
        this.heatmapChartService = heatmapChartService.orElseGet(EmptyHeatmapService::new);
        this.serviceModelResolver = Objects.requireNonNull(serviceModelResolver, "serviceModelResolver");
        this.applicationValidator = Objects.requireNonNull(applicationValidator, "applicationValidator");
        this.serverMapDataFilter = serverMapDataFilter;
        this.agentTableEnabled = agentTableEnabled;
        this.applicationUseAgentTable = applicationUseAgentTable;
        this.linkEnabled = linkEnabled;
        this.linkRangeValidator = new ForwardRangeValidator(Duration.ofDays(linkPeriodMaxDay));
        //TODO : (minwoo) need to set rangeValidator
    }

    @PreAuthorize("@naverPermissionEvaluator.hasInspectorPermission(#serviceName.getName(), #applicationName)")
    @GetMapping(value = "/applicationData")
    public HeatMapDataView getHeatmapAppData(@ServiceParam ServiceName serviceName,
                                             @RequestParam("applicationName") @NotBlank String applicationName,
                                             @RequestParam(value = "agentId", required = false) @NullOrNotBlank String agentId,
                                             @RequestParam("from") Timestamp from,
                                             @RequestParam("to") Timestamp to,
                                             @RequestParam("minElapsedTime") @PositiveOrZero int minElapsedTime,
                                             @RequestParam("maxElapsedTime") @Positive int maxElapsedTime) {
        Range range = Range.between(from, to);
        TimeWindow timeWindow = getTimeWindow(range);
        HeatMapData heatMapData;
        if (agentId != null || applicationUseAgentTable) {
            if (!agentTableEnabled) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "agent level heatmap is disabled");
            }
            heatMapData = heatmapChartService.getHeatmapDataFromAgentTable(serviceName.getName(), applicationName, agentId, timeWindow, minElapsedTime, maxElapsedTime);
        } else {
            heatMapData = heatmapChartService.getHeatmapAppData(serviceName.getName(), applicationName, timeWindow, minElapsedTime, maxElapsedTime);
        }
        return new HeatMapDataView(heatMapData);
    }

    // heatmap of the link drawn on the server map: fromApplication -> toApplication
    @GetMapping(value = "/linkData")
    public HeatMapDataView getHeatmapLinkData(@RequestParam("fromServiceName") @NotBlank String fromServiceName,
                                              @RequestParam("fromApplicationName") @NotBlank String fromApplicationName,
                                              @RequestParam("fromServiceTypeCode") int fromServiceTypeCode,
                                              @RequestParam("toServiceName") @NotBlank String toServiceName,
                                              @RequestParam("toApplicationName") @NotBlank String toApplicationName,
                                              @RequestParam("toServiceTypeCode") int toServiceTypeCode,
                                              @RequestParam("from") Timestamp from,
                                              @RequestParam("to") Timestamp to,
                                              @RequestParam("minElapsedTime") @PositiveOrZero int minElapsedTime,
                                              @RequestParam("maxElapsedTime") @Positive int maxElapsedTime) {
        if (!linkEnabled) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "link heatmap is disabled");
        }
        Range range = Range.between(from, to);
        linkRangeValidator.validate(range);
        TimeWindow timeWindow = getTimeWindow(range);

        Application fromApplication = newApplication(fromServiceName, fromApplicationName, fromServiceTypeCode);
        Application toApplication = newApplication(toServiceName, toApplicationName, toServiceTypeCode);
        checkAuthorized(fromApplication, toApplication);

        try {
            HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(fromApplication, toApplication, timeWindow, minElapsedTime, maxElapsedTime);
            return new HeatMapDataView(heatMapData);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    private Application newApplication(String serviceName, String applicationName, int serviceTypeCode) {
        Service service = serviceModelResolver.getService(serviceName);
        return applicationValidator.newApplication(service, applicationName, serviceTypeCode, null);
    }

    private void checkAuthorized(Application fromApplication, Application toApplication) {
        if (serverMapDataFilter == null) {
            return;
        }
        if (serverMapDataFilter.filterLink(fromApplication, toApplication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unauthorized link");
        }
    }

    private TimeWindow getTimeWindow(Range range) {
        return new TimeWindow(range, DEFAULT_TIME_WINDOW_SAMPLER);
    }

}
