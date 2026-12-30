---
id: elastic_query_boosting
title: "Boosting Query"
description: "How to demote documents that match a negative query while keeping positive matches with the Elasticsearch Boosting query in ZIO Elasticsearch."
---

The `Boosting` query returns documents that match the query marked as `positive` while reducing the relevance score of documents that also match a query which is marked as `negative` query.

In order to use the `Boosting` query import the following:
```scala
import zio.elasticsearch.query.BoostingQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Boosting` query using the `boosting` method this way:
```scala
val query: BoostingQuery[Any] = boosting(negativeBoost = 0.5, negativeQuery = contains(field = "testField", value = "a"), positiveQuery = startsWith(field = "testId", value = "b"))
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Boosting` query using the `boosting` method this way:
```scala
val query: BoostingQuery[Document] = boosting(negativeBoost = 0.5, negativeQuery = contains(field = Document.stringField, value = "a"), positiveQuery = startsWith(field = Document.id, value = "b"))
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: BoostingQuery[Document] =
  boosting(negativeBoost = 0.5, negativeQuery = contains(field = Document.stringField, value = "a"), positiveQuery = startsWith(field = Document.id, value = "b")).name("name")
```

You can find more information about `Boosting` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-boosting-query.html#boosting-query-ex-request).
