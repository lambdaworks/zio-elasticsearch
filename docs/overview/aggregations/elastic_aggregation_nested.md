---
id: elastic_aggregation_nested
title: "Nested Aggregation"
description: "Aggregate nested documents at a mapped path with ZIO Elasticsearch."
---

Map `subDocumentList` as `nested` in Elasticsearch. Use its typed sequence field or pass the mapped path as a string. Each nested document contributes to the bucket count.

Import the constructors and the aggregation type:

```scala
import zio.elasticsearch.ElasticAggregation.{nestedAggregation, reverseNestedAggregation, termsAggregation}
import zio.elasticsearch.aggregation.NestedAggregation
```

Create a bucket:

```scala
val items: NestedAggregation = nestedAggregation("items", Document.subDocumentList)
```

Use `withAgg` for sibling aggregations at the same level:

```scala
val siblings = items.withAgg(termsAggregation("tags", Document.stringField))
```

Use `withSubAgg` to count distinct parents alongside the nested document count:

```scala
val grouped = items.withSubAgg(reverseNestedAggregation("parents"))
```

Add metadata with `meta`:

```scala
val labeled = items.meta("scope", "children")
```
