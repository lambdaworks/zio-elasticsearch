---
id: elastic_aggregation_percentile_ranks
title: "Percentile Ranks Aggregation"
description: "How to find the percentile rank of given values of a numeric field with the Elasticsearch Percentile Ranks aggregation in ZIO Elasticsearch."
---

The `Percentile ranks` aggregation is a multi-value metrics aggregation that calculates percentile of values at or below a threshold grouped by a specified value.

In order to use the `Percentile ranks` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.PercentileRanksAggregation
import zio.elasticsearch.ElasticAggregation.percentileRanksAggregation
```

You can create a `Percentile ranks` aggregation using the `percentileRanksAggregation` method this way:
```scala
val aggregation: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", "intField", 500, 600)
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Percentile ranks` aggregation using the `percentileRanksAggregation` method this way:
```scala
// Document.intField must be number value
val aggregation: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600)
```

If you want to change the `missing`, you can use `missing` method. The value has to be a number.
```scala
val aggregationWithMissing: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600).missing(10.0)
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations = percentileRanksAggregation("percentileRanksAggregation1", Document.intField, 500, 600).withAgg(percentileRanksAggregation("percentileRanksAggregation2", Document.doubleField, 500, 600))
```

If you want to change the `compression` of the default TDigest algorithm, which balances memory usage and accuracy, you can use `tdigest` method:
```scala
val aggregationWithTDigest: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600).tdigest(200)
```

If you want to use the HDR Histogram algorithm instead, you can use `hdr` method with the number of significant value digits (between `0` and `5`). It supports only non-negative values. Elasticsearch accepts only one algorithm, so the last one that is set is used:
```scala
val aggregationWithHdr: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600).hdr(3)
```

If you want Elasticsearch to return the values as an array instead of an object, you can use `keyed` method. The decoded result is the same in both cases:
```scala
val aggregationWithKeyed: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600).keyed(false)
```

If you want to transform the field values before they are aggregated, you can use `script` method (the field value is available as `_value`):
```scala
import zio.elasticsearch.script.Script

val aggregationWithScript: PercentileRanksAggregation = percentileRanksAggregation("percentileRanksAggregation", Document.intField, 500, 600).script(Script("_value * 2"))
```

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: PercentileRanksAggregation = percentileRanksAggregation(name = "percentileRanksAggregation", field = Document.intField, value = 500).meta("color", "blue")
```

You can find more information about `Percentile ranks` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/search-aggregations-metrics-percentile-rank-aggregation.html).
