---
id: elastic_request_put_mapping
title: "Put Mapping Request"
description: "How to add fields to the mapping of existing Elasticsearch indices with the PutMapping request in ZIO Elasticsearch."
---

This request adds properties (fields) to the mappings of existing Elasticsearch indices, or changes the parameters of existing properties that can be updated.
Elasticsearch does not allow changing the type of an existing property: such a request fails with an `ElasticHttpException` of type `illegal_argument_exception`.

In order to use the `PutMapping` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.PutMappingRequest
import zio.elasticsearch.ElasticRequest.putMapping
import zio.elasticsearch.ElasticMapping._
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create a `PutMapping` request with a [typed mapping](../elastic_mapping.md) using the `putMapping` method in the following manner:
```scala
val request: PutMappingRequest =
  putMapping(
    index = IndexName("index"),
    mapping = mapping(keywordProperty("name"), dateProperty("createdAt").format("yyyy-MM-dd"))
  )
```

You can also create a `PutMapping` request with a mapping given as JSON:
```scala
val requestWithJson: PutMappingRequest =
  putMapping(index = IndexName("index"), mapping = """{ "properties": { "name": { "type": "keyword" } } }""")
```

If you want to update the mappings of more indices, you can use `MultiIndex` or `IndexPattern`:
```scala
val requestWithIndexPattern: PutMappingRequest =
  putMapping(index = IndexPattern("logs-*"), mapping = mapping(keywordProperty("host")))
```

Executing the request returns `Unit`. If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `PutMapping` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-put-mapping.html).
