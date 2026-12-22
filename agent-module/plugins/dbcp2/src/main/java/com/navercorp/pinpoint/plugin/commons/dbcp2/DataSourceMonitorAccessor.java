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

package com.navercorp.pinpoint.plugin.commons.dbcp2;

import com.navercorp.pinpoint.bootstrap.plugin.monitor.DataSourceMonitor;

/**
 * @author Taejin Koo
 */
public interface DataSourceMonitorAccessor {

    // The plugin class is not used as the field type. The target class loader would have to see it by name.
    void _$PINPOINT$_setDataSourceMonitor(DataSourceMonitor dataSourceMonitor);
    DataSourceMonitor _$PINPOINT$_getDataSourceMonitor();

}
