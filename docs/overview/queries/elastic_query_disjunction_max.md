---
id: elastic_query_disjunction_max
title: "Disjunction max Query"
description: "How to score documents by their best matching clause with the Elasticsearch Disjunction Max (dis_max) query in ZIO Elasticsearch."
---

The `Disjunction max` query returns documents that match one or more query clauses. For documents that match multiple query clauses, the relevance score is set to the highest relevance score from all matching query clauses. When the relevance scores of the returned documents are identical, tie breaker parameter can be used for giving more weight to documents that match multiple query clauses.

In order to use the `Disjunction max` query import the following:
```scala
import zio.elasticsearch.query.DisjunctionMaxQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Disjunction max` query using the `disjunctionMax` method this way:
```scala
val query: DisjunctionMaxQuery[Any] = disjunctionMax(term(field = "stringField", value = "test"), exists(field = "intField"), exists(field = "existsField"))
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Disjunction max` query using the `disjunctionMax` method this way:
```scala
val query: DisjunctionMaxQuery[Document] = disjunctionMax(term(field = Document.stringField, value = "test"), exists(field = Document.intField), term(field = Document.stringField, value = "test"))
```

If you want to change the `tieBreaker`, you can use `tieBreaker` method:
```scala
val queryWithTieBreaker: DisjunctionMaxQuery[Any] = disjunctionMax(exists(field = "existsField"), ids("1", "2", "3"), term(field = "termField", value = "test")).tieBreaker(0.5)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: DisjunctionMaxQuery[Any] =
  disjunctionMax(exists(field = "existsField"), ids("1", "2", "3")).name("name")
```

You can find more information about `Disjunction max` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-dis-max-query.html).
