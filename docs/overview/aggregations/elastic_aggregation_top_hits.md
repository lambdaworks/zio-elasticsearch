---
id: elastic_aggregation_top_hits
title: "Top Hits Aggregation"
description: "How to retrieve ranked documents per bucket with the Elasticsearch Top Hits aggregation in ZIO Elasticsearch."
---

Use `topHitsAggregation` inside a bucket aggregation to retrieve a page of hits for each group.
For example, select the two latest articles in each category. At the top level, the page covers the entire search.

```scala
import zio.ZIO
import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.aggregation.TopHitsAggregation
import zio.elasticsearch.query.sort.SortOrder.Desc
import zio.elasticsearch.result.TopHitsAggregationResult

val latest: TopHitsAggregation = topHitsAggregation("latest")
```

## Pagination and sorting

Use `from` to skip hits and `size` to limit each page. Repeated calls to `sort` append tie breakers.

```scala
val page: TopHitsAggregation = latest.from(0).size(2)
val ranked: TopHitsAggregation = page.sort(sortBy("published").order(Desc)).sort(sortBy("slug.keyword"))
```

## Source filtering

Use `includes` and `excludes` to select source fields. Repeated calls add fields.
If you decode into a smaller model, include the fields that its schema requires.

```scala
val publicFields: TopHitsAggregation = ranked.includes("title", "author.*").excludes("author.email")
```

Given a model with a typed field accessor and a record schema, use the field or schema overloads.

```scala
val titles: TopHitsAggregation = ranked.includes(Article.title)
val articles: TopHitsAggregation = ranked.includes[Article]
```

## Highlights and metadata

Use `highlights` to request matching fragments and `meta` for aggregation metadata.

```scala
val highlighted: TopHitsAggregation = articles.highlights(highlight("title"))
val annotated: TopHitsAggregation = highlighted.meta("purpose", "recent")
val grouped = termsAggregation("categories", "category.keyword").withSubAgg(annotated)
```

## Reading documents

Given the effect `response` returned by executing the aggregation, read each bucket separately.
Missing aggregations produce no pages. Invalid documents fail the effect with the accumulated decoding errors.

```scala
val pages = for {
  categories <- response.asTermsAggregation("categories")
  pages <- ZIO.foreach(categories.toList.flatMap(_.buckets.toList)) { bucket =>
    for {
      top <- ZIO.fromEither(bucket.subAggregationAs[TopHitsAggregationResult]("latest"))
      documents <- ZIO.foreach(top)(_.documentAs[Article])
    } yield (bucket.key, documents)
  }
} yield pages
```

The builder does not yet expose `version`, `seq_no_primary_term` or `track_scores`.

See the [Elasticsearch Top Hits aggregation documentation](https://www.elastic.co/guide/en/elasticsearch/reference/current/search-aggregations-metrics-top-hits-aggregation.html).
