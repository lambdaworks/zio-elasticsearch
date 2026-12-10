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

package zio.elasticsearch.executor.response

import zio.Chunk
import zio.elasticsearch.result.{IndexAlias, Item}
import zio.json.ast.Json
import zio.json.{DecoderOps, DeriveJsonDecoder, JsonDecoder, jsonField}

private[elasticsearch] final case class AliasResponse(
  filter: Option[Json],
  @jsonField("index_routing")
  indexRouting: Option[String],
  @jsonField("search_routing")
  searchRouting: Option[String],
  @jsonField("is_write_index")
  isWriteIndex: Option[Boolean]
)

private[elasticsearch] object AliasResponse {
  implicit val decoder: JsonDecoder[AliasResponse] = DeriveJsonDecoder.gen[AliasResponse]
}

private[elasticsearch] final case class IndexAliasesResponse(aliases: Json.Obj)

private[elasticsearch] object IndexAliasesResponse {
  implicit val decoder: JsonDecoder[IndexAliasesResponse] = DeriveJsonDecoder.gen[IndexAliasesResponse]
}

private[elasticsearch] object AliasesResponse {

  /**
   * Decodes the response of the get aliases API, `{"<index>": {"aliases": {"<alias>": {...}}}}`, into the aliases
   * ordered by index name and alias name. The `error` and `status` fields, which Elasticsearch adds when a requested
   * alias is missing, are ignored. Unlike the fields of indices, they are not objects, so an index named `error` or
   * `status` is still decoded.
   */
  def decode(body: String): Either[String, Chunk[IndexAlias]] =
    body.fromJson[Json.Obj].flatMap { response =>
      val indices = response.fields.filterNot { case (field, json) =>
        (field == "error" || field == "status") && json.asObject.isEmpty
      }

      indices
        .foldLeft[Either[String, Chunk[IndexAlias]]](Right(Chunk.empty)) { case (acc, (index, json)) =>
          for {
            aliases <- acc
            entry   <- json.as[IndexAliasesResponse].left.map(error => s"index [$index]: $error")
            decoded <- entry.aliases.fields.foldLeft[Either[String, Chunk[IndexAlias]]](Right(Chunk.empty)) {
                         case (acc, (alias, json)) =>
                           for {
                             aliases <- acc
                             options <- json.as[AliasResponse].left.map(error => s"alias [$index/$alias]: $error")
                           } yield aliases :+ IndexAlias(
                             index = index,
                             alias = alias,
                             filter = options.filter,
                             indexRouting = Item.toRouting(options.indexRouting),
                             searchRouting = Item.toRouting(options.searchRouting),
                             isWriteIndex = options.isWriteIndex
                           )
                       }
          } yield aliases ++ decoded
        }
        .map(_.sortBy(alias => (alias.index, alias.alias)))
    }
}

private[elasticsearch] final case class AliasActionResult(status: Int, error: Option[Json.Obj])

private[elasticsearch] object AliasActionResult {
  implicit val decoder: JsonDecoder[AliasActionResult] = DeriveJsonDecoder.gen[AliasActionResult]
}

/**
 * The response of the update aliases API. Elasticsearch 8.14 and later respond to a request with several actions with
 * `200 OK` even if some of its actions failed, with the outcome of every action in `action_results`.
 */
private[elasticsearch] final case class UpdateAliasesResponse(
  @jsonField("action_results")
  actionResults: Option[Chunk[AliasActionResult]]
)

private[elasticsearch] object UpdateAliasesResponse {
  implicit val decoder: JsonDecoder[UpdateAliasesResponse] = DeriveJsonDecoder.gen[UpdateAliasesResponse]
}
