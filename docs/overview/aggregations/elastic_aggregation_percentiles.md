---
id: elastic_aggregation_percentiles
title: "Percentiles Aggregation"
description: "How to compute percentiles of a numeric field, such as the median or p99, with the Elasticsearch Percentiles aggregation in ZIO Elasticsearch."
---

The `Percentiles` aggregation is a multi-value metrics aggregation that calculates one or more percentiles over numeric values extracted from the aggregated documents.

In order to use the `Percentiles` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.PercentilesAggregation
import zio.elasticsearch.ElasticAggregation.percentilesAggregation
```

You can create a `Percentiles` aggregation using the `percentilesAggregation` method this way:
```scala
val aggregation: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = "intField")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Percentiles` aggregation using the `percentilesAggregation` method this way:
```scala
// Document.intField must be number value
val aggregation: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField)
```

If you want to specify the percentiles you want to calculate, you can use `percents` method: 
```scala
val aggregationWithPercents: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).percents(15, 50, 70)
```

If you want to change the `missing`, you can use `missing` method. The value has to be a number.
```scala
val aggregationWithMissing: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).missing(10.0)
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations = percentilesAggregation(name = "percentilesAggregation1", field = Document.intField).withAgg(percentilesAggregation(name = "percentilesAggregation2", field = Document.doubleField))
```

If you want to change the `compression` of the default TDigest algorithm, which balances memory usage and accuracy, you can use `tdigest` method:
```scala
val aggregationWithTDigest: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).tdigest(200)
```

If you want to use the HDR Histogram algorithm instead, you can use `hdr` method with the number of significant value digits (between `0` and `5`). It supports only non-negative values. Elasticsearch accepts only one algorithm, so the last one that is set is used:
```scala
val aggregationWithHdr: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).hdr(3)
```

If you want Elasticsearch to return the values as an array instead of an object, you can use `keyed` method. The decoded result is the same in both cases:
```scala
val aggregationWithKeyed: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).keyed(false)
```

If you want to transform the field values before they are aggregated, you can use `script` method (the field value is available as `_value`):
```scala
import zio.elasticsearch.script.Script

val aggregationWithScript: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).script(Script("_value * 2"))
```

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: PercentilesAggregation = percentilesAggregation(name = "percentilesAggregation", field = Document.intField).meta("color", "blue")
```

You can find more information about `Percentiles` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-aggregations-metrics-percentile-aggregation.html).

