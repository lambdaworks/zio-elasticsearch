---
id: elastic_aggregation_top_hits
title: "Top hits aggregation"
description: "Return ranked documents in each bucket and decode their sources with ZIO Schema."
---

Use `topHitsAggregation` to retrieve matching documents for each group.
For example, select the latest two articles in each category.

```scala
import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.query.sort.SortOrder.Desc

val latest = topHitsAggregation("latest")
  .from(0)
  .size(2)
  .sort(sortBy("published").order(Desc))
  .sourceIncludes("title", "published")
  .sourceExcludes("internal")
  .highlights(highlight("title"))

val byCategory = termsAggregation("categories", "category.keyword").withSubAgg(latest)
```

Use `bucket.subAggregationAs[TopHitsAggregationResult]("latest")` on a bucket
or `asTopHitsAggregation("latest")` for a top-level aggregation. Import
`zio.elasticsearch.result.TopHitsAggregationResult` for the typed lookup.
The result exposes ranked `hits`, `total` and `maxScore`. Each item preserves
highlight fragments and sort values. Use `result.documentAs[Article]` with
a schema matching the selected source fields. Excluding a required field
can cause decoding to fail.
