---
id: elastic_request_get_by_id
title: "Get By ID Request"
description: "How to retrieve a document from an Elasticsearch index by its ID and decode it with the GetById request in ZIO Elasticsearch."
---

The `GetById` request retrieves the specified JSON document from an Elasticsearch index.

To create a `GetById` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.GetByIdRequest
import zio.elasticsearch.ElasticRequest.getById
// this import is required for using `IndexName` and `DocumentId`
import zio.elasticsearch._

val request: GetByIdRequest = getById(index = IndexName("index"), id = DocumentId("111"))
```

If you want to change the `refresh`, you can use `refresh`, `refreshFalse` or `refreshTrue` method:
```scala
val requestWithRefresh: GetByIdRequest = getById(index = IndexName("index"), id = DocumentId("111")).refresh(true)
val requestWithRefreshFalse: GetByIdRequest = getById(index = IndexName("index"), id = DocumentId("111")).refreshFalse
val requestWithRefreshTrue: GetByIdRequest = getById(index = IndexName("index"), id = DocumentId("111")).refreshTrue
```

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for `Routing` also
import zio.elasticsearch._

val requestWithRouting: GetByIdRequest = getById(index = IndexName("index"), id = DocumentId("111")).routing(Routing("routing"))
```

Besides decoding the document with `documentAs`, you can get the document together with its metadata with `item`.
It contains the `index`, `id`, `version`, `seqNo` and `primaryTerm` of the document, which can be used for optimistic concurrency control, and its custom `routing` value (if it was indexed with one):
```scala
import zio.elasticsearch.result.Item

val item: RIO[Elasticsearch, Option[Item]] = Elasticsearch.execute(getById(index = IndexName("index"), id = DocumentId("111"))).flatMap(_.item)
```

If the document does not exist, the result is empty (`documentAs` and `item` return `None`).
If the index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.
If the document is stored without `_source`, the request succeeds and `item` returns its metadata, while `documentAs` fails with a `DecodingException`.

You can find more information about `GetById` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-get.html).

