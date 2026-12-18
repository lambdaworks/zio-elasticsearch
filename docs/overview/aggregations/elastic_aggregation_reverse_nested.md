---
id: elastic_aggregation_reverse_nested
title: "Reverse Nested Aggregation"
description: "Count distinct parent documents from a nested aggregation with ZIO Elasticsearch."
---

The `ReverseNested` aggregation is a single bucket aggregation that returns to the root or an enclosing nested path. Elasticsearch requires a nested ancestor and validates this scope at request time.

In order to use the `ReverseNested` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.ReverseNestedAggregation
import zio.elasticsearch.ElasticAggregation.{nestedAggregation, reverseNestedAggregation, termsAggregation}
```

You can create a `ReverseNested` aggregation using the `reverseNestedAggregation` method this way:
```scala
val parents: ReverseNestedAggregation = reverseNestedAggregation(name = "parents")
val byPath = reverseNestedAggregation(name = "ancestor", path = "subDocumentList")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `ReverseNested` aggregation using the `reverseNestedAggregation` method this way:
```scala
val ancestor: ReverseNestedAggregation = reverseNestedAggregation(name = "ancestor", path = Document.subDocumentList)
```

Omit the path to return to the root. Use the ancestor example inside a deeper nested bucket. Read the result with `subAggregationAs` on its parent bucket.

Use `withAgg` for sibling aggregations at the same level:

```scala
val siblings = parents.withAgg(termsAggregation("byUser", "subDocumentList.stringField"))
val items = nestedAggregation("items", Document.subDocumentList).withSubAgg(siblings)
```

Use `withSubAgg` to count distinct parents for each user and group their tags:

```scala
val byUser = termsAggregation("users", "subDocumentList.stringField")
  .withSubAgg(parents.withSubAgg(termsAggregation("tags", Document.stringField)))
val grouped = nestedAggregation("items", Document.subDocumentList).withSubAgg(byUser)
```

Add metadata with `meta`:

```scala
val labeled = parents.meta("scope", "root")
```

You can find more information about `ReverseNested` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/search-aggregations-bucket-reverse-nested-aggregation.html).
