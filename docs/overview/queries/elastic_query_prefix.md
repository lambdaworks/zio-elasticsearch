---
id: elastic_query_prefix
title: "Prefix Query"
description: "How to find documents whose field contains a term starting with a given prefix with the Elasticsearch Prefix query in ZIO Elasticsearch."
---

The `Prefix` query returns documents that contain a specific prefix in a provided field.

In order to use the `Prefix` query import the following:
```scala
import zio.elasticsearch.query.PrefixQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Prefix` query using the `prefix` method this way:
```scala
val query: PrefixQuery[Any] = prefix(field = "name", value = "test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Prefix` query using the `prefix` method this way:
```scala
val query: PrefixQuery[Document] = prefix(field = Document.name, value = "test")
```

If you want to change the `case_insensitive`, you can use `caseInsensitive`, `caseInsensitiveFalse` or `caseInsensitiveTrue` method:
```scala
val queryWithCaseInsensitive: PrefixQuery[Document] = prefix(field = Document.name, value = "test").caseInsensitive(true)
val queryWithCaseInsensitiveFalse: PrefixQuery[Document] = prefix(field = Document.name, value = "test").caseInsensitiveFalse
val queryWithCaseInsensitiveTrue: PrefixQuery[Document] = prefix(field = Document.name, value = "test").caseInsensitiveTrue
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: PrefixQuery[Document] =
  prefix(field = Document.name, value = "test").boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: PrefixQuery[Document] =
  prefix(field = Document.name, value = "test").name("name")
```

If you want to change the `rewrite`, you can use the `rewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithRewrite: PrefixQuery[Document] =
  prefix(field = Document.name, value = "test").rewrite(RewriteMethod.ConstantScore)
```

You can find more information about `Prefix` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-prefix-query.html).
