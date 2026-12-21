---
id: elastic_request_exists
title: "Exists Request"
description: "How to check whether a document with a given ID exists in an Elasticsearch index with the Exists request in ZIO Elasticsearch."
---

This request is used for checking whether document exists.

To create a `Exists` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.ExistsRequest
import zio.elasticsearch.ElasticRequest.exists
// this import is required for using `IndexName` and `DocumentId`
import zio.elasticsearch._

val request: ExistsRequest = exists(index = IndexName("index"), id = DocumentId("111"))
```

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for `Routing` also
import zio.elasticsearch._

val requestWithRouting: ExistsRequest = exists(index = IndexName("index"), id = DocumentId("111")).routing(Routing("routing"))
```

If the index does not exist, the request returns `false`, as it does for a missing document, unlike `getById` and `deleteById`, which fail with an `index_not_found_exception`.
The response to the `HEAD` request that `exists` sends has no body, so the two cases can't be told apart.

You can find more information about `Exists` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-exists.html#indices-exists).
