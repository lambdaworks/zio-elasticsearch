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

package zio.elasticsearch

import zio.Chunk
import zio.elasticsearch.mappings._

object ElasticMapping {

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.Mapping]] with the specified properties, used for creating
   * an index with [[zio.elasticsearch.ElasticRequest.createIndex]] or for adding fields to existing indices with
   * [[zio.elasticsearch.ElasticRequest.putMapping]].
   *
   * @param properties
   *   the properties (fields) of the mapping
   * @return
   *   an instance of [[zio.elasticsearch.mappings.Mapping]] that represents the mapping.
   */
  final def mapping(properties: Property*): Mapping =
    MappingOptions(properties = Chunk.fromIterable(properties), dynamic = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.BooleanProperty]] that maps the field as `boolean`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.BooleanProperty]] that represents the `boolean` property.
   */
  final def booleanProperty(field: Field[_, _]): BooleanProperty =
    BooleanPropertyOptions(name = field.toString, params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.BooleanProperty]] that maps the field as `boolean`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.BooleanProperty]] that represents the `boolean` property.
   */
  final def booleanProperty(field: String): BooleanProperty =
    BooleanPropertyOptions(name = field, params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `byte`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `byte` property.
   */
  final def byteProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "byte", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `byte`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `byte` property.
   */
  final def byteProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "byte", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.DateProperty]] that maps the field as `date`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.DateProperty]] that represents the `date` property.
   */
  final def dateProperty(field: Field[_, _]): DateProperty =
    DatePropertyOptions(name = field.toString, params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.DateProperty]] that maps the field as `date`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.DateProperty]] that represents the `date` property.
   */
  final def dateProperty(field: String): DateProperty =
    DatePropertyOptions(name = field, params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.DenseVectorProperty]] that maps the field as
   * `dense_vector`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @param dims
   *   the number of dimensions of the vectors
   * @return
   *   an instance of [[zio.elasticsearch.mappings.DenseVectorProperty]] that represents the `dense_vector` property.
   */
  final def denseVectorProperty(field: Field[_, _], dims: Int): DenseVectorProperty =
    DenseVectorPropertyOptions(name = field.toString, dims = dims)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.DenseVectorProperty]] that maps the field as `dense_vector`.
   *
   * @param field
   *   the name of the field the property maps
   * @param dims
   *   the number of dimensions of the vectors
   * @return
   *   an instance of [[zio.elasticsearch.mappings.DenseVectorProperty]] that represents the `dense_vector` property.
   */
  final def denseVectorProperty(field: String, dims: Int): DenseVectorProperty =
    DenseVectorPropertyOptions(name = field, dims = dims)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `double`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `double` property.
   */
  final def doubleProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "double", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `double`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `double` property.
   */
  final def doubleProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "double", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `float`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `float` property.
   */
  final def floatProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "float", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `float`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `float` property.
   */
  final def floatProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "float", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.GeoPointProperty]] that maps the field as
   * `geo_point`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.GeoPointProperty]] that represents the `geo_point` property.
   */
  final def geoPointProperty(field: Field[_, _]): GeoPointProperty =
    GeoPointPropertyOptions(name = field.toString, params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.GeoPointProperty]] that maps the field as `geo_point`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.GeoPointProperty]] that represents the `geo_point` property.
   */
  final def geoPointProperty(field: String): GeoPointProperty =
    GeoPointPropertyOptions(name = field, params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.GeoShapeProperty]] that maps the field as
   * `geo_shape`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.GeoShapeProperty]] that represents the `geo_shape` property.
   */
  final def geoShapeProperty(field: Field[_, _]): GeoShapeProperty =
    GeoShapePropertyOptions(name = field.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.GeoShapeProperty]] that maps the field as `geo_shape`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.GeoShapeProperty]] that represents the `geo_shape` property.
   */
  final def geoShapeProperty(field: String): GeoShapeProperty =
    GeoShapePropertyOptions(name = field)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `integer`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `integer` property.
   */
  final def integerProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "integer", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `integer`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `integer` property.
   */
  final def integerProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "integer", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.KeywordProperty]] that maps the field as `keyword`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.KeywordProperty]] that represents the `keyword` property.
   */
  final def keywordProperty(field: Field[_, _]): KeywordProperty =
    KeywordPropertyOptions(name = field.toString, params = Chunk.empty, fields = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.KeywordProperty]] that maps the field as `keyword`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.KeywordProperty]] that represents the `keyword` property.
   */
  final def keywordProperty(field: String): KeywordProperty =
    KeywordPropertyOptions(name = field, params = Chunk.empty, fields = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `long`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `long` property.
   */
  final def longProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "long", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `long`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `long` property.
   */
  final def longProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "long", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NestedProperty]] that maps the field as `nested`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @param properties
   *   the properties of the nested objects, named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NestedProperty]] that represents the `nested` property.
   */
  final def nestedProperty(field: Field[_, _], properties: Property*): NestedProperty =
    NestedPropertyOptions(name = field.toString, properties = Chunk.fromIterable(properties), dynamic = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NestedProperty]] that maps the field as `nested`.
   *
   * @param field
   *   the name of the field the property maps
   * @param properties
   *   the properties of the nested objects, named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NestedProperty]] that represents the `nested` property.
   */
  final def nestedProperty(field: String, properties: Property*): NestedProperty =
    NestedPropertyOptions(name = field, properties = Chunk.fromIterable(properties), dynamic = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.ObjectProperty]] that maps the field as `object`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @param properties
   *   the properties of the object, named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.ObjectProperty]] that represents the `object` property.
   */
  final def objectProperty(field: Field[_, _], properties: Property*): ObjectProperty =
    ObjectPropertyOptions(name = field.toString, properties = Chunk.fromIterable(properties), dynamic = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.ObjectProperty]] that maps the field as `object`.
   *
   * @param field
   *   the name of the field the property maps
   * @param properties
   *   the properties of the object, named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.ObjectProperty]] that represents the `object` property.
   */
  final def objectProperty(field: String, properties: Property*): ObjectProperty =
    ObjectPropertyOptions(name = field, properties = Chunk.fromIterable(properties), dynamic = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `short`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `short` property.
   */
  final def shortProperty(field: Field[_, _]): NumericProperty =
    NumericPropertyOptions(name = field.toString, `type` = "short", params = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.NumericProperty]] that maps the field as `short`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.NumericProperty]] that represents the `short` property.
   */
  final def shortProperty(field: String): NumericProperty =
    NumericPropertyOptions(name = field, `type` = "short", params = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.mappings.TextProperty]] that maps the field as `text`.
   *
   * @param field
   *   the type-safe field the property maps, named by its path. Inside an object or nested property, use a field of the
   *   inner type, which is named relative to it
   * @return
   *   an instance of [[zio.elasticsearch.mappings.TextProperty]] that represents the `text` property.
   */
  final def textProperty(field: Field[_, _]): TextProperty =
    TextPropertyOptions(name = field.toString, params = Chunk.empty, fields = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.mappings.TextProperty]] that maps the field as `text`.
   *
   * @param field
   *   the name of the field the property maps
   * @return
   *   an instance of [[zio.elasticsearch.mappings.TextProperty]] that represents the `text` property.
   */
  final def textProperty(field: String): TextProperty =
    TextPropertyOptions(name = field, params = Chunk.empty, fields = Chunk.empty)
}
