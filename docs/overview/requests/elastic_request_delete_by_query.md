---
id: elastic_request_delete_by_query
title: "Delete By Query Request"
description: "How to delete all documents that match a query with the Elasticsearch DeleteByQuery request in ZIO Elasticsearch."
---

The `DeleteByQuery` request deletes documents that match the specified query.

To create a `DeleteByQuery` request, use an index name, index pattern, or list of indices.
```scala
import zio.elasticsearch.ElasticRequest.DeleteByQueryRequest
import zio.elasticsearch.ElasticRequest.deleteByQuery
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery._

val request: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test"))
```

If you want to change the `conflicts`, you can use the `conflicts` method. By default, Elasticsearch aborts the request on the first version conflict; with `Proceed`, it deletes the remaining documents and counts the conflicts in the result:
```scala
import zio.elasticsearch.request.UpdateConflicts.Proceed

val requestWithConflicts: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test")).conflicts(Proceed)
```

If you want to change the `refresh`, you can use `refresh`, `refreshFalse` or `refreshTrue` method:
```scala
val requestWithRefresh: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test")).refresh(true)
val requestWithRefreshFalse: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test")).refreshFalse
val requestWithRefreshTrue: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test")).refreshTrue
```

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for `Routing` also
import zio.elasticsearch._

val requestWithRouting: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test")).routing(Routing("routing"))
```

If you want to create `DeleteByQuery` request with `IndexPattern`, do the following:
```scala
val requestWithIndexPattern: DeleteByQueryRequest = deleteByQuery(index = IndexPattern("index*"), query = contains(field = Document.name, value = "test"))
```

If you want to create `DeleteByQuery` request with `MultiIndex`, do the following:
```scala
val requestWithMultiIndex: DeleteByQueryRequest = deleteByQuery(index = MultiIndex.names(IndexName("index1"), IndexName("index2")), query = contains(field = Document.name, value = "test"))
```

A `MultiIndex` or an `IndexPattern` deletes the matching documents in every index it targets, so be careful with broad patterns such as `IndexPattern("*")`: Elasticsearch's `action.destructive_requires_name` setting does not apply to delete by query.

Executing a `DeleteByQuery` request returns a `DeleteByQueryResult` with the number of documents that matched the query (`total`), that were deleted (`deleted`) and that could not be deleted because of a version conflict (`versionConflicts`).
If version conflicts abort the request, it fails with a `VersionConflictException`. A missing index name in a single-index request or a `MultiIndex` fails with an `ElasticHttpException` of type `index_not_found_exception` and leaves existing indices untouched. A pattern that matches no index succeeds with zero deletions.
```scala
import zio._
import zio.elasticsearch.result.DeleteByQueryResult

val deleted: RIO[Elasticsearch, Long] =
  Elasticsearch.execute(deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test"))).map(_.deleted)
```

You can find more information about `DeleteByQuery` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-delete-by-query.html).
