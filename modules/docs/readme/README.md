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

```scala mdoc:passthrough
println(s"""```scala""")
println(s"""libraryDependencies += "${zio.elasticsearch.BuildInfo.organization}" %% "${zio.elasticsearch.BuildInfo.name}" % "${"[^+]*".r.findFirstIn(zio.elasticsearch.BuildInfo.version).getOrElse("x.y.z")}"""")
println(s"""```""")
```

ZIO Elasticsearch uses [sttp](https://sttp.softwaremill.com) as its HTTP client, and [ZIO Schema](https://zio.dev/zio-schema/) and [ZIO Prelude](https://zio.dev/zio-prelude/) for its types.

The following versions are supported:
- Scala: 2.12, 2.13 and 3
- ZIO: 2
- Elasticsearch: 7, 8 and 9 (kNN search requires 8.4+)
- JVM 17+

## Usage

To execute an Elasticsearch request, use the `Elasticsearch` layer, which offers an `execute` method accepting an `ElasticRequest`. To build the `Elasticsearch` layer, provide the following layers:

- `ElasticExecutor`: `ElasticExecutor.local` connects to `localhost:9200`. `ElasticExecutor.live` also needs an `ElasticConfig`.
- `SttpClient`: use `HttpClientZioBackend.layer()` from sttp.

```scala mdoc:compile-only
import sttp.client4.httpclient.zio.HttpClientZioBackend
import zio.elasticsearch._
import zio.elasticsearch.request.CreationOutcome
import zio._

object ZIOElasticsearchExample extends ZIOAppDefault {
  val indexName = IndexName("index")
  val result: RIO[Elasticsearch, CreationOutcome] = 
    Elasticsearch.execute(ElasticRequest.createIndex(indexName))

  override def run =
    result.provide(
      ElasticExecutor.local,
      Elasticsearch.layer,
      HttpClientZioBackend.layer()
    )
}
```


### Type-safety with ZIO Prelude's Newtype

The library uses ZIO Prelude's Newtype for `IndexName`, `DocumentId` and `Routing` to preserve type-safety.

```scala mdoc:compile-only
import zio.elasticsearch._

val indexName: IndexName   = IndexName("index")
val documentId: DocumentId = DocumentId("documentId")
```


### Usage of ZIO Schema and its accessors for type-safety

ZIO Elasticsearch uses ZIO Schema to make your requests type-safe. The example below creates a schema for a custom type `User`, and uses it to create accessors for type-safe requests. The rest of the examples use this `User` model.

```scala mdoc:silent
import zio._
import zio.elasticsearch._
import zio.elasticsearch.ElasticRequest.{SearchAndAggregateRequest, SearchRequest}
import zio.elasticsearch.aggregation.TermsAggregation
import zio.elasticsearch.query.BoolQuery
import zio.elasticsearch.result.{Item, SearchAndAggregateResult}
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

```scala mdoc:compile-only
val query: BoolQuery[User] =
  ElasticQuery
    .must(ElasticQuery.range(User.id).gte(7).lt(10))
    .should(ElasticQuery.startsWith(User.address / Address.street, "ZIO"))

val aggregation: TermsAggregation =
  ElasticAggregation
    .termsAggregation("termsAgg", User.address / Address.street)

val request: SearchAndAggregateRequest =
  ElasticRequest
    .search(IndexName("index"), query)
    .aggregate(aggregation)

val result: RIO[Elasticsearch, SearchAndAggregateResult] = Elasticsearch.execute(request)
```

### Fluent API

ZIO Elasticsearch requests and queries offer a fluent API, so you can provide optional parameters in chained method calls.
For example, to add routing and refresh parameters to a `deleteById` request:

```scala mdoc:compile-only
ElasticRequest.deleteById(IndexName("index"), DocumentId("documentId")).routing(Routing("routing")).refreshTrue
```

You can combine queries like this:

```scala mdoc:compile-only
ElasticQuery.must(ElasticQuery.range(User.age).gte(18).lt(100)).should(ElasticQuery.startsWith(User.name, "J"))
```

Fields can also be given as plain strings, though you lose the compile-time checks that accessors provide:

```scala mdoc:compile-only
ElasticQuery.must(ElasticQuery.range("age").gte(18).lt(100)).should(ElasticQuery.startsWith("name", "J"))
```

### Bulkable

ZIO Elasticsearch requests like `Create`, `CreateOrUpdate`, `CreateWithId` and `DeleteById` are bulkable.
You can combine them with the `bulk` API, which accepts any request that inherits the `Bulkable` trait.

You can give each operation its own target index, or set one index for the whole bulk request.
If you do both, an operation's own index takes precedence over the bulk request's index for that operation.

```scala mdoc:compile-only
val indexName: IndexName         = IndexName("users-index")
val specificIndexName: IndexName = IndexName("specific-users-index")

val john    = User(1, "John Doe", 34, Address("Main Street", 12))
val jane    = User(2, "Jane Doe", 31, Address("Main Street", 12))
val richard = User(3, "Richard Roe", 45, Address("Elm Street", 7))

ElasticRequest.bulk(
  ElasticRequest.create[User](index = indexName, doc = john),
  ElasticRequest.create[User](index = indexName, id = DocumentId("documentId2"), doc = jane),
  ElasticRequest.upsert[User](index = indexName, id = DocumentId("documentId3"), doc = richard),
  ElasticRequest.deleteById(index = indexName, id = DocumentId("documentId2"))
)

ElasticRequest.bulk(
  index = indexName,
  ElasticRequest.create[User](doc = john),
  ElasticRequest.upsert[User](id = DocumentId("documentId2"), doc = jane),
  ElasticRequest.deleteById(id = DocumentId("documentId3"))
)

ElasticRequest.bulk(
  index = indexName,
  ElasticRequest.create[User](doc = john),
  ElasticRequest.upsert[User](index = specificIndexName, id = DocumentId("documentId4"), doc = richard),
  ElasticRequest.deleteById(id = DocumentId("documentId5"))
)
```


### Streaming

ZIO Elasticsearch can run a search as a ZIO stream. `stream` emits an `Item` per hit, whose `raw` field holds the document as raw JSON, and `streamAs[A]` decodes each hit into your type. You can pass a `StreamConfig` to customize the stream; without one, `StreamConfig.Default` is used.

```scala mdoc:compile-only
val request: SearchRequest =
  ElasticRequest.search(IndexName("index"), ElasticQuery.range(User.id).gte(5))

val defaultStream: ZStream[Elasticsearch, Throwable, Item] =
  Elasticsearch.stream(request)

val scrollStream: ZStream[Elasticsearch, Throwable, Item]  =
  Elasticsearch.stream(request, StreamConfig.Scroll)

val searchAfterStream: ZStream[Elasticsearch, Throwable, User] =
  Elasticsearch.streamAs[User](request, StreamConfig.SearchAfter)
```

## Example

For a complete application built with ZIO Elasticsearch, see the [example](modules/example) module. Its README describes the app and how to run it.

## Contributing

For the general guidelines, see the ZIO Elasticsearch [contributor's guide](https://lambdaworks.github.io/zio-elasticsearch/about/about_contributing).

## Code of Conduct

See the [Code of Conduct](https://lambdaworks.github.io/zio-elasticsearch/about/about_code_of_conduct).

## License

ZIO Elasticsearch is licensed under the [Apache License 2.0](LICENSE).


[scala-version-badge]: https://img.shields.io/badge/scala-2.12%20%7C%202.13%20%7C%203-blue?logo=scala&color=red
