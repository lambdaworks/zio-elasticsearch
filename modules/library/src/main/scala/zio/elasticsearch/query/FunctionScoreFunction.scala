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

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive._
import zio.elasticsearch.Field
import zio.elasticsearch.query.DecayFunctionType._
import zio.elasticsearch.script.{Script => ScriptDefinition}
import zio.json.ast.Json
import zio.json.ast.Json.{Num, Obj, Str}
import zio.schema.Schema

sealed trait FunctionScoreFunction[-S] {

  val filter: Option[ElasticQuery[S]]

  /**
   * Sets the `filter` parameter for the [[zio.elasticsearch.query.FunctionScoreFunction]].
   *
   * @param filter
   *   the [[zio.elasticsearch.query.ElasticQuery]] used for filtering
   * @tparam S1
   *   the type of query used in filter, requires implicit [[zio.schema.Schema]] in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed enriched with the `filter` parameter.
   */
  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): FunctionScoreFunction[S1]

  /**
   * Sets the `filter` parameter for the [[zio.elasticsearch.query.FunctionScoreFunction]].
   *
   * @param filter
   *   the [[zio.elasticsearch.query.ElasticQuery]] used for filtering
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed enriched with the `filter` parameter.
   */
  def filter(filter: ElasticQuery[Any]): FunctionScoreFunction[Any]

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json
}

object FunctionScoreFunction {

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Exp]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to a
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def expDecayFunction[S](field: Field[S, _], origin: String, scale: String): DecayFunction[S] =
    DecayFunction[S](
      field = field.toString,
      decayFunctionType = Exp,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Exp]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to a
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay`
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def expDecayFunction(field: String, origin: String, scale: String): DecayFunction[Any] =
    DecayFunction[Any](
      field = field,
      decayFunctionType = Exp,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.FieldValueFactor]] using the specified parameters.
   * [[zio.elasticsearch.query.FieldValueFactor]] function allows you to use a field from a document to influence the
   * score. It is similar to using the [[zio.elasticsearch.query.ScriptScoreFunction]], however, it avoids the overhead
   * of scripting. If used on a multi-valued field, only the first value of the field is used in calculations.
   *
   * @param field
   *   the type-safe field to be extracted from the document
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def fieldValueFactor[S](field: Field[S, _]): FieldValueFactor[S] =
    FieldValueFactor[S](
      field = field.toString,
      factor = None,
      filter = None,
      modifier = None,
      missing = None,
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.FieldValueFactor]] using the specified parameters.
   * [[zio.elasticsearch.query.FieldValueFactor]] function allows you to use a field from a document to influence the
   * score. It is similar to using the [[zio.elasticsearch.query.ScriptScoreFunction]], however, it avoids the overhead
   * of scripting. If used on a multi-valued field, only the first value of the field is used in calculations.
   *
   * @param field
   *   the field to be extracted from the document
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] that represents the
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def fieldValueFactor(field: String): FieldValueFactor[Any] =
    FieldValueFactor[Any](
      field = field,
      factor = None,
      filter = None,
      modifier = None,
      missing = None,
      weight = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Gauss]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def gaussDecayFunction[S](field: Field[S, _], origin: String, scale: String): DecayFunction[S] =
    DecayFunction[S](
      field = field.toString,
      decayFunctionType = Gauss,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Gauss]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to a
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay`
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def gaussDecayFunction(field: String, origin: String, scale: String): DecayFunction[Any] =
    DecayFunction[Any](
      field = field,
      decayFunctionType = Gauss,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Linear]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def linearDecayFunction[S](field: Field[S, _], origin: String, scale: String): DecayFunction[S] =
    DecayFunction[S](
      field = field.toString,
      decayFunctionType = Linear,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DecayFunction]] with `decayFunctionType` of
   * [[zio.elasticsearch.query.DecayFunctionType.Linear]] using the specified parameters.
   * [[zio.elasticsearch.query.DecayFunction]] is used to score a document with a function that decays depending on the
   * distance of a numeric field value of the document from a user given origin. This is similar to
   * [[zio.elasticsearch.query.RangeQuery]], but with smooth edges instead of boxes.
   *
   * @param field
   *   the field for which query is specified for
   * @param origin
   *   the point of origin used for calculating distance
   * @param scale
   *   defines the distance from origin + offset at which the computed score will equal `decay`
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def linearDecayFunction(field: String, origin: String, scale: String): DecayFunction[Any] =
    DecayFunction[Any](
      field = field,
      decayFunctionType = Linear,
      origin = origin,
      scale = scale,
      decay = None,
      filter = None,
      multiValueMode = None,
      offset = None,
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RandomScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.RandomScoreFunction]] generates scores that are uniformly distributed from 0 up to but
   * not including 1. By default, it uses the internal Lucene doc IDs as a source of randomness, which is very efficient
   * but unfortunately not reproducible since documents might be renumbered by merges.
   *
   * @return
   *   an instance of [[zio.elasticsearch.query.RandomScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def randomScoreFunction(): RandomScoreFunction[Any] =
    RandomScoreFunction(filter = None, seedAndField = None, weight = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RandomScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.RandomScoreFunction]] generates scores that are uniformly distributed from 0 up to but
   * not including 1. By default, it uses the internal Lucene doc IDs as a source of randomness, which is very efficient
   * but unfortunately not reproducible since documents might be renumbered by merges.
   *
   * @param seed
   *   the final score will be computed based on this value and default value for `field` which is "_seq_no"
   * @return
   *   an instance of [[zio.elasticsearch.query.RandomScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def randomScoreFunction(seed: Long): RandomScoreFunction[Any] =
    RandomScoreFunction(filter = None, seedAndField = Some(SeedAndField(seed = seed)), weight = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RandomScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.RandomScoreFunction]] generates scores that are uniformly distributed from 0 up to but
   * not including 1. By default, it uses the internal Lucene doc IDs as a source of randomness, which is very efficient
   * but unfortunately not reproducible since documents might be renumbered by merges.
   *
   * @param seed
   *   the final score will be computed based on this value and value for field
   * @param field
   *   the type-safe field for which [[zio.elasticsearch.query.RandomScoreFunction]] is specified for
   * @return
   *   an instance of [[zio.elasticsearch.query.RandomScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def randomScoreFunction[S](seed: Long, field: Field[S, _]): RandomScoreFunction[S] =
    RandomScoreFunction[S](
      filter = None,
      seedAndField = Some(SeedAndField(seed = seed, fieldName = field.toString)),
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RandomScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.RandomScoreFunction]] generates scores that are uniformly distributed from 0 up to but
   * not including 1. By default, it uses the internal Lucene doc IDs as a source of randomness, which is very efficient
   * but unfortunately not reproducible since documents might be renumbered by merges.
   *
   * @param seed
   *   the final score will be computed based on this value and value for field
   * @param field
   *   the field value that will be used to compute final score
   * @return
   *   an instance of [[zio.elasticsearch.query.RandomScoreFunction]] that can be used in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def randomScoreFunction(seed: Long, field: String): RandomScoreFunction[Any] =
    RandomScoreFunction(
      filter = None,
      seedAndField = Some(SeedAndField(seed = seed, fieldName = field)),
      weight = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ScriptScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.ScriptScoreFunction]] function allows you to wrap another
   * [[zio.elasticsearch.query.ElasticQuery]] and customize the scoring of it optionally with a computation derived from
   * other numeric field values in the doc using a script expression.
   *
   * @param script
   *   the [[zio.elasticsearch.script.Script]] that will be used to calculate score
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreFunction]] that represents the
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def scriptScoreFunction(script: ScriptDefinition): ScriptScoreFunction[Any] =
    ScriptScoreFunction(script = script, filter = None, weight = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ScriptScoreFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.ScriptScoreFunction]] function allows you to wrap another
   * [[zio.elasticsearch.query.ElasticQuery]] and customize the scoring of it optionally with a computation derived from
   * other numeric field values in the doc using a script expression.
   *
   * @param scriptSource
   *   the script source to use and create [[zio.elasticsearch.script.Script]] that will be used to calculate score
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreFunction]] that represents the
   *   [[zio.elasticsearch.query.FunctionScoreQuery]] to be performed.
   */
  def scriptScoreFunction(scriptSource: String): ScriptScoreFunction[Any] =
    ScriptScoreFunction(script = ScriptDefinition(source = scriptSource), filter = None, weight = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.WeightFunction]] using the specified parameters.
   * [[zio.elasticsearch.query.WeightFunction]] score allows you to multiply the score by the provided `weight`.
   *
   * @param weight
   *   the non-negative number you wish to multiply the score with
   * @return
   *   an instance of [[zio.elasticsearch.query.WeightFunction]] that can be used to in
   *   [[zio.elasticsearch.query.FunctionScoreQuery]].
   */
  def weightFunction(weight: Double): WeightFunction[Any] =
    WeightFunction(weight = weight, filter = None)

}

final case class DecayFunction[S](
  field: String,
  decayFunctionType: DecayFunctionType,
  origin: String,
  scale: String,
  decay: Option[Double],
  filter: Option[ElasticQuery[S]],
  multiValueMode: Option[MultiValueMode],
  offset: Option[String],
  weight: Option[Double]
) extends FunctionScoreFunction[S] { self =>

  /**
   * Sets the `decay` parameter for the [[zio.elasticsearch.query.DecayFunction]]. It defines how documents are scored
   * at the distance given at scale. If no decay is defined, documents at the distance scale will be scored 0.5.
   *
   * @param value
   *   a non-negative real number value for the `decay` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] enriched with the `decay` parameter.
   */
  def decay(value: Double): DecayFunction[S] =
    self.copy(decay = Some(value))

  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): DecayFunction[S1] =
    self.copy(filter = Some(filter))

  def filter(filter: ElasticQuery[Any]): DecayFunction[Any] =
    self.copy(filter = Some(filter))

  /**
   * Sets the `multiValueMode` parameter for the [[zio.elasticsearch.query.DecayFunction]]. If a field used for
   * computing the decay contains multiple values, per default the value closest to the origin is chosen for determining
   * the distance. This can be changed by setting `multiValueMode`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.MultiValueMode]] value for `multiValueMode` parameter, it can have following
   *   values:
   *   - [[zio.elasticsearch.query.MultiValueMode.Avg]]
   *   - [[zio.elasticsearch.query.MultiValueMode.Max]]
   *   - [[zio.elasticsearch.query.MultiValueMode.Median]]
   *   - [[zio.elasticsearch.query.MultiValueMode.Min]]
   *   - [[zio.elasticsearch.query.MultiValueMode.Sum]]
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] enriched with the `multiValueMode` parameter.
   */
  def multiValueMode(value: MultiValueMode): DecayFunction[S] =
    self.copy(multiValueMode = Some(value))

  /**
   * Sets the `offset` parameter for the [[zio.elasticsearch.query.DecayFunction]]. If an offset is defined, the decay
   * function will only compute the decay function for documents with a distance greater than the defined offset. The
   * default is 0.
   *
   * @param value
   *   the text value for the `offset` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] enriched with the `offset` parameter.
   */
  def offset(value: String): DecayFunction[S] =
    self.copy(offset = Some(value))

  /**
   * Sets the `weight` parameter for the [[zio.elasticsearch.query.DecayFunction]]. The weight score allows you to
   * multiply the score by the provided `weight`.
   *
   * @param value
   *   a non-negative real number value for the `weight` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.DecayFunction]] enriched with the `weight` parameter.
   */
  def weight(value: Double): DecayFunction[S] =
    self.copy(weight = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      Chunk(
        Some(
          decayFunctionType.toString -> Obj(
            Chunk(
              Some(
                withPath(fieldPath, field) -> Obj(
                  Chunk(
                    Some("origin" -> Str(origin)),
                    Some("scale"  -> Str(scale)),
                    offset.map("offset" -> Str(_)),
                    decay.map("decay" -> _.toJson)
                  ).flatten
                )
              ),
              multiValueMode.map(m => "multi_value_mode" -> Str(m.toString))
            ).flatten
          )
        ),
        weight.map("weight" -> _.toJson),
        filter.map("filter" -> _.toJson(fieldPath))
      ).flatten
    )
}

final case class FieldValueFactor[S](
  field: String,
  factor: Option[Double],
  filter: Option[ElasticQuery[S]],
  modifier: Option[FieldValueFactorFunctionModifier],
  missing: Option[Double],
  weight: Option[Double]
) extends FunctionScoreFunction[S] { self =>

  /**
   * Sets the `factor` parameter for the [[zio.elasticsearch.query.FieldValueFactor]]. Optional factor to multiply the
   * field value with, defaults to 1.
   *
   * @param value
   *   a non-negative real number value for the `factor` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] enriched with the `factor` parameter.
   */
  def factor(value: Double): FieldValueFactor[S] =
    self.copy(factor = Some(value))

  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): FieldValueFactor[S1] =
    self.copy(filter = Some(filter))

  def filter(filter: ElasticQuery[Any]): FieldValueFactor[Any] =
    self.copy(filter = Some(filter))

  /**
   * Sets the `missing` parameter for the [[zio.elasticsearch.query.FieldValueFactor]]. Value used if the document does
   * not have that field. The modifier and factor are still applied to it as though it were read from the document.
   *
   * @param value
   *   a non-negative real number value for the `missing` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] enriched with the `missing` parameter.
   */
  def missing(value: Double): FieldValueFactor[S] =
    self.copy(missing = Some(value))

  /**
   * Sets the `modifier` parameter for the [[zio.elasticsearch.query.FieldValueFactor]]. Modifier to apply to the field
   * value.
   *
   * @param value
   *   the [[zio.elasticsearch.query.FieldValueFactorFunctionModifier]] value for `modifier` parameter, it can be:
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Ln]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Ln1p]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Ln2p]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Log]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Log1p]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Log2p]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.None]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Reciprocal]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Sqrt]]
   *   - [[zio.elasticsearch.query.FieldValueFactorFunctionModifier.Square]]
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] enriched with the `modifier` parameter.
   */
  def modifier(value: FieldValueFactorFunctionModifier): FieldValueFactor[S] =
    self.copy(modifier = Some(value))

  /**
   * Sets the `weight` parameter for the [[zio.elasticsearch.query.FieldValueFactor]]. The weight score allows you to
   * multiply the score by the provided `weight`.
   *
   * @param value
   *   a non-negative real number value for the `weight` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.FieldValueFactor]] enriched with the `weight` parameter.
   */
  def weight(value: Double): FieldValueFactor[S] =
    self.copy(weight = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      Chunk(
        Some(
          "field_value_factor" -> Obj(
            Chunk(
              Some("field" -> Str(withPath(fieldPath, field))),
              factor.map("factor" -> _.toJson),
              modifier.map(m => "modifier" -> Str(m.toString)),
              missing.map("missing" -> _.toJson)
            ).flatten
          )
        ),
        filter.map("filter" -> _.toJson(fieldPath)),
        weight.map("weight" -> _.toJson)
      ).flatten
    )
}

final case class RandomScoreFunction[S] private[elasticsearch] (
  filter: Option[ElasticQuery[S]],
  private[elasticsearch] val seedAndField: Option[SeedAndField],
  private[elasticsearch] val weight: Option[Double]
) extends FunctionScoreFunction[S] { self =>

  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): RandomScoreFunction[S1] =
    RandomScoreFunction(filter = Some(filter), seedAndField = seedAndField, weight = weight)

  def filter(filter: ElasticQuery[Any]): RandomScoreFunction[Any] =
    RandomScoreFunction(filter = Some(filter), seedAndField = seedAndField, weight = weight)

  /**
   * Sets the `weight` parameter for the [[zio.elasticsearch.query.ScriptScoreFunction]]. The weight score allows you to
   * multiply the score by the provided `weight`.
   *
   * @param value
   *   a non-negative real number value for the `weight` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreFunction]] enriched with the `weight` parameter.
   */
  def weight(value: Double): RandomScoreFunction[S] =
    RandomScoreFunction(filter = filter, seedAndField = seedAndField, weight = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      Chunk(
        Some(
          "random_score" -> seedAndField.fold(Obj()) { sf =>
            // Metadata fields, such as the default `_seq_no`, don't belong to the nested object.
            val field =
              if (SeedAndField.MetadataFields.contains(sf.fieldName)) sf.fieldName
              else withPath(fieldPath, sf.fieldName)
            Obj("seed" -> Num(sf.seed), "field" -> Str(field))
          }
        ),
        weight.map("weight" -> _.toJson),
        filter.map("filter" -> _.toJson(fieldPath))
      ).flatten
    )

  // On Scala 2, a private constructor does not make the synthetic `apply` and `copy` private, so they are defined
  // here to keep them out of the public API, as Scala 3 does.
  private[elasticsearch] def copy[S1](
    filter: Option[ElasticQuery[S1]],
    seedAndField: Option[SeedAndField],
    weight: Option[Double]
  ): RandomScoreFunction[S1] =
    new RandomScoreFunction(filter, seedAndField, weight)
}

object RandomScoreFunction {
  private[elasticsearch] def apply[S](
    filter: Option[ElasticQuery[S]],
    seedAndField: Option[SeedAndField],
    weight: Option[Double]
  ): RandomScoreFunction[S] =
    new RandomScoreFunction(filter, seedAndField, weight)
}

final case class ScriptScoreFunction[S] private[elasticsearch] (
  private[elasticsearch] val script: ScriptDefinition,
  filter: Option[ElasticQuery[S]],
  private[elasticsearch] val weight: Option[Double]
) extends FunctionScoreFunction[S] { self =>

  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): FunctionScoreFunction[S1] =
    ScriptScoreFunction(script = script, filter = Some(filter), weight = weight)

  def filter(filter: ElasticQuery[Any]): ScriptScoreFunction[Any] =
    ScriptScoreFunction(script = script, filter = Some(filter), weight = weight)

  /**
   * Sets the `weight` parameter for the [[zio.elasticsearch.query.RandomScoreFunction]]. The weight score allows you to
   * multiply the score by the provided `weight`.
   *
   * @param value
   *   a non-negative real number value for the `weight` parameter
   * @return
   *   an instance of [[zio.elasticsearch.query.RandomScoreFunction]] enriched with the `weight` parameter.
   */
  def weight(value: Double): ScriptScoreFunction[S] =
    ScriptScoreFunction(script = script, filter = filter, weight = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      Chunk(
        Some("script_score" -> Obj("script" -> script.toJson)),
        weight.map("weight" -> _.toJson),
        filter.map("filter" -> _.toJson(fieldPath))
      ).flatten
    )

  // On Scala 2, a private constructor does not make the synthetic `apply` and `copy` private, so they are defined
  // here to keep them out of the public API, as Scala 3 does.
  private[elasticsearch] def copy[S1](
    script: ScriptDefinition,
    filter: Option[ElasticQuery[S1]],
    weight: Option[Double]
  ): ScriptScoreFunction[S1] =
    new ScriptScoreFunction(script, filter, weight)
}

object ScriptScoreFunction {
  private[elasticsearch] def apply[S](
    script: ScriptDefinition,
    filter: Option[ElasticQuery[S]],
    weight: Option[Double]
  ): ScriptScoreFunction[S] =
    new ScriptScoreFunction(script, filter, weight)
}

final case class WeightFunction[S] private[elasticsearch] (
  private[elasticsearch] val weight: Double,
  filter: Option[ElasticQuery[S]]
) extends FunctionScoreFunction[S] { self =>

  def filter[S1 <: S: Schema](filter: ElasticQuery[S1]): FunctionScoreFunction[S1] =
    WeightFunction(weight = weight, filter = Some(filter))

  def filter(filter: ElasticQuery[Any]): FunctionScoreFunction[Any] =
    WeightFunction(weight = weight, filter = Some(filter))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      Chunk(
        Some("weight" -> weight.toJson),
        filter.map("filter" -> _.toJson(fieldPath))
      ).flatten
    )

  // On Scala 2, a private constructor does not make the synthetic `apply` and `copy` private, so they are defined
  // here to keep them out of the public API, as Scala 3 does.
  private[elasticsearch] def copy[S1](
    weight: Double,
    filter: Option[ElasticQuery[S1]]
  ): WeightFunction[S1] =
    new WeightFunction(weight, filter)
}

object WeightFunction {
  private[elasticsearch] def apply[S](
    weight: Double,
    filter: Option[ElasticQuery[S]]
  ): WeightFunction[S] =
    new WeightFunction(weight, filter)
}

sealed trait DecayFunctionType

object DecayFunctionType {
  case object Exp extends DecayFunctionType {
    override def toString: String = "exp"
  }

  case object Gauss extends DecayFunctionType {
    override def toString: String = "gauss"
  }

  case object Linear extends DecayFunctionType {
    override def toString: String = "linear"
  }
}

sealed trait FunctionScoreBoostMode

object FunctionScoreBoostMode {
  case object Avg extends FunctionScoreBoostMode {
    override def toString: String = "avg"
  }

  case object Max extends FunctionScoreBoostMode {
    override def toString: String = "max"
  }

  case object Min extends FunctionScoreBoostMode {
    override def toString: String = "min"
  }

  case object Multiply extends FunctionScoreBoostMode {
    override def toString: String = "multiply"
  }

  case object Replace extends FunctionScoreBoostMode {
    override def toString: String = "replace"
  }

  case object Sum extends FunctionScoreBoostMode {
    override def toString: String = "sum"
  }
}

sealed trait FunctionScoreScoreMode

object FunctionScoreScoreMode {
  case object Avg extends FunctionScoreScoreMode {
    override def toString: String = "avg"
  }

  case object First extends FunctionScoreScoreMode {
    override def toString: String = "first"
  }

  case object Max extends FunctionScoreScoreMode {
    override def toString: String = "max"
  }

  case object Min extends FunctionScoreScoreMode {
    override def toString: String = "min"
  }

  case object Multiply extends FunctionScoreScoreMode {
    override def toString: String = "multiply"
  }

  @deprecated(
    "Elasticsearch rejects `none` as a function_score `score_mode`. Use one of the other score modes instead.",
    "0.7.0"
  )
  case object None extends FunctionScoreScoreMode {
    override def toString: String = "none"
  }

  case object Sum extends FunctionScoreScoreMode {
    override def toString: String = "sum"
  }
}

sealed trait FieldValueFactorFunctionModifier

object FieldValueFactorFunctionModifier {
  case object Ln extends FieldValueFactorFunctionModifier {
    override def toString: String = "ln"
  }

  case object Ln1p extends FieldValueFactorFunctionModifier {
    override def toString: String = "ln1p"
  }

  case object Ln2p extends FieldValueFactorFunctionModifier {
    override def toString: String = "ln2p"
  }

  case object Log extends FieldValueFactorFunctionModifier {
    override def toString: String = "log"
  }

  case object Log1p extends FieldValueFactorFunctionModifier {
    override def toString: String = "log1p"
  }

  case object Log2p extends FieldValueFactorFunctionModifier {
    override def toString: String = "log2p"
  }

  case object None extends FieldValueFactorFunctionModifier {
    override def toString: String = "none"
  }

  case object Reciprocal extends FieldValueFactorFunctionModifier {
    override def toString: String = "reciprocal"
  }

  case object Sqrt extends FieldValueFactorFunctionModifier {
    override def toString: String = "sqrt"
  }

  case object Square extends FieldValueFactorFunctionModifier {
    override def toString: String = "square"
  }
}

sealed trait MultiValueMode

object MultiValueMode {
  case object Avg extends MultiValueMode {
    override def toString: String = "avg"
  }

  case object Max extends MultiValueMode {
    override def toString: String = "max"
  }

  case object Median extends MultiValueMode {
    override def toString: String = "median"
  }

  case object Min extends MultiValueMode {
    override def toString: String = "min"
  }

  case object Sum extends MultiValueMode {
    override def toString: String = "sum"
  }
}

private[elasticsearch] final case class SeedAndField(seed: Long, fieldName: String = SeedAndField.DefaultFieldName)

object SeedAndField {
  private final val DefaultFieldName = "_seq_no"

  /**
   * The metadata fields that `random_score` can use. They belong to the top-level document, so they are never prefixed
   * with the path of a nested query.
   */
  private[elasticsearch] final val MetadataFields: Set[String] =
    Set("_id", "_index", "_primary_term", "_routing", "_seq_no", "_version")
}
