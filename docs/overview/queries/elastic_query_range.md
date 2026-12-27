---
id: elastic_query_range
title: "Range Query"
description: "How to match numbers, dates or terms within a range with the Elasticsearch Range query in ZIO Elasticsearch."
---

A query that matches documents that contain terms within a provided range.

In order to use the `Range` query import the following:
```scala
import zio.elasticsearch.query.RangeQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Range` query using the `range` method in the following manner:
```scala
val query = range(field = "intField")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Range` query using the `range` method in the following manner:
```scala
val query = range(field = Document.intField)
```

If you want to change `boost`, you can use the `boost` method:
```scala
val queryWithBoost = range(field = Document.intField).boost(2.0)
```

If you want to change `format`, you can use the `format` method:
```scala
val queryWithFormat = range(field = Document.dateField).format("yyyy-MM-dd")
```

If you want to change `gt` (greater than), you can use the `gt` method:
```scala
val queryWithGt = range(field = Document.intField).gt(1)
```

If you want to change `gte` (greater than or equal to), you can use the `gte` method:
```scala
val queryWithGte = range(field = Document.intField).gte(1)
```

If you want to change `lt` (less than), you can use the `lt` method:
```scala
val queryWithLt = range(field = Document.intField).lt(100)
```

If you want to change `lte` (less than or equal to), you can use the `lte` method:
```scala
val queryWithLte = range(field = Document.intField).lte(100)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName =
  range(field = Document.dateField).gte(LocalDate.of(2020, 1, 1)).name("name")
```

If you want to change the `relation`, you can use the `relation` method. Elasticsearch uses it only for range fields (e.g. `date_range`):
```scala
import zio.elasticsearch.query.RangeRelation

val queryWithRelation =
  range(field = Document.dateField).gte(LocalDate.of(2020, 1, 1)).relation(RangeRelation.Within)
```

If you want to change the `time_zone`, you can use the `timeZone` method:
```scala
import java.time.ZoneId

val queryWithTimeZone =
  range(field = Document.dateField).gte(LocalDate.of(2020, 1, 1)).timeZone(ZoneId.of("+01:00"))
```

You can find more information about `Range` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-range-query.html).
