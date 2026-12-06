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
import zio.elasticsearch.{DocumentId, IndexName, Routing}
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/**
 * A reference to a shape stored in another document, used by the [[zio.elasticsearch.query.GeoShapeQuery]].
 *
 * @param index
 *   the index that holds the document with the shape
 * @param id
 *   the ID of the document with the shape
 * @param path
 *   the field of the document that holds the shape (Elasticsearch uses `shape` when it is not set)
 * @param routing
 *   the routing of the document with the shape
 */
final case class IndexedShape(
  index: IndexName,
  id: DocumentId,
  path: Option[String] = None,
  routing: Option[Routing] = None
) { self =>

  /**
   * Sets the field of the document that holds the shape.
   */
  def path(value: String): IndexedShape =
    self.copy(path = Some(value))

  /**
   * Sets the routing of the document that holds the shape.
   */
  def routing(value: Routing): IndexedShape =
    self.copy(routing = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(
      Chunk(
        Some("index" -> IndexName.unwrap(index).toJson),
        Some("id"    -> DocumentId.unwrap(id).toJson),
        path.map("path" -> _.toJson),
        routing.map(r => "routing" -> Routing.unwrap(r).toJson)
      ).flatten: _*
    )
}
