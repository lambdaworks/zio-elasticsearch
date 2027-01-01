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

package zio.elasticsearch.data

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive._
import zio.elasticsearch.{DocumentId, Field, IndexName, Routing}
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/**
 * A reference to terms stored in another document, used by the [[zio.elasticsearch.query.TermsQuery]].
 *
 * @param index
 *   the index that holds the document with the terms
 * @param id
 *   the ID of the document with the terms
 * @param path
 *   the field of the document that holds the terms, as it appears in the `_source`. Multi-fields (e.g. `name.keyword`)
 *   are not part of the `_source`, so no terms are found and the query matches no documents
 * @param routing
 *   the routing of the document with the terms, needed if the document was indexed with a custom routing
 */
final case class TermsLookup(
  index: IndexName,
  id: DocumentId,
  path: String,
  routing: Option[Routing] = None
) { self =>

  /**
   * Sets the routing of the document that holds the terms.
   */
  def routing(value: Routing): TermsLookup =
    self.copy(routing = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(
      Chunk(
        Some("index" -> IndexName.unwrap(index).toJson),
        Some("id"    -> DocumentId.unwrap(id).toJson),
        Some("path"  -> path.toJson),
        routing.map(r => "routing" -> Routing.unwrap(r).toJson)
      ).flatten: _*
    )
}

object TermsLookup {

  /**
   * Creates a [[TermsLookup]] with a type-safe field that holds the terms. Use the field as it appears in the
   * `_source`, without a multi-field suffix such as `.keyword`.
   */
  def apply(index: IndexName, id: DocumentId, path: Field[_, _]): TermsLookup =
    TermsLookup(index = index, id = id, path = path.toString, routing = None)
}
