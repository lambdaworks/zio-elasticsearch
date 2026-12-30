---
id: elastic_query_rank_feature
title: "Rank Feature Query"
description: "How to boost documents by a numeric feature such as popularity with the Elasticsearch Rank Feature query in ZIO Elasticsearch."
---

The `RankFeature` query boosts the relevance score of documents based on the numeric value of a [rank_feature](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/rank-feature.html) or [rank_features](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/rank-features.html) field. Documents without a value of the field are not matched. To boost documents without filtering out the others, use the query inside of `should` of a [`Bool`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_bool) query.

In order to use the `RankFeature` query import the following:
```scala
import zio.elasticsearch.query.RankFeatureQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `RankFeature` query using the `rankFeature` method this way:
```scala
val query: RankFeatureQuery[Any] = rankFeature(field = "pageRank")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `RankFeature` query using the `rankFeature` method this way:
```scala
val query: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank)
```

A feature of a `rank_features` field is specified by its name:
```scala
val query: RankFeatureQuery[Any] = rankFeature(field = "topics.sports")
```

By default, the score is computed with the `saturation` function, whose `pivot` is approximated by Elasticsearch. You can choose another function, but only one per query: setting a function replaces the one set before.

If you want to set the `pivot` of the `saturation` function, you can use the `saturation` method:
```scala
val queryWithSaturation: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).saturation(pivot = 8)
```

If you want to use the `log` function, you can use the `log` method. It can't be used with fields mapped with `positive_score_impact` set to `false`:
```scala
val queryWithLog: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).log(scalingFactor = 4)
```

If you want to use the `sigmoid` function, you can use the `sigmoid` method:
```scala
val queryWithSigmoid: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).sigmoid(pivot = 7, exponent = 0.6)
```

If you want to use the `linear` function, you can use the `linear` method. It requires Elasticsearch 7.12 or newer:
```scala
val queryWithLinear: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).linear
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: RankFeatureQuery[Document] = rankFeature(field = Document.pageRank).name("name")
```

You can find more information about `RankFeature` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-rank-feature-query.html).
