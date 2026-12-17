---
id: elastic_aggregation_reverse_nested
title: "Reverse Nested Aggregation"
description: "Count distinct parent documents from a nested aggregation with ZIO Elasticsearch."
---

Elasticsearch requires a nested ancestor for `reverse_nested` and validates this scope at request time. Omit the path to return to the root. Supply a string or a typed sequence field to return to an enclosing nested path.

Import the constructors and the aggregation type:

```scala
import zio.elasticsearch.ElasticAggregation.{nestedAggregation, reverseNestedAggregation, termsAggregation}
import zio.elasticsearch.aggregation.ReverseNestedAggregation
```

Create a bucket:

```scala
val parents: ReverseNestedAggregation = reverseNestedAggregation("parents")
val ancestor = reverseNestedAggregation("ancestor", Document.subDocumentList)
```

Use `withAgg` for sibling aggregations at the same level:

```scala
val siblings = parents.withAgg(termsAggregation("byUser", "subDocumentList.username"))
val items = nestedAggregation("items", Document.subDocumentList).withSubAgg(siblings)
```

Use `withSubAgg` to count distinct parents for each user and group their tags:

```scala
val byUser = termsAggregation("users", "subDocumentList.username")
  .withSubAgg(parents.withSubAgg(termsAggregation("tags", Document.stringField)))
val grouped = nestedAggregation("items", Document.subDocumentList).withSubAgg(byUser)
```

Add metadata with `meta`:

```scala
val labeled = parents.meta("scope", "root")
```
