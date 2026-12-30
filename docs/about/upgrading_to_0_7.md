---
id: about_upgrading_to_0_7
title: "Upgrading to 0.7.0"
description: "How to upgrade ZIO Elasticsearch from 0.6.x to 0.7.0: behavior changes to check first, source changes with examples, and deprecations."
---

This guide covers what can affect your code when you upgrade from 0.6.x to 0.7.0.

Version 0.7.0 is not binary compatible with 0.6.x, so recompile your project and every library that depends on ZIO Elasticsearch. Most code compiles without changes, because no method of `ElasticRequest`, `ElasticQuery` or `ElasticAggregation` was removed. Start with the behavior changes, since the compiler does not report them.

## Behavior changes

### Missing indices are errors

`getById`, `deleteById` and `deleteByQuery` fail with an `ElasticHttpException` if the index does not exist. Before, it looked the same as a missing document. A missing document is still returned as `None` by `getById` and as `DeletionOutcome.NotFound` by `deleteById`, and `exists` still returns `false` in both cases.

If the index may not exist yet, handle the error:

```scala
// 0.6.x
Elasticsearch.execute(ElasticRequest.getById(index, id)).documentAs[User]

// 0.7.0
Elasticsearch.execute(ElasticRequest.getById(index, id)).documentAs[User].catchSome {
  case e: ElasticHttpException if e.`type`.contains("index_not_found_exception") => ZIO.none
}
```

### `streamAs` fails on a document it cannot decode

Before, the stream ended without an error at the first such document, and the remaining documents were lost. It now fails with a `DecodingException`. To skip these documents instead, decode them yourself:

```scala
// 0.6.x
Elasticsearch.streamAs[User](ElasticRequest.search(index, matchAll))

// 0.7.0
Elasticsearch.stream(ElasticRequest.search(index, matchAll)).map(_.documentAs[User]).collectRight
```

### `contains` and `startsWith` match `*` and `?` literally

If you passed wildcards to these queries, use `wildcard`:

```scala
// 0.6.x
contains(field = "name", value = "jo*n")

// 0.7.0
wildcard(field = "name", value = "*jo*n*")
```

If you escaped these characters by hand (e.g. `"50\\*"`), remove the escaping, since `\` is now matched literally too.

### `functionScore` and `termsSet` use the nested path

Inside a `nested` query, the path is now added to the fields of `functionScore`, and to the `minimumShouldMatchField` of `termsSet`, as in the other queries. If you added the path by hand, remove it, otherwise it is added twice and nothing matches:

```scala
// 0.6.x
nested(path = "address", query = functionScore(weightFunction(2.0)).query(matches(field = "address.city", value = "Novi Sad")))

// 0.7.0
nested(path = "address", query = functionScore(weightFunction(2.0)).query(matches(field = "city", value = "Novi Sad")))
```

This applies only to the field names that you pass to the methods. Scripts are sent as they are, so fields inside them (e.g. `doc['address.city']`) still need the full path.

### Script parameters keep their type

Booleans, collections, and `Byte`, `Short`, `Float` and `BigInt` values are sent as JSON booleans, arrays and numbers. Before, they were sent as strings. Remove conversions such as `Boolean.parseBoolean(params['flag'])` from your scripts.

An `Option` is sent as its value, or as `null` if it is empty. Before, it was sent as a string such as `"Some(1)"` or `"None"`, so replace comparisons with `'None'` by `null` checks.

### Outcomes are reported accurately

- `createIndex` returns `CreationOutcome.AlreadyExists` only if the index exists. Invalid mappings or settings fail with an `ElasticHttpException`. Before, they were reported as `AlreadyExists` too.
- `getById` finds a document that is stored without its `_source`, and `documentAs` fails with a `DecodingException`. Before, the result was `None`, as if the document did not exist.
- An update that changes nothing returns the new `UpdateOutcome.Noop` instead of `UpdateOutcome.Updated`. Add this case where you match on the result.

### Scroll streams are not sorted by score

A stream that uses the Scroll API, which is the default, now returns the documents in index order if the request has no sort. Before, the documents with the highest score came first. If you rely on that order (e.g. with `take`), sort by the score:

```scala
// 0.6.x
Elasticsearch.stream(ElasticRequest.search(index, matches("name", "John"))).take(10)

// 0.7.0
Elasticsearch.stream(ElasticRequest.search(index, matches("name", "John")).sort(sortBy("_score").order(Desc))).take(10)
```

### Streams use more options of the request

Source filtering and highlights now apply to streams, `withPageSize` also works with the Scroll API, and `searchAfter` sets the starting point of a stream that uses `StreamConfig.SearchAfter`, which requires a sort. The page size is still set only with `StreamConfig`, and `from`, `size`, `terminateAfter`, `timeout` and suggesters are not used by streams.

### Use `Double` values for `boosting` and `tieBreaker`

`negativeBoost` of `boosting` and `tieBreaker` of `disjunctionMax` are now `Double`. A `Float` still compiles, but `0.1f` is sent as `0.10000000149011612`:

```scala
// 0.6.x
boosting(negativeBoost = 0.1f, negativeQuery = matchAll, positiveQuery = matchAll)

// 0.7.0
boosting(negativeBoost = 0.1, negativeQuery = matchAll, positiveQuery = matchAll)
```

### Index names cannot contain `\` or `/`

`IndexName` and `IndexPattern` reject both characters, as Elasticsearch does.

## Source changes

### Requests

The `selectors` parameter of `search`, `aggregate`, `knnSearch` and `refresh` is now called `index`. This matters only if you use named arguments:

```scala
// 0.6.x
ElasticRequest.search(selectors = index, query = matchAll)

// 0.7.0
ElasticRequest.search(index = index, query = matchAll)
```

`deleteByQuery` returns a `DeleteByQueryResult` with the number of deleted documents instead of a `DeletionOutcome`. If documents changed in the meantime, it fails with a `VersionConflictException`, unless you set `conflicts(Proceed)`:

```scala
// 0.6.x
Elasticsearch.execute(ElasticRequest.deleteByQuery(index, matchAll)).map {
  case DeletionOutcome.Deleted  => "Deleted"
  case DeletionOutcome.NotFound => "The index does not exist"
}

// 0.7.0
Elasticsearch
  .execute(ElasticRequest.deleteByQuery(index, matchAll))
  .map(result => s"Deleted ${result.deleted} documents")
  .catchSome { case e: ElasticHttpException if e.status == 404 => ZIO.succeed("The index does not exist") }
```

The items of a bulk response have a single type, `BulkResponseItem`, instead of one per operation. Their `version` is a `Long`:

```scala
// 0.6.x
def created(response: BulkResponse): Chunk[String] =
  response.items.collect { case item: CreateBulkResponse => item.id }

// 0.7.0
def created(response: BulkResponse): Chunk[String] =
  response.items.filter(_.operation == BulkOperation.Create).map(_.id)
```

### Errors

`UnauthorizedException` is a class with the error returned by Elasticsearch, and is raised only for the status `401`. The status `403` has its own `ForbiddenException`:

```scala
// 0.6.x
def isAccessDenied(error: Throwable): Boolean =
  error match {
    case UnauthorizedException => true
    case _                     => false
  }

// 0.7.0
def isAccessDenied(error: Throwable): Boolean =
  error match {
    case _: UnauthorizedException | _: ForbiddenException => true
    case _                                                => false
  }
```

Other unexpected responses fail with an `ElasticHttpException`, which has the `status`, `type` and `reason` of the error. It extends `ElasticException`, so existing handlers still work, but the messages are different. Use these fields instead of parsing the message. You can find more information [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_executor).

### Configuration

`ElasticConfig` can have several nodes. `ElasticConfig(host, port)` and its variants work as before, but `copy` and pattern matching use `nodes`:

```scala
// 0.6.x
def withHost(config: ElasticConfig): ElasticConfig =
  config.copy(host = "elasticsearch", port = 9200)

// 0.7.0
def withHost(config: ElasticConfig): ElasticConfig =
  config.copy(nodes = NonEmptyChunk(config.nodes.head.copy(host = "elasticsearch", port = 9200)))
```

Copy the existing node, as in the example. A new `ElasticNode` has `useSSL` set to `false`, so the credentials would be sent over plain HTTP.

`ElasticCredentials` can also be an API key or a bearer token. `ElasticCredentials(username, password)` works as before, but the username and the password are available only on `ElasticCredentials.Basic`:

```scala
// 0.6.x
def username(credentials: ElasticCredentials): Option[String] =
  Some(credentials.username)

// 0.7.0
def username(credentials: ElasticCredentials): Option[String] =
  credentials match {
    case ElasticCredentials.Basic(username, _) => Some(username)
    case _                                     => None
  }
```

`StreamConfig` has a new `slices` field, so patterns need one more value. The parameters of `keepAliveFor` and `withPageSize` are now called `value`.

### Search results

`Item` has the metadata of the document, such as its `id`, `index` and `score`. If you create items yourself (e.g. in tests), `index` and `id` are required:

```scala
// 0.6.x
Item(raw = Json.Obj())

// 0.7.0
Item(raw = Json.Obj(), index = "users", id = DocumentId("1"))
```

Two items with the same content but different metadata are no longer equal. On Scala 2, `Item.tupled`, `Item.curried` and passing `Item` as a function no longer compile.

`documentAs` of an `Item` returns a `DecodingException` instead of a `DecodeError`:

```scala
// 0.6.x
def decode(item: Item): Either[DecodeError, User] = item.documentAs[User]

// 0.7.0
def decode(item: Item): Either[DecodingException, User] = item.documentAs[User]
```

### Aggregations

Aggregation results have new fields, such as `meta`. Read the fields by name instead of matching on all of them, so that your code does not depend on their number:

```scala
// 0.6.x
def highest(result: MaxAggregationResult): Option[Double] =
  result match {
    case MaxAggregationResult(value) => value
  }

// 0.7.0
def highest(result: MaxAggregationResult): Option[Double] = result.value
```

The buckets of `terms`, `range` and `ip_range` aggregations (e.g. `TermsAggregationBucketResult`) and `StdDeviationBoundsResult` no longer extend `AggregationResult`.

`aggregationAs` and `subAggregationAs` check the type of the result, so generic code needs a `ClassTag`:

```scala
// 0.6.x
def find[A <: AggregationResult](result: AggregateResult): Task[Option[A]] =
  result.aggregationAs[A]("name")

// 0.7.0
def find[A <: AggregationResult: ClassTag](result: AggregateResult): Task[Option[A]] =
  result.aggregationAs[A]("name")
```

Aggregations that Elasticsearch accepts only inside another one, such as `bucketSelectorAggregation` and `bucketSortAggregation`, no longer compile at the top level. The type of an aggregation that can be used there is `ElasticAggregation`:

```scala
// 0.6.x
def request(aggregation: SingleElasticAggregation): ElasticRequest.AggregateRequest =
  ElasticRequest.aggregate(index, aggregation)

// 0.7.0
def request(aggregation: ElasticAggregation): ElasticRequest.AggregateRequest =
  ElasticRequest.aggregate(index, aggregation)
```

The type accepted by `withSubAgg` changed as well. Use `MultiBucketSubAggregation` for the sub-aggregations of `terms`, `range` and `ip_range`, and `ElasticAggregation` for those of `filter` and `sampler`:

```scala
// 0.6.x
def withSub(aggregation: SingleElasticAggregation): TermsAggregation =
  termsAggregation("names", "name").withSubAgg(aggregation)

// 0.7.0
def withSub(aggregation: MultiBucketSubAggregation): TermsAggregation =
  termsAggregation("names", "name").withSubAgg(aggregation)
```

The bounds of a `RangeBound` are `BigDecimal` values. The `from` and `to` methods accept any number, so this affects only code that passes an `Option[Double]`, or that reads `from` and `to` or matches on them:

```scala
// 0.6.x
def atLeast(minimum: Option[Double]): RangeBound = RangeBound(from = minimum)

// 0.7.0
def atLeast(minimum: Option[Double]): RangeBound = RangeBound(from = minimum.map(BigDecimal(_)))
```

### Queries

Use `FunctionScoreScoreMode.Sum` for the `scoreMode` of `functionScore`. `FunctionScoreBoostMode.Sum` had the wrong type, and is now accepted only by `boostMode`:

```scala
// 0.6.x
functionScore(weightFunction(2.0)).scoreMode(FunctionScoreBoostMode.Sum)

// 0.7.0
functionScore(weightFunction(2.0)).scoreMode(FunctionScoreScoreMode.Sum)
```

The parameters of `maxGaps`, `prefixLength` and `filter` of the interval rules, and of `boost` of `multiMatch`, are now called `value`. This matters only if you use named arguments.

## Deprecations

These still work in 0.7.0, but the compiler reports a warning:

| Deprecated | Use instead |
|---|---|
| `geoBoundingBoxQuery` | `geoBoundingBox` |
| `geoPolygon` | `geoShape` with a `GeoShape.Polygon` |
| `host`, `port` and `useSSL` of `ElasticConfig` | `nodes` |
| `FunctionScoreScoreMode.None` | Another score mode, since Elasticsearch rejects `none` |
| `Java` as a script language | `Painless`, since Elasticsearch does not support `java` |
