package com.navercorp.pinpoint.otlp.trace.collector.mapper;

import com.google.protobuf.ByteString;
import io.opentelemetry.proto.trace.v1.Span;
import io.opentelemetry.proto.trace.v1.ScopeSpans;
import io.opentelemetry.proto.trace.v1.ResourceSpans;
import com.navercorp.pinpoint.common.PinpointConstants;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.server.uid.ServiceUidSupplier;
import com.navercorp.pinpoint.common.trace.attribute.AttributeKeyValue;
import com.navercorp.pinpoint.common.trace.attribute.AttributeValue;
import com.navercorp.pinpoint.common.trace.attribute.AttributeValueType;
import io.opentelemetry.proto.common.v1.AnyValue;
import io.opentelemetry.proto.common.v1.ArrayValue;
import io.opentelemetry.proto.common.v1.InstrumentationScope;
import io.opentelemetry.proto.common.v1.KeyValue;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.arrayVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.boolVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.bytesVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.doubleVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.intVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.kv;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.kvlistVal;
import static com.navercorp.pinpoint.otlp.trace.collector.mapper.OtlpAnyValueFactory.strVal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OtlpTraceMapperUtilsTest {

    // =======================================================================
    // formatScope
    // =======================================================================

    @Test
    void formatScope_nameAndVersion() {
        InstrumentationScope scope = InstrumentationScope.newBuilder()
                .setName("io.opentelemetry.jdbc")
                .setVersion("2.5.0")
                .build();
        assertThat(OtlpTraceMapperUtils.formatScope(scope, 256)).isEqualTo("io.opentelemetry.jdbc@2.5.0");
    }

    @Test
    void formatScope_nameOnly() {
        InstrumentationScope scope = InstrumentationScope.newBuilder()
                .setName("my-tracer")
                .build();
        assertThat(OtlpTraceMapperUtils.formatScope(scope, 256)).isEqualTo("my-tracer");
    }

    @Test
    void formatScope_emptyName_returnsNull() {
        assertThat(OtlpTraceMapperUtils.formatScope(InstrumentationScope.getDefaultInstance(), 256)).isNull();
    }

    @Test
    void formatScope_overLongName_isCutToMaxBytes() {
        InstrumentationScope scope = InstrumentationScope.newBuilder()
                .setName("S".repeat(200_000))
                .build();
        assertThat(OtlpTraceMapperUtils.formatScope(scope, 256)).isEqualTo("S".repeat(256));
    }

    @Test
    void formatScope_overLongVersion_keepsNameAndCutsVersion() {
        InstrumentationScope scope = InstrumentationScope.newBuilder()
                .setName("my-tracer")
                .setVersion("9".repeat(200_000))
                .build();
        assertThat(OtlpTraceMapperUtils.formatScope(scope, 256))
                .isEqualTo("my-tracer@" + "9".repeat(246));
    }

    @Test
    void formatScope_multiByteName_isNotSplitInsideCharacter() {
        InstrumentationScope scope = InstrumentationScope.newBuilder()
                .setName("\uD55C".repeat(100))
                .build();
        // 3 bytes per character: 10 bytes hold 3 whole characters
        assertThat(OtlpTraceMapperUtils.formatScope(scope, 10)).isEqualTo("\uD55C".repeat(3));
    }

    @Test
    void formatScope_null_returnsNull() {
        assertThat(OtlpTraceMapperUtils.formatScope(null, 256)).isNull();
    }

    // =======================================================================
    // getAttributeToMapExcluding(List<KeyValue>, Predicate)
    // =======================================================================

    @Test
    void emptyList_returnsEmptyMap() {
        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(List.of(), key -> false);

        assertThat(result).isEmpty();
    }

    @Test
    void noExclusion_returnsAllEntries() {
        List<KeyValue> attrs = List.of(
                kv("a", strVal("1")),
                kv("b", strVal("2"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs, key -> false);

        assertThat(result).containsOnlyKeys("a", "b");
    }

    @Test
    void allKeysExcluded_returnsEmptyMap() {
        List<KeyValue> attrs = List.of(
                kv("x", strVal("v1")),
                kv("y", strVal("v2"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs, key -> true);

        assertThat(result).isEmpty();
    }

    @Test
    void partialExclusion_excludedKeysAbsent() {
        Set<String> excluded = Set.of("url.path", "db.statement");
        List<KeyValue> attrs = List.of(
                kv("http.method", strVal("GET")),
                kv("url.path", strVal("/api")),
                kv("db.statement", strVal("SELECT 1"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs, excluded::contains);

        assertThat(result).containsOnlyKeys("http.method");
        assertThat(result).containsEntry("http.method", "GET");
    }

    @Test
    void filteredAttributeKeySet_removesKnownKeys() {
        // The static base filter covers only the domain-gated groups (messaging.*, db.*, shared
        // network endpoint keys, error.type). Keys promoted per-span (rpc chain, HTTP method /
        // status, remote address, ...) are excluded dynamically via the consumedKeys mechanism,
        // so the base predicate must leave them untouched.
        List<KeyValue> attrs = List.of(
                kv("custom.attr", strVal("keep-me")),
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_DB_STATEMENT, strVal("INSERT INTO t")),
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_MESSAGING_SYSTEM, strVal("kafka")),
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_SERVER_ADDRESS, strVal("db.example.com")),
                // dynamically-filtered keys — must survive the base predicate
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_URL_PATH, strVal("/save")),
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_HTTP_METHOD, strVal("POST")),
                kv(OtlpTraceConstants.ATTRIBUTE_KEY_HTTP_RESPONSE_STATUS_CODE, strVal("201"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(
                attrs, OtlpTraceConstants.FILTERED_ATTRIBUTE_KEY);

        assertThat(result).containsOnlyKeys(
                "custom.attr",
                OtlpTraceConstants.ATTRIBUTE_KEY_URL_PATH,
                OtlpTraceConstants.ATTRIBUTE_KEY_HTTP_METHOD,
                OtlpTraceConstants.ATTRIBUTE_KEY_HTTP_RESPONSE_STATUS_CODE);
    }

    @Test
    void valueTypes_preservedAfterFilter() {
        List<KeyValue> attrs = List.of(
                kv("count", intVal(7L)),
                kv("flag", boolVal(true)),
                kv("ratio", doubleVal(3.14)),
                kv("excluded", strVal("drop me"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(
                attrs, key -> key.equals("excluded"));

        assertThat(result).containsEntry("count", 7L);
        assertThat(result).containsEntry("flag", true);
        assertThat(result).containsEntry("ratio", 3.14);
        assertThat(result).doesNotContainKey("excluded");
    }

    @Test
    void arrayValue_preservedAfterFilter() {
        ArrayValue arrayValue = ArrayValue.newBuilder()
                .addValues(strVal("x"))
                .addValues(strVal("y"))
                .build();
        List<KeyValue> attrs = List.of(
                kv("tags", AnyValue.newBuilder().setArrayValue(arrayValue).build()),
                kv("excluded", strVal("drop me"))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(
                attrs, key -> key.equals("excluded"));

        assertThat(result).containsOnlyKeys("tags");
        assertThat(result.get("tags")).isInstanceOf(List.class)
                .asList().containsExactly("x", "y");
    }

    // =======================================================================
    // getAttributeToMap(List<KeyValue>) — no filter
    // =======================================================================

    @Test
    void getAttributeToMap_noFilter_emptyList() {
        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(List.of());

        assertThat(result).isEmpty();
    }

    @Test
    void getAttributeToMap_noFilter_allEntriesPresent() {
        List<KeyValue> attrs = List.of(
                kv("key1", strVal("val1")),
                kv("key2", intVal(100L))
        );

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs);

        assertThat(result).containsEntry("key1", "val1");
        assertThat(result).containsEntry("key2", 100L);
    }

    @Test
    void getAttributeToMap_nonEmptyBytes_hexEncoded() {
        List<KeyValue> attrs = List.of(kv("payload", bytesVal(new byte[]{0x0A, (byte) 0xFF})));

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs);

        // Base16Utils uses lower-case hex (new Base16(true)).
        assertThat(result).containsEntry("payload", "0aff");
    }

    @Test
    void getAttributeToMap_emptyBytes_encodedAsEmptyString() {
        // Base16 of an empty byte array is "" — the key is kept with an empty-string value
        // (symmetric with the empty STRING case), not dropped or mapped to null.
        List<KeyValue> attrs = List.of(kv("payload", bytesVal(new byte[0])));

        Map<String, Object> result = OtlpTraceMapperUtils.getAttributeToMap(attrs);

        assertThat(result).containsEntry("payload", "");
    }

    @Test
    void getArrayValueToList_emptyBytesElement_encodedAsEmptyString() {
        ArrayValue arrayValue = ArrayValue.newBuilder()
                .addValues(bytesVal(new byte[0]))
                .build();

        List<Object> result = OtlpTraceMapperUtils.getArrayValueToList(arrayValue);

        assertThat(result).containsExactly("");
    }

    // =======================================================================
    // getId(Map<String, AttributeValue>)
    // =======================================================================

    @Test
    void getId_withPinpointAgentId() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("test-agent"),
                "pinpoint.applicationName", AttributeValue.of("test-app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("test-agent");
        assertThat(result.applicationName()).isEqualTo("test-app");
        assertThat(result.agentName()).isEqualTo("test-agent");
    }

    @Test
    void getId_withServiceInstanceId_plainString() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("my-instance"),
                "service.name", AttributeValue.of("my-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("my-instance");
        assertThat(result.applicationName()).isEqualTo("my-service");
    }

    @Test
    void getId_withServiceInstanceId_uuid() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("550e8400-e29b-41d4-a716-446655440000"),
                "service.name", AttributeValue.of("uuid-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        // UUID should be Base64-encoded
        assertThat(result.agentId()).isNotEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(result.agentName()).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(result.applicationName()).isEqualTo("uuid-service");
    }

    @Test
    void getId_withK8sPodUid_uuid() {
        Map<String, AttributeValue> attrs = Map.of(
                "k8s.pod.uid", AttributeValue.of("550e8400-e29b-41d4-a716-446655440000"),
                "service.name", AttributeValue.of("pod-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isNotEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(result.agentName()).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(result.applicationName()).isEqualTo("pod-service");
    }

    @Test
    void getId_withK8sPodUid_afterServiceInstanceId_isIgnored() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("instance-1"),
                "k8s.pod.uid", AttributeValue.of("550e8400-e29b-41d4-a716-446655440000"),
                "service.name", AttributeValue.of("svc")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("instance-1");
    }

    @Test
    void getId_invalidK8sPodUid_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "k8s.pod.uid", AttributeValue.of("bad uid!!"),
                "service.name", AttributeValue.of("svc")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid k8s.pod.uid");
    }

    @Test
    void getId_withContainerId_fullHex() {
        String fullId = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        Map<String, AttributeValue> attrs = Map.of(
                "container.id", AttributeValue.of(fullId),
                "service.name", AttributeValue.of("container-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        // agentId: 22-char URL-safe Base64 (first 16 bytes encoded)
        assertThat(result.agentId()).hasSize(22);
        assertThat(result.agentId()).matches("[A-Za-z0-9_\\-]+");
        // agentName preserves full 64-hex original
        assertThat(result.agentName()).isEqualTo(fullId);
        assertThat(result.applicationName()).isEqualTo("container-service");
    }

    @Test
    void getId_withContainerId_shortHex() {
        // 12 hex (Docker short ID) already fits AGENT_ID_MAX_LEN=24
        Map<String, AttributeValue> attrs = Map.of(
                "container.id", AttributeValue.of("abcdef012345"),
                "service.name", AttributeValue.of("svc")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("abcdef012345");
        assertThat(result.agentName()).isEqualTo("abcdef012345");
    }

    @Test
    void getId_withContainerId_afterK8sPodUid_isIgnored() {
        Map<String, AttributeValue> attrs = Map.of(
                "k8s.pod.uid", AttributeValue.of("550e8400-e29b-41d4-a716-446655440000"),
                "container.id", AttributeValue.of("abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"),
                "service.name", AttributeValue.of("svc")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        // pod uid takes priority
        assertThat(result.agentName()).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
    }

    @Test
    void getId_invalidContainerId_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "container.id", AttributeValue.of("bad id!!"),
                "service.name", AttributeValue.of("svc")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid container.id");
    }

    @Test
    void getId_withHostName() {
        Map<String, AttributeValue> attrs = Map.of(
                "host.name", AttributeValue.of("my-host"),
                "service.name", AttributeValue.of("host-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("my-host");
        assertThat(result.applicationName()).isEqualTo("host-service");
    }

    @Test
    void getId_fallbackToApplicationName() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.name", AttributeValue.of("fallback-app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs, true);

        assertThat(result.agentId()).isEqualTo("fallback-app");
        assertThat(result.applicationName()).isEqualTo("fallback-app");
    }

    @Test
    void getId_applicationNameFallback_disabledByDefault_throws() {
        // Default getId(attrs) keeps the fallback disabled — same behavior as production.
        Map<String, AttributeValue> attrs = Map.of(
                "service.name", AttributeValue.of("fallback-app")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no per-instance identifier");
    }

    @Test
    void getId_noApplicationName_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found applicationName");
    }

    @Test
    void getId_invalidAgentId_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("invalid agent id with spaces!!!"),
                "pinpoint.applicationName", AttributeValue.of("test-app")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid pinpoint.agentId");
    }

    @Test
    void getId_pinpointAgentName_overridesDerivedAgentName() {
        // pinpoint.agentName takes priority over the agentName derived
        // alongside the agentId (here container.id full-hex → 64-hex original).
        String fullId = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        Map<String, AttributeValue> attrs = Map.of(
                "container.id", AttributeValue.of(fullId),
                "pinpoint.agentName", AttributeValue.of("human-readable-name"),
                "service.name", AttributeValue.of("svc")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).hasSize(22);
        assertThat(result.agentName()).isEqualTo("human-readable-name");
    }

    @Test
    void getId_pinpointAgentName_withPinpointAgentId_keepsBothIndependent() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("short-id"),
                "pinpoint.agentName", AttributeValue.of("human-readable-name"),
                "pinpoint.applicationName", AttributeValue.of("app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("short-id");
        assertThat(result.agentName()).isEqualTo("human-readable-name");
    }

    @Test
    void getId_pinpointAgentName_absent_preservesDerivedAgentName() {
        // Without pinpoint.agentName the original UUID is preserved as agentName
        // (existing behavior — fallback must not clobber it).
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("550e8400-e29b-41d4-a716-446655440000"),
                "service.name", AttributeValue.of("svc")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentName()).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
    }

    @Test
    void getId_pinpointAgentName_doesNotOverrideHostNameDerivedAgentId() {
        // host.name is processed before the agentName-derived fallback,
        // so agentId comes from host.name even when pinpoint.agentName is present.
        Map<String, AttributeValue> attrs = Map.of(
                "host.name", AttributeValue.of("my-host"),
                "pinpoint.agentName", AttributeValue.of("order-api-prod-seoul-pod-7f8d3a"),
                "pinpoint.applicationName", AttributeValue.of("app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.agentId()).isEqualTo("my-host");
        assertThat(result.agentName()).isEqualTo("order-api-prod-seoul-pod-7f8d3a");
    }

    @Test
    void getId_pinpointAgentName_only_fallsThroughToApplicationName() {
        // agentName alone (no per-instance identifier) → agentId derived from applicationName
        // when fallback is allowed (test/dev). agentName is preserved as the display name.
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentName", AttributeValue.of("human-readable-name"),
                "pinpoint.applicationName", AttributeValue.of("app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs, true);

        assertThat(result.agentId()).isEqualTo("app");
        assertThat(result.agentName()).isEqualTo("human-readable-name");
    }

    @Test
    void getId_invalidPinpointAgentName_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.agentName", AttributeValue.of("name with spaces!!!"),
                "pinpoint.applicationName", AttributeValue.of("app")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid pinpoint.agentName");
    }

    @Test
    void getId_pinpointApplicationName_hasPriority() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("pinpoint-app"),
                "service.name", AttributeValue.of("otel-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.applicationName()).isEqualTo("pinpoint-app");
    }

    @Test
    void getId_serviceName_absent_returnsDefault() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.serviceName()).isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void getId_serviceName_pinpointServiceName_isHonored() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app"),
                "pinpoint.serviceName", AttributeValue.of("my-service")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.serviceName()).isEqualTo("my-service");
        // The uid is attached later by OtlpResourceIdResolver; the static resolver only names.
        assertThat(result.serviceUid()).isSameAs(ServiceUidSupplier.DEFAULT);
    }

    @Test
    void getId_serviceName_serviceNamespace_isNotAFallback() {
        // OTel-native deployments set service.namespace for their own grouping; promoting it would
        // turn an unregistered namespace into a service_not_found reject. Same rule as the
        // pinpoint-otel-extension's tracestate svc.
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app"),
                "service.namespace", AttributeValue.of("otel-ns")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.serviceName()).isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void getId_serviceName_pinpointServiceName_winsOverServiceNamespace() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app"),
                "pinpoint.serviceName", AttributeValue.of("pinpoint-service"),
                "service.namespace", AttributeValue.of("otel-ns")
        );

        IdAndName result = OtlpTraceMapperUtils.getId(attrs);

        assertThat(result.serviceName()).isEqualTo("pinpoint-service");
    }

    @Test
    void getId_serviceName_invalid_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app"),
                "pinpoint.serviceName", AttributeValue.of("bad service!")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid serviceName=");
    }

    private static Map<String, AttributeValue> withServiceName(AttributeValue serviceName) {
        return Map.of(
                "pinpoint.agentId", AttributeValue.of("agent1"),
                "pinpoint.applicationName", AttributeValue.of("app"),
                "pinpoint.serviceName", serviceName
        );
    }

    @Test
    void getServiceName_empty_isDefault() {
        // same as the native gRPC header: an unset variable in OTEL_RESOURCE_ATTRIBUTES must not drop the application
        assertThat(OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of(""))))
                .isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void getServiceName_default_isDefault() {
        assertThat(OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of("DEFAULT"))))
                .isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void getServiceName_length_minAndMaxOfTheRegistry() {
        assertThat(OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of("abc")))).isEqualTo("abc");
        final String max = "s".repeat(PinpointConstants.SERVICE_NAME_MAX_LEN);
        assertThat(OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of(max)))).isEqualTo(max);

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of("ab"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid serviceName=");
        assertThatThrownBy(() -> OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of(max + "s"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid serviceName=");
    }

    @Test
    void getServiceName_reservedNames_rejectedIgnoringCase() {
        for (String reserved : List.of("ERROR", "UNKNOWN", "NULL", "default", "Error", "unknown", "null")) {
            assertThatThrownBy(() -> OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of(reserved))))
                    .as(reserved)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("reserved serviceName=");
        }
    }

    @Test
    void getServiceName_notAString_rejected() {
        assertThatThrownBy(() -> OtlpTraceMapperUtils.getServiceName(withServiceName(AttributeValue.of(1234L))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid pinpoint.serviceName type=");
    }

    @Test
    void getParentServiceName_invalidBecomesUnknown() {
        assertThat(OtlpTraceMapperUtils.getParentServiceName(null)).isNull();
        assertThat(OtlpTraceMapperUtils.getParentServiceName("")).isEmpty();
        assertThat(OtlpTraceMapperUtils.getParentServiceName("order-team")).isEqualTo("order-team");
        assertThat(OtlpTraceMapperUtils.getParentServiceName("DEFAULT")).isEqualTo("DEFAULT");

        assertThat(OtlpTraceMapperUtils.getParentServiceName("ab")).isEqualTo(ServiceUid.UNKNOWN_SERVICE_UID_NAME);
        assertThat(OtlpTraceMapperUtils.getParentServiceName("bad service!")).isEqualTo(ServiceUid.UNKNOWN_SERVICE_UID_NAME);
        assertThat(OtlpTraceMapperUtils.getParentServiceName("s".repeat(PinpointConstants.SERVICE_NAME_MAX_LEN + 1)))
                .isEqualTo(ServiceUid.UNKNOWN_SERVICE_UID_NAME);
    }

    @Test
    void getId_invalidHostName_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "host.name", AttributeValue.of("host with spaces!!!"),
                "service.name", AttributeValue.of("svc")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid host.name");
    }

    @Test
    void getId_invalidServiceInstanceId_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("bad id!!"),
                "service.name", AttributeValue.of("svc")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid service.instance.id");
    }

    @Test
    void getId_serviceInstanceId_uuidLengthButInvalid_throws() {
        // 36 chars, fails UUID.fromString, falls through to plain agentId validation
        // (which fails because length > AGENT_ID_MAX_LEN=24)
        Map<String, AttributeValue> attrs = Map.of(
                "service.instance.id", AttributeValue.of("gggggggg-gggg-gggg-gggg-gggggggggggg"),
                "service.name", AttributeValue.of("svc")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid service.instance.id");
    }

    @Test
    void getId_applicationNameFallback_exceedsAgentIdLength_throws() {
        // applicationName is valid for V3 (<=254) but exceeds AGENT_ID_MAX_LEN (24)
        // — when fallback is allowed and no other identifier is set, validation rejects it.
        Map<String, AttributeValue> attrs = Map.of(
                "service.name", AttributeValue.of("application-name-that-is-longer-than-24-chars")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getId(attrs, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid agentId(derived from applicationName)");
    }

    // =======================================================================
    // getApplicationName(Map<String, AttributeValue>)
    // =======================================================================

    @Test
    void getApplicationName_pinpointApplicationName() {
        Map<String, AttributeValue> attrs = Map.of(
                "pinpoint.applicationName", AttributeValue.of("my-app")
        );

        String result = OtlpTraceMapperUtils.getApplicationName(attrs);

        assertThat(result).isEqualTo("my-app");
    }

    @Test
    void getApplicationName_fallbackToServiceName() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.name", AttributeValue.of("otel-service")
        );

        String result = OtlpTraceMapperUtils.getApplicationName(attrs);

        assertThat(result).isEqualTo("otel-service");
    }

    @Test
    void getApplicationName_notFound_throws() {
        Map<String, AttributeValue> attrs = Map.of();

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getApplicationName(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found applicationName");
    }

    @Test
    void getApplicationName_invalidName_throws() {
        Map<String, AttributeValue> attrs = Map.of(
                "service.name", AttributeValue.of("invalid name with spaces!!!")
        );

        assertThatThrownBy(() -> OtlpTraceMapperUtils.getApplicationName(attrs))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid applicationName");
    }

    // =======================================================================
    // getSpanId(ByteString)
    // =======================================================================

    private static ByteString longToByteString(long value) {
        byte[] bytes = ByteBuffer.allocate(8).putLong(value).array();
        return ByteString.copyFrom(bytes);
    }

    @Test
    void getSpanId_validBytes() {
        ByteString bytes = longToByteString(12345L);

        long result = OtlpTraceMapperUtils.getSpanId(bytes);

        assertThat(result).isEqualTo(12345L);
    }

    @Test
    void getSpanId_maxValue() {
        ByteString bytes = longToByteString(Long.MAX_VALUE);

        long result = OtlpTraceMapperUtils.getSpanId(bytes);

        assertThat(result).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void getSpanId_negativeValue() {
        ByteString bytes = longToByteString(-1L);

        long result = OtlpTraceMapperUtils.getSpanId(bytes);

        assertThat(result).isEqualTo(-1L);
    }

    @Test
    void getSpanId_empty_throws() {
        assertThatThrownBy(() -> OtlpTraceMapperUtils.getSpanId(ByteString.EMPTY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid spanId");
    }

    @Test
    void getSpanId_null_throws() {
        assertThatThrownBy(() -> OtlpTraceMapperUtils.getSpanId(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid spanId");
    }

    // =======================================================================
    // getParentSpanId(ByteString)
    // =======================================================================

    @Test
    void getParentSpanId_validBytes() {
        ByteString bytes = longToByteString(67890L);

        long result = OtlpTraceMapperUtils.getParentSpanId(bytes);

        assertThat(result).isEqualTo(67890L);
    }

    @Test
    void getParentSpanId_empty_returnsMinusOne() {
        long result = OtlpTraceMapperUtils.getParentSpanId(ByteString.EMPTY);

        assertThat(result).isEqualTo(-1L);
    }

    @Test
    void getParentSpanId_null_returnsMinusOne() {
        long result = OtlpTraceMapperUtils.getParentSpanId(null);

        assertThat(result).isEqualTo(-1L);
    }

    @Test
    void getSpanId_and_getParentSpanId_sameInput_sameResult() {
        ByteString bytes = longToByteString(999999L);

        assertThat(OtlpTraceMapperUtils.getSpanId(bytes))
                .isEqualTo(OtlpTraceMapperUtils.getParentSpanId(bytes));
    }

    // =======================================================================
    // toAttributeValue(AnyValue)
    // =======================================================================

    @Test
    void toAttributeValue_stringValue_returnsStringType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(strVal("hello"));

        assertThat(result.getType()).isEqualTo(AttributeValueType.STRING);
        assertThat(result.getValue()).isEqualTo("hello");
    }

    @Test
    void toAttributeValue_boolValue_returnsBooleanType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(boolVal(true));

        assertThat(result.getType()).isEqualTo(AttributeValueType.BOOLEAN);
        assertThat(result.getValue()).isEqualTo(true);
    }

    @Test
    void toAttributeValue_intValue_returnsLongType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(intVal(42L));

        assertThat(result.getType()).isEqualTo(AttributeValueType.LONG);
        assertThat(result.getValue()).isEqualTo(42L);
    }

    @Test
    void toAttributeValue_doubleValue_returnsDoubleType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(doubleVal(2.718));

        assertThat(result.getType()).isEqualTo(AttributeValueType.DOUBLE);
        assertThat(result.getValue()).isEqualTo(2.718);
    }

    @Test
    void toAttributeValue_nonEmptyBytes_returnsBytesType() {
        byte[] payload = new byte[]{1, 2, 3};

        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(bytesVal(payload));

        assertThat(result.getType()).isEqualTo(AttributeValueType.BYTES);
        assertThat((byte[]) result.getValue()).containsExactly(1, 2, 3);
    }

    @Test
    void toAttributeValue_emptyBytes_returnsBytesType() {
        // regression: empty ByteString must stay BYTES (was previously STRING)
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(bytesVal(new byte[0]));

        assertThat(result.getType()).isEqualTo(AttributeValueType.BYTES);
        assertThat((byte[]) result.getValue()).isEmpty();
    }

    @Test
    void toAttributeValue_arrayValue_returnsArrayType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                arrayVal(strVal("a"), intVal(1L), boolVal(false)));

        assertThat(result.getType()).isEqualTo(AttributeValueType.ARRAY);
        @SuppressWarnings("unchecked")
        List<AttributeValue> list = (List<AttributeValue>) result.getValue();
        assertThat(list).hasSize(3);
        assertThat(list.get(0).getType()).isEqualTo(AttributeValueType.STRING);
        assertThat(list.get(0).getValue()).isEqualTo("a");
        assertThat(list.get(1).getType()).isEqualTo(AttributeValueType.LONG);
        assertThat(list.get(1).getValue()).isEqualTo(1L);
        assertThat(list.get(2).getType()).isEqualTo(AttributeValueType.BOOLEAN);
        assertThat(list.get(2).getValue()).isEqualTo(false);
    }

    @Test
    void toAttributeValue_nestedArray_preservesStructure() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                arrayVal(arrayVal(strVal("x"), strVal("y")), intVal(9L)));

        assertThat(result.getType()).isEqualTo(AttributeValueType.ARRAY);
        @SuppressWarnings("unchecked")
        List<AttributeValue> outer = (List<AttributeValue>) result.getValue();
        assertThat(outer).hasSize(2);
        assertThat(outer.get(0).getType()).isEqualTo(AttributeValueType.ARRAY);
        @SuppressWarnings("unchecked")
        List<AttributeValue> inner = (List<AttributeValue>) outer.get(0).getValue();
        assertThat(inner).extracting(this::getStringValue).containsExactly("x", "y");
    }

    private String getStringValue(AttributeValue s) {
        return (String) s.getValue();
    }

    private Object getObjectValue(AttributeValue s) {
        return s.getValue();
    }

    @Test
    void toAttributeValue_kvlistValue_returnsKeyValueListType() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                kvlistVal(kv("name", strVal("bob")), kv("age", intVal(30L))));

        assertThat(result.getType()).isEqualTo(AttributeValueType.KEY_VALUE_LIST);
        @SuppressWarnings("unchecked")
        List<AttributeKeyValue> kvList = (List<AttributeKeyValue>) result.getValue();
        assertThat(kvList).hasSize(2);
        assertThat(kvList.get(0).getKey()).isEqualTo("name");
        assertThat(kvList.get(0).getValue().getValue()).isEqualTo("bob");
        assertThat(kvList.get(1).getKey()).isEqualTo("age");
        assertThat(kvList.get(1).getValue().getValue()).isEqualTo(30L);
    }

    @Test
    void toAttributeValue_kvlistContainingArray_preservesStructure() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                kvlistVal(kv("tags", arrayVal(strVal("t1"), strVal("t2")))));

        assertThat(result.getType()).isEqualTo(AttributeValueType.KEY_VALUE_LIST);
        @SuppressWarnings("unchecked")
        List<AttributeKeyValue> kvList = (List<AttributeKeyValue>) result.getValue();
        assertThat(kvList).hasSize(1);
        AttributeValue nested = kvList.get(0).getValue();
        assertThat(nested.getType()).isEqualTo(AttributeValueType.ARRAY);
        @SuppressWarnings("unchecked")
        List<AttributeValue> innerList = (List<AttributeValue>) nested.getValue();
        assertThat(innerList).extracting(this::getObjectValue).containsExactly("t1", "t2");
    }

    @Test
    void toAttributeValue_unsetField_returnsNull() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(AnyValue.getDefaultInstance());

        assertThat(result).isNull();
    }

    @Test
    void toAttributeValue_arrayWithUnsetItem_skipsNull() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                arrayVal(strVal("keep"), AnyValue.getDefaultInstance(), intVal(1L)));

        assertThat(result.getType()).isEqualTo(AttributeValueType.ARRAY);
        @SuppressWarnings("unchecked")
        List<AttributeValue> list = (List<AttributeValue>) result.getValue();
        assertThat(list).hasSize(2);
        assertThat(list).extracting(this::getObjectValue).containsExactly("keep", 1L);
    }

    @Test
    void toAttributeValue_kvlistWithUnsetValue_skipsEntry() {
        AttributeValue result = OtlpTraceMapperUtils.toAttributeValue(
                kvlistVal(
                        kv("keep", strVal("ok")),
                        kv("drop", AnyValue.getDefaultInstance())));

        assertThat(result.getType()).isEqualTo(AttributeValueType.KEY_VALUE_LIST);
        @SuppressWarnings("unchecked")
        List<AttributeKeyValue> kvList = (List<AttributeKeyValue>) result.getValue();
        assertThat(kvList).hasSize(1);
        assertThat(kvList.get(0).getKey()).isEqualTo("keep");
    }

    // =======================================================================
    // getAttributeValueMap(List<KeyValue>)
    // =======================================================================

    @Test
    void getAttributeValueMap_emptyList_returnsEmptyMap() {
        Map<String, AttributeValue> result = OtlpTraceMapperUtils.getAttributeValueMap(List.of());

        assertThat(result).isEmpty();
    }

    @Test
    void getAttributeValueMap_mixedTypes_preservesTypes() {
        List<KeyValue> attrs = List.of(
                kv("s", strVal("v")),
                kv("i", intVal(5L)),
                kv("b", boolVal(true)),
                kv("d", doubleVal(1.5)),
                kv("bytes", bytesVal(new byte[]{9, 8, 7}))
        );

        Map<String, AttributeValue> result = OtlpTraceMapperUtils.getAttributeValueMap(attrs);

        assertThat(result).containsOnlyKeys("s", "i", "b", "d", "bytes");
        assertThat(result.get("s").getType()).isEqualTo(AttributeValueType.STRING);
        assertThat(result.get("i").getType()).isEqualTo(AttributeValueType.LONG);
        assertThat(result.get("b").getType()).isEqualTo(AttributeValueType.BOOLEAN);
        assertThat(result.get("d").getType()).isEqualTo(AttributeValueType.DOUBLE);
        assertThat(result.get("bytes").getType()).isEqualTo(AttributeValueType.BYTES);
        assertThat((byte[]) result.get("bytes").getValue()).containsExactly(9, 8, 7);
    }

    // =======================================================================
    // getAttributeToMap(List<KeyValue>, int, TruncationListener) — single-pass truncation
    // =======================================================================

    @SuppressWarnings("unchecked")
    @Test
    void truncatingTransform_overLongString_truncatedAndCounted() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("big", strVal("a".repeat(100))),
                kv("small", strVal("ok"))
        ), 10, counter::incrementAndGet);

        assertThat(counter.get()).isEqualTo(1);
        assertThat(map).containsEntry("big", "a".repeat(10));
        assertThat(map).containsEntry("small", "ok");
    }

    @Test
    void truncatingTransform_nonStringValues_untouched() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("i", intVal(1234567890L)),
                kv("b", boolVal(true)),
                kv("d", doubleVal(3.14d))
        ), 1, counter::incrementAndGet);

        assertThat(counter.get()).isZero();
        assertThat(map).containsEntry("i", 1234567890L);
        assertThat(map).containsEntry("b", true);
        assertThat(map).containsEntry("d", 3.14d);
    }

    @SuppressWarnings("unchecked")
    @Test
    void truncatingTransform_nestedMapAndList_recurses() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("map", kvlistVal(kv("inner", strVal("a".repeat(100))))),
                kv("list", arrayVal(strVal("b".repeat(100)), strVal("ok")))
        ), 10, counter::incrementAndGet);

        assertThat(counter.get()).isEqualTo(2);
        assertThat((Map<String, Object>) map.get("map")).containsEntry("inner", "a".repeat(10));
        assertThat((List<Object>) map.get("list")).containsExactly("b".repeat(10), "ok");
    }

    @Test
    void truncatingTransform_withinLimit_countsZero() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("k", strVal("short"))
        ), 64, counter::incrementAndGet);

        assertThat(counter.get()).isZero();
        assertThat(map).containsEntry("k", "short");
    }

    @SuppressWarnings("unchecked")
    @Test
    void truncatingTransform_arrayOverLongStrings_truncatedInPlace() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("list", arrayVal(strVal("a".repeat(100)), strVal("ok"), strVal("b".repeat(100))))
        ), 10, counter::incrementAndGet);

        assertThat(counter.get()).isEqualTo(2);
        assertThat((List<Object>) map.get("list")).containsExactly("a".repeat(10), "ok", "b".repeat(10));
    }

    @Test
    void truncatingTransform_bytesWithinLimit_notTruncated() {
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("bin", bytesVal(new byte[]{0x0a, (byte) 0xbc})) // 2 bytes -> 4 hex chars
        ), 64, counter::incrementAndGet);

        assertThat(counter.get()).isZero();
        assertThat((String) map.get("bin")).hasSize(4);
    }

    @Test
    void truncatingTransform_bytesHexString_truncated() {
        // BYTES values are rendered as a hex string and subject to the same cap.
        AtomicInteger counter = new AtomicInteger();

        Map<String, Object> map = OtlpTraceMapperUtils.getAttributeToMap(List.of(
                kv("bin", bytesVal(new byte[16])) // 16 bytes -> 32 hex chars, exceeds 10
        ), 10, counter::incrementAndGet);

        assertThat(counter.get()).isEqualTo(1);
        assertThat((String) map.get("bin")).hasSize(10);
    }

    // =======================================================================
    // countSpans
    // =======================================================================

    private static ScopeSpans scopeWithSpans(int count) {
        ScopeSpans.Builder scope = ScopeSpans.newBuilder();
        for (int i = 0; i < count; i++) {
            scope.addSpans(Span.newBuilder().setName("span-" + i));
        }
        return scope.build();
    }

    @Test
    void countSpans_sumsSpansAcrossScopeBlocksAndResources() {
        ResourceSpans twoScopes = ResourceSpans.newBuilder()
                .addScopeSpans(scopeWithSpans(2))
                .addScopeSpans(scopeWithSpans(1))
                .build();
        ResourceSpans oneScope = ResourceSpans.newBuilder()
                .addScopeSpans(scopeWithSpans(3))
                .build();

        // Not the number of scope blocks (2), but the spans they carry.
        assertThat(OtlpTraceMapperUtils.countSpans(twoScopes)).isEqualTo(3);
        assertThat(OtlpTraceMapperUtils.countSpans(List.of(twoScopes, oneScope))).isEqualTo(6);
    }

    @Test
    void countSpans_emptyInputs_returnZero() {
        ResourceSpans emptyScope = ResourceSpans.newBuilder().addScopeSpans(ScopeSpans.getDefaultInstance()).build();

        assertThat(OtlpTraceMapperUtils.countSpans(List.of())).isZero();
        assertThat(OtlpTraceMapperUtils.countSpans(ResourceSpans.getDefaultInstance())).isZero();
        assertThat(OtlpTraceMapperUtils.countSpans(List.of(emptyScope))).isZero();
    }
}
