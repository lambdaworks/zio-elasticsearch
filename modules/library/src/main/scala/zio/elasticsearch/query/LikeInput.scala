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
  private[elasticsearch] def toJson: Json
}
object LikeInput {

  /**
   * Sends plain text in the query's `like` or `unlike` array.
   *
   * @param value
   *   the text to analyze
   * @see
   *   [[https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-mlt-query More like this query]]
   */
  final case class Text(value: String) extends LikeInput {
    private[elasticsearch] def toJson: Json = value.toJson
  }

  /**
   * References an indexed document in the query's `like` or `unlike` array.
   *
   * @param id
   *   the document identifier
   * @param index
   *   the index containing the document. If omitted, Elasticsearch uses the index being searched.
   * @see
   *   [[https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-mlt-query More like this query]]
   */
  final case class Document(id: DocumentId, index: Option[IndexName] = None) extends LikeInput {
    private[elasticsearch] def toJson: Json = {
      val identifier = "_id" -> DocumentId.unwrap(id).toJson
      index match {
        case Some(value) => Obj("_index" -> IndexName.unwrap(value).toJson, identifier)
        case None        => Obj(identifier)
      }
    }
  }

  object Document {
    def apply(index: IndexName, id: DocumentId): Document = Document(id, Some(index))
  }
}
