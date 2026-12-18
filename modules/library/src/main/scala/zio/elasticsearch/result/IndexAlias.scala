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

package zio.elasticsearch.result

import zio.elasticsearch.Routing
import zio.json.ast.Json

/**
 * An alias of an index, as returned by the [[zio.elasticsearch.ElasticRequest.GetAliasesRequest]].
 *
 * @param index
 *   the name of the index the alias points to
 * @param alias
 *   the name of the alias
 * @param filter
 *   the query that limits the documents the alias can access, if the alias has one
 * @param indexRouting
 *   the routing value used for indexing through the alias, if the alias has one
 * @param searchRouting
 *   the routing value used for searching through the alias, if the alias has one
 * @param isWriteIndex
 *   whether the index is the write index of the alias, if it was set explicitly
 */
final case class IndexAlias(
  index: String,
  alias: String,
  filter: Option[Json] = None,
  indexRouting: Option[Routing] = None,
  searchRouting: Option[Routing] = None,
  isWriteIndex: Option[Boolean] = None
)
