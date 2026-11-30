---
id: elastic_request_delete_by_query
title: "Delete By Query Request"
---

The `DeleteByQuery` request deletes documents that match the specified query.

To create a `DeleteById` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.DeleteByQueryRequest
import zio.elasticsearch.ElasticRequest.deleteByQuery
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery._

val request: DeleteByQueryRequest = deleteByQuery(index = IndexName("index"), query = contains(field = Document.name, value = "test"))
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
The result also depends on the target: a missing `IndexName`, or a `MultiIndex` that names a missing index, returns `DeletionOutcome.NotFound` (and with a `MultiIndex`, nothing is deleted from the indices that do exist), while a pattern that matches no index returns `DeletionOutcome.Deleted` without deleting anything.

You can find more information about `DeleteByQuery` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-delete-by-query.html).
