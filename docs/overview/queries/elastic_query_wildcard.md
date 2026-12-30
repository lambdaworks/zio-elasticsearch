---
id: elastic_query_wildcard
title: "Wildcard Query"
description: "How to find terms that match a wildcard pattern with the Elasticsearch Wildcard query in ZIO Elasticsearch."
---

The `Wildcard` query returns documents that contain terms matching a wildcard pattern. You can combine wildcard operators with other characters to create a wildcard pattern.

In order to use the `Wildcard` query import the following:
```scala
import zio.elasticsearch.query.WildcardQuery
import zio.elasticsearch.ElasticQuery._
```

The `Wildcard` query can be created with `contains`, `startsWith` or `wildcard` method. 
The `contains` method is adjusted `wildcard` method, that returns documents that contain terms containing provided text.
The `startsWith` method is adjusted `wildcard` method that returns documents that contain terms starting with provided text.
Both `contains` and `startsWith` escape the wildcard characters `*` and `?` in the provided text, so they match them literally (e.g. `contains("name", "50%*")` matches `50%*`, not `50%` followed by anything).
To match a pattern, use the `wildcard` method.

To create a `Wildcard` query use one of the following methods:
```scala
val query: WildcardQuery[Any] = contains(field = "name", value = "a")
val query: WildcardQuery[Any] = startsWith(field = "name", value = "a")
val query: WildcardQuery[Any] = wildcard(field = "name", value = "a*a*")
```

To create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Wildcard` query use one of the following methods:
```scala
val query: WildcardQuery[Document] = contains(field = Document.name, value = "a")
val query: WildcardQuery[Document] = startsWith(field = Document.name, value = "a")
val query: WildcardQuery[Document] = wildcard(field = Document.name, value = "a*a*")
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost: WildcardQuery[Document] = contains(field = Document.name, value = "test").boost(2.0)
```

If you want to change the `case_insensitive`, you can use `caseInsensitive`, `caseInsensitiveFalse` or `caseInsensitiveTrue`  method:
```scala
val queryWithCaseInsensitive: WildcardQuery[Document] = contains(field = Document.name, value = "a").caseInsensitive(true)
val queryWithCaseInsensitiveFalse: WildcardQuery[Document] = contains(field = Document.name, value = "a").caseInsensitiveFalse
val queryWithCaseInsensitiveTrue: WildcardQuery[Document] = contains(field = Document.name, value = "a").caseInsensitiveTrue
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: WildcardQuery[Document] =
  contains(field = Document.name, value = "a").name("name")
```

If you want to change the `rewrite`, you can use the `rewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithRewrite: WildcardQuery[Document] =
  wildcard(field = Document.name, value = "a*a*").rewrite(RewriteMethod.ConstantScore)
```

You can find more information about `Wildcard` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-wildcard-query.html#query-dsl-wildcard-query).
