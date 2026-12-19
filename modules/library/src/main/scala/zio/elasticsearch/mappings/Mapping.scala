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

package zio.elasticsearch.mappings

import zio.Chunk
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/**
 * The mapping of an index: its properties (fields) and how fields that are not in the mapping are handled. Constructed
 * with [[zio.elasticsearch.ElasticMapping.mapping]].
 */
sealed trait Mapping {

  /**
   * Sets how fields of a document that are not in this mapping are handled.
   *
   * @param value
   *   the [[zio.elasticsearch.mappings.DynamicMapping]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.Mapping]] enriched with the `dynamic` parameter.
   */
  def dynamic(value: DynamicMapping): Mapping

  private[elasticsearch] def toJson: Json
}

private[elasticsearch] final case class MappingOptions(properties: Chunk[Property], dynamic: Option[DynamicMapping])
    extends Mapping { self =>

  def dynamic(value: DynamicMapping): Mapping =
    self.copy(dynamic = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(Property.objectParams(properties, dynamic))
}
