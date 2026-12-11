---
id: elastic_request_close_index
title: "Close Index Request"
description: "How to close Elasticsearch indices, blocking reads and writes, with the CloseIndex request in ZIO Elasticsearch."
---

This request closes one or more Elasticsearch indices. A closed index blocks read and write operations, and its static settings (for example `index.codec`) can be updated with the [`UpdateSettings`](elastic_request_update_settings.md) request. Use the [`OpenIndex`](elastic_request_open_index.md) request to open it again.

In order to use the `CloseIndex` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.CloseIndexRequest
import zio.elasticsearch.ElasticRequest.closeIndex
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create a `CloseIndex` request using the `closeIndex` method in the following manner:
```scala
val request: CloseIndexRequest = closeIndex(index = IndexName("index"))
```

If you want to close more indices, you can use `MultiIndex`:
```scala
val requestWithMultiIndex: CloseIndexRequest = closeIndex(index = MultiIndex.names(IndexName("index1"), IndexName("index2")))
```

Closing indices by an `IndexPattern` is rejected by Elasticsearch 8 and newer, unless the cluster setting `action.destructive_requires_name` is set to `false`.

Executing the request returns `Unit`. If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `CloseIndex` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-close.html).
