# pinpoint-anthropic-java-plugin

Pinpoint 4.x agent plugin for the official Anthropic Java SDK (`com.anthropic:anthropic-java`), **Messages**:
synchronous, streaming and `CompletableFuture`-based calls.

Target SDK range: **2.x – 3.x** (2.0.0 – 3.15.0, latest as of 2026-12-01). The instrumented classes, fields and method
descriptors were checked with `javap` to be identical in 2.0.0, 2.1.0, 2.2.0, 2.57.0, 2.58.0, 2.75.0, 3.0.0 and 3.15.0,
except the constructors of `RequestOptions` and its methods that return a `RequestOptions`, which differ by version: the
plugin instruments all of them.
anthropic-java is generated like openai-java, so the plugin uses the same hooks as the openai-java plugin.

## How it works

Pinpoint interceptors cannot replace return values, so the SDK's responses are never wrapped. Instead:

| Call | Hook | How the result is observed |
|---|---|---|
| `messages().create(...)` | `MessageServiceImpl.create(MessageCreateParams, RequestOptions)` | The top-level method already returns the parsed `Message`, read in `after()`. |
| `...createStreaming(...)` | `MessageServiceImpl.createStreaming(...)` + `com.anthropic.core.http.StreamResponseKt$map$1` | State is stored on the returned `StreamResponse` wrapper (`addField`). When `stream()` is called, the wrapper's Kotlin-captured `$transform` is swapped (`addSetter`, final flag removed) for a transform that observes every `RawMessageStreamEvent` the caller receives. |
| async `create(...)` | `MessageServiceAsyncImpl.create(...)` + the `RequestOptions` constructors and its methods that return a `RequestOptions` + `com.anthropic.client.okhttp.OkHttpClient.executeAsync(HttpRequest, RequestOptions)` | A `whenComplete` callback is attached to the returned future; the caller's future is untouched. The call's `RequestOptions` carry its AsyncContext to the HTTP send, which the SDK runs on another thread: each attempt is recorded there as an `ANTHROPIC_INTERNAL` event. |

The destination is the host of the client's base URL, so the Anthropic API, Amazon Bedrock and Google Vertex AI
backends and LLM gateways appear as separate nodes. It is read from the private `clientOptions` field (`addGetter`):

* `ClientOptions.baseUrl()`, which client builders fill from 2.58.0 on, whatever the HTTP client;
* before 2.58.0 it is null (2.2.0+) or missing (2.0.x/2.1.x), and the base URL of `AnthropicOkHttpClient` is in the
  backend of its HTTP client only: `ClientOptions.originalHttpClient` (from 2.2.0 on, wrapped in a
  `PhantomReachableClosingHttpClient`) → `OkHttpClient.backend` → `Backend.baseUrl()`, through three more getters.

### Stream completion

A Messages stream is `message_start`, content blocks (`content_block_start` / `_delta` / `_stop`), `message_delta`
(stop reason and final usage) and `message_stop`. It is completed exactly once, at the first of:

1. `message_stop`;
2. the end of the stream, or `close()` on it (`status=closed` if `message_delta` never arrived);
3. an exception thrown by the observed (outermost) transform: the event's JSON mapping, or `validate()` when
   `responseValidation=true` (`status=error`);
4. an exception that the SDK throws while it reads the stream: an I/O failure, an SSE `error` event such as
   `overloaded_error` (`status=error`, with the exception and `error.type`).

So completion does not depend on the caller closing the stream (`stream().forEach(...)` without
try-with-resources is common). `ping` events are dropped by the SDK and not counted.

I/O failures and SSE `error` events are thrown by the SDK's SSE reader, upstream of the observed transform, which
never sees them. So when `stream()` is called the plugin also swaps the stream that the outermost wrapper maps (its
captured `$this_map`) for a `FailureObservingStreamResponse`: it hands the SDK's elements on, and passes what reading
the next one throws to the stream state before rethrowing it as it is. Only reading is observed: an exception of the
caller's own code that consumes the stream is thrown above it, and does not fail the call.

### Recording a completion event

Completions would be recorded from plugin code (a transform, a future callback), not from an intercepted method,
under the request that started the call. `AsyncContext` has no way yet to record a single event there, so
`AnthropicAttributes.recordCompletion` does nothing for now (see Known limitations).

## Recorded data

Service types. They use the LLM range (3000–3999), like `OPENAI` (3100/3101): the web server map draws them as LLM
nodes.

| Code | Name | Properties | Used for |
|---|---|---|---|
| 3200 | `ANTHROPIC` | terminal, recordStatistics, includeDestinationId | the request event |
| 3201 | `ANTHROPIC_INTERNAL` | – | the event that completes a stream or an async call, shown in the call tree (the server map does not count it). Also the HTTP send of an async call. |

Annotation keys. Names follow the OpenTelemetry GenAI semantic conventions where one exists; values that every LLM
plugin records but the conventions lack are `gen_ai.*` keys too (`gen_ai.status`, `gen_ai.request.params`), and only
Anthropic-specific values use `anthropic.*`.
The `gen_ai.*` keys and `error.type` (412–427) are shared with the openai-java plugin and defined in commons
`AnnotationKey`; the `anthropic.*` keys (430–431) are in this plugin's `type-provider.yml`. "call" marks what the
request event records when it completes the call (see below).

| Code | Name | Request event | Completion event |
|---|---|---|---|
| 421 | `gen_ai.request.model` | ✓ | ✓ |
| 426 | `gen_ai.request.params` | ✓ `stream, temperature, top_p, top_k (2.x), max_tokens, thinking, tools(count)` | |
| 412 | `gen_ai.provider.name` (`anthropic`) | call | ✓ |
| 413 | `gen_ai.operation.name` (`chat`) | call | ✓ |
| 414 | `gen_ai.request.stream` (`true`, streams only; not shown in the call tree) | call | stream |
| 419 | `gen_ai.status` (`completed` / `closed` / `error`) | call | ✓ |
| 420 | `error.type` (the exception class; not shown in the call tree, which shows the exception) | call | ✓ |
| 431 | `anthropic.stream.events` | | stream |
| 417 | `gen_ai.response.time_to_first_chunk` (seconds, to the first `content_block_delta`) | | stream |
| 418 | `gen_ai.client.operation.duration` (seconds, from the request start) | | ✓ |
| 422 | `gen_ai.response.model` | sync | ✓ |
| 427 | `gen_ai.response.id` | sync | ✓ |
| 425 | `gen_ai.response.finish_reasons` (the `stop_reason`) | sync | ✓ |
| 430 | `anthropic.response.tool_use` (count of `tool_use` blocks) | sync | ✓ |
| 423 / 424 | `gen_ai.usage.input_tokens` / `output_tokens` | sync | ✓ (stream: output tokens once `message_delta` arrived) |
| 415 | `gen_ai.usage.cache_read.input_tokens` (`cache_read_input_tokens`) | sync | ✓ |
| 416 | `gen_ai.usage.cache_write.input_tokens` (`cache_creation_input_tokens`) | sync | ✓ |

`gen_ai.usage.input_tokens` is every input token, as the semantic conventions define it and as the openai-java plugin
(`prompt_tokens`) and the SDK's own OpenTelemetry spans report it: the API's `input_tokens` plus
`cache_read_input_tokens` and `cache_creation_input_tokens`, which are also recorded on their own (415, 416). In a
stream, the input and cache counts come from `message_start`, superseded by the cumulative ones of `message_delta` when
the API sends them there.

`thinking` in `gen_ai.request.params` is `enabled(budget_tokens=N)`, `disabled`, or the name of a type added after
2.2.0 (`adaptive`, `between_tools`), taken from the union's `toString()` because the plugin is compiled against 2.2.0.

### The call

Each call is recorded once, on the span event that completes it, so that it reads from that one event:
`gen_ai.provider.name` (recorded once per call, it marks that event), `gen_ai.operation.name`, the request model,
`gen_ai.request.stream`, `gen_ai.status`, `error.type` when the call failed, the response and its usage.

| Call | Recorded on |
|---|---|
| synchronous `create` | the request event (`ANTHROPIC`), in `after()` |
| `createStreaming` | the `ANTHROPIC_INTERNAL` event recorded when the stream ends, with the end point, destination and request model of the request event |
| async `create` | the `ANTHROPIC_INTERNAL` event recorded when the future completes, likewise |
| a call that throws, or a stream that is not observed (`profiler.anthropic.stream.enable=false`, or wrapped by the SDK's own OpenTelemetry tracing) | the request event: no usage, and no `gen_ai.status` when the end is not observed |

A completion event starts when the call ends: the call started `gen_ai.client.operation.duration` before it. A
collector `TraceService` can read each call from these annotations, e.g. for statistics, without parsing
provider-specific keys or joining the request event.

Prompt and completion **content is not captured**.

## Configuration

```properties
profiler.anthropic.enable=true
# stream completion tracking (the request event is always recorded)
profiler.anthropic.stream.enable=true
profiler.anthropic.async.enable=true
profiler.anthropic.mark.error=true
```

## Build

Part of `agent-module/plugins`, packaged into the agent by `agent-module/plugins/assembly`.

```bash
./mvnw -pl agent-module/plugins/anthropic-java -am install -DskipTests
```

## Verification

Integration tests: `agent-module/plugins-it/anthropic-java-it` runs the real SDK (OkHttp client) against a local mock
server (JSON and SSE responses, no API key) for anthropic-java 2.0.0, 2.57.0, 2.75.0, 3.0.0 and 3.15.0: one 2.x
version per way of finding the base URL (missing `ClientOptions.baseUrl()`, null, set), the last 2.x, and the first
and latest 3.x (no sampling parameters). They need the agent built in `agent-module/agent/target`.

```bash
./mvnw verify -f agent-module/plugins-it -pl anthropic-java-it -DskipITs=false
```

| Scenario | Result |
|---|---|
| sync `create` with 3 tools and extended thinking | model, params (temperature on 2.x only), response model, stop reason, 2 `tool_use`, input/output/cache tokens |
| sync error (HTTP 429) | exception recorded on the ANTHROPIC event |
| stream, `count()` **without close**, with a `ping` | completed on `message_stop`, 7 events, tokens recorded |
| stream with a `tool_use` block, try-with-resources | `tool_use=1`; the input and cache counts of `message_delta` supersede `message_start`'s; later `close()` is a no-op |
| stream, caller stops after 2 events | `status=closed`, `events=2`, input tokens of `message_start`, no output tokens, no TTFT |
| stream with `responseValidation=true`, gateway base URL | two nested `StreamResponseKt$map$1`, the outer one observed; end point `llm-gateway.example.com:8443`, destination `llm-gateway.example.com` |
| async `create` | the HTTP send, then the completion, each in an async child trace linked by async id |
| SSE `error` event mid-stream | `status=error` with the `SseException` and `error.type`, when it is thrown; `events=2`; later `close()` is a no-op |

`javap` on anthropic-java-core 2.0.0 – 3.15.0 confirmed that `StreamResponseKt$map$1` has
`final kotlin.jvm.functions.Function1 $transform` and `final StreamResponse $this_map`, and `stream()` reads them on
every call; both service
implementations have a private `clientOptions` field and the intercepted descriptors; every SDK method the plugin
calls resolves with the same descriptor, except `ClientOptions.baseUrl()` (2.2.0+) and
`MessageCreateParams.temperature()/topP()/topK()` (removed in 3.0.0), which are called behind a flag that the first
`NoSuchMethodError` sets.

## Known limitations

* Calling the **raw-response API** (`withRawResponse().create(...)`) directly is not traced.
* Completion events are recorded at the moment of completion. The stream/async duration is in
  `gen_ai.client.operation.duration`, not in the event's own elapsed time.
* A stream that the caller abandons before its end without closing the `StreamResponse` is not recorded at all, and
  neither is its call (closing only the `java.util.stream.Stream` returned by `stream()` does not count). An exception
  of the caller's own code that consumes the stream does not fail the call: the stream is `closed` when the caller
  closes it.
* `gen_ai.response.time_to_first_chunk` is taken when the caller's stream pipeline receives the first `content_block_delta`, so it
  includes any delay before the caller starts consuming.
* With the SDK's own OpenTelemetry tracing turned on (late 2.x and 3.x, `OpenTelemetryOptions` with a tracer provider), the SDK wraps
  the stream in its own class: only the request event is recorded for streams.
* Before 2.58.0, the destination of a client with an HTTP client other than the SDK's OkHttp one is not recorded.
* The okhttp plugin records its own child event as `OK_HTTP_CLIENT_INTERNAL`: the call enters the client destination
  scope, so the server map does not draw the destination twice. The okhttp plugin still propagates Pinpoint headers to
  the external host, which sends trace headers to a third party.
* **Completion events are not recorded yet.** `AsyncContext` has no way yet to record a single event under the request
  from plugin code, so a stream or an asynchronous call is recorded on its request event alone: without
  `gen_ai.provider.name`, `gen_ai.status`, the usage, the response, `gen_ai.client.operation.duration` or the time to
  first chunk, and a failure at the end of the call is not recorded. The plugin ITs of streams and asynchronous calls
  are disabled until it is implemented.
* The server map, and the web's filtered map and link filter, count each call on its request event (`ANTHROPIC`), not on
  the event that completes it. A stream or an asynchronous call therefore has the elapsed time of its request event
  (until the response headers, or until the future is returned) rather than of the call, and a failure at the end of
  the call is not an error. A call without a destination is not drawn in the server map, and is drawn as `Unknown` in
  the filtered map.
* Not covered yet: the beta Messages API (`client.beta().messages()`, `BetaMessage`) and its tool runner, token
  counting, Message Batches, async streaming (`AsyncStreamResponse`), opt-in content capture.
