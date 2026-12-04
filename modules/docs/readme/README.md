<!-- This file is generated from modules/docs/readme/README.md by running `sbt docs/generateReadme`. Edit the template, not README.md. -->

![scala-version][scala-version-badge]
[![CI](https://github.com/lambdaworks/zio-elasticsearch/actions/workflows/ci.yml/badge.svg)](https://github.com/lambdaworks/zio-elasticsearch/actions/workflows/ci.yml)
[![Release Version](https://img.shields.io/maven-central/v/io.lambdaworks/zio-elasticsearch_2.13.svg?label=Release)](https://central.sonatype.com/artifact/io.lambdaworks/zio-elasticsearch_2.13)
[![Snapshot Version](https://img.shields.io/maven-metadata/v?label=Snapshot&metadataUrl=https%3A%2F%2Fcentral.sonatype.com%2Frepository%2Fmaven-snapshots%2Fio%2Flambdaworks%2Fzio-elasticsearch_2.13%2Fmaven-metadata.xml)](https://central.sonatype.com/repository/maven-snapshots/io/lambdaworks/zio-elasticsearch_2.13/)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)

# ZIO Elasticsearch

## Overview

ZIO Elasticsearch is a type-safe and streaming-friendly ZIO native Elasticsearch client.

The library depends on sttp as an HTTP client for executing requests, and other ZIO libraries such as ZIO Schema and ZIO Prelude.

The following versions are supported:
- Scala: 2.12, 2.13 and 3
- ZIO: 2
- Elasticsearch: 7, 8 and 9 (kNN search requires 8.4+)
- JVM 17+

## Installation

To use ZIO Elasticsearch in your project, add the following line to your `build.sbt` file:

```scala mdoc:passthrough
println(s"""```scala""")
println(s"""libraryDependencies += "${zio.elasticsearch.BuildInfo.organization}" %% "${zio.elasticsearch.BuildInfo.name}" % "${"[^+]*".r.findFirstIn(zio.elasticsearch.BuildInfo.version).getOrElse("x.y.z")}"""")
println(s"""```""")
```

## Usage

In order to execute an Elasticsearch request we can rely on the `Elasticsearch` layer which offers an `execute` method accepting an `ElasticRequest`. In order to build the `Elasticsearch` layer we need to provide the following layers:

- `ElasticExecutor`: if you provide `ElasticExecutor.local`, it will run on `localhost:9200`. Otherwise, if you want to use `ElasticExecutor.live`, you must also provide `ElasticConfig`.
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

The library uses ZIO Prelude's Newtype for `IndexName`, `DocumentId` and `Routing` in order to preserve type-safety.

```scala mdoc:compile-only
import zio.elasticsearch._

val indexName: IndexName   = IndexName("index")
val documentId: DocumentId = DocumentId("documentId")
```


### Usage of ZIO Schema and its accessors for type-safety

To provide type-safety in your Elasticsearch requests, ZIO Elasticsearch uses ZIO Schema. Here is an example of creating a schema for the custom type `User` and using an implicit schema to create accessors that result in type-safe requests. The rest of the examples use this `User` model.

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

ZIO Elastic requests and queries offer a fluent API, allowing us to provide optional parameters in chained method calls for each request or query.
For example, if we wanted to add routing and refresh parameters to a `deleteById` request:

```scala mdoc:compile-only
ElasticRequest.deleteById(IndexName("index"), DocumentId("documentId")).routing(Routing("routing")).refreshTrue
```

Complex queries can be created in the following manner:

```scala mdoc:compile-only
ElasticQuery.must(ElasticQuery.range(User.age).gte(18).lt(100)).should(ElasticQuery.startsWith(User.name, "J"))
```

Fields can also be given as plain strings, though you lose the compile-time checks that accessors provide:

```scala mdoc:compile-only
ElasticQuery.must(ElasticQuery.range("age").gte(18).lt(100)).should(ElasticQuery.startsWith("name", "J"))
```

### Bulkable

ZIO Elastic requests like `Create`, `CreateOrUpdate`, `CreateWithId`, and `DeleteById` are bulkable requests.
For bulkable requests, you can use `bulk` API that accepts request types that inherit the `Bulkable` trait.

When performing bulk operations, you can specify the target index at the request level for each individual operation. 
However, you can also define a global index for the entire bulk request if all operations within that request target 
the same index. If a global index is specified for the bulk request, but an individual operation 
within that same bulk request also explicitly defines its own index, the individual operation's index will take precedence for 
that specific request.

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

ZIO Elasticsearch is a streaming-friendly library, and it provides specific APIs for creating ZIO streams. When using the stream API, the result will be an `Item`, which is a case class that contains only one field, `raw`, that represents your response as raw JSON. Additionally, it is important to note that you can use `StreamConfig` to customize your settings when creating a stream. If you don't use `StreamConfig`, the default settings (`StreamConfig.Default`) will be used.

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

For a full-fledged example using this library, you can check out the [example](modules/example) module, which contains an application with both a description and instructions on how to run it.

## Documentation

Learn more on the [ZIO Elasticsearch homepage](https://lambdaworks.github.io/zio-elasticsearch)!

## Contributing

For the general guidelines, see ZIO Elasticsearch [contributor's guide](https://lambdaworks.github.io/zio-elasticsearch/about/about_contributing).

## Code of Conduct

See the [Code of Conduct](https://lambdaworks.github.io/zio-elasticsearch/about/about_code_of_conduct).

## License
[License](LICENSE)


[scala-version-badge]: https://img.shields.io/badge/scala-2.12%20%7C%202.13%20%7C%203-blue?logo=scala&color=red
