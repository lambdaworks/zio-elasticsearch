---
id: elastic_query_distance_feature
title: "Distance Feature Query"
description: "How to boost documents that are closer to a date or a location with the Elasticsearch Distance Feature query in ZIO Elasticsearch."
---

The `DistanceFeature` query boosts the relevance score of documents that are closer to a given `origin`, which is a date or a geo point. The field must be mapped as `date`, `date_nanos` or `geo_point`, and documents without a value of the field are not matched. To boost documents without filtering out the others, use the query inside of `should` of a [`Bool`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_bool) query.

In order to use the `DistanceFeature` query import the following:
```scala
import zio.elasticsearch.query.DistanceFeatureQuery
import zio.elasticsearch.ElasticQuery._
```

The `pivot` is the distance from the `origin` at which documents receive half of the `boost` as their score. For dates it is a `Duration`, which must be at least one millisecond long for a `date` field. You can create a `DistanceFeature` query on a date field using the `distanceFeature` method this way:
```scala
import zio._

import java.time.LocalDate

val query: DistanceFeatureQuery[Any] =
  distanceFeature(field = "publishedAt", origin = LocalDate.of(2024, 10, 10), pivot = 7.days)
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `DistanceFeature` query using the `distanceFeature` method this way:
```scala
val query: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.publishedAt, origin = LocalDate.of(2024, 10, 10), pivot = 7.days)
```

Elasticsearch rounds an `origin` without a time, such as a `LocalDate`, up to the end of that day. Use a date with a time (e.g. `Instant` or `LocalDateTime`) to measure the distance from an exact moment.

Such an `origin` is sent in the ISO 8601 format, with nine fraction digits if it has a time (e.g. `2024-10-10T10:15:30.000000000Z`), and it has to fit the `format` of the field. If the field is mapped with a different `format` (e.g. `yyyy-MM-dd HH:mm:ss`), use a `String` origin instead.

The `origin` can also be a `String`, formatted as the `format` of the field defines, which also allows [date math](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/common-options.html#date-math) expressions. Elasticsearch rounds the missing parts of such an `origin` up as well, so write the milliseconds (e.g. `2024-10-10T10:15:30.000`) if you need an exact moment:
```scala
val query: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.publishedAt, origin = "now", pivot = 7.days)
```

For geo points, the `pivot` is a `Distance`:
```scala
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.query.Distance
import zio.elasticsearch.query.DistanceUnit.Kilometers

val query: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.location, origin = GeoPoint(20.0, 21.1), pivot = Distance(200, Kilometers))
```

You can also specify the `origin` as a geo-hash:
```scala
import zio.elasticsearch.query.GeoHash

val query: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.location, origin = GeoHash("drm3btev3e86"), pivot = Distance(200, Kilometers))
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.publishedAt, origin = "now", pivot = 7.days).boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: DistanceFeatureQuery[Document] =
  distanceFeature(field = Document.publishedAt, origin = "now", pivot = 7.days).name("name")
```

You can find more information about `DistanceFeature` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-distance-feature-query.html).
