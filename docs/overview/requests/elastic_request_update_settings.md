---
id: elastic_request_update_settings
title: "Update Settings Request"
description: "How to update the settings of existing Elasticsearch indices, such as replicas or refresh interval, with the UpdateSettings request in ZIO Elasticsearch."
---

This request updates the settings of one or more existing Elasticsearch indices.
Dynamic settings (for example `index.number_of_replicas` or `index.refresh_interval`) can be updated on open indices, while static settings (for example `index.codec`) can only be updated on [closed](elastic_request_close_index.md) indices.

In order to use the `UpdateSettings` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.UpdateSettingsRequest
import zio.elasticsearch.ElasticRequest.updateSettings
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
```

You can create an `UpdateSettings` request with settings given as JSON using the `updateSettings` method in the following manner:
```scala
val request: UpdateSettingsRequest =
  updateSettings(index = IndexName("index"), settings = """{ "index": { "number_of_replicas": 2, "refresh_interval": "30s" } }""")
```

If you want to update the settings of more indices, you can use `MultiIndex` or `IndexPattern`:
```scala
val requestWithIndexPattern: UpdateSettingsRequest =
  updateSettings(index = IndexPattern("logs-*"), settings = """{ "index": { "number_of_replicas": 0 } }""")
```

Executing the request returns `Unit`. If an index does not exist, the request fails with an `ElasticHttpException` of type `index_not_found_exception`.

You can find more information about `UpdateSettings` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-update-settings.html).
