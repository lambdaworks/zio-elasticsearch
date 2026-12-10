---
id: elastic_request_open_index
title: "Open Index Request"
description: "How to open closed Elasticsearch indices with the OpenIndex request in ZIO Elasticsearch."
---

This request opens one or more closed Elasticsearch indices, so they can be read from and written to again.

In order to use the `OpenIndex` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.OpenIndexRequest
import zio.elasticsearch.ElasticRequest.openIndex
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create an `OpenIndex` request using the `openIndex` method in the following manner:
```scala
val request: OpenIndexRequest = openIndex(index = IndexName("index"))
```

If you want to open more indices, you can use `MultiIndex` or `IndexPattern`:
```scala
val requestWithMultiIndex: OpenIndexRequest = openIndex(index = MultiIndex.names(IndexName("index1"), IndexName("index2")))
val requestWithIndexPattern: OpenIndexRequest = openIndex(index = IndexPattern("logs-*"))
```

Executing the request returns `Unit`. If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `OpenIndex` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-open-close.html).
