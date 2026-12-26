---
id: elastic_aggregation_composite
title: "Composite Aggregation"
description: "How to page through buckets of several sources with the Elasticsearch Composite aggregation in ZIO Elasticsearch."
---

The `Composite` aggregation is a multi-bucket aggregation that creates a bucket for each combination of the values of its sources. Unlike other multi-bucket aggregations, it can page through all of its buckets.

In order to use the `Composite` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.{CompositeAggregation, CompositeSource}
import zio.elasticsearch.ElasticAggregation.compositeAggregation
```

You can create a `CompositeAggregation` using the `compositeAggregation` method with one or more sources this way:
```scala
val aggregation: CompositeAggregation =
  compositeAggregation(
    name = "compositeAggregation",
    source = CompositeSource.terms(name = "name", field = "stringField.keyword"),
    sources = CompositeSource.histogram(name = "price", field = "intField", interval = 10)
  )
```

The sources can also be [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema). These are the supported sources:
```scala
import zio.elasticsearch.aggregation.CalendarInterval

// Document.stringField can be any field with a primitive value
CompositeSource.terms(name = "name", field = Document.stringField.keyword)

// Document.intField must be a number value
CompositeSource.histogram(name = "price", field = Document.intField, interval = 10)

// Document.dateField must be a date or a number value
CompositeSource.dateHistogram(name = "month", field = Document.dateField, interval = CalendarInterval.Month)

// Document.geoPointField must be a GeoPoint value
CompositeSource.geotileGrid(name = "tile", field = Document.geoPointField)
```

If you want to change the order of the values of a source, you can use the `order` method. Buckets are sorted by the first source, then by the second one, and so on:
```scala
import zio.elasticsearch.query.sort.SortOrder

CompositeSource.terms(name = "name", field = Document.stringField.keyword).order(SortOrder.Desc)
```

Documents without a value for a source are ignored by default. If you want to include them, with `null` as the value of the source, you can use the `missingBucket` method. The position of `null` can be set with the `missingOrder` method, which requires Elasticsearch 7.16 or later:
```scala
import zio.elasticsearch.query.sort.Missing

CompositeSource.terms(name = "name", field = Document.stringField.keyword).missingBucket.missingOrder(Missing.Last)
```

A `dateHistogram` source also supports the `format`, `offset` and `timeZone` methods. Dates in the keys are milliseconds since the epoch, unless the `format` is set:
```scala
import java.time.ZoneId

CompositeSource
  .dateHistogram(name = "month", field = Document.dateField, interval = CalendarInterval.Month)
  .format("yyyy-MM")
  .timeZone(ZoneId.of("Europe/Belgrade"))
```

A `geotileGrid` source also supports the `precision` method, which sets the zoom level, and the `bounds` method, which limits the tiles to a bounding box:
```scala
import zio.elasticsearch.data.GeoPoint

CompositeSource
  .geotileGrid(name = "tile", field = Document.geoPointField)
  .precision(8)
  .bounds(topLeft = GeoPoint(53, 4), bottomRight = GeoPoint(52, 5))
```

If you want to change the number of buckets returned with each page (`10` by default), you can use the `size` method:
```scala
val aggregationWithSize: CompositeAggregation = aggregation.size(100)
```

Each bucket of the result contains its `docCount` and its `key`, a map of source names and values. The result also contains the `afterKey`, which you can pass to the `after` method to get the next page:
```scala
val nextPage: RIO[Elasticsearch, Option[CompositeAggregationResult]] =
  for {
    first <- Elasticsearch
               .execute(ElasticRequest.aggregate(index = IndexName("index"), aggregation = aggregation))
               .asCompositeAggregation("compositeAggregation")
    next <- ZIO.foreach(first.flatMap(_.afterKey)) { afterKey =>
              Elasticsearch
                .execute(ElasticRequest.aggregate(index = IndexName("index"), aggregation = aggregation.after(afterKey)))
                .asCompositeAggregation("compositeAggregation")
            }
  } yield next.flatten
```

If you want to go through all of the buckets, you can use `Elasticsearch.streamAggregation`, which fetches the pages for you. It computes the buckets for the documents that match the given search request:
```scala
val buckets: ZStream[Elasticsearch, Throwable, CompositeAggregationBucketResult] =
  Elasticsearch.streamAggregation(
    request = ElasticRequest.search(IndexName("index"), ElasticQuery.matchAll),
    aggregation = aggregation.size(1000)
  )
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations =
  aggregation.withAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

If you want to add another sub-aggregation, you can use `withSubAgg` method:
```scala
val aggregationWithSubAgg: CompositeAggregation =
  aggregation.withSubAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

A `BucketSort` sub-aggregation works on each page separately, not on all of the buckets. For example, if its `size` is `1`, `Elasticsearch.streamAggregation` returns one bucket per page, not one overall.

A `Composite` aggregation can itself be a sub-aggregation only of a `Filter` or a `Nested` aggregation. Using it directly under another multi-bucket aggregation is rejected at compile time, while Elasticsearch rejects it under other single-bucket aggregations. The `Filter` or `Nested` parent cannot be inside of a multi-bucket aggregation either (e.g. `Terms` -> `Filter` -> `Composite`), which compiles, but Elasticsearch rejects it.

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: CompositeAggregation = aggregation.meta("color", "blue")
```

You can find more information about `Composite` aggregation [here](https://www.elastic.co/docs/reference/aggregations/search-aggregations-bucket-composite-aggregation).
