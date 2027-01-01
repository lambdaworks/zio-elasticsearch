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

Instead of listing the terms, you can use the terms stored in a field of another document with `TermsLookup`:
```scala
import zio.elasticsearch.{DocumentId, IndexName, Routing}
import zio.elasticsearch.data.TermsLookup

val queryWithLookup: TermsQuery[Document] =
  terms(
    field = Document.name,
    lookup = TermsLookup(index = IndexName("users"), id = DocumentId("1"), path = "following")
      .routing(Routing("routing"))
  )
```

The `path` can also be a type-safe field, such as `User.following`. If the document with the terms does not exist, the query matches no documents. Elasticsearch reads the terms from the `_source` of that document, so it must be enabled.

Use the `path` as it appears in the `_source`, without `.keyword`, `.raw` or `.suffix(...)`. Multi-fields are not part of the `_source`, so Elasticsearch finds no terms and the query matches no documents, without an error.

Set the `routing` if the document with the terms was indexed with a custom routing. Without it, Elasticsearch may not find the document, and then the query matches no documents either.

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
