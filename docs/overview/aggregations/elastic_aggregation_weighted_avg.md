---
id: elastic_aggregation_weighted_avg
title: "Weighted Avg Aggregation"
description: "How to compute an average where each value has its own weight with the Elasticsearch Weighted Avg aggregation in ZIO Elasticsearch."
---

The `Weighted Avg` aggregation is a single-value metrics aggregation that computes the average while taking into account the varying degrees of importance of numeric values. As a formula, a weighted average is the `∑(value * weight) / ∑(weight)`

In order to use the `Weighted Avg` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.WeightedAvgAggregation
import zio.elasticsearch.ElasticAggregation.weightedAvgAggregation
```

You can create a `Weighted Avg` aggregation using the `weightedAvgAggregation` method this way:
```scala
val aggregation: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = "doubleField", weightField = "intField")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Weighted Avg` aggregation using the `weightedAvgAggregation` method this way:
```scala
val aggregation: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.doubleField, weightField = Document.intField)
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations = weightedAvgAggregation(name = "weightedAvgAggregation1", valueField = Document.intField, weightField = Document.doubleField).withAgg(weightedAvgAggregation(name = "weightedAvgAggregation2", valueField = Document.doubleField, weightField = Document.intField))
```

If you want to change the `valueMissing`, you can use `valueMissing` method:
```scala
val aggregationWithValueMissing: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).valueMissing(10.0)
```

If you want to change the `weightMissing`, you can use `weightMissing` method:
```scala
val aggregationWithWeightMissing: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).weightMissing(5.0)
```

If you want to change the `weightMissing` and `valueMissing`, you can use `weightMissing` and `valueMissing` methods:
```scala
val aggregationWithValueAndWeightMissing: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).valueMissing(5.0).weightMissing(10.0)
```

If you want to format the result, you can use `format` method with a decimal pattern. The formatted value is returned as `valueAsString`:
```scala
val aggregationWithFormat: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).format("0.00")
```

If you want to calculate the value or the weight of each document with a script, you can use `valueScript` and `weightScript` methods. Elasticsearch does not allow a field together with a script, so the script is used instead of the field:
```scala
import zio.elasticsearch.script.Script

val aggregationWithScripts: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).valueScript(Script("doc['intField'].value * 2")).weightScript(Script("doc['doubleField'].value + 1"))
```

If you want to set the type of values that are provided by a script or by an unmapped field, you can use `valueType` method with `ValueType.Double`, `ValueType.Long` or `ValueType.Number`. Elasticsearch ignores `format` when the value type is set:
```scala
import zio.elasticsearch.aggregation.ValueType

val aggregationWithValueType: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).valueScript(Script("doc['intField'].value * 2")).valueType(ValueType.Double)
```

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: WeightedAvgAggregation = weightedAvgAggregation(name = "weightedAvgAggregation", valueField = Document.intField, weightField = Document.doubleField).meta("color", "blue")
```

You can find more information about `Weighted Avg` aggregation [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/search-aggregations-metrics-weight-avg-aggregation.html).
