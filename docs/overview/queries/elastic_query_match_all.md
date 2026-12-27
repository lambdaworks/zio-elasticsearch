---
id: elastic_query_match_all
title: "Match All Query"
description: "How to match every document in an index with the Elasticsearch Match All query in ZIO Elasticsearch."
---

The most simple query, which matches all documents, giving them all a `score` of `1.0`.

To create a `MatchAll` query do the following:
```scala
import zio.elasticsearch.query.MatchAllQuery
import zio.elasticsearch.ElasticQuery._

val query: MatchAllQuery = matchAll
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: MatchAllQuery = matchAll.boost(1.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MatchAllQuery =
  matchAll.name("name")
```

You can find more information about `MatchAll` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-match-all-query.html).
