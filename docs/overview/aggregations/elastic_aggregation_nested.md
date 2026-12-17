---
id: elastic_aggregation_nested
title: Nested and reverse nested aggregations
---

A product can have several offers mapped as Elasticsearch `nested` documents.
Count the offers and their distinct parent products in the same request.

```scala
import zio.elasticsearch.ElasticAggregation._

val offers = nestedAggregation("offers", "offers")
  .withSubAgg(minAggregation("lowest", "offers.price"))
  .withSubAgg(reverseNestedAggregation("products"))
```

Use `asNestedAggregation("offers")` to read the bucket. Its `docCount` counts
offers. The `products` entry in `subAggregations` is a `ReverseNestedAggregationResult`
whose `docCount` counts each product once, even when several offers matched.

Both constructors also accept a typed sequence field. For a deeper mapping,
`nestedAggregation("prices", "offers.prices").withSubAgg(reverseNestedAggregation("offers", "offers"))`
returns to the enclosing offers instead of the root. Add reverse buckets directly
to a nested aggregation with `withSubAgg`.
