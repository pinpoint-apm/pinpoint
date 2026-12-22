/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.heatmap.dao;

import com.navercorp.pinpoint.web.heatmap.vo.HeatmapAgentSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapInLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapCell;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResultCell;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkTypeRangeSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapSearchKey;

import java.util.List;

/**
 * @author minwoo-jung
 */
public interface HeatmapChartDao {
    List<HeatmapCell> getHeatmapAppData(HeatmapSearchKey heatmapSearchKey);

    List<HeatmapResultCell> getHeatmapDataFromAgentTable(HeatmapAgentSearchKey searchKey);

    List<HeatmapResultCell> getHeatmapLinkData(HeatmapLinkSearchKey searchKey);

    List<HeatmapResultCell> getHeatmapLinkDataByTypeRange(HeatmapLinkTypeRangeSearchKey searchKey);

    List<HeatmapResultCell> getHeatmapInLinkData(HeatmapInLinkSearchKey searchKey);
}
