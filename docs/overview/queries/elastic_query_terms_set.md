---
id: elastic_query_terms_set
title: "Terms Set Query"
description: "How to require a minimum number of exact terms to match in a field with the Elasticsearch Terms Set query in ZIO Elasticsearch."
---

The `TermsSet` query returns documents that contain the minimum amount of exact terms in a provided field. The Terms set query is the same as the [`Terms`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_terms) query, except you can define the number of matching terms required to return a document.

In order to use the `TermsSet` query import the following:
```scala
import zio.elasticsearch.query.TermsSetQuery
import zio.elasticsearch.ElasticQuery.{termsSet, termsSetScript}
```

You can create a `TermsSet` query with defined `minimumShouldMatchField` using the `termsSet` method this way:
```scala
val query: TermsSetQuery[Any] = termsSet(field = "stringField", minimumShouldMatchField = "intField", terms = "a", "b", "c")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `TermsSet` query with defined `minimumShouldMatchField` using the `termsSet` method this way:
```scala
val query: TermsSetQuery[Document] = termsSet(field = Document.name, minimumShouldMatchField = Document.intField, terms = "a", "b", "c")
```

You can create a `TermsSet` query with defined `minimumShouldMatchScript` using the `termsSetScript` method this way:
```scala
import zio.elasticsearch.script.Script

val query: TermsSetQuery[Any] = termsSetScript(field = "stringField", minimumShouldMatchScript = Script("doc['intField'].value"), terms = "a", "b", "c")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `TermsSet` query with defined `minimumShouldMatchScript` using the `termsSetScript` method this way:
```scala
import zio.elasticsearch.script.Script

val query: TermsSetQuery[Document] = termsSetScript(field = Document.name, minimumShouldMatchScript = Script("doc['intField'].value"), terms = "a", "b", "c")
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoostAndMinimumShouldMatchField: TermsSetQuery[Any] = termsSet(field = "booleanField", minimumShouldMatchField = "intField", terms = true, false).boost(2.0)
val queryWithBoostAndMinimumShouldMatchScript: TermsSetQuery[Any] = termsSetScript(field = "booleanField", minimumShouldMatchScript = Script("doc['intField'].value"), terms = true, false).boost(2.0)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: TermsSetQuery[Document] =
  termsSet(field = Document.name, minimumShouldMatchField = Document.intField, terms = "a", "b", "c").name("name")
```

You can find more information about `TermsSet` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-terms-set-query.html).
