# pinpoint-openai-java-plugin

Pinpoint 4.x agent plugin for the official OpenAI Java SDK (`com.openai:openai-java`), **Chat Completions**:
synchronous, streaming and `CompletableFuture`-based calls.

Target SDK range: **3.x – 4.x**. The instrumented classes, fields and method descriptors were checked with `javap`
to be identical in 3.0.0, 3.7.1, 4.0.0 and 4.114.0 (latest as of 2026-11-30), except the constructors of
`RequestOptions`, which differ by version: the plugin instruments all of them.

## How it works

Pinpoint interceptors cannot replace return values, so the SDK's responses are never wrapped. Instead:

| Call | Hook | How the result is observed |
|---|---|---|
| `chat().completions().create(...)` | `ChatCompletionServiceImpl.create(ChatCompletionCreateParams, RequestOptions)` | The top-level method already returns the parsed `ChatCompletion`, read in `after()`. |
| `...createStreaming(...)` | `ChatCompletionServiceImpl.createStreaming(...)` + `com.openai.core.http.StreamResponseKt$map$1` | State is stored on the returned `StreamResponse` wrapper (`addField`). When `stream()` is called, the wrapper's Kotlin-captured `$transform` is swapped (`addSetter`, final flag removed) for a transform that observes every `ChatCompletionChunk` the caller receives. |
| async `create(...)` | `ChatCompletionServiceAsyncImpl.create(...)` + the `RequestOptions` constructors and its methods that return a `RequestOptions` + `com.openai.client.okhttp.OkHttpClient.executeAsync(HttpRequest, RequestOptions)` | A `whenComplete` callback is attached to the returned future; the caller's future is untouched. The call's `RequestOptions` carry its AsyncContext to the HTTP send, which the SDK runs on another thread: each attempt is recorded there as an `OPENAI_INTERNAL` event. |

The destination is taken from the private `clientOptions` field (`addGetter`) → `baseUrl()` host, so
OpenAI, Azure OpenAI and OpenAI-compatible gateways appear as separate nodes.

### Stream completion

A stream is completed exactly once, at the first of:

1. a chunk carrying `usage` and no choices (the final chunk when `stream_options.include_usage=true`). Usage on a
   chunk that has choices, a running count that some servers send on every chunk (vLLM's `continuous_usage_stats`),
   is kept but does not end the call;
2. `finish_reason` seen for all `n` choices, when `include_usage` was not requested;
3. the end of the stream, or `close()` on it (`status=closed` if `finish_reason` was not seen for all `n` choices);
4. an exception thrown by the observed (outermost) transform: the chunk's JSON mapping, or `validate()` when
   `responseValidation=true` (`status=error`);
5. an exception that the SDK throws while it reads the stream: an I/O failure, an SSE `error` event
   (`status=error`, with the exception and `error.type`).

So completion does not depend on the caller closing the stream (`stream().forEach(...)` without
try-with-resources is common).

I/O failures and SSE `error` events are thrown by the SDK's SSE reader, upstream of the observed transform, which
never sees them. So when `stream()` is called the plugin also swaps the stream that the outermost wrapper maps (its
captured `$this_map`) for a `FailureObservingStreamResponse`: it hands the SDK's elements on, and passes what reading
the next one throws to the stream state before rethrowing it as it is. Only reading is observed: an exception of the
caller's own code that consumes the stream is thrown above it, and does not fail the call.

### Recording a completion event

Completions would be recorded from plugin code (a transform, a future callback), not from an intercepted method,
under the request that started the call. `AsyncContext` has no way yet to record a single event there, so
`OpenAiAttributes.recordCompletion` does nothing for now (see Known limitations).

## Recorded data

Service types. They use the LLM range (3000–3999): the web server map draws them as LLM nodes.

| Code | Name | Properties | Used for |
|---|---|---|---|
| 3100 | `OPENAI` | terminal, recordStatistics, includeDestinationId | the request event |
| 3101 | `OPENAI_INTERNAL` | – | the event that completes a stream or an async call, shown in the call tree (the server map does not count it). Also the HTTP send of an async call. |

Annotation keys. Names follow the OpenTelemetry GenAI semantic conventions where one exists; values that every LLM
plugin records but the conventions lack are `gen_ai.*` keys too (`gen_ai.status`, `gen_ai.request.params`), and only
OpenAI-specific values use `openai.*`. The
`gen_ai.*` keys and `error.type` (412–427) are shared with the anthropic-java plugin and defined in commons
`AnnotationKey`; the `openai.*` keys (428–429) are in this plugin's `type-provider.yml`. "call" marks what the request
event records when it completes the call (see below).

| Code | Name | Request event | Completion event |
|---|---|---|---|
| 421 | `gen_ai.request.model` | ✓ | ✓ |
| 426 | `gen_ai.request.params` | ✓ `stream, temperature, top_p, max_(completion_)tokens, n, tools(count), include_usage` | |
| 412 | `gen_ai.provider.name` (`openai`) | call | ✓ |
| 413 | `gen_ai.operation.name` (`chat`) | call | ✓ |
| 414 | `gen_ai.request.stream` (`true`, streams only; not shown in the call tree) | call | stream |
| 419 | `gen_ai.status` (`completed` / `closed` / `error`) | call | ✓ |
| 420 | `error.type` (the exception class; not shown in the call tree, which shows the exception) | call | ✓ |
| 429 | `openai.stream.chunks` | | stream |
| 417 | `gen_ai.response.time_to_first_chunk` (seconds) | | stream |
| 418 | `gen_ai.client.operation.duration` (seconds, from the request start) | | ✓ |
| 422 | `gen_ai.response.model` | sync | ✓ |
| 427 | `gen_ai.response.id` | sync | ✓ |
| 425 | `gen_ai.response.finish_reasons` | sync | ✓ |
| 428 | `openai.response.tool_calls` (count) | sync | async |
| 423 / 424 | `gen_ai.usage.input_tokens` / `output_tokens` | sync | ✓ (stream only with `include_usage`) |
| 415 | `gen_ai.usage.cache_read.input_tokens` (`prompt_tokens_details.cached_tokens`) | sync | ✓ |

### The call

Each call is recorded once, on the span event that completes it, so that it reads from that one event:
`gen_ai.provider.name` (recorded once per call, it marks that event), `gen_ai.operation.name`, the request model,
`gen_ai.request.stream`, `gen_ai.status`, `error.type` when the call failed, the response and its usage.

| Call | Recorded on |
|---|---|
| synchronous `create` | the request event (`OPENAI`), in `after()` |
| `createStreaming` | the `OPENAI_INTERNAL` event recorded when the stream ends, with the end point, destination and request model of the request event |
| async `create` | the `OPENAI_INTERNAL` event recorded when the future completes, likewise |
| a call that throws, or a stream that is not observed (`profiler.openai.stream.enable=false`) | the request event: no usage, and no `gen_ai.status` when the end is not observed |

A completion event starts when the call ends: the call started `gen_ai.client.operation.duration` before it. A
collector `TraceService` can read each call from these annotations, e.g. for statistics, without parsing
provider-specific keys or joining the request event.

Prompt and completion **content is not captured**.

## Configuration

```properties
profiler.openai.enable=true
# stream completion tracking (the request event is always recorded)
profiler.openai.stream.enable=true
profiler.openai.async.enable=true
profiler.openai.mark.error=true
```

## Build

Part of `agent-module/plugins`, packaged into the agent by `agent-module/plugins/assembly`.

```bash
./mvnw -pl agent-module/plugins/openai-java -am install -DskipTests
```

## Verification

Integration tests: `agent-module/plugins-it/openai-java-it` runs the real SDK (OkHttp client) against a local mock
server (JSON and SSE responses, no API key) for openai-java 3.0.0 – 3.0.3, 3.7.1, 4.0.0 and 4.114.0. They need the
agent built in `agent-module/agent/target`.

```bash
./mvnw verify -f agent-module/plugins-it -pl openai-java-it -DskipITs=false
```

| Scenario | Result |
|---|---|
| sync `create` | model, params, the call (provider, operation, `status=completed`), response model, finish reason, tool calls, input/output/cache read tokens |
| sync error (HTTP 429) | `status=error`, `error.type` and the exception on the OPENAI event |
| stream, `include_usage`, `count()` **without close** | completed on the usage chunk, tokens recorded |
| stream, no `include_usage`, try-with-resources | completed on `finish_reason`; later `close()` is a no-op |
| stream, caller stops after 2 chunks | `status=closed`, `chunks=2` |
| stream with `responseValidation=true`, Azure resource URL | two nested `StreamResponseKt$map$1`, the outer one observed; Azure deployment path used; end point `my-resource.openai.azure.com:8443`, destination `my-resource.openai.azure.com` |
| async `create` | the HTTP send, then the completion (OkHttp dispatcher thread) with the endpoint and request model, each in an async child trace linked by async id |
| SSE `error` event mid-stream | `status=error` with the SDK's exception and `error.type`, when it is thrown; `chunks=2`; later `close()` is a no-op |

`javap` on openai-java-core 3.0.0, 3.7.1, 4.0.0 and 4.114.0 confirmed that `StreamResponseKt$map$1` has
`final kotlin.jvm.functions.Function1 $transform` and `final StreamResponse $this_map`, and `stream()` reads them on
every call; both service
implementations have a private `clientOptions` field and the intercepted descriptors; every SDK method the plugin
calls resolves with the same descriptor.

## Known limitations

* Calling the **raw-response API** (`withRawResponse().create(...)`) directly is not traced.
* Completion events are recorded at the moment of completion. The stream/async duration is in
  `gen_ai.client.operation.duration`, not in the event's own elapsed time.
* A stream that the caller abandons before its end without closing the `StreamResponse` is not recorded at all, and
  neither is its call (closing only the `java.util.stream.Stream` returned by `stream()` does not count). An exception
  of the caller's own code that consumes the stream does not fail the call: the stream is `closed` when the caller
  closes it.
* `gen_ai.response.time_to_first_chunk` is taken when the caller's stream pipeline receives the first chunk, so it
  includes any delay before the caller starts consuming.
* The okhttp plugin records its own child event as `OK_HTTP_CLIENT_INTERNAL`: the call enters the client destination
  scope, so the server map does not draw the destination twice. The okhttp plugin still propagates Pinpoint headers to
  the external host, which sends trace headers to a third party.
* **Completion events are not recorded yet.** `AsyncContext` has no way yet to record a single event under the request
  from plugin code, so a stream or an asynchronous call is recorded on its request event alone: without
  `gen_ai.provider.name`, `gen_ai.status`, the usage, the response, `gen_ai.client.operation.duration` or the time to
  first chunk, and a failure at the end of the call is not recorded. The plugin ITs of streams and asynchronous calls
  are disabled until it is implemented.
* The server map, and the web's filtered map and link filter, count each call on its request event (`OPENAI`), not on
  the event that completes it. A stream or an asynchronous call therefore has the elapsed time of its request event
  (until the response headers, or until the future is returned) rather than of the call, and a failure at the end of
  the call is not an error. A call without a destination is not drawn in the server map, and is drawn as `Unknown` in
  the filtered map.
* Not covered yet: Responses API, Embeddings, async streaming (`AsyncStreamResponse`), opt-in content capture.
* `stream_options.include_usage` is not injected into requests. Without it, streamed token usage is unknown.
