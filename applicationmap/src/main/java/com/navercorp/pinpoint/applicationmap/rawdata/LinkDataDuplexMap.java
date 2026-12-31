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

package com.navercorp.pinpoint.applicationmap.rawdata;

import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.common.server.bo.Application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * @author emeroad
 */
public class LinkDataDuplexMap {

    /**
     * out links: the result of the out search, 'from' is the searched application
     */
    private final LinkDataMap outLinkDataMap;

    /**
     * in links: the result of the in search, 'to' is the searched application
     */
    private final LinkDataMap inLinkDataMap;

    public static Builder newBuilder() {
        return new Builder();
    }

    public LinkDataDuplexMap(LinkDataMap outLinkDataMap, LinkDataMap inLinkDataMap) {
        this.outLinkDataMap = Objects.requireNonNull(outLinkDataMap, "outLinkDataMap");
        this.inLinkDataMap = Objects.requireNonNull(inLinkDataMap, "inLinkDataMap");
    }

    /**
     * creates a new map that holds the link data of both maps. the given maps are not modified
     */
    public static LinkDataDuplexMap merge(LinkDataDuplexMap first, LinkDataDuplexMap second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");

        Builder builder = newBuilder();
        builder.addLinkDataDuplexMap(first);
        builder.addLinkDataDuplexMap(second);
        return builder.build();
    }

    public LinkDataMap getOutLinkDataMap() {
        return outLinkDataMap;
    }

    public List<Application> getOutLinkToApplications() {
        Collection<LinkData> linkDataList = outLinkDataMap.getLinkDataList();
        List<Application> list = new ArrayList<>(linkDataList.size());
        for (LinkData linkData : linkDataList) {
            list.add(linkData.getToApplication());
        }
        return list;
    }

    public Collection<LinkData> getOutLinkDataList() {
        return outLinkDataMap.getLinkDataList();
    }

    public LinkDataMap getInLinkDataMap() {
        return inLinkDataMap;
    }

    public List<Application> getInLinkFromApplications() {
        Collection<LinkData> linkDataList = inLinkDataMap.getLinkDataList();
        List<Application> list = new ArrayList<>(linkDataList.size());
        for (LinkData linkData : linkDataList) {
            list.add(linkData.getFromApplication());
        }
        return list;
    }

    public boolean hasInLinkFrom(Application application) {
        Objects.requireNonNull(application, "application");

        for (LinkData linkData : inLinkDataMap.getLinkDataList()) {
            if (linkData.getFromApplication().equals(application)) {
                return true;
            }
        }
        return false;
    }

    public Collection<LinkData> getInLinkDataList() {
        return inLinkDataMap.getLinkDataList();
    }


    public int size() {
        return outLinkDataMap.size() + inLinkDataMap.size();
    }


    public LinkData getOutLinkData(LinkKey findLinkKey) {
        Objects.requireNonNull(findLinkKey, "findLinkKey");

        return outLinkDataMap.getLinkData(findLinkKey);
    }

    public LinkData getInLinkData(LinkKey findLinkKey) {
        Objects.requireNonNull(findLinkKey, "findLinkKey");

        return inLinkDataMap.getLinkData(findLinkKey);
    }

    public long getTotalCount() {
        return this.outLinkDataMap.getTotalCount() + this.inLinkDataMap.getTotalCount();
    }

    @Override
    public String toString() {
        return "LinkDataDuplexMap{" +
                "outLinkDataMap=" + outLinkDataMap +
                ", inLinkDataMap=" + inLinkDataMap +
                '}';
    }

    /**
     * the builder must not be used after {@link #build()}, the built map shares the link data of the builder
     */
    public static class Builder {

        private final LinkDataMap outLinkDataMap = new LinkDataMap();
        private final LinkDataMap inLinkDataMap = new LinkDataMap();

        private Builder() {
        }

        public Builder addOutLinkData(LinkData copyLinkData) {
            Objects.requireNonNull(copyLinkData, "copyLinkData");

            outLinkDataMap.addLinkData(copyLinkData);
            return this;
        }

        public Builder addInLinkData(LinkData copyLinkData) {
            Objects.requireNonNull(copyLinkData, "copyLinkData");

            inLinkDataMap.addLinkData(copyLinkData);
            return this;
        }

        public Builder addLinkDataDuplexMap(LinkDataDuplexMap linkDataDuplexMap) {
            Objects.requireNonNull(linkDataDuplexMap, "linkDataDuplexMap");

            for (LinkData copyLinkData : linkDataDuplexMap.outLinkDataMap.getLinkDataList()) {
                addOutLinkData(copyLinkData);
            }
            for (LinkData copyLinkData : linkDataDuplexMap.inLinkDataMap.getLinkDataList()) {
                addInLinkData(copyLinkData);
            }
            return this;
        }

        public Collection<LinkData> getOutLinkDataList() {
            return outLinkDataMap.getLinkDataList();
        }

        public LinkData getInLinkData(LinkKey findLinkKey) {
            Objects.requireNonNull(findLinkKey, "findLinkKey");

            return inLinkDataMap.getLinkData(findLinkKey);
        }

        public LinkDataDuplexMap build() {
            return new LinkDataDuplexMap(outLinkDataMap, inLinkDataMap);
        }
    }
}
