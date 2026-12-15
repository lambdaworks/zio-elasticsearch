---
id: elastic_request_reindex
title: "Reindex Request"
description: "How to copy documents from one or more indices to another index using the Elasticsearch Reindex request in ZIO Elasticsearch."
---

The `Reindex` request copies documents from one or more source indices to a destination index.

In order to use the `Reindex` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.ReindexRequest
import zio.elasticsearch.ElasticRequest.reindex
```

You can create a `Reindex` request using the `reindex` method, with an index name, index pattern, or list of indices as the source and an index name as the destination:
```scala
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._

val request: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest"))
val requestWithIndexPattern: ReindexRequest = reindex(source = IndexPattern("source*"), dest = IndexName("dest"))
val requestWithMultiIndex: ReindexRequest = reindex(source = MultiIndex.names(IndexName("source1"), IndexName("source2")), dest = IndexName("dest"))
```

Reindexing does not copy the mappings and settings of the source indices. Create the destination index with the desired mappings and settings before reindexing, otherwise Elasticsearch creates it with dynamic mappings.

If you want to copy only the documents that match a query, you can use the `query` method:
```scala
import zio.elasticsearch.ElasticQuery._

val requestWithQuery: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).query(contains(field = Document.name, value = "test"))
```

If you want to modify the documents while copying them, you can use the `script` method:
```scala
import zio.elasticsearch.script.Script

val requestWithScript: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).script(Script("ctx._source.intField += params['factor']").params("factor" -> 2))
```

If you want to change how documents are written to the destination index, you can use the `opType` and `pipeline` methods. With `OpType.Create`, only documents that do not exist in the destination index yet are copied, and the existing ones are version conflicts:
```scala
import zio.elasticsearch.request.OpType

val requestWithOpType: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).opType(OpType.Create)
val requestWithPipeline: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).pipeline("pipeline")
```

If you want to change the `conflicts`, you can use the `conflicts` method. By default, Elasticsearch aborts the request on the first version conflict; with `Proceed`, it copies the remaining documents and counts the conflicts in the result:
```scala
import zio.elasticsearch.request.UpdateConflicts.Proceed

val requestWithConflicts: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).opType(OpType.Create).conflicts(Proceed)
```

If you want to limit the number of copied documents, or change the number of documents read from the source indices in each batch, you can use the `maxDocs` and `batchSize` methods:
```scala
val requestWithMaxDocs: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).maxDocs(1000)
val requestWithBatchSize: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).batchSize(500)
```

If you want to copy documents in parallel, you can use the `slices` method, or `slicesAuto` to let Elasticsearch choose the number of slices. If you want to throttle the request, you can use the `requestsPerSecond` method, where `-1` disables throttling:
```scala
val requestWithSlices: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).slices(5)
val requestWithSlicesAuto: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).slicesAuto
val requestWithThrottling: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).requestsPerSecond(500)
```

If you want to change the `refresh`, you can use `refresh`, `refreshFalse` or `refreshTrue` method:
```scala
val requestWithRefresh: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).refresh(true)
val requestWithRefreshFalse: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).refreshFalse
val requestWithRefreshTrue: ReindexRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).refreshTrue
```

Executing a `Reindex` request returns a `ReindexResult` with the number of documents that were processed (`total`), created (`created`), updated (`updated`) and deleted (`deleted`) in the destination index, and that could not be copied because of a version conflict (`versionConflicts`).
If version conflicts abort the request, it fails with a `VersionConflictException`. A missing source index fails with an `ElasticHttpException` of type `index_not_found_exception`.
```scala
import zio._
import zio.elasticsearch.result.ReindexResult

val created: RIO[Elasticsearch, Long] =
  Elasticsearch.execute(reindex(source = IndexName("source"), dest = IndexName("dest"))).map(_.created)
```

A large reindex can take longer than the request timeout (see `requestTimeout` in the executor configuration). If you want Elasticsearch to run it in the background, you can use the `inBackground` method after setting all other options. Executing the resulting `ReindexInBackgroundRequest` returns the `TaskId` of the task that copies the documents, as soon as Elasticsearch starts it:
```scala
import zio.elasticsearch.ElasticRequest.ReindexInBackgroundRequest

val requestInBackground: ReindexInBackgroundRequest = reindex(source = IndexName("source"), dest = IndexName("dest")).inBackground

val taskId: RIO[Elasticsearch, TaskId] =
  Elasticsearch.execute(requestInBackground)
```

The library does not wait for the task: its progress, result and failures are available from the Elasticsearch [task management API](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/tasks.html) (`GET _tasks/<taskId>`).

You can find more information about `Reindex` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-reindex.html).
