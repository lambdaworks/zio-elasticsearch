---
id: overview_elastic_executor
title: "Executing Requests"
description: "How to execute Elasticsearch requests with ZIO Elasticsearch, configure the executor, and handle results and errors as ZIO effects."
---

In order to get the functional effect of executing a specified Elasticsearch request, you should call the `execute` method defined in the `Elasticsearch`, which returns a `ZIO` that requires an `Elasticsearch`, fails with a `Throwable` and returns the relevant value `A` for that request.
The `Elasticsearch.layer` can be provided using the following import:

```scala
import zio.elasticsearch.Elasticsearch
```

However, `Elasticsearch.layer` requires a dependency on the `ElasticExecutor`.
To provide the dependency on `ElasticExecutor`, you must pass one of the `ZLayer`s from the following import:

```scala
import zio.elasticsearch.ElasticExecutor
```

For example, if you want to execute requests on an Elasticsearch server running on `localhost` and port `9200`, you can achieve that in two ways:
 - provide the `live` `ZLayer` to your effect, along with a `SttpBackend` and an `ElasticConfig` layer,
 - or provide `ElasticExecutor.local` layer along with a `SttpBackend`.

The recommended `SttpBackend` is `HttpClientZioBackend.layer()` from sttp.

As an opt-in alternative, `ElasticBackend.layer()` provides the same `HttpClientZioBackend`, configured so that the HTTP client runs its work on its selector thread instead of handing it off to another thread.
This saves one thread hop per request, which was about 3-4% faster in benchmarks over plain HTTP.
Because that thread does the I/O for all connections, CPU-heavy work such as TLS handshakes delays every in-flight request, so prefer `HttpClientZioBackend.layer()` for HTTPS clusters.

```scala
import sttp.client4.httpclient.zio.HttpClientZioBackend
import zio._
import zio.elasticsearch._

val result: RIO[Elasticsearch, Boolean] =
  Elasticsearch.execute(ElasticRequest.exists(IndexName("index"), DocumentId("documentId")))

// Executing Elasticsearch requests with provided ElasticConfig layer explicitly
result.provide(
  ZLayer.succeed(ElasticConfig("localhost", 9200)) >>> ElasticExecutor.live,
  Elasticsearch.layer,
  HttpClientZioBackend.layer()
)

// Executing Elasticsearch requests with local ElasticExecutor
result.provide(
  ElasticExecutor.local,
  Elasticsearch.layer,
  HttpClientZioBackend.layer()
)
```

`ElasticConfig` also configures how the executor connects to Elasticsearch:
 - `credentials` authenticates requests with a username and a password (`ElasticCredentials("username", "password")`), an API key (`ElasticCredentials.ApiKey(encoded)`, or `ElasticCredentials.ApiKey(id, apiKey)`), or a bearer token (`ElasticCredentials.BearerToken(token)`),
 - `pathPrefix` sends requests under a path, e.g. when Elasticsearch runs behind a reverse proxy at `https://host/es` (give the path unencoded, it is percent-encoded for you),
 - `requestTimeout` limits the response wait for each node attempt. If a connection timeout triggers failover, the next attempt gets its own timeout. It must be positive. Without it, the sttp backend's default read timeout of one minute applies, so set a longer timeout for long-running requests such as large delete by query, update by query or reindex requests, or `Duration.Infinity` to disable it.

```scala
import zio._
import zio.elasticsearch._
import zio.elasticsearch.executor.ElasticCredentials

val config: ElasticConfig =
  ElasticConfig(host = "host", port = 443, useSSL = true)
    .credentials(ElasticCredentials.ApiKey(id = "keyId", apiKey = "apiKey"))
    .pathPrefix("es")
    .requestTimeout(30.seconds)
```

Credentials are never written to the logs, and their `toString` masks the secret.

If your cluster has several nodes, you can list them with `ElasticConfig.nodes`:

```scala
import zio.elasticsearch.{ElasticConfig, ElasticNode}
import zio.elasticsearch.executor.ElasticCredentials

val clusterConfig: ElasticConfig =
  ElasticConfig
    .nodes(
      ElasticNode(host = "node1", port = 9200, useSSL = true),
      ElasticNode(host = "node2", port = 9200, useSSL = true),
      ElasticNode(host = "node3", port = 9200, useSSL = true)
    )
    .credentials(ElasticCredentials("username", "password"))
```

Requests are spread over the nodes in round-robin order, and the credentials, `pathPrefix` and `requestTimeout` apply to every node.
If a node cannot be connected to (the connection is refused or times out), the request is sent to the next node, until every node has been tried once.
For the next 30 seconds, that node is tried only if the other nodes cannot be connected to either, so requests do not keep waiting for an unreachable node. When every node is marked down, the executor tries the one with the earliest recovery deadline first.
If no node can be connected to, the request fails with the last connection error, and the earlier ones are attached as suppressed exceptions.
Only failures to connect are retried, because the request did not reach Elasticsearch, so a request is never executed twice.
A request that fails after the connection was made, for example because of a read timeout or a malformed response, is not sent to another node.

## Handling errors

Requests that Elasticsearch rejects fail with an `ElasticException`:
- `UnauthorizedException` for a `401 Unauthorized` response and `ForbiddenException` for a `403 Forbidden` response,
- `VersionConflictException` when an update by query, a delete by query or a reindex request fails because of version conflicts,
- `DecodingException` when the response cannot be decoded,
- `ElasticHttpException` for any other unexpected response.

`ElasticHttpException` holds the HTTP status code and the error that Elasticsearch returned in the response body, so you can react to specific errors without parsing the exception message:

```scala
import zio._
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.result.{ElasticHttpException, SearchResult}

val search: RIO[Elasticsearch, Option[SearchResult]] =
  Elasticsearch.execute(ElasticRequest.search(IndexName("index"), matchAll)).asSome.catchSome {
    case e: ElasticHttpException if e.`type`.contains("index_not_found_exception") => ZIO.none
  }
```

Besides the `status`, the error `type` and its `reason`, `ElasticHttpException` contains the `index` the error relates to, the `rootCause` and `causedBy` errors reported by Elasticsearch, and the response `body` for responses that do not contain an Elasticsearch error, for example when the request was answered by a proxy.

`UnauthorizedException` and `ForbiddenException` hold the same details in their `error` field, so that, for example, the `reason` of a `403 Forbidden` response tells which privilege is missing.
