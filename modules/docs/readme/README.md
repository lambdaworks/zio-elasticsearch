<!-- This file is generated from modules/docs/readme/README.md by running `sbt docs/generateReadme`. Edit the template, not README.md. -->

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="website/static/img/logo-dark.svg">
  <img alt="LambdaWorks" src="website/static/img/logo.svg" width="90">
</picture>

# ZIO Elasticsearch

![scala-version][scala-version-badge]
[![CI](https://github.com/lambdaworks/zio-elasticsearch/actions/workflows/ci.yml/badge.svg)](https://github.com/lambdaworks/zio-elasticsearch/actions/workflows/ci.yml)
[![Release Version](https://img.shields.io/maven-central/v/io.lambdaworks/zio-elasticsearch_2.13.svg?label=Release)](https://central.sonatype.com/artifact/io.lambdaworks/zio-elasticsearch_2.13)
[![Snapshot Version](https://img.shields.io/maven-metadata/v?label=Snapshot&metadataUrl=https%3A%2F%2Fcentral.sonatype.com%2Frepository%2Fmaven-snapshots%2Fio%2Flambdaworks%2Fzio-elasticsearch_2.13%2Fmaven-metadata.xml)](https://central.sonatype.com/repository/maven-snapshots/io/lambdaworks/zio-elasticsearch_2.13/)
[![API docs](https://javadoc.io/badge2/io.lambdaworks/zio-elasticsearch_3/javadoc.svg)](https://javadoc.io/doc/io.lambdaworks/zio-elasticsearch_3)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)

**A type-safe, streaming, ZIO-native Elasticsearch client for Scala.** You write queries against your own case classes, and the compiler catches misspelled fields and values of the wrong type before Elasticsearch ever sees them.

[Documentation](https://lambdaworks.github.io/zio-elasticsearch/) · [API reference](https://javadoc.io/doc/io.lambdaworks/zio-elasticsearch_3) · [Example app](modules/example)

```scala mdoc:invisible
import zio._
import zio.elasticsearch._
import zio.schema.{DeriveSchema, Schema}
```

```scala mdoc:compile-only
final case class User(name: String, age: Int)

object User {
  implicit val schema: Schema.CaseClass2[String, Int, User] = DeriveSchema.gen[User]
  val (name, age) = schema.makeAccessors(FieldAccessorBuilder)
}

// User.age is a Field[User, Int]: `.gte("18")` or a misspelled field doesn't compile
val adults: RIO[Elasticsearch, Chunk[User]] =
  Elasticsearch
    .execute(ElasticRequest.search(IndexName("users"), ElasticQuery.range(User.age).gte(18)))
    .documentAs[User]
```

## Features

- **Compile-time-checked field paths:** [accessors derived from your case classes' ZIO Schema](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema/), including nested fields.
- **Typed results:** [decode search hits](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_search/) into your case classes with `documentAs[A]`.
- **Query DSL:** [30+ queries](https://lambdaworks.github.io/zio-elasticsearch/overview/elastic_query/), from `bool`, `match` and `range` to geo, nested and parent-child queries.
- **Streaming:** [scroll, `search_after` and point in time](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_streaming/) as a `ZStream`.
- **Bulk requests:** [create, upsert and delete](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_bulk/) many documents in one request.
- **Aggregations:** [metric, bucket and pipeline aggregations](https://lambdaworks.github.io/zio-elasticsearch/overview/elastic_aggregation/) with typed results.
- **kNN / vector search:** [approximate nearest-neighbor search](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_knn/) on Elasticsearch 8.4+.
- **Highlights:** [highlighted fragments](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_highlight/) for search hits.
- **Field collapsing:** [one top hit per field value](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_search/), with inner hits for the rest of each group.
- **Multi-node executor:** [round-robin over several nodes with failover](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_executor/).
- **Elasticsearch 7, 8 and 9** and **Scala 2.12, 2.13 and 3**: see [supported versions](https://lambdaworks.github.io/zio-elasticsearch/overview/).

## Why ZIO Elasticsearch?

There are several good ways to use Elasticsearch from Scala. ZIO Elasticsearch is built for ZIO applications:

- **ZIO-native:** requests are `ZIO` effects with errors in the error channel, searches can be consumed as a `ZStream`, and the client is a `ZLayer`. [elastic4s](https://github.com/Philippus/elastic4s) supports several effect types, ZIO among them, through modules. The [official Java client](https://github.com/elastic/elasticsearch-java) is built around Java builders and `CompletableFuture`.
- **Schema-driven typing:** field names and value types come from your case classes, so a misspelled field or a value of the wrong type fails at compile time. elastic4s and the Java client take field names as strings.
- **No JSON typeclass boilerplate:** the same ZIO Schema encodes and decodes your documents. elastic4s needs `Indexable` and `HitReader` instances, usually backed by a JSON library such as Circe or Jackson, and the Java client maps documents with Jackson or JSON-B.

If your application doesn't use ZIO, elastic4s or the Java client may be a better fit.

## Installation

To use ZIO Elasticsearch in your project, add the following line to your `build.sbt` file:

```scala
libraryDependencies += "io.lambdaworks" %% "zio-elasticsearch" % "@VERSION@"
```

ZIO Elasticsearch uses [sttp](https://sttp.softwaremill.com) as its HTTP client, and [ZIO Schema](https://zio.dev/zio-schema/) and [ZIO Prelude](https://zio.dev/zio-prelude/) for its types.

The following versions are supported:
- Scala: 2.12, 2.13 and 3
- ZIO: 2
- Elasticsearch: 7, 8 and 9 (kNN search requires 8.4+)
- JVM 17+

## Quickstart

You can try ZIO Elasticsearch without setting up a project, using [Docker](https://www.docker.com) and [scala-cli](https://scala-cli.virtuslab.org).

Start a local single-node Elasticsearch with security disabled (for local development only). It also turns off the disk usage checks, so that new indices can still be used when Docker's disk is almost full:

```shell
docker run --rm -p 9200:9200 -e discovery.type=single-node -e xpack.security.enabled=false -e cluster.routing.allocation.disk.threshold_enabled=false -e ES_JAVA_OPTS="-Xms512m -Xmx512m" elasticsearch:9.5.7
```

Save this script as `Quickstart.scala`:

```scala mdoc:compile-only
//> using scala 3
//> using dep io.lambdaworks::zio-elasticsearch:@VERSION@

import sttp.client4.httpclient.zio.HttpClientZioBackend
import zio._
import zio.elasticsearch._
import zio.schema.{DeriveSchema, Schema}

final case class Address(street: String, number: Int)

object Address {
  implicit val schema: Schema.CaseClass2[String, Int, Address] =
    DeriveSchema.gen[Address]

  val (street, number) = schema.makeAccessors(FieldAccessorBuilder)
}

final case class User(id: Int, name: String, age: Int, address: Address)

object User {
  implicit val schema: Schema.CaseClass4[Int, String, Int, Address, User] =
    DeriveSchema.gen[User]

  val (id, name, age, address) = schema.makeAccessors(FieldAccessorBuilder)
}

object Quickstart extends ZIOAppDefault {
  val index: IndexName = IndexName("quickstart-users")

  val program: RIO[Elasticsearch, Unit] =
    for {
      _ <- Elasticsearch.execute(ElasticRequest.createIndex(index))
      _ <- Elasticsearch.execute(
             ElasticRequest.upsert[User](index, DocumentId("1"), User(1, "John Doe", 34, Address("Main Street", 12))).refreshTrue
           )
      users <- Elasticsearch
                 .execute(ElasticRequest.search(index, ElasticQuery.matches(User.name, "john")))
                 .documentAs[User]
      _ <- Console.printLine(s"Found: ${users.mkString(", ")}")
    } yield ()

  override def run =
    program.provide(ElasticExecutor.local, Elasticsearch.layer, HttpClientZioBackend.layer())
}
```

Run it with:

```shell
scala-cli run Quickstart.scala
```

It prints `Found: User(1,John Doe,34,Address(Main Street,12))`. The script also runs on Scala 2.13: change the first line to `//> using scala 2.13`.

## Usage

You run requests with the `Elasticsearch` service and its `execute` method, which accepts an `ElasticRequest`. The `Elasticsearch.layer` needs:

- an `ElasticExecutor`: `ElasticExecutor.live` with an `ElasticConfig` that points to your cluster (host, port, credentials, SSL, [several nodes](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_executor/)), or `ElasticExecutor.local` to connect to `localhost:9200` while developing;
- an sttp backend, such as `HttpClientZioBackend.layer()`.

### End-to-end example

Define your document type, its ZIO Schema and its accessors. The rest of the examples use this `User` model.

```scala mdoc:silent
import sttp.client4.httpclient.zio.HttpClientZioBackend
import zio._
import zio.elasticsearch._
import zio.elasticsearch.ElasticRequest.SearchRequest
import zio.elasticsearch.query.BoolQuery
import zio.elasticsearch.result.{AggregationResult, Item, TermsAggregationResult}
import zio.schema.{DeriveSchema, Schema}
import zio.stream.ZStream

final case class Address(street: String, number: Int)

object Address {
  implicit val schema: Schema.CaseClass2[String, Int, Address] =
    DeriveSchema.gen[Address]

  val (street, number) = schema.makeAccessors(FieldAccessorBuilder)
}

final case class User(id: Int, name: String, age: Int, address: Address)

object User {
  implicit val schema: Schema.CaseClass4[Int, String, Int, Address, User] =
    DeriveSchema.gen[User]

  val (id, name, age, address) = schema.makeAccessors(FieldAccessorBuilder)
}
```

Then create an index, add a few users with a bulk request, search for the adults and read the hits back as `User`s:

```scala mdoc:compile-only
object UsersApp extends ZIOAppDefault {
  val index: IndexName = IndexName("users")

  val program: RIO[Elasticsearch, Unit] =
    for {
      _ <- Elasticsearch.execute(ElasticRequest.createIndex(index))
      _ <- Elasticsearch.execute(
             ElasticRequest
               .bulk(
                 index,
                 ElasticRequest.upsert[User](DocumentId("1"), User(1, "John Doe", 34, Address("Main Street", 12))),
                 ElasticRequest.upsert[User](DocumentId("2"), User(2, "Jane Doe", 31, Address("Main Street", 12))),
                 ElasticRequest.upsert[User](DocumentId("3"), User(3, "Richard Roe", 17, Address("Elm Street", 7)))
               )
               .refreshTrue
           )
      adults <- Elasticsearch
                  .execute(ElasticRequest.search(index, ElasticQuery.range(User.age).gte(18)))
                  .documentAs[User]
      _ <- ZIO.foreachDiscard(adults)(user => Console.printLine(s"${user.name} (${user.age})"))
    } yield ()

  override def run =
    program.provide(
      ElasticExecutor.live,
      ZLayer.succeed(ElasticConfig(host = "localhost", port = 9200)),
      Elasticsearch.layer,
      HttpClientZioBackend.layer()
    )
}
```

`refreshTrue` makes the new documents searchable right away, so the search finds them. The example can be run again: `createIndex` returns `AlreadyExists` for an existing index, and `upsert` replaces the users.

### Type-safe queries

Accessors are typed fields: `User.age` is a `Field[User, Int]`, so a query on it only accepts `Int` values. Use `/` to reach nested fields, and `keyword` (or `suffix`) for multi-fields. Fields can also be plain strings, without the compile-time checks.

```scala mdoc:compile-only
val query: BoolQuery[User] =
  ElasticQuery
    .must(ElasticQuery.range(User.age).gte(18).lt(65))
    .should(ElasticQuery.startsWith(User.address / Address.street, "Main"))
    .filter(ElasticQuery.term(User.name.keyword, "John Doe"))

val untyped = ElasticQuery.range("age").gte(18)
```

`IndexName`, `DocumentId` and `Routing` are [ZIO Prelude newtypes](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema/), so you can't mix them up with each other or with plain strings.

### Fluent API

Requests and queries take optional parameters as chained method calls. For example, to add routing and refresh parameters to a `deleteById` request:

```scala mdoc:compile-only
ElasticRequest.deleteById(IndexName("users"), DocumentId("1")).routing(Routing("routing")).refreshTrue
```

See [Fluent API](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_fluent_api/) for more.

### Bulk requests

`create`, `upsert`, `update` and `deleteById` requests can be combined into one `bulk` request:

```scala mdoc:compile-only
ElasticRequest.bulk(
  IndexName("users"),
  ElasticRequest.upsert[User](DocumentId("1"), User(1, "John Doe", 35, Address("Main Street", 12))),
  ElasticRequest.deleteById(DocumentId("3"))
)
```

Each operation can also target its own index. See [Bulk](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_bulk/) for details.

### Streaming

`streamAs[A]` runs a search as a `ZStream` that fetches pages as you consume it, and decodes each hit into your type:

```scala mdoc:compile-only
val request: SearchRequest =
  ElasticRequest.search(IndexName("users"), ElasticQuery.range(User.age).gte(18))

val users: ZStream[Elasticsearch, Throwable, User] =
  Elasticsearch.streamAs[User](request)
```

`Elasticsearch.stream(request)` gives you the raw hits as `Item`s instead. Both take an optional `StreamConfig`: the default uses the scroll API, and `StreamConfig.SearchAfter` uses `search_after` with a point in time. See [Streaming](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_streaming/) for the options.

```scala mdoc:compile-only
val items: ZStream[Elasticsearch, Throwable, Item] =
  Elasticsearch.stream(ElasticRequest.search(IndexName("users"), ElasticQuery.matchAll), StreamConfig.SearchAfter)
```

### Aggregations

Run an aggregation with `aggregate` (or add one to a search with `.aggregate`), and read its result by name:

```scala mdoc:compile-only
val result =
  Elasticsearch.execute(
    ElasticRequest.aggregate(
      IndexName("users"),
      ElasticAggregation.termsAggregation("streets", User.address / Address.street.keyword)
    )
  )

val streets: RIO[Elasticsearch, Option[AggregationResult]] = result.aggregation("streets")

val typedStreets: RIO[Elasticsearch, Option[TermsAggregationResult]] = result.asTermsAggregation("streets")
```

See [Aggregations](https://lambdaworks.github.io/zio-elasticsearch/overview/elastic_aggregation/) for all supported aggregations.

### kNN search

Find the documents whose `dense_vector` field is closest to a query vector (Elasticsearch 8.4+). This assumes that the `users` index also maps an `embedding` field as a `dense_vector`, which `User` leaves out when it reads the hits:

```scala mdoc:compile-only
val similar: RIO[Elasticsearch, Chunk[User]] =
  Elasticsearch
    .execute(
      ElasticRequest.knnSearch(
        IndexName("users"),
        ElasticQuery.kNN("embedding", k = 5, numCandidates = 50, queryVector = Chunk(0.12, -0.4, 0.87))
      )
    )
    .documentAs[User]
```

See [kNN query](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_knn/) and [kNN search](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_knn_search/).

### Highlights

Ask for highlighted fragments of the matching fields, and read them from each hit:

```scala mdoc:compile-only
import zio.elasticsearch.ElasticHighlight.highlight

val fragments: RIO[Elasticsearch, Chunk[Option[Chunk[String]]]] =
  Elasticsearch
    .execute(
      ElasticRequest.search(IndexName("users"), ElasticQuery.matches(User.name, "john")).highlights(highlight(User.name))
    )
    .flatMap(_.items)
    .map(_.map(_.highlight(User.name)))
```

See [Highlights](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_highlight/).

## Resources

- [Example app](modules/example): a ZIO HTTP service that stores the GitHub repositories of an organization in Elasticsearch, and has an endpoint for each part of the library it shows. Its README describes how to run it and what each endpoint does, and a Postman collection has a request for each of them.
- [ZIO Elasticsearch on zio.dev](https://zio.dev/ecosystem/community/zio-elasticsearch/): the library's page in the ZIO community ecosystem.
- "Implementation of an Elasticsearch client in the ZIO ecosystem" (in Serbian), Dimitrije Bulaja, Proceedings of the Faculty of Technical Sciences, Novi Sad, 2026: a paper on the design of ZIO Elasticsearch and its type-safe queries, aggregations and streaming.

## Contributing

For the general guidelines, see the ZIO Elasticsearch [contributor's guide](https://lambdaworks.github.io/zio-elasticsearch/about/about_contributing).

## Code of Conduct

See the [Code of Conduct](https://lambdaworks.github.io/zio-elasticsearch/about/about_code_of_conduct).

## License

ZIO Elasticsearch is licensed under the [Apache License 2.0](LICENSE).


[scala-version-badge]: https://img.shields.io/badge/scala-2.12%20%7C%202.13%20%7C%203-blue?logo=scala&color=red
