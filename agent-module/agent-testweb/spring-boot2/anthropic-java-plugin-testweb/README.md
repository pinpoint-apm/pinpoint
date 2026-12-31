# anthropic-java-plugin-testweb

Calls the Anthropic Java SDK (`com.anthropic:anthropic-java` 3.15.0 with its OkHttp client) once per request, for each
call pattern the anthropic-java plugin traces.

The app starts a local mock of the Messages API (JSON and SSE responses) and, by default, routes both clients to it
through an HTTP proxy. No API key is needed and no request leaves the machine, while the base URL hosts
(`api.anthropic.com`, `llm-gateway.example.com`) still appear as the ANTHROPIC destinations in Pinpoint.

`spring-boot:start` attaches the agent built in `agent-module/agent/target`, so build the agent first.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/anthropic-java-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/anthropic-java-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/anthropic-java-plugin-testweb spring-boot:stop
```

## Endpoints

| Path | Call | Expected in Pinpoint |
|---|---|---|
| `/messages/create` | `create` with 3 tools and extended thinking | ANTHROPIC event with model, params, stop reason, `tool_use` count and tokens (cache included) |
| `/messages/create-error` | `create`, HTTP 429 | ANTHROPIC event with `RateLimitException` |
| `/messages/create-async` | async `create` | ANTHROPIC event; the result in an async child trace |
| `/messages/stream` | `createStreaming`, never closed | ANTHROPIC_INTERNAL `status=completed` on `message_stop` |
| `/messages/stream-tool-use` | `createStreaming` with a `tool_use` block, try-with-resources | ANTHROPIC_INTERNAL `status=completed`, `tool_use=1` |
| `/messages/stream-early-close` | stops after 2 events | ANTHROPIC_INTERNAL `status=closed`, `events=2` |
| `/messages/stream-gateway` | gateway base URL, `responseValidation=true` | destination `llm-gateway.example.com` |
| `/messages/stream-error-event` | SSE `error` event after 2 events | ANTHROPIC_INTERNAL `status=error` with the exception, `events=2` |

The SDK sends its requests through OkHttp. Under each ANTHROPIC event the okhttp plugin records them as
OK_HTTP_CLIENT_INTERNAL: they stay in the call tree, and the server map draws no extra UNKNOWN node for the endpoint.
The okhttp plugin still sends Pinpoint headers to the endpoint; add `-Dprofiler.okhttp.enable=false` to
`pinpoint.agent.jvmargument` in the pom to leave them out, e.g. against the real API.

## Real endpoints

Turn the mock off and set the base URLs and key, for example:
```
$ TESTWEB_ANTHROPIC_MOCK=false TESTWEB_ANTHROPIC_BASE_URL=https://api.anthropic.com ANTHROPIC_API_KEY=<key> \
    ./mvnw -pl agent-module/agent-testweb/spring-boot2/anthropic-java-plugin-testweb spring-boot:start
```
`TESTWEB_ANTHROPIC_GATEWAY_BASE_URL` sets the gateway client. The error and stream variant endpoints rely on model
names that only the mock knows, and the model names of the other endpoints may need updating for a real account.

The properties use a `testweb.anthropic` prefix, not `anthropic`: Spring would otherwise bind the SDK's own
`ANTHROPIC_BASE_URL` environment variable, often set for Claude Code or a proxy, to the mocked client's base URL.
