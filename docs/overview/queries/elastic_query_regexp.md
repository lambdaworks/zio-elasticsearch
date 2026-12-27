---
id: elastic_query_regexp
title: "Regexp Query"
description: "How to find terms that match a regular expression with the Elasticsearch Regexp query in ZIO Elasticsearch."
---

The `Regexp` query returns documents that contain terms matching a regular expression.

In order to use the `Regexp` query import the following:
```scala
import zio.elasticsearch.query.RegexpQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Regexp` query using the `regexp` method this way:
```scala
val query: RegexpQuery[Any] = regexp(field = "name", value = "t.*st")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Regexp` query using the `regexp` method this way:
```scala
val query: RegexpQuery[Document] = regexp(field = Document.name, value = "t.*st")
```

If you want to change the `case_insensitive`, you can use `caseInsensitive`, `caseInsensitiveFalse` or `caseInsensitiveTrue` method:
```scala
val queryWithCaseInsensitive: RegexpQuery[Document] = regexp(field = Document.name, value = "t.*st").caseInsensitive(true)
val queryWithCaseInsensitiveFalse: RegexpQuery[Document] = regexp(field = Document.name, value = "t.*st").caseInsensitiveFalse
val queryWithCaseInsensitiveTrue: RegexpQuery[Document] = regexp(field = Document.name, value = "t.*st").caseInsensitiveTrue
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: RegexpQuery[Document] =
  regexp(field = Document.name, value = "t.*st").boost(2.2)
```

If you want to change the `flags`, you can use the `flags` method, which enables only the given optional operators:
```scala
import zio.elasticsearch.query.RegexpFlag

val queryWithFlags: RegexpQuery[Document] =
  regexp(field = Document.name, value = "t.*st").flags(RegexpFlag.Intersection, RegexpFlag.Interval)
```

If you want to change the `max_determinized_states`, you can use the `maxDeterminizedStates` method:
```scala
val queryWithMaxDeterminizedStates: RegexpQuery[Document] =
  regexp(field = Document.name, value = "t.*st").maxDeterminizedStates(5000)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: RegexpQuery[Document] =
  regexp(field = Document.name, value = "t.*st").name("name")
```

If you want to change the `rewrite`, you can use the `rewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithRewrite: RegexpQuery[Document] =
  regexp(field = Document.name, value = "t.*st").rewrite(RewriteMethod.ConstantScore)
```

You can find more information about `Regexp` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-regexp-query.html).

