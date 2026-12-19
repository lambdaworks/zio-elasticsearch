---
id: elastic_request_create_index
title: "Create Index Request"
description: "How to create an Elasticsearch index, optionally with settings and mappings, using the CreateIndex request in ZIO Elasticsearch."
---

This request creates a new Elasticsearch index.

In order to use the `CreateIndex` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.CreateIndexRequest
import zio.elasticsearch.ElasticRequest.createIndex
```

You can create a `CreateIndex` request using the `createIndex` method in the following manner:
```scala
// this import is required for using `IndexName`
import zio.elasticsearch._

val request: CreateIndexRequest = createIndex(index = IndexName("index"))
```

You can also create a `CreateIndex` request using the `createIndex` method with the specific definition in the following manner:
```scala
val request: CreateIndexRequest = createIndex(index = IndexName("index"), definition = """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }""")
```

You can also create a `CreateIndex` request with a typed [mapping and settings](../elastic_mapping.md):
```scala
import zio._
import zio.elasticsearch.ElasticMapping._
import zio.elasticsearch.request.IndexSettings

val indexSettings = IndexSettings.empty.numberOfShards(1).refreshInterval(30.seconds)
val indexMapping  = mapping(keywordProperty("id"), nestedProperty("subDocumentList", textProperty("name")))

val requestWithMapping: CreateIndexRequest = createIndex(index = IndexName("index"), mapping = indexMapping)
val requestWithSettings: CreateIndexRequest = createIndex(index = IndexName("index"), settings = indexSettings)
val requestWithSettingsAndMapping: CreateIndexRequest =
  createIndex(index = IndexName("index"), settings = indexSettings, mapping = indexMapping)
```

You can find more information about `CreateIndex` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/indices-create-index.html).
