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
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.mappings.Property.{json, objectParams, set}
import zio.elasticsearch.mappings.options._
import zio.json.ast.Json
import zio.json.ast.Json.{Obj, Str}

/**
 * A property (field) of a [[zio.elasticsearch.mappings.Mapping]]. Constructed with the methods of
 * [[zio.elasticsearch.ElasticMapping]].
 */
sealed trait Property {
  private[elasticsearch] def name: String

  private[elasticsearch] def toJson: Json
}

/**
 * A property that can be used as a multi-field of a `keyword` or `text` property: any property except `object`,
 * `nested`, `dense_vector` and `geo_shape` ones, which Elasticsearch does not accept as multi-fields, and except
 * `keyword` and `text` properties that have multi-fields themselves, since a multi-field cannot have multi-fields.
 */
sealed trait LeafProperty extends Property

object Property {

  private[mappings] def json(`type`: String, params: Chunk[(String, Json)]): Json =
    Obj(("type" -> Str(`type`)) +: params)

  private[mappings] def json(`type`: String, params: Chunk[(String, Json)], fields: Chunk[LeafProperty]): Json =
    json(`type`, if (fields.isEmpty) params else params :+ ("fields" -> toJson(fields)))

  private[mappings] def objectParams(
    properties: Chunk[Property],
    dynamic: Option[DynamicMapping]
  ): Chunk[(String, Json)] =
    Chunk(dynamic.map(value => "dynamic" -> Str(value.value)), Some("properties" -> toJson(properties))).flatten

  private[mappings] def set(params: Chunk[(String, Json)], name: String, value: Json): Chunk[(String, Json)] =
    params.indexWhere(_._1 == name) match {
      case -1    => params :+ (name -> value)
      case index => params.updated(index, name -> value)
    }

  private[mappings] def rename(property: Property, name: String): Property =
    property match {
      case property: BooleanPropertyOptions           => property.copy(name = name)
      case property: DatePropertyOptions              => property.copy(name = name)
      case property: DenseVectorPropertyOptions       => property.copy(name = name)
      case property: GeoPointPropertyOptions          => property.copy(name = name)
      case property: GeoShapePropertyOptions          => property.copy(name = name)
      case property: KeywordPropertyOptions           => property.copy(name = name)
      case property: KeywordPropertyWithFieldsOptions => property.copy(name = name)
      case property: NestedPropertyOptions            => property.copy(name = name)
      case property: NumericPropertyOptions           => property.copy(name = name)
      case property: ObjectPropertyOptions            => property.copy(name = name)
      case property: TextPropertyOptions              => property.copy(name = name)
      case property: TextPropertyWithFieldsOptions    => property.copy(name = name)
    }

  /**
   * Encodes the properties by name. When several properties have the same name, the last one wins.
   */
  private[elasticsearch] def toJson(properties: Chunk[Property]): Json =
    Obj(properties.foldLeft(Chunk.empty[(String, Json)])((acc, property) => set(acc, property.name, property.toJson)))
}

sealed trait BooleanProperty
    extends LeafProperty
    with HasDocValues[BooleanProperty]
    with HasIndex[BooleanProperty]
    with HasStore[BooleanProperty]

private[elasticsearch] final case class BooleanPropertyOptions(name: String, params: Chunk[(String, Json)])
    extends BooleanProperty { self =>

  def docValues(value: Boolean): BooleanProperty =
    self.copy(params = set(params, "doc_values", value.toJson))

  def index(value: Boolean): BooleanProperty =
    self.copy(params = set(params, "index", value.toJson))

  def store(value: Boolean): BooleanProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("boolean", params)
}

sealed trait DateProperty
    extends LeafProperty
    with HasDocValues[DateProperty]
    with HasIndex[DateProperty]
    with HasStore[DateProperty] {

  /**
   * Sets the `format` parameter of this [[zio.elasticsearch.mappings.DateProperty]], the date formats that values of
   * the field are parsed with.
   *
   * @param value
   *   one or more date formats separated by `||`, for example `yyyy-MM-dd||epoch_millis`
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.DateProperty]] enriched with the `format` parameter.
   */
  def format(value: String): DateProperty
}

private[elasticsearch] final case class DatePropertyOptions(name: String, params: Chunk[(String, Json)])
    extends DateProperty { self =>

  def docValues(value: Boolean): DateProperty =
    self.copy(params = set(params, "doc_values", value.toJson))

  def format(value: String): DateProperty =
    self.copy(params = set(params, "format", value.toJson))

  def index(value: Boolean): DateProperty =
    self.copy(params = set(params, "index", value.toJson))

  def store(value: Boolean): DateProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("date", params)
}

sealed trait DenseVectorProperty extends Property

private[elasticsearch] final case class DenseVectorPropertyOptions(name: String, dims: Int)
    extends DenseVectorProperty {

  private[elasticsearch] def toJson: Json =
    json("dense_vector", Chunk("dims" -> dims.toJson))
}

sealed trait GeoPointProperty
    extends LeafProperty
    with HasDocValues[GeoPointProperty]
    with HasIndex[GeoPointProperty]
    with HasStore[GeoPointProperty]

private[elasticsearch] final case class GeoPointPropertyOptions(name: String, params: Chunk[(String, Json)])
    extends GeoPointProperty { self =>

  def docValues(value: Boolean): GeoPointProperty =
    self.copy(params = set(params, "doc_values", value.toJson))

  def index(value: Boolean): GeoPointProperty =
    self.copy(params = set(params, "index", value.toJson))

  def store(value: Boolean): GeoPointProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("geo_point", params)
}

sealed trait GeoShapeProperty extends Property

private[elasticsearch] final case class GeoShapePropertyOptions(name: String) extends GeoShapeProperty {

  private[elasticsearch] def toJson: Json =
    json("geo_shape", Chunk.empty)
}

private[elasticsearch] sealed trait KeywordPropertyBase[P <: KeywordPropertyBase[P]]
    extends Property
    with HasDocValues[P]
    with HasFields[KeywordPropertyWithFields]
    with HasIndex[P]
    with HasStore[P] {

  /**
   * Sets the `ignore_above` parameter of this [[zio.elasticsearch.mappings.KeywordProperty]]: strings longer than this
   * are not indexed.
   *
   * @param value
   *   the maximum length, in characters, of an indexed string
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.KeywordProperty]] enriched with the `ignore_above` parameter.
   */
  def ignoreAbove(value: Int): P

  /**
   * Sets the `normalizer` parameter of this [[zio.elasticsearch.mappings.KeywordProperty]], the normalizer applied to
   * values before they are indexed and to query terms, for example `lowercase`.
   *
   * @param value
   *   the name of the normalizer
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.KeywordProperty]] enriched with the `normalizer` parameter.
   */
  def normalizer(value: String): P
}

/**
 * A `keyword` property without multi-fields, which can itself be a multi-field.
 */
sealed trait KeywordProperty extends LeafProperty with KeywordPropertyBase[KeywordProperty]

/**
 * A `keyword` property with multi-fields. It cannot be a multi-field, since a multi-field cannot have multi-fields.
 */
sealed trait KeywordPropertyWithFields extends KeywordPropertyBase[KeywordPropertyWithFields]

private[elasticsearch] final case class KeywordPropertyOptions(name: String, params: Chunk[(String, Json)])
    extends KeywordProperty { self =>

  def docValues(value: Boolean): KeywordProperty =
    self.copy(params = set(params, "doc_values", value.toJson))

  def fields(field: LeafProperty, fields: LeafProperty*): KeywordPropertyWithFields =
    KeywordPropertyWithFieldsOptions(name = name, params = params, fields = field +: Chunk.fromIterable(fields))

  def ignoreAbove(value: Int): KeywordProperty =
    self.copy(params = set(params, "ignore_above", value.toJson))

  def index(value: Boolean): KeywordProperty =
    self.copy(params = set(params, "index", value.toJson))

  def normalizer(value: String): KeywordProperty =
    self.copy(params = set(params, "normalizer", value.toJson))

  def store(value: Boolean): KeywordProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("keyword", params)
}

private[elasticsearch] final case class KeywordPropertyWithFieldsOptions(
  name: String,
  params: Chunk[(String, Json)],
  fields: Chunk[LeafProperty]
) extends KeywordPropertyWithFields { self =>

  def docValues(value: Boolean): KeywordPropertyWithFields =
    self.copy(params = set(params, "doc_values", value.toJson))

  def fields(field: LeafProperty, fields: LeafProperty*): KeywordPropertyWithFields =
    self.copy(fields = self.fields ++ (field +: fields))

  def ignoreAbove(value: Int): KeywordPropertyWithFields =
    self.copy(params = set(params, "ignore_above", value.toJson))

  def index(value: Boolean): KeywordPropertyWithFields =
    self.copy(params = set(params, "index", value.toJson))

  def normalizer(value: String): KeywordPropertyWithFields =
    self.copy(params = set(params, "normalizer", value.toJson))

  def store(value: Boolean): KeywordPropertyWithFields =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("keyword", params, fields)
}

sealed trait NestedProperty extends Property {

  /**
   * Sets how fields of a nested object that are not in the mapping are handled.
   *
   * @param value
   *   the [[zio.elasticsearch.mappings.DynamicMapping]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.NestedProperty]] enriched with the `dynamic` parameter.
   */
  def dynamic(value: DynamicMapping): NestedProperty
}

private[elasticsearch] final case class NestedPropertyOptions(
  name: String,
  properties: Chunk[Property],
  dynamic: Option[DynamicMapping]
) extends NestedProperty { self =>

  def dynamic(value: DynamicMapping): NestedProperty =
    self.copy(dynamic = Some(value))

  private[elasticsearch] def toJson: Json =
    json("nested", objectParams(properties, dynamic))
}

sealed trait NumericProperty
    extends LeafProperty
    with HasDocValues[NumericProperty]
    with HasIndex[NumericProperty]
    with HasStore[NumericProperty]

private[elasticsearch] final case class NumericPropertyOptions(
  name: String,
  `type`: String,
  params: Chunk[(String, Json)]
) extends NumericProperty { self =>

  def docValues(value: Boolean): NumericProperty =
    self.copy(params = set(params, "doc_values", value.toJson))

  def index(value: Boolean): NumericProperty =
    self.copy(params = set(params, "index", value.toJson))

  def store(value: Boolean): NumericProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json(`type`, params)
}

sealed trait ObjectProperty extends Property {

  /**
   * Sets how fields of an object that are not in the mapping are handled.
   *
   * @param value
   *   the [[zio.elasticsearch.mappings.DynamicMapping]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.ObjectProperty]] enriched with the `dynamic` parameter.
   */
  def dynamic(value: DynamicMapping): ObjectProperty
}

private[elasticsearch] final case class ObjectPropertyOptions(
  name: String,
  properties: Chunk[Property],
  dynamic: Option[DynamicMapping]
) extends ObjectProperty { self =>

  def dynamic(value: DynamicMapping): ObjectProperty =
    self.copy(dynamic = Some(value))

  private[elasticsearch] def toJson: Json =
    json("object", objectParams(properties, dynamic))
}

private[elasticsearch] sealed trait TextPropertyBase[P <: TextPropertyBase[P]]
    extends Property
    with HasFields[TextPropertyWithFields]
    with HasIndex[P]
    with HasStore[P] {

  /**
   * Sets the `analyzer` parameter of this [[zio.elasticsearch.mappings.TextProperty]], the analyzer used when values
   * are indexed and, unless a search analyzer is set, when the field is searched.
   *
   * @param value
   *   the name of the analyzer, for example `english`
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.TextProperty]] enriched with the `analyzer` parameter.
   */
  def analyzer(value: String): P

  /**
   * Sets the `search_analyzer` parameter of this [[zio.elasticsearch.mappings.TextProperty]], the analyzer used when
   * the field is searched.
   *
   * @param value
   *   the name of the analyzer, for example `standard`
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.TextProperty]] enriched with the `search_analyzer` parameter.
   */
  def searchAnalyzer(value: String): P
}

/**
 * A `text` property without multi-fields, which can itself be a multi-field.
 */
sealed trait TextProperty extends LeafProperty with TextPropertyBase[TextProperty]

/**
 * A `text` property with multi-fields. It cannot be a multi-field, since a multi-field cannot have multi-fields.
 */
sealed trait TextPropertyWithFields extends TextPropertyBase[TextPropertyWithFields]

private[elasticsearch] final case class TextPropertyOptions(name: String, params: Chunk[(String, Json)])
    extends TextProperty { self =>

  def analyzer(value: String): TextProperty =
    self.copy(params = set(params, "analyzer", value.toJson))

  def fields(field: LeafProperty, fields: LeafProperty*): TextPropertyWithFields =
    TextPropertyWithFieldsOptions(name = name, params = params, fields = field +: Chunk.fromIterable(fields))

  def index(value: Boolean): TextProperty =
    self.copy(params = set(params, "index", value.toJson))

  def searchAnalyzer(value: String): TextProperty =
    self.copy(params = set(params, "search_analyzer", value.toJson))

  def store(value: Boolean): TextProperty =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("text", params)
}

private[elasticsearch] final case class TextPropertyWithFieldsOptions(
  name: String,
  params: Chunk[(String, Json)],
  fields: Chunk[LeafProperty]
) extends TextPropertyWithFields { self =>

  def analyzer(value: String): TextPropertyWithFields =
    self.copy(params = set(params, "analyzer", value.toJson))

  def fields(field: LeafProperty, fields: LeafProperty*): TextPropertyWithFields =
    self.copy(fields = self.fields ++ (field +: fields))

  def index(value: Boolean): TextPropertyWithFields =
    self.copy(params = set(params, "index", value.toJson))

  def searchAnalyzer(value: String): TextPropertyWithFields =
    self.copy(params = set(params, "search_analyzer", value.toJson))

  def store(value: Boolean): TextPropertyWithFields =
    self.copy(params = set(params, "store", value.toJson))

  private[elasticsearch] def toJson: Json =
    json("text", params, fields)
}
