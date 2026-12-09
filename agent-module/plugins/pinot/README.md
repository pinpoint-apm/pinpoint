## Apache Pinot
* Since: Pinpoint 4.1.0
* See: https://pinot.apache.org/
* Range: org.apache.pinot/pinot-java-client [1.0.0,]

### Pinpoint Configuration
pinpoint.config

#### Set enable options.
~~~
# Apache Pinot client
profiler.pinot.enable=true
~~~

### Trace
* The HTTP transport of the java client is traced, the JDBC client uses the same transport.
* A synchronous query records the response time. An asynchronous query records the time of the call only.
* The plugin requires Java 11 or later, like the Pinot client.

### Limitations
* An error of an asynchronous query is not recorded on the Pinot event, the method returns before the response arrives.
* The gRPC connection (`org.apache.pinot.client.grpc.GrpcConnection`) is not traced.
* The controller calls, e.g. the broker list of the JDBC client, are recorded by the HTTP client plugin.
