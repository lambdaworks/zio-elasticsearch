---
id: elastic_request_aliases
title: "Index Aliases Requests"
description: "How to add, remove, retrieve and check Elasticsearch index aliases with the UpdateAliases, GetAliases, AliasExists and DeleteAlias requests in ZIO Elasticsearch."
---

An alias is a secondary name for one or more indices. Aliases are named with `IndexName`, as they follow the same naming rules as indices, and can be used wherever an index name is expected, for example in a `search` request.

## Update aliases

The `UpdateAliases` request performs one or more alias actions in a single request. The actions are built with the `AliasAction` constructors:
- `add` adds an alias to the specified indices
- `remove` removes an alias from the specified indices
- `removeIndex` deletes the specified indices

```scala
import zio.elasticsearch.ElasticRequest.UpdateAliasesRequest
import zio.elasticsearch.ElasticRequest.updateAliases
import zio.elasticsearch.request.AliasAction
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._

val request: UpdateAliasesRequest =
  updateAliases(
    AliasAction.add(index = IndexName("logs-2"), alias = IndexName("logs")),
    AliasAction.remove(index = IndexName("logs-1"), alias = IndexName("logs"))
  )
```

The indices of an action can be an index name, an index pattern or several indices:
```scala
val requestWithPattern: UpdateAliasesRequest =
  updateAliases(AliasAction.add(index = IndexPattern("logs-*"), alias = IndexName("logs")))

val requestWithMultiIndex: UpdateAliasesRequest =
  updateAliases(AliasAction.remove(index = MultiIndex.names(IndexName("logs-1"), IndexName("logs-2")), alias = IndexName("logs")))
```

If you want to limit the documents the alias can access, you can use the `filter` method:
```scala
import zio.elasticsearch.ElasticQuery.term

val requestWithFilter: UpdateAliasesRequest =
  updateAliases(AliasAction.add(index = IndexName("users"), alias = IndexName("active-users")).filter(term("active", true)))
```

If you want to change the `routing` or make the index the write index of the alias, you can use the `routing` and `isWriteIndex` methods:
```scala
val requestWithRouting: UpdateAliasesRequest =
  updateAliases(AliasAction.add(index = IndexName("users"), alias = IndexName("user-1")).routing(Routing("1")))

val requestWithWriteIndex: UpdateAliasesRequest =
  updateAliases(AliasAction.add(index = IndexName("logs-2"), alias = IndexName("logs")).isWriteIndex(true))
```

Adding an alias and deleting an index in the same request replaces the index with the alias atomically:
```scala
val swapRequest: UpdateAliasesRequest =
  updateAliases(
    AliasAction.add(index = IndexName("users-v2"), alias = IndexName("users")),
    AliasAction.removeIndex(IndexName("users"))
  )
```

If an action fails, for example because an index or an alias to remove does not exist, the request fails with an `ElasticHttpException` describing the error of the first failed action, with the whole response in its `body`. The actions of a request are applied atomically, with two exceptions: Elasticsearch 8.14 and later still apply the other actions of a request with several actions, and older versions ignore the removal of a missing alias if another action of the request succeeds.

If you want the request to fail without applying any of its actions when an alias to remove does not exist, for example to swap an alias from one index to another atomically, you can use the `mustExist` method:
```scala
val atomicSwapRequest: UpdateAliasesRequest =
  updateAliases(
    AliasAction.add(index = IndexName("logs-2"), alias = IndexName("logs")),
    AliasAction.remove(index = IndexName("logs-1"), alias = IndexName("logs")).mustExist(true)
  )
```

## Get aliases

The `GetAliases` request retrieves aliases together with their options, as a `Chunk` of `IndexAlias` ordered by index name and alias name:
```scala
import zio._
import zio.elasticsearch.ElasticRequest.{getAlias, getAliases}
import zio.elasticsearch.result.IndexAlias

// the indices the alias points to, or an empty `Chunk` if the alias does not exist
val alias: RIO[Elasticsearch, Chunk[IndexAlias]] =
  Elasticsearch.execute(getAlias(IndexName("logs")))

// the alias, if it points to the specified indices
val aliasOfIndex: RIO[Elasticsearch, Chunk[IndexAlias]] =
  Elasticsearch.execute(getAlias(index = IndexName("logs-2"), alias = IndexName("logs")))

// all aliases of the specified indices
val aliasesOfIndices: RIO[Elasticsearch, Chunk[IndexAlias]] =
  Elasticsearch.execute(getAliases(IndexPattern("logs-*")))
```

The request fails with an `ElasticHttpException` of type `index_not_found_exception` if a specified index does not exist.

## Check alias existence

The `AliasExists` request checks whether an alias exists, or whether it points to any of the specified indices:
```scala
import zio.elasticsearch.ElasticRequest.aliasExists

val exists: RIO[Elasticsearch, Boolean] =
  Elasticsearch.execute(aliasExists(IndexName("logs")))

val existsOnIndex: RIO[Elasticsearch, Boolean] =
  Elasticsearch.execute(aliasExists(index = IndexName("logs-2"), alias = IndexName("logs")))
```

## Delete alias

The `DeleteAlias` request removes an alias from the specified indices, and returns `DeletionOutcome.NotFound` if the alias or an index does not exist:
```scala
import zio.elasticsearch.ElasticRequest.deleteAlias
import zio.elasticsearch.request.DeletionOutcome

val deleted: RIO[Elasticsearch, DeletionOutcome] =
  Elasticsearch.execute(deleteAlias(index = IndexName("logs-1"), alias = IndexName("logs")))
```

You can find more information about aliases [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/aliases.html).
