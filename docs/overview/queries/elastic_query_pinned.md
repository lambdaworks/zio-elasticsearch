---
id: elastic_query_pinned
title: "Pinned Query"
description: "How to return chosen documents before the other search results with the Elasticsearch Pinned query in ZIO Elasticsearch."
---

The `Pinned` query returns the documents you choose first, in the given order, followed by the documents that match another query, called `organic`. The chosen documents are returned even if they do not match the `organic` query.

In order to use the `Pinned` query import the following:
```scala
import zio.elasticsearch.DocumentId
import zio.elasticsearch.query.PinnedQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Pinned` query with the IDs of the documents using the `pinned` method this way:
```scala
val query: PinnedQuery[Any] =
  pinned(organic = matches(field = "name", value = "phone"), DocumentId("4"), DocumentId("2"))
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Pinned` query using the `pinned` method this way:
```scala
val query: PinnedQuery[Document] =
  pinned(organic = matches(field = Document.name, value = "phone"), DocumentId("4"), DocumentId("2"))
```

If you search several indices, documents in different indices can have the same ID. To choose the index too, use the `pinnedDocuments` method:
```scala
import zio.elasticsearch.IndexName
import zio.elasticsearch.data.PinnedDocument

val queryWithDocuments: PinnedQuery[Document] =
  pinnedDocuments(
    organic = matches(field = Document.name, value = "phone"),
    PinnedDocument(index = IndexName("products"), id = DocumentId("4")),
    PinnedDocument(index = IndexName("offers"), id = DocumentId("2"))
  )
```

Elasticsearch accepts at most 100 pinned documents, and rejects duplicates.

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: PinnedQuery[Document] =
  pinned(organic = matches(field = Document.name, value = "phone"), DocumentId("4")).name("name")
```

The `boost` parameter is not supported, because it makes the scores of the pinned documents infinite, so their order is lost.

You can find more information about `Pinned` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-pinned-query.html).
