---
id: elastic_aggregation_terms
title: "Terms Aggregation"
description: "How to group documents into one bucket per unique field value with the Elasticsearch Terms aggregation in ZIO Elasticsearch."
---

This aggregation is a multi-bucket value source based aggregation where buckets are dynamically built - one per unique value.

In order to use the `Terms` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.TermsAggregation
import zio.elasticsearch.ElasticAggregation.termsAggregation
```

You can create a `Terms` aggregation using the `termsAggregation` method this way:
```scala
val aggregation: TermsAggregation = termsAggregation(name = "termsAggregation", field = "stringField.keyword")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Terms` aggregation using the `termsAggregation` method this way:
```scala
// Document.stringField can be of any type that has an ElasticPrimitive instance (e.g. String, Int, Boolean or LocalDate)
val aggregation: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField.keyword)
```

If you want to change the `order`, you can use `orderBy`, `orderByCountAsc`, `orderByCountDesc`, `orderByKeyAsc` or `orderByKeyDesc` method:
```scala
import zio.elasticsearch.aggregation.AggregationOrder
import zio.elasticsearch.query.sort.SortOrder.Asc

val aggregationWithOrder1: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).orderBy(AggregationOrder("otherAggregation", Asc))
val aggregationWithOrder2: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).orderByCountAsc
val aggregationWithOrder3: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).orderByCountDesc
val aggregationWithOrder4: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).orderByKeyAsc
val aggregationWithOrder5: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).orderByKeyDesc
```

If you want to change the `size`, you can use `size` method:
```scala
val aggregationWithSize: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).size(5)
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations = termsAggregation(name = "termsAggregation", field = Document.stringField).withAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

If you want to add another sub-aggregation, you can use `withSubAgg` method:
```scala
val aggregationWithSubAgg: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).withSubAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

If you want to return only buckets with a minimum number of documents, you can use `minDocCount` method:
```scala
val aggregationWithMinDocCount: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).minDocCount(2)
```

If you want to put documents without the field into a bucket, you can use `missing` method. The value should match the type of the field:
```scala
val aggregationWithMissing: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).missing("N/A")
```

If you want to choose for which terms buckets are returned, you can use `include` and `exclude` methods with the exact terms, or `includeRegex` and `excludeRegex` methods with a regular expression, which can be used only on string fields:
```scala
val aggregationWithInclude: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).include("first", "second")
val aggregationWithExclude: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).exclude("third")
val aggregationWithRegex: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).includeRegex("a.*").excludeRegex(".*z")
```

Elasticsearch compares terms of a `float` field as doubles, so `include` and `exclude` need the terms as they are returned in bucket keys (e.g. `0.10000000149011612` instead of `0.1`).

If there are too many terms for one request, you can use `includePartition` method to split them into partitions, and request one partition at a time. Elasticsearch does not allow it together with `exclude`:
```scala
val aggregationWithPartition: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).includePartition(partition = 0, numPartitions = 20)
```

If you want to change how many terms each shard returns, you can use `shardSize` and `shardMinDocCount` methods:
```scala
val aggregationWithShardSize: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).shardSize(50)
val aggregationWithShardMinDocCount: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).shardMinDocCount(2)
```

If you want to get the worst case error of the document count of each bucket, you can use `showTermDocCountError` method. The error is returned as `docCountErrorUpperBound` of the bucket. It is `-1` when Elasticsearch can't calculate the error, e.g. when buckets are ordered by ascending `_count` or by a sub-aggregation:
```scala
val aggregationWithDocCountError: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).showTermDocCountError
```

If you want to change how terms are collected, or when sub-aggregations are calculated, you can use `executionHint` and `collectMode` methods:
```scala
import zio.elasticsearch.aggregation.{CollectMode, ExecutionHint}

val aggregationWithExecutionHint: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).executionHint(ExecutionHint.Map)
val aggregationWithCollectMode: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).collectMode(CollectMode.BreadthFirst)
```

If you want to set the type of the values of an unmapped field, you can use `valueType` method:
```scala
import zio.elasticsearch.aggregation.ValueType

val aggregationWithValueType: TermsAggregation = termsAggregation(name = "termsAggregation", field = "unmappedField").missing(1).valueType(ValueType.Long)
```

If you want to transform the field values before they are aggregated, you can use `script` method (the field value is available as `_value`):
```scala
import zio.elasticsearch.script.Script

val aggregationWithScript: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).script(Script("_value.toUpperCase()"))
```

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: TermsAggregation = termsAggregation(name = "termsAggregation", field = Document.stringField).meta("color", "blue")
```

You can find more information about `Terms` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-aggregations-bucket-terms-aggregation.html#search-aggregations-bucket-terms-aggregation).
