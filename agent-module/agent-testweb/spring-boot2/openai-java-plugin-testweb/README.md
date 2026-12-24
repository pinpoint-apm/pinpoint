# openai-java-plugin-testweb

Calls the OpenAI Java SDK (`com.openai:openai-java` 4.114.0 with its OkHttp client) once per request, for each call
pattern the openai-java plugin traces.

The app starts a local mock of the Chat Completions API (JSON and SSE responses) and, by default, routes both
clients to it through an HTTP proxy. No API key is needed and no request leaves the machine, while the base URL hosts
(`api.openai.com`, `my-resource.openai.azure.com`) still appear as the OPENAI destinations in Pinpoint.

`spring-boot:start` attaches the agent built in `agent-module/agent/target`, so build the agent first.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/openai-java-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/openai-java-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/openai-java-plugin-testweb spring-boot:stop
```

## Endpoints

| Path | Call | Expected in Pinpoint |
|---|---|---|
| `/chat/create` | `create` with 3 tools | OPENAI event with model, params, finish reason, tool calls and tokens |
| `/chat/create-error` | `create`, HTTP 429 | OPENAI event with `RateLimitException` |
| `/chat/create-async` | async `create` | OPENAI event; the result in an async child trace |
| `/chat/stream-usage` | `createStreaming` with `include_usage`, never closed | OPENAI_INTERNAL `status=completed` with tokens |
| `/chat/stream` | `createStreaming` in try-with-resources | OPENAI_INTERNAL `status=completed` on `finish_reason` |
| `/chat/stream-early-close` | stops after 2 chunks | OPENAI_INTERNAL `status=closed`, `chunks=2` |
| `/chat/stream-azure` | Azure resource URL, `responseValidation=true` | destination `my-resource.openai.azure.com` |
| `/chat/stream-error-event` | SSE `error` event after 2 chunks | OPENAI_INTERNAL `status=error` with the exception, `chunks=2` |

The SDK sends its requests through OkHttp. Under each OPENAI event the okhttp plugin records them as
OK_HTTP_CLIENT_INTERNAL: they stay in the call tree, and the server map draws no extra UNKNOWN node for the endpoint.
The okhttp plugin still sends Pinpoint headers to the endpoint; add `-Dprofiler.okhttp.enable=false` to
`pinpoint.agent.jvmargument` in the pom to leave them out, e.g. against the real API.

## Real endpoints

Turn the mock off and set the base URLs and key, for example:
```
$ TESTWEB_OPENAI_MOCK=false TESTWEB_OPENAI_BASE_URL=https://api.openai.com/v1 OPENAI_API_KEY=<key> \
    ./mvnw -pl agent-module/agent-testweb/spring-boot2/openai-java-plugin-testweb spring-boot:start
```
`TESTWEB_OPENAI_AZURE_BASE_URL` sets the Azure client. The error endpoints rely on model names that only the mock knows.

The properties use a `testweb.openai` prefix, not `openai`: Spring would otherwise bind the SDK's own `OPENAI_BASE_URL`
environment variable, often set for a proxy or an OpenAI-compatible server, to the mocked client's base URL.
