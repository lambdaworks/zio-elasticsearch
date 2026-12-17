---
id: elastic_aggregation_nested
title: "Nested Aggregation"
description: "Aggregate nested documents at a mapped path with ZIO Elasticsearch."
---

The `Nested` aggregation is a single bucket aggregation that collects nested documents at a mapped path. Map `subDocumentList` as `nested` in Elasticsearch. Each nested document contributes to the bucket count.

In order to use the `Nested` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.NestedAggregation
import zio.elasticsearch.ElasticAggregation.{nestedAggregation, reverseNestedAggregation, termsAggregation}
```

You can create a `Nested` aggregation using the `nestedAggregation` method this way:
```scala
val byPath: NestedAggregation = nestedAggregation(name = "items", path = "subDocumentList")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Nested` aggregation using the `nestedAggregation` method this way:
```scala
val items: NestedAggregation = nestedAggregation(name = "items", path = Document.subDocumentList)
```

Use the full string path for fields in sub-aggregations, even when the nested path is type-safe. A field such as `SubDocument.intField` serializes as `intField` without the parent prefix, which can silently produce a null metric.

```scala
import zio.elasticsearch.ElasticAggregation.minAggregation

val lowest = items.withSubAgg(minAggregation("minimum", "subDocumentList.intField"))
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

You can find more information about `Nested` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/search-aggregations-bucket-nested-aggregation.html).
