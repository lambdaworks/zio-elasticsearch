---
id: elastic_query_has_parent
title: "Has Parent Query"
description: "How to find child documents whose parent document matches a query with the Elasticsearch Has Parent query in ZIO Elasticsearch."
---

The `HasParent` query returns child documents whose parent document matches a provided query.

To create a `HasParent` query do the following:
```scala
import zio.elasticsearch.query.HasParentQuery
import zio.elasticsearch.ElasticQuery._

val query: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test"))
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).boost(2.0)
```

If you want to change `ignore_unmapped`, you can use `ignoreUnmapped` method:
```scala
val queryWithIgnoreUnmapped: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).ignoreUnmapped(true)
```

If you want to change `inner_hits`, you can use `innerHits` method:
```scala
import zio.elasticsearch.query.InnerHits

val queryWithInnerHits: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).innerHits(innerHits = InnerHits().from(5))
```

If you want to change `score`, you can use `withScore`, `withScoreFalse` or `withScoreTrue` method:
```scala
val queryWithScore: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).withScore(true)
val queryWithScoreFalse: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).withScoreFalse
val queryWithScoreTrue: HasParentQuery[Document] = hasParent(parentType = "parent", query = matches(Document.stringField, "test")).withScoreTrue
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: HasParentQuery[Document] =
  hasParent(parentType = "parent", query = matches(Document.stringField, "test")).name("name")
```

You can find more information about `HasParent` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-has-parent-query.html).
