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

import zio.elasticsearch.ElasticPrimitive._
import zio.elasticsearch.{DocumentId, IndexName}
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/**
 * A reference to a document of a specific index, used by the [[zio.elasticsearch.query.PinnedQuery]].
 *
 * @param index
 *   the index that holds the document
 * @param id
 *   the ID of the document
 */
final case class PinnedDocument(index: IndexName, id: DocumentId) {
  private[elasticsearch] def toJson: Json =
    Obj("_index" -> IndexName.unwrap(index).toJson, "_id" -> DocumentId.unwrap(id).toJson)
}
