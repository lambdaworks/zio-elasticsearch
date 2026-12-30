---
id: elastic_query_match_none
title: "Match None Query"
description: "How to match no documents with the Elasticsearch Match None query in ZIO Elasticsearch."
---

The `MatchNone` query matches no documents. It is the inverse of the [`MatchAll`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_match_all) query.

To create a `MatchNone` query do the following:
```scala
import zio.elasticsearch.query.MatchNoneQuery
import zio.elasticsearch.ElasticQuery._

val query: MatchNoneQuery = matchNone
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MatchNoneQuery =
  matchNone.name("name")
```

You can find more information about `MatchNone` query [here](https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-match-all-query#query-dsl-match-none-query).
