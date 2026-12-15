/*
 * Copyright 2022 LambdaWorks
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zio.elasticsearch.request

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.IndexSelector.IndexNameSyntax
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.request.options.HasRouting
import zio.elasticsearch.{IndexName, IndexSelector, Routing}
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}

/**
 * An action of the [[zio.elasticsearch.ElasticRequest.UpdateAliasesRequest]]. The actions of one request are applied
 * atomically, except that Elasticsearch 8.14 and later still apply the other actions if one of them fails. A `remove`
 * action with [[RemoveAliasAction.mustExist]] set to `true` fails the whole request if its alias does not exist.
 */
sealed trait AliasAction {
  private[elasticsearch] def toJson: Json
}

sealed trait AddAliasAction extends AliasAction with HasRouting[AddAliasAction] {

  /**
   * Sets the query that limits the documents the alias can access.
   *
   * @param query
   *   the [[zio.elasticsearch.query.ElasticQuery]] that the documents accessed through the alias must match
   * @return
   *   an instance of the [[AddAliasAction]] enriched with the `filter` parameter.
   */
  def filter(query: ElasticQuery[_]): AddAliasAction

  /**
   * Sets whether the index is the write index of the alias, the index that write requests sent to the alias are routed
   * to. An alias can have only one write index.
   *
   * @param value
   *   `true` if the index is the write index of the alias, `false` otherwise
   * @return
   *   an instance of the [[AddAliasAction]] enriched with the `is_write_index` parameter.
   */
  def isWriteIndex(value: Boolean): AddAliasAction
}

sealed trait RemoveAliasAction extends AliasAction {

  /**
   * Sets whether the alias must exist. If `true` and the alias does not exist, the whole request fails with an
   * `aliases_not_found_exception` and none of its actions are applied, which makes swapping an alias from one index to
   * another atomic. Otherwise, Elasticsearch 8.14 and later fail only this action and still apply the others.
   *
   * @param value
   *   `true` if the alias must exist, `false` otherwise
   * @return
   *   an instance of the [[RemoveAliasAction]] enriched with the `must_exist` parameter.
   */
  def mustExist(value: Boolean): RemoveAliasAction
}

object AliasAction {

  /**
   * Constructs an [[AddAliasAction]] that adds an alias to the specified indices. If the alias already points to an
   * index, its options for that index are replaced.
   *
   * @param index
   *   the index, indices or index pattern to add the alias to
   * @param alias
   *   the name of the alias, which follows the same rules as index names
   * @return
   *   an instance of [[AddAliasAction]] that represents the `add` action.
   */
  final def add[I: IndexSelector](index: I, alias: IndexName): AddAliasAction =
    Add(selectors = index.toSelector, alias = alias, filter = None, isWriteIndex = None, routing = None)

  /**
   * Constructs a [[RemoveAliasAction]] that removes an alias from the specified indices. The request fails with an
   * `aliases_not_found_exception` if the alias does not exist; use [[RemoveAliasAction.mustExist]] to make sure that
   * none of the other actions of the request are applied in that case.
   *
   * @param index
   *   the index, indices or index pattern to remove the alias from
   * @param alias
   *   the name of the alias to remove
   * @return
   *   an instance of [[RemoveAliasAction]] that represents the `remove` action.
   */
  final def remove[I: IndexSelector](index: I, alias: IndexName): RemoveAliasAction =
    Remove(selectors = index.toSelector, alias = alias, mustExist = None)

  /**
   * Constructs an [[AliasAction]] that deletes the specified indices. Combined with an `add` action, it swaps an index
   * for an alias atomically.
   *
   * @param index
   *   the index, indices or index pattern to delete
   * @return
   *   an instance of [[AliasAction]] that represents the `remove_index` action.
   */
  final def removeIndex[I: IndexSelector](index: I): AliasAction =
    RemoveIndex(selectors = index.toSelector)

  private[elasticsearch] final case class Add(
    selectors: String,
    alias: IndexName,
    filter: Option[ElasticQuery[_]],
    isWriteIndex: Option[Boolean],
    routing: Option[Routing]
  ) extends AddAliasAction { self =>

    def filter(query: ElasticQuery[_]): AddAliasAction =
      self.copy(filter = Some(query))

    def isWriteIndex(value: Boolean): AddAliasAction =
      self.copy(isWriteIndex = Some(value))

    def routing(value: Routing): AddAliasAction =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      Obj(
        "add" -> Obj(
          Chunk(
            Some(indicesField(selectors)),
            Some("alias" -> IndexName.unwrap(alias).toJson),
            filter.map(query => "filter" -> query.toJson(fieldPath = None)),
            routing.map(value => "routing" -> Routing.unwrap(value).toJson),
            isWriteIndex.map(value => "is_write_index" -> value.toJson)
          ).flatten
        )
      )
  }

  private[elasticsearch] final case class Remove(selectors: String, alias: IndexName, mustExist: Option[Boolean])
      extends RemoveAliasAction { self =>

    def mustExist(value: Boolean): RemoveAliasAction =
      self.copy(mustExist = Some(value))

    private[elasticsearch] def toJson: Json =
      Obj(
        "remove" -> Obj(
          Chunk(
            Some(indicesField(selectors)),
            Some("alias" -> IndexName.unwrap(alias).toJson),
            mustExist.map(value => "must_exist" -> value.toJson)
          ).flatten
        )
      )
  }

  private[elasticsearch] final case class RemoveIndex(selectors: String) extends AliasAction {
    private[elasticsearch] def toJson: Json =
      Obj("remove_index" -> Obj(indicesField(selectors)))
  }

  /**
   * Elasticsearch reads the `index` field of an action as a single index name or pattern, so several indices are sent
   * in the `indices` field. Index names and patterns cannot contain commas, so the selector is split on them.
   */
  private def indicesField(selectors: String): (String, Json) =
    selectors.split(',') match {
      case Array(index) => "index"   -> index.toJson
      case indices      => "indices" -> Arr(Chunk.fromArray(indices).map(_.toJson))
    }
}
