---
id: elastic_request_get_mapping
title: "Get Mapping Request"
description: "How to retrieve the mappings of Elasticsearch indices with the GetMapping request in ZIO Elasticsearch."
---

This request retrieves the mappings of one or more Elasticsearch indices.

In order to use the `GetMapping` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.GetMappingRequest
import zio.elasticsearch.ElasticRequest.getMapping
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create a `GetMapping` request using the `getMapping` method in the following manner:
```scala
val request: GetMappingRequest = getMapping(index = IndexName("index"))
```

If you want to retrieve the mappings of more indices, you can use `MultiIndex` or `IndexPattern`:
```scala
val requestWithIndexPattern: GetMappingRequest = getMapping(index = IndexPattern("logs-*"))
```

Executing the request returns a `GetMappingResult`, which holds the mapping of each matched index as JSON:
```scala
import zio._
import zio.elasticsearch.result.GetMappingResult
import zio.json.ast.Json

val result: RIO[Elasticsearch, GetMappingResult] = Elasticsearch.execute(getMapping(index = IndexName("index")))

// the mapping of one index, or `None` if the request did not match it
val mapping: RIO[Elasticsearch, Option[Json]] = result.map(_.mapping(IndexName("index")))

// the mappings of all matched indices, by index name
val allMappings: RIO[Elasticsearch, Map[String, Json]] = result.map(_.allMappings)
```

The mappings are keyed by the names of the indices, so an index matched through an alias is found under the name of the index, not of the alias.

If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `GetMapping` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-get-mapping.html).
