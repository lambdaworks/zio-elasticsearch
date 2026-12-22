---
id: elastic_request_delete_by_id
title: "Delete By ID Request"
description: "How to delete a document from an Elasticsearch index by its ID with the DeleteById request in ZIO Elasticsearch."
---

This query removes a JSON document from the specified index.

To create a `DeleteById` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.DeleteByIdRequest
import zio.elasticsearch.ElasticRequest.deleteById
// this import is required for using `IndexName` and `DocumentId`
import zio.elasticsearch._

val request = deleteById(index = IndexName("index"), id = DocumentId("111"))
```

If you want to change the `refresh`, you can use `refresh`, `refreshFalse`, `refreshTrue` or `refreshWaitFor` method:
```scala
val requestWithRefresh = deleteById(index = IndexName("index"), id = DocumentId("111")).refresh(true)
val requestWithRefreshFalse = deleteById(index = IndexName("index"), id = DocumentId("111")).refreshFalse
val requestWithRefreshTrue = deleteById(index = IndexName("index"), id = DocumentId("111")).refreshTrue
val requestWithRefreshWaitFor = deleteById(index = IndexName("index"), id = DocumentId("111")).refreshWaitFor
```

`refreshWaitFor` makes the request wait until its changes are visible to search, without forcing a refresh (`refresh=wait_for`). You can also pass a `RefreshPolicy` (`True`, `False` or `WaitFor`, from `zio.elasticsearch.request`) to `refresh`.

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for `Routing` also
import zio.elasticsearch._

val requestWithRouting = deleteById(index = IndexName("index"), id = DocumentId("111")).routing(Routing("routing"))
```

When executed, the request returns `DeletionOutcome.Deleted`, or `DeletionOutcome.NotFound` if the document does not exist.
If the index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `DeleteById` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-delete.html).
