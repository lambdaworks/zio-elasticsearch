---
id: elastic_query_terms
title: "Terms Query"
description: "How to find documents that contain one or more exact terms in a field with the Elasticsearch Terms query in ZIO Elasticsearch."
---

The `Terms` query returns documents that contain one or more exact terms in a provided field.
This query is the same as the Term query, except you can search for multiple values.

In order to use the `Terms` query import the following:
```scala
import zio.elasticsearch.query.TermsQuery
import zio.elasticsearch.ElasticQuery.terms
```

You can create a `Terms` query using the `terms` method this way:
```scala
val query: TermsQuery[Any] = terms(field = "name", "a", "b", "c")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Terms` query using the `terms` method this way:
```scala
val query: TermsQuery[Document] = terms(field = Document.name, "a", "b", "c")
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost: TermsQuery[Any] = terms(field = "name", "a", "b", "c").boost(2.0)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: TermsQuery[Document] =
  terms(field = Document.name, "a", "b", "c").name("name")
```

You can find more information about `Terms` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-terms-query.html).
