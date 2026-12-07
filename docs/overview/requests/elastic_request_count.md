---
id: elastic_request_count
title: "Count Request"
description: "How to count the documents that match a query with the Elasticsearch Count request in ZIO Elasticsearch."
---

The `Count` request is used for getting the number of matches for a search query. If no query is specified, `matchAll` query will be used to count all the documents.

In order to use the `Count` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.CountRequest
import zio.elasticsearch.ElasticRequest.count
```

You can create a `Count` request using the `count` method without specifying query this way:
```scala
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._

val request: CountRequest = count(index = IndexName("index"))
```

You can create a `Count` request using the `count` method with specified query this way:
```scala
import zio.elasticsearch.ElasticQuery._

val request: CountRequest = count(index = IndexName("index"), query = contains(field = Document.name, value = "test"))
```

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for using `Routing` also
import zio.elasticsearch._

val requestWithRouting: CountRequest = count(index = IndexName("index")).routing(Routing("routing"))
```

If you want to create `Count` request with `IndexPattern`, do the following:
```scala
val requestWithIndexPattern: CountRequest = count(index = IndexPattern("index*"))
```

If you want to create `Count` request with `MultiIndex`, do the following:
```scala
val requestWithMultiIndex: CountRequest = count(index = MultiIndex.names(IndexName("index1"), IndexName("index2")))
```

If an index named in a `MultiIndex` does not exist, the request fails with an `index_not_found_exception`, while a pattern that matches no index returns 0.

You can find more information about `Count` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-count.html).
