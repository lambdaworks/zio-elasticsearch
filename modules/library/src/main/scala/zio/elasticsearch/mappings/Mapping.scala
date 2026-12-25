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
import zio.elasticsearch.result.MappingDerivationException
import zio.json.ast.Json
import zio.json.ast.Json.Obj
import zio.schema.Schema

/**
 * The mapping of an index: its properties (fields) and how fields that are not in the mapping are handled. Constructed
 * with [[zio.elasticsearch.ElasticMapping.mapping]], or derived from a `Schema` with
 * [[zio.elasticsearch.mappings.Mapping.fromSchema]].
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

object Mapping {

  /**
   * Derives a [[zio.elasticsearch.mappings.Mapping]] from the `Schema` of a document.
   *
   * Strings are mapped as `text` with a `keyword` multi-field, numbers, booleans and dates as the matching field types,
   * [[zio.elasticsearch.data.GeoPoint]] as `geo_point`, records as `object`, and optional values and collections as
   * their element type. Other types that are encoded as strings, such as `UUID` and enumerations of case objects, are
   * mapped as `keyword`. Fields annotated with `@transientField` are skipped.
   *
   * Types without an unambiguous field type (maps, eithers, tuples, enumerations with data, dynamic and recursive
   * types, and `ZonedDateTime`, which is encoded with its zone ID) must be overridden.
   *
   * `BigInt` is mapped as `long`, so it must be overridden, for example as `keyword`, if values outside of the `long`
   * range are expected.
   *
   * @param overrides
   *   the properties to use instead of the derived ones, matched to the fields of the document by their paths. An
   *   `object` or `nested` property keeps the derived properties of the field, with its own properties overriding them.
   *   When the same field is overridden more than once, the last override wins
   * @tparam A
   *   the type of the document. An implicit `Schema` instance must be in scope
   * @return
   *   the derived [[zio.elasticsearch.mappings.Mapping]], or a [[zio.elasticsearch.result.MappingDerivationException]]
   *   that describes all fields that must be overridden and all overrides that do not match any field.
   */
  def fromSchema[A](overrides: Property*)(implicit
    schema: Schema[A]
  ): Either[MappingDerivationException, Mapping] =
    MappingDerivation.derive(schema, Chunk.fromIterable(overrides))
}

private[elasticsearch] final case class MappingOptions(properties: Chunk[Property], dynamic: Option[DynamicMapping])
    extends Mapping { self =>

  def dynamic(value: DynamicMapping): Mapping =
    self.copy(dynamic = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(Property.objectParams(properties, dynamic))
}
