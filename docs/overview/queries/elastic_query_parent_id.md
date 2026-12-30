---
id: elastic_query_parent_id
title: "Parent ID Query"
description: "How to find child documents joined to a specific parent document with the Elasticsearch Parent ID query in ZIO Elasticsearch."
---

The `ParentId` query returns child documents joined to a specific parent document. It works on indices with a [`join`](https://www.elastic.co/docs/reference/elasticsearch/mapping-reference/parent-join) field.

To create a `ParentId` query do the following:
```scala
import zio.elasticsearch.query.ParentIdQuery
import zio.elasticsearch.ElasticQuery._

val query: ParentIdQuery = parentId(childType = "answer", id = "1")
```

To ignore an unmapped `childType` and return no documents instead of an error, use the `ignoreUnmapped` method (`ignoreUnmappedTrue` and `ignoreUnmappedFalse` are shorthands for it):
```scala
val queryWithIgnoreUnmapped: ParentIdQuery = parentId(childType = "answer", id = "1").ignoreUnmapped(true)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: ParentIdQuery =
  parentId(childType = "answer", id = "1").name("name")
```

You can find more information about `ParentId` query [here](https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-parent-id-query).
