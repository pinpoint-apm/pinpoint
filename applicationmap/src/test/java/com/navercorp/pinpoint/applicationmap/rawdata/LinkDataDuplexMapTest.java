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

package com.navercorp.pinpoint.applicationmap.rawdata;

import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.trace.ServiceType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LinkDataDuplexMapTest {

    private static final Application APP_A = new Application("APP_A", ServiceType.STAND_ALONE);
    private static final Application APP_B = new Application("APP_B", ServiceType.STAND_ALONE);
    private static final Application APP_C = new Application("APP_C", ServiceType.STAND_ALONE);

    @Test
    void merge() {
        LinkDataDuplexMap first = LinkDataDuplexMap.newBuilder()
                .addOutLinkData(newLinkData(APP_A, APP_B, 1))
                .addInLinkData(newLinkData(APP_A, APP_B, 2))
                .build();
        LinkDataDuplexMap second = LinkDataDuplexMap.newBuilder()
                .addOutLinkData(newLinkData(APP_A, APP_B, 10))
                .addInLinkData(newLinkData(APP_B, APP_C, 20))
                .build();

        LinkDataDuplexMap merged = LinkDataDuplexMap.merge(first, second);

        // the same link is added up
        assertThat(merged.getOutLinkDataList()).hasSize(1);
        assertThat(merged.getOutLinkData(new LinkKey(APP_A, APP_B)).getTotalCount()).isEqualTo(11);
        // the different links are kept
        assertThat(merged.getInLinkDataList()).hasSize(2);
        assertThat(merged.getInLinkData(new LinkKey(APP_A, APP_B)).getTotalCount()).isEqualTo(2);
        assertThat(merged.getInLinkData(new LinkKey(APP_B, APP_C)).getTotalCount()).isEqualTo(20);
        assertThat(merged.getTotalCount()).isEqualTo(33);
    }

    @Test
    void merge_doesNotModifyArguments() {
        LinkDataDuplexMap first = LinkDataDuplexMap.newBuilder()
                .addOutLinkData(newLinkData(APP_A, APP_B, 1))
                .build();
        LinkDataDuplexMap second = LinkDataDuplexMap.newBuilder()
                .addOutLinkData(newLinkData(APP_A, APP_B, 10))
                .addInLinkData(newLinkData(APP_B, APP_C, 20))
                .build();

        LinkDataDuplexMap.merge(first, second);

        assertThat(first.size()).isEqualTo(1);
        assertThat(first.getTotalCount()).isEqualTo(1);
        assertThat(second.size()).isEqualTo(2);
        assertThat(second.getTotalCount()).isEqualTo(30);
    }

    private LinkData newLinkData(Application from, Application to, long count) {
        short slotTime = ServiceType.STAND_ALONE.getHistogramSchema().getFastSlot().getSlotTime();
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(from, "fromAgent", to, "toAgent", 1000, slotTime, count);
        return linkDataMap.getLinkData(new LinkKey(from, to));
    }
}
