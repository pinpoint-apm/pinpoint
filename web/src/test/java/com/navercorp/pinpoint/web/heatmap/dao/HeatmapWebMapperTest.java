package com.navercorp.pinpoint.web.heatmap.dao;

import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindowSlotCentricSampler;
import com.navercorp.pinpoint.web.heatmap.config.HeatmapRegistryHandler;
import com.navercorp.pinpoint.web.heatmap.vo.ElapsedTimeBucketInfo;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkTypeRangeSearchKey;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HeatmapWebMapperTest {

    private static final String MAPPER = "heatmap/web/mapper/pinot/HeatmapWebMapper.xml";
    private static final String NAMESPACE = "com.navercorp.pinpoint.web.heatmap.dao.pinot.PinotHeatmapChartDao.";
    private static final String SELECT_LINK = NAMESPACE + "selectHeatmapLink";
    private static final String SELECT_LINK_BY_TYPE_RANGE = NAMESPACE + "selectHeatmapLinkByTypeRange";

    private Configuration configuration;

    @BeforeEach
    void setUp() throws Exception {
        configuration = new Configuration();
        new HeatmapRegistryHandler().registerTypeAlias(configuration.getTypeAliasRegistry());
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(MAPPER)) {
            new XMLMapperBuilder(inputStream, configuration, MAPPER, configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void linkDestinationTypeIsExact() {
        HeatmapLinkSearchKey searchKey = new HeatmapLinkSearchKey("heatmapStatLink",
                "DEFAULT", "appA", 1000,
                List.of("d1", "d2"), 2100,
                newTimeWindow(), newBucketInfo());

        BoundSql boundSql = configuration.getMappedStatement(SELECT_LINK).getBoundSql(searchKey);

        assertThat(sql(boundSql)).contains("AND applicationServiceType = ? AND destination IN ( ? , ? ) AND destinationServiceType = ? AND roundedEventTime");
        assertThat(parameterValues(boundSql)).containsSubsequence("DEFAULT", "appA", 1000, "d1", "d2", 2100);
    }

    @Test
    void linkDestinationTypeIsRange() {
        HeatmapLinkTypeRangeSearchKey searchKey = new HeatmapLinkTypeRangeSearchKey("heatmapStatLink",
                "DEFAULT", "appA", 1000,
                List.of("host:8080"), 9000, 9999,
                newTimeWindow(), newBucketInfo());

        BoundSql boundSql = configuration.getMappedStatement(SELECT_LINK_BY_TYPE_RANGE).getBoundSql(searchKey);

        assertThat(sql(boundSql)).contains("AND destination IN ( ? ) AND destinationServiceType BETWEEN ? AND ? AND roundedEventTime");
        assertThat(parameterValues(boundSql)).containsSubsequence("DEFAULT", "appA", 1000, "host:8080", 9000, 9999);
    }

    private TimeWindow newTimeWindow() {
        return new TimeWindow(Range.between(1788447600000L, 1788448200000L), new TimeWindowSlotCentricSampler(10000L, 60));
    }

    private ElapsedTimeBucketInfo newBucketInfo() {
        return new ElapsedTimeBucketInfo(List.of(200, 400, 600), 200);
    }

    private String sql(BoundSql boundSql) {
        return boundSql.getSql().replaceAll("\\s+", " ");
    }

    private List<Object> parameterValues(BoundSql boundSql) {
        MetaObject metaObject = configuration.newMetaObject(boundSql.getParameterObject());
        List<Object> values = new ArrayList<>();
        for (ParameterMapping parameterMapping : boundSql.getParameterMappings()) {
            String property = parameterMapping.getProperty();
            if (boundSql.hasAdditionalParameter(property)) {
                values.add(boundSql.getAdditionalParameter(property));
            } else {
                values.add(metaObject.getValue(property));
            }
        }
        return values;
    }
}
