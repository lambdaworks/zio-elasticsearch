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

package zio.elasticsearch.query

import zio.elasticsearch.ElasticPrimitive._
import zio.elasticsearch.{DocumentId, IndexName}
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/** A similarity example for a more_like_this query. */
sealed trait LikeInput {
  private[query] def json: Json
}
object LikeInput {

  /** Sends a plain string in the query's `like` or `unlike` array. */
  final case class Text(value: String) extends LikeInput { private[query] def json: Json = value.toJson }

  /** Sends an object with `_index` and `_id` in the query's `like` or `unlike` array. */
  final case class Document(index: IndexName, id: DocumentId) extends LikeInput {
    private[query] def json: Json =
      Obj("_index" -> IndexName.unwrap(index).toJson, "_id" -> DocumentId.unwrap(id).toJson)
  }
}
