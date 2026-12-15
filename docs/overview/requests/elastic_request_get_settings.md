---
id: elastic_request_get_settings
title: "Get Settings Request"
description: "How to retrieve the settings of Elasticsearch indices with the GetSettings request in ZIO Elasticsearch."
---

This request retrieves the settings of one or more Elasticsearch indices.

In order to use the `GetSettings` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.GetSettingsRequest
import zio.elasticsearch.ElasticRequest.getSettings
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create a `GetSettings` request using the `getSettings` method in the following manner:
```scala
val request: GetSettingsRequest = getSettings(index = IndexName("index"))
```

If you want to retrieve the settings of more indices, you can use `MultiIndex` or `IndexPattern`:
```scala
val requestWithMultiIndex: GetSettingsRequest = getSettings(index = MultiIndex.names(IndexName("index1"), IndexName("index2")))
```

Executing the request returns a `GetSettingsResult`, which holds the settings of each matched index as JSON, as returned by Elasticsearch (e.g. `{"index":{"number_of_replicas":"1",...}}`):
```scala
import zio._
import zio.elasticsearch.result.GetSettingsResult
import zio.json.ast.Json

val result: RIO[Elasticsearch, GetSettingsResult] = Elasticsearch.execute(getSettings(index = IndexName("index")))

// the settings of one index, or `None` if the request did not match it
val settings: RIO[Elasticsearch, Option[Json]] = result.map(_.settings(IndexName("index")))

// the settings of all matched indices, by index name
val allSettings: RIO[Elasticsearch, Map[String, Json]] = result.map(_.allSettings)
```

The settings are keyed by the names of the indices, so an index matched through an alias is found under the name of the index, not of the alias.

If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `GetSettings` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-get-settings.html).
