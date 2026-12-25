---
id: elastic_aggregation
title: "Aggregations Overview"
sidebar_label: "Overview"
description: "How to build Elasticsearch aggregations in Scala with the ZIO Elasticsearch DSL, combine them, and read their results."
---

In order to execute Elasticsearch aggregation requests, you first must specify the type of the aggregation along with the corresponding parameters for that type.
Aggregations are described with the `ElasticAggregation` data type, which can be constructed from the DSL methods found under the following import:

```scala
import zio.elasticsearch.ElasticAggregation._
```

Aggregation DSL methods that require a field solely accept field types that are defined as Elasticsearch primitives (see the [supported types](zio_prelude_schema.md)).
You can pass field names simply as strings, or you can use the type-safe aggregation methods that make use of ZIO Schema's accessors.
An example with a `max` aggregation is shown below:

```scala
import zio.elasticsearch.ElasticAggregation._

final case class User(id: Int, name: String, age: Int)

object User {
  implicit val schema: Schema.CaseClass3[Int, String, Int, User] =
    DeriveSchema.gen[User]

  val (id, name, age) = schema.makeAccessors(FieldAccessorBuilder)
}

maxAggregation(name = "maxAggregation", field = "age")

// type-safe method
maxAggregation(name = "maxAggregation", field = User.age)
```

You can also represent a field from nested structures with type-safe aggregation methods, using the `/` operator on accessors:

```scala
import zio._
import zio.elasticsearch._
import zio.elasticsearch.ElasticAggregation._
import zio.schema.annotation.fieldName
import zio.schema.{DeriveSchema, Schema}

final case class Name(
  @fieldName("first_name")
  firstName: String,
  @fieldName("last_name")
  lastName: String
)

object Name {
  implicit val schema: Schema.CaseClass2[String, String, Name] = DeriveSchema.gen[Name]

  val (firstName, lastName) = schema.makeAccessors(FieldAccessorBuilder)
}

final case class User(id: String, name: Name, email: String, age: Int)

object User {
  implicit val schema: Schema.CaseClass4[String, Name, String, Int, User] = 
    DeriveSchema.gen[User]

  val (id, name, email, age) = schema.makeAccessors(FieldAccessorBuilder)
}

termsAggregation(name = "termsAggregation", field = "name.first_name")

// type-safe method
termsAggregation(name = "termsAggregation", field = User.name / Name.firstName)
```

Accessors also have a `suffix` method, in case you want to use one in aggregations:

```scala
ElasticAggregation.cardinalityAggregation(name = "cardinalityAggregation", field = "email.keyword")

// type-safe method
ElasticAggregation.cardinalityAggregation(name = "cardinalityAggregation", field = User.email.suffix("keyword"))
```

In case the suffix is `"keyword"` or `"raw"` you can use `keyword` and `raw` methods respectively.

Aggregations are divided into three groups:

- **metric** aggregations (e.g. `avg`, `max`, `stats`) compute metrics from field values,
- **bucket** aggregations group documents into buckets and accept sub-aggregations through `withSubAgg`. They are either multi-bucket (`terms`, `histogram`, `dateHistogram`, `range`, `dateRange`, `ipRange`, `filters`, `composite`) or single-bucket (`filter`, `missing`, `nested`, `reverse_nested`, `sampler`),
- **pipeline** aggregations work on the output of other aggregations. They are either sibling pipeline aggregations (`avgBucket`, `sumBucket`, `minBucket`, `maxBucket`, `statsBucket`), which work on the buckets of an aggregation on the same level, or parent pipeline aggregations (`bucketScript`, `bucketSelector`, `bucketSort`, `cumulativeSum`, `derivative`), which work on the buckets of their parent aggregation.

Metric, bucket and sibling pipeline aggregations can be combined on the same level with `withAgg`, which returns `MultipleAggregations`.
Aggregations on the same level, and sub-aggregations of the same aggregation, must have unique names.
Pipeline aggregations refer to the metrics they work on with a buckets path, in which `>` separates the names of the aggregations (e.g. `"salesPerMonth>sales"`), and `_count` refers to the document count of a bucket:

```scala
import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.aggregation.CalendarInterval

dateHistogramAggregation(name = "salesPerMonth", field = "date", interval = CalendarInterval.Month)
  .withSubAgg(sumAggregation(name = "sales", field = "price"))
  .withSubAgg(cumulativeSumAggregation(name = "cumulativeSales", bucketsPath = "sales"))
  .withAgg(avgBucketAggregation(name = "averageMonthlySales", bucketsPath = "salesPerMonth>sales"))
```

Parent pipeline aggregations work on the buckets of their parent aggregation, so they can only be added as sub-aggregations of a multi-bucket aggregation.
`cumulativeSum` and `derivative` work on consecutive buckets, so they can only be added as sub-aggregations of a `histogram` or `dateHistogram` aggregation.
Using them anywhere else, e.g. on the top level of a request or as a sub-aggregation of a single-bucket aggregation, is rejected at compile time:

```scala
import zio.elasticsearch.ElasticAggregation._

// compiles
termsAggregation(name = "termsAggregation", field = "name.first_name.keyword")
  .withSubAgg(maxAggregation(name = "maxAge", field = "age"))
  .withSubAgg(bucketSortAggregation(name = "bucketSort").size(5))

// does not compile
maxAggregation(name = "maxAge", field = "age").withAgg(bucketSortAggregation(name = "bucketSort"))
missingAggregation(name = "missingAggregation", field = "age").withSubAgg(bucketSortAggregation(name = "bucketSort"))
termsAggregation(name = "termsAggregation", field = "name.first_name.keyword").withSubAgg(cumulativeSumAggregation(name = "cumulativeSum", bucketsPath = "_count"))
```

A `composite` aggregation cannot be directly under another multi-bucket aggregation, which is also rejected at compile time. Elasticsearch accepts it at the top level of a request, and as a sub-aggregation of a `filter` or a `nested` aggregation, as long as that parent is not inside of a multi-bucket aggregation, which is not checked at compile time.

Every aggregation also supports the `meta` method, which adds custom metadata that Elasticsearch returns together with the aggregation result:

```scala
maxAggregation(name = "maxAggregation", field = "age").meta("color", "blue")
```

Now, after describing an aggregation, you can pass it to the `aggregate`/`search` method to obtain the `ElasticRequest` corresponding to that aggregation:

```scala
import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticQuery._

ElasticRequest.aggregate(index = IndexName("index"), aggregation = termsAggregation(name = "termsAggregation", field = "name.first_name.keyword"))
ElasticRequest.search(index = IndexName("index"), query = matchAll, aggregation = termsAggregation(name = "termsAggregation", field = "name.first_name.keyword"))

// type-safe methods
ElasticRequest.aggregate(index = IndexName("index"), aggregation = termsAggregation(name = "termsAggregation", field = User.name / Name.firstName.keyword))
ElasticRequest.search(index = IndexName("index"), query = matchAll, aggregation = termsAggregation(name = "termsAggregation", field = User.name / Name.firstName.keyword))

```

## Aggregation results

Executing an `aggregate` or `search` request with an aggregation gives access to the aggregation results by name, either on the effect or on the result itself. Each supported aggregation has a typed accessor (`asAvgAggregation`, `asFilterAggregation`, `asTermsAggregation`, ...), and `aggregationAs` works for any result type:

```scala
import zio.elasticsearch.result.{MaxAggregationResult, TermsAggregationResult}

val aggregation =
  termsAggregation(name = "termsAggregation", field = "name.first_name.keyword")
    .withSubAgg(maxAggregation(name = "maxAge", field = "age"))
    .meta("color", "blue")

val terms: RIO[Elasticsearch, Option[TermsAggregationResult]] =
  Elasticsearch
    .execute(ElasticRequest.aggregate(index = IndexName("index"), aggregation = aggregation))
    .asTermsAggregation("termsAggregation")
```

An accessor returns `None` if there is no aggregation with the given name, and fails with a `DecodingException` if the aggregation is of another type.

Results of multi-bucket aggregations (`terms`, `histogram`, `date_histogram`, `range`, `date_range`, `ip_range`, `filters`, `composite`) contain `buckets`, each with its `key` and `docCount`. The type of the key depends on the aggregation: a `String` for `terms`, `range`, `date_range` and `ip_range`, a `Double` for `histogram`, a `Long` (milliseconds since the epoch, together with the formatted `keyAsString`) for `date_histogram`, an `Option[String]` for `filters` (`None` for anonymous filters), and a `Map[String, Json]` of source names and values for `composite`. Results of single-bucket aggregations (`filter`, `missing`, `nested`, `reverse_nested`, `sampler`) contain their `docCount`. Buckets and single-bucket results give access to the results of their sub-aggregations with `subAggregationAs`:

```scala
val maxAges: RIO[Elasticsearch, Chunk[Option[MaxAggregationResult]]] =
  terms.flatMap { result =>
    ZIO.foreach(Chunk.fromIterable(result.toList.flatMap(_.buckets))) { bucket =>
      ZIO.fromEither(bucket.subAggregationAs[MaxAggregationResult]("maxAge"))
    }
  }
```

Elasticsearch returns the same result for several pipeline aggregations, so they share a result type: `avgBucket`, `sumBucket`, `cumulativeSum` and `bucketScript` return a `SimpleValueAggregationResult`, `minBucket` and `maxBucket` return a `BucketMetricValueAggregationResult` (with the `keys` of the matching buckets), `statsBucket` returns a `StatsAggregationResult` and `derivative` returns a `DerivativeAggregationResult`. Results of parent pipeline aggregations are in the buckets of their parent aggregation, so they are retrieved with `subAggregationAs`.

Every result also contains the `meta` that was set on its aggregation (an empty map if none was set).
