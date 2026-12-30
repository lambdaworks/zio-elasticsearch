---
id: elastic_query_exists
title: "Exists Query"
description: "How to find documents that have an indexed value for a field with the Elasticsearch Exists query in ZIO Elasticsearch."
---

The `Exists` query is used for returning documents that contain an indexed value for a field.

In order to use the `Exists` query import the following:
```scala
import zio.elasticsearch.query.ExistsQuery
import zio.elasticsearch.ElasticQuery._
```

You can create an `Exists` query using the `exists` method this way:
```scala
val query: ExistsQuery[Any] = exists(field = "name")
```

Also, you can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Exists` query using the `exists` method this way:
```scala
val query: ExistsQuery[Document] = exists(field = Document.name)
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost: ExistsQuery[Any] = exists(field = "name").boost(2.0)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: ExistsQuery[Document] =
  exists(field = Document.name).name("name")
```

You can find more information about `Exists` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-exists-query.html#query-dsl-exists-query).
