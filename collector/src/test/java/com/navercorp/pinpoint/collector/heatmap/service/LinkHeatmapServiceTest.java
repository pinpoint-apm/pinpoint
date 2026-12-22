package com.navercorp.pinpoint.collector.heatmap.service;

import com.navercorp.pinpoint.collector.applicationmap.model.ApplicationMapModel;
import com.navercorp.pinpoint.collector.applicationmap.model.InLinkRow;
import com.navercorp.pinpoint.collector.applicationmap.model.OutLinkRow;
import com.navercorp.pinpoint.collector.heatmap.counter.HeatmapCounter;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapInLinkKey;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapOutLinkKey;
import com.navercorp.pinpoint.common.server.applicationmap.Vertex;
import com.navercorp.pinpoint.common.trace.ServiceType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LinkHeatmapServiceTest {

    private static final int SERVICE_UID = 0;
    private static final int PARENT_SERVICE_UID = 7;
    private static final ServiceType WAS = ServiceType.STAND_ALONE;
    // normal schema, terminal
    private static final ServiceType DB = ServiceType.UNKNOWN_DB;

    private final Vertex appA = Vertex.of(PARENT_SERVICE_UID, "appA", WAS);
    private final Vertex appB = Vertex.of(SERVICE_UID, "appB", WAS);
    private final Vertex db = Vertex.of(SERVICE_UID, "db1", DB);

    private final HeatmapCounter<HeatmapOutLinkKey> outCounter = new HeatmapCounter<>();
    private final HeatmapCounter<HeatmapInLinkKey> inCounter = new HeatmapCounter<>();
    private final LinkHeatmapService service = new LinkHeatmapService(outCounter, true, inCounter);

    private HeatmapOutLinkKey outKey(long eventTime, int elapsedTime, boolean success) {
        return new HeatmapOutLinkKey("svc", "appB", "db1", eventTime, elapsedTime, success,
                WAS.getCode(), DB.getCode());
    }

    private HeatmapInLinkKey inKey(Vertex caller, long eventTime, int elapsedTime, boolean success) {
        return new HeatmapInLinkKey("svc", "appB", caller.serviceUid(), caller.applicationName(),
                eventTime, elapsedTime, success, WAS.getCode(), caller.serviceType().getCode());
    }

    @Test
    void outLinksAreCountedPerDestination() {
        ApplicationMapModel model = new ApplicationMapModel(10_001);
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 150, false));
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 199, false));
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 201, true));

        service.onModel("svc", model);

        Map<HeatmapOutLinkKey, Long> snapshot = outCounter.snapshotAndClear();
        assertThat(snapshot).hasSize(2);
        assertThat(snapshot.get(outKey(10_000, 200, true))).isEqualTo(2L);
        assertThat(snapshot.get(outKey(10_000, 400, false))).isEqualTo(1L);
        assertThat(inCounter.snapshotAndClear()).isEmpty();
    }

    @Test
    void alternatingOutLinksAreCounted() {
        Vertex db2 = Vertex.of(SERVICE_UID, "db2", DB);
        ApplicationMapModel model = new ApplicationMapModel(10_001);
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 10, false));
        model.addOutLink(new OutLinkRow(appB, db2, "db-host", 10, false));
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 10, false));
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 10, true));

        service.onModel("svc", model);

        Map<HeatmapOutLinkKey, Long> snapshot = outCounter.snapshotAndClear();
        assertThat(snapshot).hasSize(3);
        assertThat(snapshot.get(outKey(10_000, 200, true))).isEqualTo(2L);
        assertThat(snapshot.get(outKey(10_000, 200, false))).isEqualTo(1L);
    }

    @Test
    void inLinksAreCountedPerCaller() {
        Vertex user = Vertex.of(SERVICE_UID, "appB", ServiceType.USER);
        ApplicationMapModel model = new ApplicationMapModel(25_000);
        model.addInLink(new InLinkRow(appB, appA, "_", 150, false));
        model.addInLink(new InLinkRow(appB, appA, "_", 201, true));
        model.addInLink(new InLinkRow(appB, user, "_", 30, false));

        service.onModel("svc", model);

        Map<HeatmapInLinkKey, Long> snapshot = inCounter.snapshotAndClear();
        assertThat(snapshot).containsOnlyKeys(
                inKey(appA, 20_000, 200, true),
                inKey(appA, 20_000, 400, false),
                inKey(user, 20_000, 200, true));
        // USER -> application is also the out link of USER
        assertThat(outCounter.snapshotAndClear()).containsOnlyKeys(
                new HeatmapOutLinkKey("svc", "appB", "appB", 20_000, 200, true, ServiceType.USER.getCode(), WAS.getCode()));
    }

    @Test
    void userOutLinkIsSkippedWhenDisabled() {
        LinkHeatmapService noUser = new LinkHeatmapService(outCounter, false, inCounter);
        Vertex user = Vertex.of(SERVICE_UID, "appB", ServiceType.USER);
        ApplicationMapModel model = new ApplicationMapModel(25_000);
        model.addInLink(new InLinkRow(appB, user, "_", 30, false));

        noUser.onModel("svc", model);

        assertThat(outCounter.snapshotAndClear()).isEmpty();
        assertThat(inCounter.snapshotAndClear()).hasSize(1);
    }

    @Test
    void spanEventInLinkIsSkipped() {
        ApplicationMapModel model = new ApplicationMapModel(10_001);
        model.addInLink(new InLinkRow(db, appB, "appB:8080", 30, false));

        service.onModel("svc", model);

        assertThat(inCounter.snapshotAndClear()).isEmpty();
    }

    @Test
    void disabledLinkIsSkipped() {
        LinkHeatmapService outOnly = new LinkHeatmapService(outCounter, true, null);
        LinkHeatmapService inOnly = new LinkHeatmapService(null, true, inCounter);
        ApplicationMapModel model = new ApplicationMapModel(10_001);
        model.addOutLink(new OutLinkRow(appB, db, "db-host", 150, false));
        model.addInLink(new InLinkRow(appB, appA, "_", 150, false));

        outOnly.onModel("svc", model);
        assertThat(outCounter.snapshotAndClear()).hasSize(1);
        assertThat(inCounter.snapshotAndClear()).isEmpty();

        inOnly.onModel("svc", model);
        assertThat(outCounter.snapshotAndClear()).isEmpty();
        assertThat(inCounter.snapshotAndClear()).hasSize(1);
    }

    @Test
    void negativeElapsedAndNullServiceAreSkipped() {
        ApplicationMapModel negative = new ApplicationMapModel(10_001);
        negative.addOutLink(new OutLinkRow(appB, db, "db-host", -1, false));
        negative.addInLink(new InLinkRow(appB, appA, "_", -1, false));
        ApplicationMapModel noService = new ApplicationMapModel(10_001);
        noService.addOutLink(new OutLinkRow(appB, db, "db-host", 10, false));

        service.onModel("svc", negative);
        service.onModel(null, noService);

        assertThat(outCounter.snapshotAndClear()).isEmpty();
        assertThat(inCounter.snapshotAndClear()).isEmpty();
    }
}
