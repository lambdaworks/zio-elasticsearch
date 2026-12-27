---
id: elastic_query_script
title: "Script Query"
description: "How to filter documents with a script using the Elasticsearch Script query in ZIO Elasticsearch."
---

The `Script` query filters documents based on a provided script.

In order to use the `Script` query import the following:
```scala
import zio.elasticsearch.query.ScriptQuery
import zio.elasticsearch.ElasticQuery
import zio.elasticsearch.script.Script
```

You can create a `Script` query using the `script` method this way:
```scala
val query: ScriptQuery = ElasticQuery.script(Script("doc['day_of_week'].value > params['day']").params("day" -> 2))
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost: ScriptQuery = ElasticQuery.script(Script("doc['day_of_week'].value > 2")).boost(2.0)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: ScriptQuery =
  ElasticQuery.script(Script("doc['day_of_week'].value > 2")).name("name")
```

You can find more information about `Script` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-script-query.html).
