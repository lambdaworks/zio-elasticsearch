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
import zio.elasticsearch.data.{GeoPoint, GeoShape, IndexedShape, PinnedDocument}
import zio.elasticsearch.query.options._
import zio.elasticsearch.query.sort.options.HasFormat
import zio.elasticsearch.script.{Script => ScriptDefinition}
import zio.elasticsearch.{DocumentId, Field}
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}
import zio.schema.Schema

import java.time.format.{DateTimeFormatter, DateTimeFormatterBuilder}
import java.time.temporal.{ChronoField, Temporal}
import java.time.{Instant, ZoneId, ZoneOffset}

sealed trait ElasticQuery[-S] { self =>
  private[elasticsearch] def toJson(fieldPath: Option[String]): Json
}

sealed trait BoolQuery[S]
    extends ElasticQuery[S]
    with HasBoost[BoolQuery[S]]
    with HasMinimumShouldMatch[BoolQuery[S]]
    with HasQueryName[BoolQuery[S]] {

  /**
   * Adds specified `filter` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must appear in matching
   * documents. Unlike `must` the score of the query will be ignored.
   *
   * @param queries
   *   the `filter` queries to be added
   * @tparam S1
   *   the type of the sub-queries, for which an implicit [[zio.schema.Schema]] is required
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `filter` queries added.
   */
  def filter[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1]

  /**
   * Adds specified `filter` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must appear in matching
   * documents. Unlike `must` the score of the query will be ignored.
   *
   * @param queries
   *   the `filter` queries to be added
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `filter` queries added.
   */
  def filter(queries: ElasticQuery[Any]*): BoolQuery[S]

  /**
   * Adds specified `must` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must appear in matching
   * documents and will contribute to the score.
   *
   * @param queries
   *   the `must` queries to be added
   * @tparam S1
   *   the type of the sub-queries, for which an implicit [[zio.schema.Schema]] is required
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `must` queries added.
   */
  def must[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1]

  /**
   * Adds specified `must` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must appear in matching
   * documents and will contribute to the score.
   *
   * @param queries
   *   the `must` queries to be added
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `must` queries added.
   */
  def must(queries: ElasticQuery[Any]*): BoolQuery[S]

  /**
   * Adds specified `must not` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must not appear in
   * matching documents.
   *
   * @param queries
   *   the `must not` queries to be added
   * @tparam S1
   *   the type of the sub-queries, for which an implicit [[zio.schema.Schema]] is required
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `must not` queries added.
   */
  def mustNot[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1]

  /**
   * Adds specified `must not` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries must not appear in
   * matching documents.
   *
   * @param queries
   *   the `must not` queries to be added
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `must not` queries added.
   */
  def mustNot(queries: ElasticQuery[Any]*): BoolQuery[S]

  /**
   * Adds specified `should` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries should appear in
   * matching documents.
   *
   * @param queries
   *   the `should` queries to be added
   * @tparam S1
   *   the type of the sub-queries, for which an implicit [[zio.schema.Schema]] is required
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `should` queries added.
   */
  def should[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1]

  /**
   * Adds specified `should` queries to the [[zio.elasticsearch.query.BoolQuery]]. These queries should appear in
   * matching documents.
   *
   * @param queries
   *   the `should` queries to be added
   * @return
   *   an instance of the [[zio.elasticsearch.query.BoolQuery]] with `should` queries added.
   */
  def should(queries: ElasticQuery[Any]*): BoolQuery[S]
}

private[elasticsearch] final case class Bool[S](
  filter: Chunk[ElasticQuery[S]],
  must: Chunk[ElasticQuery[S]],
  mustNot: Chunk[ElasticQuery[S]],
  should: Chunk[ElasticQuery[S]],
  boost: Option[Double],
  minimumShouldMatch: Option[MinimumShouldMatch],
  queryName: Option[String] = None
) extends BoolQuery[S] { self =>

  def boost(value: Double): BoolQuery[S] =
    self.copy(boost = Some(value))

  def filter[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1] =
    self.copy(filter = filter ++ queries)

  def filter(queries: ElasticQuery[Any]*): BoolQuery[S] =
    self.copy(filter = filter ++ queries)

  def minimumShouldMatch(value: MinimumShouldMatch): BoolQuery[S] =
    self.copy(minimumShouldMatch = Some(value))

  def must[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1] =
    self.copy(must = must ++ queries)

  def must(queries: ElasticQuery[Any]*): BoolQuery[S] =
    self.copy(must = must ++ queries)

  def mustNot[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1] =
    self.copy(mustNot = mustNot ++ queries)

  def mustNot(queries: ElasticQuery[Any]*): BoolQuery[S] =
    self.copy(mustNot = mustNot ++ queries)

  def name(value: String): BoolQuery[S] =
    self.copy(queryName = Some(value))

  def should[S1 <: S: Schema](queries: ElasticQuery[S1]*): BoolQuery[S1] =
    self.copy(should = should ++ queries)

  def should(queries: ElasticQuery[Any]*): BoolQuery[S] =
    self.copy(should = should ++ queries)

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val boolFields =
      Chunk(
        if (filter.nonEmpty) Some("filter" -> Arr(filter.map(_.toJson(fieldPath)))) else None,
        if (must.nonEmpty) Some("must" -> Arr(must.map(_.toJson(fieldPath)))) else None,
        if (mustNot.nonEmpty) Some("must_not" -> Arr(mustNot.map(_.toJson(fieldPath)))) else None,
        if (should.nonEmpty) Some("should" -> Arr(should.map(_.toJson(fieldPath)))) else None,
        boost.map("boost" -> _.toJson),
        minimumShouldMatch.map("minimum_should_match" -> _.toJson),
        queryName.map("_name" -> _.toJson)
      ).collect { case Some(obj) => obj }

    Obj("bool" -> Obj(boolFields))
  }
}

sealed trait BoostingQuery[S] extends ElasticQuery[S] with HasQueryName[BoostingQuery[S]]

private[elasticsearch] final case class Boosting[S](
  negativeBoost: Double,
  negativeQuery: ElasticQuery[S],
  positiveQuery: ElasticQuery[S],
  queryName: Option[String] = None
) extends BoostingQuery[S] { self =>

  def name(value: String): BoostingQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val negativeBoostJson = Obj("negative_boost" -> negativeBoost.toJson)
    val negativeQueryJson = Obj("negative" -> negativeQuery.toJson(fieldPath))
    val positiveQueryJson = Obj("positive" -> positiveQuery.toJson(fieldPath))

    val nameJson = Obj(Chunk.fromIterable(queryName.map("_name" -> _.toJson)))

    Obj("boosting" -> (negativeBoostJson merge negativeQueryJson merge positiveQueryJson merge nameJson))
  }
}

sealed trait CombinedFieldsQuery[S]
    extends ElasticQuery[S]
    with HasBoost[CombinedFieldsQuery[S]]
    with HasMinimumShouldMatch[CombinedFieldsQuery[S]]
    with HasQueryName[CombinedFieldsQuery[S]]
    with HasZeroTermsQuery[CombinedFieldsQuery[S]] {

  /**
   * Sets the `auto_generate_synonyms_phrase_query` parameter for the [[zio.elasticsearch.query.CombinedFieldsQuery]].
   * If `true`, match phrase queries are automatically created for multi-term synonyms. Defaults to `true`.
   *
   * @param value
   *   whether to create match phrase queries for multi-term synonyms
   * @return
   *   an instance of the [[zio.elasticsearch.query.CombinedFieldsQuery]] enriched with the
   *   `auto_generate_synonyms_phrase_query` parameter.
   */
  def autoGenerateSynonymsPhraseQuery(value: Boolean): CombinedFieldsQuery[S]

  /**
   * Sets the `operator` parameter for the [[zio.elasticsearch.query.CombinedFieldsQuery]], the boolean logic used to
   * interpret the terms of the query text.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.CombinedFieldsQuery]] enriched with the `operator` parameter.
   */
  def operator(value: Operator): CombinedFieldsQuery[S]
}

private[elasticsearch] final case class CombinedFields[S](
  fields: Chunk[String],
  value: String,
  autoGenerateSynonymsPhraseQuery: Option[Boolean],
  boost: Option[Double],
  minimumShouldMatch: Option[MinimumShouldMatch],
  operator: Option[Operator],
  queryName: Option[String],
  zeroTermsQuery: Option[ZeroTermsQuery]
) extends CombinedFieldsQuery[S] { self =>

  def autoGenerateSynonymsPhraseQuery(value: Boolean): CombinedFieldsQuery[S] =
    self.copy(autoGenerateSynonymsPhraseQuery = Some(value))

  def boost(value: Double): CombinedFieldsQuery[S] =
    self.copy(boost = Some(value))

  def minimumShouldMatch(value: MinimumShouldMatch): CombinedFieldsQuery[S] =
    self.copy(minimumShouldMatch = Some(value))

  def name(value: String): CombinedFieldsQuery[S] =
    self.copy(queryName = Some(value))

  def operator(value: Operator): CombinedFieldsQuery[S] =
    self.copy(operator = Some(value))

  def zeroTermsQuery(value: ZeroTermsQuery): CombinedFieldsQuery[S] =
    self.copy(zeroTermsQuery = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "combined_fields" -> Obj(
        Chunk(
          Some("query"  -> value.toJson),
          Some("fields" -> Arr(fields.map(field => withPath(fieldPath, field).toJson))),
          operator.map("operator" -> _.toString.toJson),
          minimumShouldMatch.map("minimum_should_match" -> _.toJson),
          zeroTermsQuery.map("zero_terms_query" -> _.toString.toJson),
          autoGenerateSynonymsPhraseQuery.map("auto_generate_synonyms_phrase_query" -> _.toJson),
          boost.map("boost" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait ConstantScoreQuery[S]
    extends ElasticQuery[S]
    with HasBoost[ConstantScoreQuery[S]]
    with HasQueryName[ConstantScoreQuery[S]]

private[elasticsearch] final case class ConstantScore[S](
  query: ElasticQuery[S],
  boost: Option[Double],
  queryName: Option[String] = None
) extends ConstantScoreQuery[S] { self =>

  def boost(value: Double): ConstantScoreQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): ConstantScoreQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val boostJson = boost.fold(Obj())(b => Obj("boost" -> b.toJson))

    val nameJson = Obj(Chunk.fromIterable(queryName.map("_name" -> _.toJson)))

    Obj("constant_score" -> (Obj("filter" -> query.toJson(fieldPath)) merge boostJson merge nameJson))
  }
}

sealed trait DisjunctionMaxQuery[S] extends ElasticQuery[S] with HasQueryName[DisjunctionMaxQuery[S]] {

  /**
   * Sets the `tieBreaker` parameter for the [[zio.elasticsearch.query.DisjunctionMaxQuery]]. The `tieBreaker` value is
   * a floating-point factor between 0 and 1.0 that is used to give more weight to documents that match multiple query
   * clauses. Default is 0 (which means only the highest score counts).
   *
   * @param value
   *   a number to set `tieBreaker` parameter to
   * @return
   *   an instance of the [[zio.elasticsearch.query.DisjunctionMaxQuery]] enriched with the `tieBreaker` parameter.
   */
  def tieBreaker(value: Double): DisjunctionMaxQuery[S]
}

private[elasticsearch] final case class DisjunctionMax[S](
  queries: Chunk[ElasticQuery[S]],
  tieBreaker: Option[Double],
  queryName: Option[String] = None
) extends DisjunctionMaxQuery[S] { self =>

  def name(value: String): DisjunctionMaxQuery[S] =
    self.copy(queryName = Some(value))

  def tieBreaker(value: Double): DisjunctionMaxQuery[S] =
    self.copy(tieBreaker = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val disMaxFields =
      Chunk(
        Some("queries" -> Arr(queries.map(_.toJson(fieldPath)))),
        tieBreaker.map("tie_breaker" -> _.toJson),
        queryName.map("_name" -> _.toJson)
      ).collect { case Some(obj) => obj }
    Obj("dis_max" -> Obj(disMaxFields))
  }
}

sealed trait DistanceFeatureQuery[S]
    extends ElasticQuery[S]
    with HasBoost[DistanceFeatureQuery[S]]
    with HasQueryName[DistanceFeatureQuery[S]]

private[elasticsearch] final case class DistanceFeature[S](
  field: String,
  origin: String,
  pivot: String,
  boost: Option[Double],
  queryName: Option[String]
) extends DistanceFeatureQuery[S] { self =>

  def boost(value: Double): DistanceFeatureQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): DistanceFeatureQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "distance_feature" -> Obj(
        Chunk(
          Some("field"  -> withPath(fieldPath, field).toJson),
          Some("origin" -> origin.toJson),
          Some("pivot"  -> pivot.toJson),
          boost.map("boost" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

private[elasticsearch] object DistanceFeature {

  // Elasticsearch rounds the missing parts of the origin up, so the fraction of a second is always written in full.
  // Otherwise, `10:15:30` would be read as `10:15:30.999`.
  private final val DateTimeFormat: DateTimeFormatter =
    new DateTimeFormatterBuilder()
      .append(DateTimeFormatter.ISO_LOCAL_DATE)
      .appendPattern("'T'HH:mm:ss")
      .appendFraction(ChronoField.NANO_OF_SECOND, 9, 9, true)
      .optionalStart()
      .appendOffsetId()
      .toFormatter

  def encodeOrigin(origin: Temporal): String =
    origin match {
      case instant: Instant                                             => DateTimeFormat.format(instant.atOffset(ZoneOffset.UTC))
      case dateTime if dateTime.isSupported(ChronoField.NANO_OF_SECOND) => DateTimeFormat.format(dateTime)
      case date                                                         => date.toString
    }
}

sealed trait ExistsQuery[S] extends ElasticQuery[S] with HasBoost[ExistsQuery[S]] with HasQueryName[ExistsQuery[S]]

private[elasticsearch] final case class Exists[S](
  field: String,
  boost: Option[Double],
  queryName: Option[String] = None
) extends ExistsQuery[S] { self =>

  def boost(value: Double): ExistsQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): ExistsQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val boostJson = boost.fold(Obj())(b => Obj("boost" -> b.toJson))

    val nameJson = Obj(Chunk.fromIterable(queryName.map("_name" -> _.toJson)))

    Obj("exists" -> (Obj("field" -> withPath(fieldPath, field).toJson) merge boostJson merge nameJson))
  }
}

sealed trait KNNQuery[-S] { self =>

  private[elasticsearch] def k: Int

  /**
   * Sets the `similarity` parameter for the [[zio.elasticsearch.query.KNNQuery]]. The `similarity` parameter is the
   * required minimum similarity for a vector to be considered a match. Requires Elasticsearch 8.8 or newer.
   *
   * @param value
   *   a non-negative real number used for the `similarity`
   * @return
   *   an instance of [[zio.elasticsearch.query.KNNQuery]] enriched with the `similarity` parameter.
   */
  def similarity(value: Double): KNNQuery[S]

  private[elasticsearch] def toJson: Json
}

private[elasticsearch] final case class KNN[S](
  field: String,
  k: Int,
  numCandidates: Int,
  queryVector: Chunk[Double],
  similarity: Option[Double]
) extends KNNQuery[S] { self =>

  def similarity(value: Double): KNNQuery[S] =
    self.copy(similarity = Some(value))

  private[elasticsearch] def toJson: Json = {
    val similarityJson = similarity.fold(Obj())(s => Obj("similarity" -> s.toJson))

    Obj(
      "field"          -> field.toJson,
      "query_vector"   -> Arr(queryVector.map(_.toJson)),
      "k"              -> k.toJson,
      "num_candidates" -> numCandidates.toJson
    ) merge similarityJson
  }
}

sealed trait FunctionScoreQuery[S]
    extends ElasticQuery[S]
    with HasBoost[FunctionScoreQuery[S]]
    with HasQueryName[FunctionScoreQuery[S]] {

  /**
   * Sets the `boostMode` parameter for the [[zio.elasticsearch.query.FunctionScoreQuery]]. It defines how computed
   * score is combined with score of the query.
   *
   * @param value
   *   Computed score and score of the query can be combined in following ways:
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Avg]]
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Max]]
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Min]]
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Multiply]]
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Replace]]
   *   - [[zio.elasticsearch.query.FunctionScoreBoostMode.Sum]]
   *
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `boostMode` parameter.
   */
  def boostMode(value: FunctionScoreBoostMode): FunctionScoreQuery[S]

  /**
   * Sets the `maxBoost` parameter for the [[zio.elasticsearch.query.FunctionScoreQuery]]. It restricts the new score
   * not to exceed a certain limit by setting this parameter.
   *
   * @param value
   *   a non-negative real number used for the `maxBoost`
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `maxBoost` parameter.
   */
  def maxBoost(value: Double): FunctionScoreQuery[S]

  /**
   * Sets the `minScore` parameter for the [[zio.elasticsearch.query.FunctionScoreQuery]]. To exclude documents that do
   * not meet a certain score threshold the `minScore` parameter can be set to the desired score threshold.
   *
   * @param value
   *   a non-negative real number used for the `minScore`
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `minScore` parameter.
   */
  def minScore(value: Double): FunctionScoreQuery[S]

  /**
   * Sets the `query` parameter for the [[zio.elasticsearch.query.FunctionScoreQuery]]. Represents a query to be
   * executed in elasticsearch and modified by [[zio.elasticsearch.query.FunctionScore]] parameters.
   *
   * @param value
   *   a [[zio.elasticsearch.query.ElasticQuery]] to be executed
   * @tparam S1
   *   the type of the [[zio.elasticsearch.query.ElasticQuery]] for type shrinking
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `query` parameter.
   */
  def query[S1 <: S](value: ElasticQuery[S1]): FunctionScoreQuery[S1]

  /**
   * Sets the `scoreMode` parameter for the [[zio.elasticsearch.query.FunctionScoreQuery]]. The `scoreMode` parameter
   * specifies how the computed scores are combined.
   *
   * @param value
   *   a value that we want to set `scoreMode` to, possible values are:
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.Avg]]
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.First]]
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.Max]]
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.Min]]
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.Multiply]]
   *   - [[zio.elasticsearch.query.FunctionScoreScoreMode.Sum]]
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `scoreMode` parameter.
   */
  def scoreMode(value: FunctionScoreScoreMode): FunctionScoreQuery[S]

  /**
   * Adds one or multiple [[zio.elasticsearch.query.FunctionScoreFunction]] to existing
   * [[zio.elasticsearch.query.FunctionScore]] query.
   *
   * @param functions
   *   multiple [[zio.elasticsearch.query.FunctionScoreFunction]] to be added to query
   * @tparam S1
   *   the type of the [[zio.elasticsearch.query.FunctionScoreFunction]] for type shrinking
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScoreQuery]] enriched with the `functionScoreFunctions`
   *   parameter.
   */
  def withFunctions[S1 <: S](functions: FunctionScoreFunction[S1]*): FunctionScoreQuery[S1]
}

private[elasticsearch] final case class FunctionScore[S](
  functionScoreFunctions: Chunk[FunctionScoreFunction[S]],
  boost: Option[Double],
  boostMode: Option[FunctionScoreBoostMode],
  maxBoost: Option[Double],
  minScore: Option[Double],
  query: Option[ElasticQuery[S]],
  scoreMode: Option[FunctionScoreScoreMode],
  queryName: Option[String] = None
) extends FunctionScoreQuery[S] { self =>

  def boost(value: Double): FunctionScoreQuery[S] =
    self.copy(boost = Some(value))

  def boostMode(value: FunctionScoreBoostMode): FunctionScoreQuery[S] =
    self.copy(boostMode = Some(value))

  def maxBoost(value: Double): FunctionScoreQuery[S] =
    self.copy(maxBoost = Some(value))

  def minScore(value: Double): FunctionScoreQuery[S] =
    self.copy(minScore = Some(value))

  def name(value: String): FunctionScoreQuery[S] =
    self.copy(queryName = Some(value))

  def query[S1 <: S](value: ElasticQuery[S1]): FunctionScoreQuery[S1] =
    self.copy(query = Some(value))

  def scoreMode(value: FunctionScoreScoreMode): FunctionScoreQuery[S] =
    self.copy(scoreMode = Some(value))

  def withFunctions[S1 <: S](functions: FunctionScoreFunction[S1]*): FunctionScoreQuery[S1] =
    self.copy(functionScoreFunctions = functionScoreFunctions ++ functions)

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "function_score" -> Obj(
        Chunk(
          Some("functions" -> Arr(functionScoreFunctions.map(_.toJson(fieldPath)))),
          boost.map("boost" -> _.toJson),
          boostMode.map("boost_mode" -> _.toString.toJson),
          maxBoost.map("max_boost" -> _.toJson),
          minScore.map("min_score" -> _.toJson),
          query.map("query" -> _.toJson(fieldPath)),
          scoreMode.map("score_mode" -> _.toString.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait FuzzyQuery[S] extends ElasticQuery[S] with HasBoost[FuzzyQuery[S]] with HasQueryName[FuzzyQuery[S]] {

  /**
   * Sets the `fuzziness` parameter for the [[zio.elasticsearch.query.FuzzyQuery]]. The `fuzziness` value refers to the
   * ability to find results that are similar to, but not exactly the same as, the search term or query.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] to use for the [[zio.elasticsearch.query.FuzzyQuery]]; see
   *   [[zio.elasticsearch.query.Fuzziness]] for the available variants
   * @return
   *   an instance of the [[zio.elasticsearch.query.FuzzyQuery]] enriched with the `fuzziness` parameter.
   */
  def fuzziness(value: Fuzziness): FuzzyQuery[S]

  /**
   * Sets the `maxExpansions` parameter for this [[zio.elasticsearch.query.ElasticQuery]]. The `maxExpansions` value
   * defines the maximum number of terms the fuzzy query will match before halting the search.
   *
   * @param value
   *   the positive whole number value for `maxExpansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.ElasticQuery]] enriched with the `maxExpansions` parameter.
   */
  def maxExpansions(value: Int): FuzzyQuery[S]

  /**
   * Sets the `prefixLength` parameter for this [[zio.elasticsearch.query.ElasticQuery]]. The `prefixLength` value
   * refers to the number of beginning characters left unchanged when creating expansions.
   *
   * @param value
   *   the positive whole number value for `prefixLength` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.ElasticQuery]] enriched with the `prefixLength` parameter.
   */
  def prefixLength(value: Int): FuzzyQuery[S]

  /**
   * Sets the `rewrite` parameter for the [[zio.elasticsearch.query.FuzzyQuery]]. It defines how the terms to which the
   * query expands are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.FuzzyQuery]] enriched with the `rewrite` parameter.
   */
  def rewrite(value: RewriteMethod): FuzzyQuery[S]

  /**
   * Sets the `transpositions` parameter for the [[zio.elasticsearch.query.FuzzyQuery]]. If `true`, swapping two
   * adjacent characters (e.g. `ab` and `ba`) counts as one edit, otherwise as two. Defaults to `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.FuzzyQuery]] enriched with the `transpositions` parameter.
   */
  def transpositions(value: Boolean): FuzzyQuery[S]
}

private[elasticsearch] final case class Fuzzy[S](
  field: String,
  value: String,
  fuzziness: Option[Fuzziness],
  maxExpansions: Option[Int],
  prefixLength: Option[Int],
  boost: Option[Double] = None,
  queryName: Option[String] = None,
  rewrite: Option[RewriteMethod] = None,
  transpositions: Option[Boolean] = None
) extends FuzzyQuery[S] { self =>

  def boost(value: Double): FuzzyQuery[S] =
    self.copy(boost = Some(value))

  def fuzziness(value: Fuzziness): FuzzyQuery[S] =
    self.copy(fuzziness = Some(value))

  def maxExpansions(value: Int): FuzzyQuery[S] =
    self.copy(maxExpansions = Some(value))

  def name(value: String): FuzzyQuery[S] =
    self.copy(queryName = Some(value))

  def prefixLength(value: Int): FuzzyQuery[S] =
    self.copy(prefixLength = Some(value))

  def rewrite(value: RewriteMethod): FuzzyQuery[S] =
    self.copy(rewrite = Some(value))

  def transpositions(value: Boolean): FuzzyQuery[S] =
    self.copy(transpositions = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "fuzzy" -> Obj(
        withPath(fieldPath, field) -> Obj(
          Chunk(
            Some("value" -> value.toJson),
            boost.map("boost" -> _.toJson),
            fuzziness.map("fuzziness" -> _.toString.toJson),
            maxExpansions.map("max_expansions" -> _.toJson),
            prefixLength.map("prefix_length" -> _.toJson),
            queryName.map("_name" -> _.toJson),
            rewrite.map("rewrite" -> _.toString.toJson),
            transpositions.map("transpositions" -> _.toJson)
          ).flatten
        )
      )
    )
}

sealed trait GeoBoundingBoxQuery[S]
    extends ElasticQuery[S]
    with HasBoost[GeoBoundingBoxQuery[S]]
    with HasIgnoreUnmapped[GeoBoundingBoxQuery[S]]
    with HasQueryName[GeoBoundingBoxQuery[S]]
    with HasValidationMethod[GeoBoundingBoxQuery[S]]

private[elasticsearch] final case class GeoBoundingBox[S](
  field: String,
  bottomRight: GeoPoint,
  topLeft: GeoPoint,
  boost: Option[Double],
  ignoreUnmapped: Option[Boolean],
  queryName: Option[String],
  validationMethod: Option[ValidationMethod]
) extends GeoBoundingBoxQuery[S] { self =>

  def boost(value: Double): GeoBoundingBoxQuery[S] =
    self.copy(boost = Some(value))

  def ignoreUnmapped(value: Boolean): GeoBoundingBoxQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def name(value: String): GeoBoundingBoxQuery[S] =
    self.copy(queryName = Some(value))

  def validationMethod(value: ValidationMethod): GeoBoundingBoxQuery[S] =
    self.copy(validationMethod = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "geo_bounding_box" -> Obj(
        Chunk(
          Some(
            withPath(fieldPath, field) -> Obj(
              "top_left"     -> Obj("lat" -> topLeft.lat.toJson, "lon" -> topLeft.lon.toJson),
              "bottom_right" -> Obj("lat" -> bottomRight.lat.toJson, "lon" -> bottomRight.lon.toJson)
            )
          ),
          boost.map("boost" -> _.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          queryName.map("_name" -> _.toJson),
          validationMethod.map("validation_method" -> _.toString.toJson)
        ).flatten: _*
      )
    )
}

sealed trait GeoDistanceQuery[S]
    extends ElasticQuery[S]
    with HasBoost[GeoDistanceQuery[S]]
    with HasIgnoreUnmapped[GeoDistanceQuery[S]]
    with HasQueryName[GeoDistanceQuery[S]]
    with HasValidationMethod[GeoDistanceQuery[S]] {

  /**
   * Sets the `distanceType` parameter for the [[zio.elasticsearch.query.GeoDistanceQuery]]. Defines how to compute the
   * distance.
   *
   * @param value
   *   defines how to compute the distance
   *   - [[zio.elasticsearch.query.DistanceType.Arc]]: Default algorithm
   *   - [[zio.elasticsearch.query.DistanceType.Plane]]: Faster, but inaccurate on long distances and close to the poles
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] enriched with the `distanceType` parameter.
   */
  def distanceType(value: DistanceType): GeoDistanceQuery[S]
}

private[elasticsearch] final case class GeoDistance[S](
  field: String,
  point: String,
  distance: Distance,
  distanceType: Option[DistanceType],
  queryName: Option[String],
  validationMethod: Option[ValidationMethod],
  boost: Option[Double] = None,
  ignoreUnmapped: Option[Boolean] = None
) extends GeoDistanceQuery[S] { self =>

  def boost(value: Double): GeoDistanceQuery[S] =
    self.copy(boost = Some(value))

  def distanceType(value: DistanceType): GeoDistanceQuery[S] =
    self.copy(distanceType = Some(value))

  def ignoreUnmapped(value: Boolean): GeoDistanceQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def name(value: String): GeoDistanceQuery[S] =
    self.copy(queryName = Some(value))

  def validationMethod(value: ValidationMethod): GeoDistanceQuery[S] =
    self.copy(validationMethod = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "geo_distance" -> Obj(
        Chunk(
          Some(withPath(fieldPath, field) -> point.toJson),
          Some("distance"                 -> distance.toString.toJson),
          distanceType.map("distance_type" -> _.toString.toJson),
          queryName.map("_name" -> _.toJson),
          validationMethod.map("validation_method" -> _.toString.toJson),
          boost.map("boost" -> _.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson)
        ).flatten: _*
      )
    )
}

sealed trait GeoPolygonQuery[S]
    extends ElasticQuery[S]
    with HasBoost[GeoPolygonQuery[S]]
    with HasIgnoreUnmapped[GeoPolygonQuery[S]]
    with HasQueryName[GeoPolygonQuery[S]]
    with HasValidationMethod[GeoPolygonQuery[S]]

private[elasticsearch] final case class GeoPolygon[S](
  field: String,
  points: Chunk[String],
  queryName: Option[String],
  validationMethod: Option[ValidationMethod],
  boost: Option[Double] = None,
  ignoreUnmapped: Option[Boolean] = None
) extends GeoPolygonQuery[S] { self =>

  def boost(value: Double): GeoPolygonQuery[S] =
    self.copy(boost = Some(value))

  def ignoreUnmapped(value: Boolean): GeoPolygonQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def name(value: String): GeoPolygonQuery[S] =
    self.copy(queryName = Some(value))

  def validationMethod(value: ValidationMethod): GeoPolygonQuery[S] =
    self.copy(validationMethod = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "geo_polygon" -> Obj(
        Chunk(
          Some(withPath(fieldPath, field) -> Obj("points" -> Arr(points.map(Json.Str(_)): _*))),
          queryName.map("_name" -> _.toJson),
          validationMethod.map("validation_method" -> _.toString.toJson),
          boost.map("boost" -> _.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson)
        ).flatten: _*
      )
    )
}

sealed trait GeoShapeQuery[S]
    extends ElasticQuery[S]
    with HasBoost[GeoShapeQuery[S]]
    with HasIgnoreUnmapped[GeoShapeQuery[S]]
    with HasQueryName[GeoShapeQuery[S]] {

  /**
   * Sets the `relation` parameter for the [[zio.elasticsearch.query.GeoShapeQuery]]. Defines how the shape of a
   * document has to relate to the query shape for the document to match.
   *
   * @param value
   *   the spatial relation
   *   - [[zio.elasticsearch.query.GeoShapeRelation.Intersects]]: the document shape intersects the query shape
   *     (default)
   *   - [[zio.elasticsearch.query.GeoShapeRelation.Disjoint]]: the document shape has nothing in common with the query
   *     shape
   *   - [[zio.elasticsearch.query.GeoShapeRelation.Within]]: the document shape is within the query shape
   *   - [[zio.elasticsearch.query.GeoShapeRelation.Contains]]: the document shape contains the query shape
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoShapeQuery]] enriched with the `relation` parameter.
   */
  def relation(value: GeoShapeRelation): GeoShapeQuery[S]
}

private[elasticsearch] final case class GeoShapeMatch[S](
  field: String,
  shape: Either[IndexedShape, GeoShape],
  relation: Option[GeoShapeRelation],
  boost: Option[Double],
  ignoreUnmapped: Option[Boolean],
  queryName: Option[String]
) extends GeoShapeQuery[S] { self =>

  def boost(value: Double): GeoShapeQuery[S] =
    self.copy(boost = Some(value))

  def ignoreUnmapped(value: Boolean): GeoShapeQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def name(value: String): GeoShapeQuery[S] =
    self.copy(queryName = Some(value))

  def relation(value: GeoShapeRelation): GeoShapeQuery[S] =
    self.copy(relation = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "geo_shape" -> Obj(
        Chunk(
          Some(
            withPath(fieldPath, field) -> Obj(
              Chunk(
                Some(shape.fold(s => "indexed_shape" -> s.toJson, s => "shape" -> s.toJson)),
                relation.map("relation" -> _.toString.toJson)
              ).flatten: _*
            )
          ),
          boost.map("boost" -> _.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten: _*
      )
    )
}

sealed trait HasChildQuery[S]
    extends ElasticQuery[S]
    with HasBoost[HasChildQuery[S]]
    with HasIgnoreUnmapped[HasChildQuery[S]]
    with HasInnerHits[HasChildQuery[S]]
    with HasQueryName[HasChildQuery[S]]
    with HasScoreMode[HasChildQuery[S]] {

  /**
   * Sets the `maxChildren` parameter for the [[HasChildQuery]]. Indicates maximum number of child documents that match
   * the query allowed for a returned parent document. If the parent document exceeds this limit, it is excluded from
   * the search results.
   *
   * @param value
   *   the [[scala.Int]] value for `maxChildren` parameter
   * @return
   *   an instance of [[HasChildQuery]] enriched with the `maxChildren` parameter.
   */
  def maxChildren(value: Int): HasChildQuery[S]

  /**
   * Sets the `minChildren` parameter for the [[HasChildQuery]]. Indicates minimum number of child documents that match
   * the query required to match the query for a returned parent document. If the parent document does not meet this
   * limit, it is excluded from the search results.
   *
   * @param value
   *   the whole number value for `minChildren` parameter
   * @return
   *   an instance of [[HasChildQuery]] enriched with the `minChildren` parameter.
   */
  def minChildren(value: Int): HasChildQuery[S]
}

private[elasticsearch] final case class HasChild[S](
  childType: String,
  query: ElasticQuery[S],
  ignoreUnmapped: Option[Boolean],
  innerHitsField: Option[InnerHits],
  maxChildren: Option[Int],
  minChildren: Option[Int],
  scoreMode: Option[ScoreMode],
  boost: Option[Double] = None,
  queryName: Option[String] = None
) extends HasChildQuery[S] { self =>

  def boost(value: Double): HasChildQuery[S] =
    self.copy(boost = Some(value))

  def ignoreUnmapped(value: Boolean): HasChildQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def innerHits(innerHits: InnerHits): HasChildQuery[S] =
    self.copy(innerHitsField = Some(innerHits))

  def maxChildren(value: Int): HasChildQuery[S] =
    self.copy(maxChildren = Some(value))

  def minChildren(value: Int): HasChildQuery[S] =
    self.copy(minChildren = Some(value))

  def name(value: String): HasChildQuery[S] =
    self.copy(queryName = Some(value))

  def scoreMode(value: ScoreMode): HasChildQuery[S] =
    self.copy(scoreMode = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "has_child" -> Obj(
        Chunk(
          Some("type"  -> childType.toJson),
          Some("query" -> query.toJson(None)),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          innerHitsField.map(_.toStringJsonPair(None)),
          maxChildren.map("max_children" -> _.toJson),
          minChildren.map("min_children" -> _.toJson),
          scoreMode.map("score_mode" -> _.toString.toJson),
          boost.map("boost" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait HasParentQuery[S]
    extends ElasticQuery[S]
    with HasBoost[HasParentQuery[S]]
    with HasIgnoreUnmapped[HasParentQuery[S]]
    with HasInnerHits[HasParentQuery[S]]
    with HasQueryName[HasParentQuery[S]] {

  /**
   * Sets the `score` parameter parameter for the [[HasParentQuery]]. Indicates whether the relevance score of a
   * matching parent document is aggregated into its child documents. Defaults to false.
   *
   * @param value
   *   the [[scala.Boolean]] value for `score` parameter
   * @return
   *   an instance of [[HasParentQuery]] enriched with the `score` parameter.
   */
  def withScore(value: Boolean): HasParentQuery[S]

  /**
   * Sets the `score` parameter to `false` for this [[HasParentQuery]]. Same as [[withScore]](false).
   *
   * @return
   *   an instance of [[HasParentQuery]] with the `score` value set to `false`.
   * @see
   *   #withScore
   */
  final def withScoreFalse: HasParentQuery[S] = withScore(false)

  /**
   * Sets the `score` parameter to `true` for this [[HasParentQuery]]. Same as [[withScore]](true).
   *
   * @return
   *   an instance of [[HasParentQuery]] with the `score` value set to `true`.
   * @see
   *   #withScore
   */
  final def withScoreTrue: HasParentQuery[S] = withScore(true)
}

private[elasticsearch] final case class HasParent[S](
  parentType: String,
  query: ElasticQuery[S],
  boost: Option[Double],
  ignoreUnmapped: Option[Boolean],
  innerHitsField: Option[InnerHits],
  score: Option[Boolean],
  queryName: Option[String] = None
) extends HasParentQuery[S] { self =>

  def boost(value: Double): HasParentQuery[S] =
    self.copy(boost = Some(value))

  def ignoreUnmapped(value: Boolean): HasParentQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def innerHits(innerHits: InnerHits): HasParentQuery[S] =
    self.copy(innerHitsField = Some(innerHits))

  def name(value: String): HasParentQuery[S] =
    self.copy(queryName = Some(value))

  def withScore(value: Boolean): HasParentQuery[S] =
    self.copy(score = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "has_parent" -> Obj(
        Chunk(
          Some("parent_type" -> parentType.toJson),
          Some("query"       -> query.toJson(None)),
          boost.map("boost" -> _.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          score.map("score" -> _.toJson),
          innerHitsField.map(_.toStringJsonPair(None)),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait IdsQuery[S] extends ElasticQuery[S] with HasQueryName[IdsQuery[S]]

private[elasticsearch] final case class Ids[S](
  values: Chunk[String],
  queryName: Option[String] = None
) extends IdsQuery[S] { self =>

  def name(value: String): IdsQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj("ids" -> Obj(("values" -> Arr(values.map(_.toJson))) +: Chunk.fromIterable(queryName.map("_name" -> _.toJson))))
}

sealed trait IntervalsQuery[S] extends ElasticQuery[S] with HasQueryName[IntervalsQuery[S]]

private[elasticsearch] final case class Intervals[S](
  field: String,
  rule: IntervalRule[S],
  queryName: Option[String] = None
) extends IntervalsQuery[S] { self =>

  def name(value: String): IntervalsQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "intervals" -> Obj(
        withPath(fieldPath, field) -> (rule.toJson(fieldPath) merge Obj(
          Chunk.fromIterable(queryName.map("_name" -> _.toJson))
        ))
      )
    )
}

sealed trait MatchQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[MatchQuery[S]]
    with HasBoost[MatchQuery[S]]
    with HasMinimumShouldMatch[MatchQuery[S]]
    with HasQueryName[MatchQuery[S]]
    with HasZeroTermsQuery[MatchQuery[S]] {

  /**
   * Sets the `auto_generate_synonyms_phrase_query` parameter for the [[zio.elasticsearch.query.MatchQuery]]. If `true`,
   * match phrase queries are automatically created for multi-term synonyms. Defaults to `true`.
   *
   * @param value
   *   whether to create match phrase queries for multi-term synonyms
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `auto_generate_synonyms_phrase_query`
   *   parameter.
   */
  def autoGenerateSynonymsPhraseQuery(value: Boolean): MatchQuery[S]

  /**
   * Sets the `fuzziness` parameter for the [[zio.elasticsearch.query.MatchQuery]]. It defines how different a term can
   * be from the searched one and still match. By default, terms must match exactly. Elasticsearch supports it only on
   * text and keyword fields.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `fuzziness` parameter.
   */
  def fuzziness(value: Fuzziness): MatchQuery[S]

  /**
   * Sets the `fuzzy_rewrite` parameter for the [[zio.elasticsearch.query.MatchQuery]]. It defines how the terms found
   * by fuzzy matching are scored, and it is used only when `fuzziness` is set. When `fuzzy_rewrite` is set,
   * `max_expansions` has no effect, because it limits only the default rewrite method (`top_terms_blended_freqs_N`,
   * where `N` is the value of `max_expansions`).
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `fuzzy_rewrite` parameter.
   */
  def fuzzyRewrite(value: RewriteMethod): MatchQuery[S]

  /**
   * Sets the `fuzzy_transpositions` parameter for the [[zio.elasticsearch.query.MatchQuery]]. If `true`, swapping two
   * adjacent characters (e.g. `ab` and `ba`) counts as one edit in fuzzy matching, otherwise as two. Defaults to
   * `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `fuzzy_transpositions` parameter.
   */
  def fuzzyTranspositions(value: Boolean): MatchQuery[S]

  /**
   * Sets the `lenient` parameter for the [[zio.elasticsearch.query.MatchQuery]]. If `true`, errors caused by a value
   * that does not match the type of the field (e.g. a text for a numeric field) are ignored, and no documents are
   * matched. Defaults to `false`.
   *
   * @param value
   *   whether to ignore format-based errors
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `lenient` parameter.
   */
  def lenient(value: Boolean): MatchQuery[S]

  /**
   * Sets the `max_expansions` parameter for the [[zio.elasticsearch.query.MatchQuery]]. It defines the maximum number
   * of terms to which fuzzy matching expands each searched term. It has no effect when `fuzzy_rewrite` is set, in which
   * case the number of terms can be limited with the size of the rewrite method (e.g. `RewriteMethod.TopTerms`).
   * Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `max_expansions` parameter.
   */
  def maxExpansions(value: Int): MatchQuery[S]

  /**
   * Sets the `operator` parameter for the [[zio.elasticsearch.query.MatchQuery]]. It defines whether all terms of the
   * query text have to match, or any of them. Defaults to `Operator.Or`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `operator` parameter.
   */
  def operator(value: Operator): MatchQuery[S]

  /**
   * Sets the `prefix_length` parameter for the [[zio.elasticsearch.query.MatchQuery]]. It defines the number of
   * beginning characters that fuzzy matching leaves unchanged. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `prefix_length` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchQuery]] enriched with the `prefix_length` parameter.
   */
  def prefixLength(value: Int): MatchQuery[S]
}

private[elasticsearch] final case class Match[S, A: ElasticPrimitive](
  field: String,
  value: A,
  analyzer: Option[String] = None,
  autoGenerateSynonymsPhraseQuery: Option[Boolean] = None,
  boost: Option[Double] = None,
  fuzziness: Option[Fuzziness] = None,
  fuzzyRewrite: Option[RewriteMethod] = None,
  fuzzyTranspositions: Option[Boolean] = None,
  lenient: Option[Boolean] = None,
  maxExpansions: Option[Int] = None,
  minimumShouldMatch: Option[MinimumShouldMatch] = None,
  operator: Option[Operator] = None,
  prefixLength: Option[Int] = None,
  queryName: Option[String] = None,
  zeroTermsQuery: Option[ZeroTermsQuery] = None
) extends MatchQuery[S] { self =>

  def analyzer(value: String): MatchQuery[S] =
    self.copy(analyzer = Some(value))

  def autoGenerateSynonymsPhraseQuery(value: Boolean): MatchQuery[S] =
    self.copy(autoGenerateSynonymsPhraseQuery = Some(value))

  def boost(value: Double): MatchQuery[S] =
    self.copy(boost = Some(value))

  def fuzziness(value: Fuzziness): MatchQuery[S] =
    self.copy(fuzziness = Some(value))

  def fuzzyRewrite(value: RewriteMethod): MatchQuery[S] =
    self.copy(fuzzyRewrite = Some(value))

  def fuzzyTranspositions(value: Boolean): MatchQuery[S] =
    self.copy(fuzzyTranspositions = Some(value))

  def lenient(value: Boolean): MatchQuery[S] =
    self.copy(lenient = Some(value))

  def maxExpansions(value: Int): MatchQuery[S] =
    self.copy(maxExpansions = Some(value))

  def minimumShouldMatch(value: MinimumShouldMatch): MatchQuery[S] =
    self.copy(minimumShouldMatch = Some(value))

  def name(value: String): MatchQuery[S] =
    self.copy(queryName = Some(value))

  def operator(value: Operator): MatchQuery[S] =
    self.copy(operator = Some(value))

  def prefixLength(value: Int): MatchQuery[S] =
    self.copy(prefixLength = Some(value))

  def zeroTermsQuery(value: ZeroTermsQuery): MatchQuery[S] =
    self.copy(zeroTermsQuery = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val options =
      Chunk(
        analyzer.map("analyzer" -> _.toJson),
        autoGenerateSynonymsPhraseQuery.map("auto_generate_synonyms_phrase_query" -> _.toJson),
        boost.map("boost" -> _.toJson),
        fuzziness.map("fuzziness" -> _.toString.toJson),
        fuzzyRewrite.map("fuzzy_rewrite" -> _.toString.toJson),
        fuzzyTranspositions.map("fuzzy_transpositions" -> _.toJson),
        lenient.map("lenient" -> _.toJson),
        maxExpansions.map("max_expansions" -> _.toJson),
        minimumShouldMatch.map("minimum_should_match" -> _.toJson),
        operator.map("operator" -> _.toString.toJson),
        prefixLength.map("prefix_length" -> _.toJson),
        queryName.map("_name" -> _.toJson),
        zeroTermsQuery.map("zero_terms_query" -> _.toString.toJson)
      ).flatten
    val query = if (options.isEmpty) value.toJson else Obj(("query" -> value.toJson) +: options)

    Obj("match" -> Obj(withPath(fieldPath, field) -> query))
  }
}

sealed trait MatchAllQuery extends ElasticQuery[Any] with HasBoost[MatchAllQuery] with HasQueryName[MatchAllQuery]

private[elasticsearch] final case class MatchAll(
  boost: Option[Double],
  queryName: Option[String] = None
) extends MatchAllQuery { self =>

  def boost(value: Double): MatchAllQuery =
    self.copy(boost = Some(value))

  def name(value: String): MatchAllQuery =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj("match_all" -> Obj(Chunk(boost.map("boost" -> _.toJson), queryName.map("_name" -> _.toJson)).flatten))
}

sealed trait MatchNoneQuery extends ElasticQuery[Any] with HasQueryName[MatchNoneQuery]

private[elasticsearch] final case class MatchNone(
  queryName: Option[String] = None
) extends MatchNoneQuery { self =>

  def name(value: String): MatchNoneQuery =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj("match_none" -> Obj(Chunk.fromIterable(queryName.map("_name" -> _.toJson))))
}

sealed trait MatchBooleanPrefixQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[MatchBooleanPrefixQuery[S]]
    with HasBoost[MatchBooleanPrefixQuery[S]]
    with HasMinimumShouldMatch[MatchBooleanPrefixQuery[S]]
    with HasQueryName[MatchBooleanPrefixQuery[S]] {

  /**
   * Sets the `fuzziness` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. It defines how
   * different a term can be from the searched one and still match. It is not used for the last term, which is matched
   * as a prefix. By default, terms must match exactly.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `fuzziness` parameter.
   */
  def fuzziness(value: Fuzziness): MatchBooleanPrefixQuery[S]

  /**
   * Sets the `fuzzy_rewrite` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. It defines how the
   * terms found by fuzzy matching are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `fuzzy_rewrite`
   *   parameter.
   */
  def fuzzyRewrite(value: RewriteMethod): MatchBooleanPrefixQuery[S]

  /**
   * Sets the `fuzzy_transpositions` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. If `true`,
   * swapping two adjacent characters (e.g. `ab` and `ba`) counts as one edit in fuzzy matching, otherwise as two.
   * Defaults to `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `fuzzy_transpositions`
   *   parameter.
   */
  def fuzzyTranspositions(value: Boolean): MatchBooleanPrefixQuery[S]

  /**
   * Sets the `max_expansions` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. It defines the
   * maximum number of terms to which fuzzy matching expands each term. It does not limit the last term, which is
   * matched as a prefix. Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `max_expansions`
   *   parameter.
   */
  def maxExpansions(value: Int): MatchBooleanPrefixQuery[S]

  /**
   * Sets the `operator` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. It defines whether all
   * terms of the query text have to match, or any of them. Defaults to `Operator.Or`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `operator` parameter.
   */
  def operator(value: Operator): MatchBooleanPrefixQuery[S]

  /**
   * Sets the `prefix_length` parameter for the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]]. It defines the
   * number of beginning characters that fuzzy matching leaves unchanged. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `prefix_length` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] enriched with the `prefix_length`
   *   parameter.
   */
  def prefixLength(value: Int): MatchBooleanPrefixQuery[S]
}

private[elasticsearch] final case class MatchBooleanPrefix[S, A: ElasticPrimitive](
  field: String,
  value: A,
  minimumShouldMatch: Option[MinimumShouldMatch],
  analyzer: Option[String] = None,
  boost: Option[Double] = None,
  fuzziness: Option[Fuzziness] = None,
  fuzzyRewrite: Option[RewriteMethod] = None,
  fuzzyTranspositions: Option[Boolean] = None,
  maxExpansions: Option[Int] = None,
  operator: Option[Operator] = None,
  prefixLength: Option[Int] = None,
  queryName: Option[String] = None
) extends MatchBooleanPrefixQuery[S] { self =>

  def analyzer(value: String): MatchBooleanPrefixQuery[S] =
    self.copy(analyzer = Some(value))

  def boost(value: Double): MatchBooleanPrefixQuery[S] =
    self.copy(boost = Some(value))

  def fuzziness(value: Fuzziness): MatchBooleanPrefixQuery[S] =
    self.copy(fuzziness = Some(value))

  def fuzzyRewrite(value: RewriteMethod): MatchBooleanPrefixQuery[S] =
    self.copy(fuzzyRewrite = Some(value))

  def fuzzyTranspositions(value: Boolean): MatchBooleanPrefixQuery[S] =
    self.copy(fuzzyTranspositions = Some(value))

  def maxExpansions(value: Int): MatchBooleanPrefixQuery[S] =
    self.copy(maxExpansions = Some(value))

  def minimumShouldMatch(value: MinimumShouldMatch): MatchBooleanPrefixQuery[S] =
    self.copy(minimumShouldMatch = Some(value))

  def name(value: String): MatchBooleanPrefixQuery[S] =
    self.copy(queryName = Some(value))

  def operator(value: Operator): MatchBooleanPrefixQuery[S] =
    self.copy(operator = Some(value))

  def prefixLength(value: Int): MatchBooleanPrefixQuery[S] =
    self.copy(prefixLength = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val options =
      Chunk(
        analyzer.map("analyzer" -> _.toJson),
        boost.map("boost" -> _.toJson),
        fuzziness.map("fuzziness" -> _.toString.toJson),
        fuzzyRewrite.map("fuzzy_rewrite" -> _.toString.toJson),
        fuzzyTranspositions.map("fuzzy_transpositions" -> _.toJson),
        maxExpansions.map("max_expansions" -> _.toJson),
        minimumShouldMatch.map("minimum_should_match" -> _.toJson),
        operator.map("operator" -> _.toString.toJson),
        prefixLength.map("prefix_length" -> _.toJson),
        queryName.map("_name" -> _.toJson)
      ).flatten
    val query = if (options.isEmpty) value.toJson else Obj(("query" -> value.toJson) +: options)

    Obj("match_bool_prefix" -> Obj(withPath(fieldPath, field) -> query))
  }
}

sealed trait MatchPhraseQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[MatchPhraseQuery[S]]
    with HasBoost[MatchPhraseQuery[S]]
    with HasQueryName[MatchPhraseQuery[S]]
    with HasZeroTermsQuery[MatchPhraseQuery[S]] {

  /**
   * Sets the maximum positional distance allowed between matching tokens. Defaults to zero (an exact phrase).
   * Transposing two adjacent tokens requires a slop of two.
   *
   * @param value
   *   the non-negative slop for this phrase.
   */
  def slop(value: Int): MatchPhraseQuery[S]
}

private[elasticsearch] final case class MatchPhrase[S](
  field: String,
  value: String,
  boost: Option[Double],
  slop: Option[Int] = None,
  zeroTermsQuery: Option[ZeroTermsQuery] = None,
  analyzer: Option[String] = None,
  queryName: Option[String] = None
) extends MatchPhraseQuery[S] { self =>

  def analyzer(value: String): MatchPhraseQuery[S] =
    self.copy(analyzer = Some(value))

  def boost(value: Double): MatchPhraseQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): MatchPhraseQuery[S] =
    self.copy(queryName = Some(value))

  def slop(value: Int): MatchPhraseQuery[S] =
    self.copy(slop = Some(value))

  def zeroTermsQuery(value: ZeroTermsQuery): MatchPhraseQuery[S] =
    self.copy(zeroTermsQuery = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val options =
      Chunk(
        analyzer.map("analyzer" -> _.toJson),
        boost.map("boost" -> _.toJson),
        queryName.map("_name" -> _.toJson),
        slop.map("slop" -> _.toJson),
        zeroTermsQuery.map("zero_terms_query" -> _.toString.toJson)
      ).flatten
    val query = if (options.isEmpty) value.toJson else Obj(("query" -> value.toJson) +: options)

    Obj("match_phrase" -> Obj(withPath(fieldPath, field) -> query))
  }
}

sealed trait MatchPhrasePrefixQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[MatchPhrasePrefixQuery[S]]
    with HasBoost[MatchPhrasePrefixQuery[S]]
    with HasQueryName[MatchPhrasePrefixQuery[S]]
    with HasZeroTermsQuery[MatchPhrasePrefixQuery[S]] {

  /**
   * Sets the `max_expansions` parameter for the [[zio.elasticsearch.query.MatchPhrasePrefixQuery]]. It defines the
   * maximum number of terms to which the last term, which is matched as a prefix, can be expanded. Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] enriched with the `max_expansions`
   *   parameter.
   */
  def maxExpansions(value: Int): MatchPhrasePrefixQuery[S]

  /**
   * Sets the `slop` parameter for the [[zio.elasticsearch.query.MatchPhrasePrefixQuery]]. It defines the maximum number
   * of positions allowed between the matching terms of a phrase. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `slop` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] enriched with the `slop` parameter.
   */
  def slop(value: Int): MatchPhrasePrefixQuery[S]
}

private[elasticsearch] final case class MatchPhrasePrefix[S](
  field: String,
  value: String,
  analyzer: Option[String] = None,
  boost: Option[Double] = None,
  maxExpansions: Option[Int] = None,
  queryName: Option[String] = None,
  slop: Option[Int] = None,
  zeroTermsQuery: Option[ZeroTermsQuery] = None
) extends MatchPhrasePrefixQuery[S] { self =>

  def analyzer(value: String): MatchPhrasePrefixQuery[S] =
    self.copy(analyzer = Some(value))

  def boost(value: Double): MatchPhrasePrefixQuery[S] =
    self.copy(boost = Some(value))

  def maxExpansions(value: Int): MatchPhrasePrefixQuery[S] =
    self.copy(maxExpansions = Some(value))

  def name(value: String): MatchPhrasePrefixQuery[S] =
    self.copy(queryName = Some(value))

  def slop(value: Int): MatchPhrasePrefixQuery[S] =
    self.copy(slop = Some(value))

  def zeroTermsQuery(value: ZeroTermsQuery): MatchPhrasePrefixQuery[S] =
    self.copy(zeroTermsQuery = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "match_phrase_prefix" -> Obj(
        withPath(fieldPath, field) -> Obj(
          Chunk(
            Some("query" -> value.toJson),
            analyzer.map("analyzer" -> _.toJson),
            boost.map("boost" -> _.toJson),
            maxExpansions.map("max_expansions" -> _.toJson),
            queryName.map("_name" -> _.toJson),
            slop.map("slop" -> _.toJson),
            zeroTermsQuery.map("zero_terms_query" -> _.toString.toJson)
          ).flatten
        )
      )
    )
}

sealed trait MultiMatchQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[MultiMatchQuery[S]]
    with HasBoost[MultiMatchQuery[S]]
    with HasFields[MultiMatchQuery, S]
    with HasMinimumShouldMatch[MultiMatchQuery[S]]
    with HasQueryName[MultiMatchQuery[S]]
    with HasZeroTermsQuery[MultiMatchQuery[S]] {

  /**
   * Sets the `auto_generate_synonyms_phrase_query` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. If
   * `true`, match phrase queries are automatically created for multi-term synonyms. Defaults to `true`.
   *
   * @param value
   *   whether to create match phrase queries for multi-term synonyms
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the
   *   `auto_generate_synonyms_phrase_query` parameter.
   */
  def autoGenerateSynonymsPhraseQuery(value: Boolean): MultiMatchQuery[S]

  /**
   * Sets the `fuzziness` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines how different a term
   * can be from the searched one and still match. Elasticsearch does not allow it for the `CrossFields`, `Phrase` and
   * `PhrasePrefix` types, and does not use it for the last term of the `BoolPrefix` type, which is matched as a prefix.
   * By default, terms must match exactly.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `fuzziness` parameter.
   */
  def fuzziness(value: Fuzziness): MultiMatchQuery[S]

  /**
   * Sets the `fuzzy_rewrite` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines how the terms
   * found by fuzzy matching are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `fuzzy_rewrite` parameter.
   */
  def fuzzyRewrite(value: RewriteMethod): MultiMatchQuery[S]

  /**
   * Sets the `fuzzy_transpositions` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. If `true`, swapping
   * two adjacent characters (e.g. `ab` and `ba`) counts as one edit in fuzzy matching, otherwise as two. Defaults to
   * `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `fuzzy_transpositions`
   *   parameter.
   */
  def fuzzyTranspositions(value: Boolean): MultiMatchQuery[S]

  /**
   * Sets the `lenient` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. If `true`, errors caused by a
   * value that does not match the type of the field (e.g. a text for a numeric field) are ignored. Defaults to `false`.
   *
   * @param value
   *   whether to ignore format-based errors
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `lenient` parameter.
   */
  def lenient(value: Boolean): MultiMatchQuery[S]

  /**
   * Sets the `type` parameter for this [[zio.elasticsearch.query.ElasticQuery]]. The `type` parameter decides the way
   * [[zio.elasticsearch.query.ElasticQuery]] is executed internally.
   *
   * @param matchingType
   *   the [[zio.elasticsearch.query.MultiMatchType]] value of 'type' parameter, possible values are:
   *   - [[zio.elasticsearch.query.MultiMatchType.BestFields]]: runs a [[zio.elasticsearch.query.MatchQuery]] on each
   *     field and uses the score of the single best matching field
   *   - [[zio.elasticsearch.query.MultiMatchType.BoolPrefix]]: runs a
   *     [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] on each field and combines the score from each field
   *   - [[zio.elasticsearch.query.MultiMatchType.CrossFields]]: looks for each word in any field
   *   - [[zio.elasticsearch.query.MultiMatchType.MostFields]]: runs a [[zio.elasticsearch.query.MatchQuery]] on each
   *     field and combines the score from each field
   *   - [[zio.elasticsearch.query.MultiMatchType.Phrase]]: runs a [[zio.elasticsearch.query.MatchPhraseQuery]] on each
   *     field and uses the score of the single best matching field
   *   - [[zio.elasticsearch.query.MultiMatchType.PhrasePrefix]]: runs a
   *     [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] on each field and uses the score of the single best matching
   *     field
   * @return
   *   an instance of the [[zio.elasticsearch.query.ElasticQuery]] enriched with the `type` parameter.
   */
  def matchingType(matchingType: MultiMatchType): MultiMatchQuery[S]

  /**
   * Sets the `max_expansions` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines the maximum
   * number of terms to which a term can be expanded. It does not limit the last term of the `BoolPrefix` type, which is
   * matched as a prefix. Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `max_expansions` parameter.
   */
  def maxExpansions(value: Int): MultiMatchQuery[S]

  /**
   * Sets the `operator` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines whether all terms of
   * the query text have to match, or any of them. Defaults to `Operator.Or`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `operator` parameter.
   */
  def operator(value: Operator): MultiMatchQuery[S]

  /**
   * Sets the `prefix_length` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines the number of
   * beginning characters that fuzzy matching leaves unchanged. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `prefix_length` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `prefix_length` parameter.
   */
  def prefixLength(value: Int): MultiMatchQuery[S]

  /**
   * Sets the `slop` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It defines the maximum number of
   * positions allowed between the matching terms of a phrase, and it is used only for the `Phrase` and `PhrasePrefix`
   * types. Elasticsearch does not allow it for the `BoolPrefix` type. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `slop` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `slop` parameter.
   */
  def slop(value: Int): MultiMatchQuery[S]

  /**
   * Sets the `tie_breaker` parameter for the [[zio.elasticsearch.query.MultiMatchQuery]]. It is a number between `0`
   * and `1` by which the scores of the fields other than the best matching one are multiplied before they are added to
   * its score. The default depends on the type: it is `1` for `BoolPrefix` and `MostFields`, so the scores of all
   * fields are fully added, and `0` for the other types, so only the best matching field counts.
   *
   * @param value
   *   a number to set the `tie_breaker` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.MultiMatchQuery]] enriched with the `tie_breaker` parameter.
   */
  def tieBreaker(value: Double): MultiMatchQuery[S]
}

private[elasticsearch] final case class MultiMatch[S](
  fields: Chunk[String],
  value: String,
  boost: Option[Double],
  matchingType: Option[MultiMatchType],
  minimumShouldMatch: Option[MinimumShouldMatch],
  analyzer: Option[String] = None,
  autoGenerateSynonymsPhraseQuery: Option[Boolean] = None,
  fuzziness: Option[Fuzziness] = None,
  fuzzyRewrite: Option[RewriteMethod] = None,
  fuzzyTranspositions: Option[Boolean] = None,
  lenient: Option[Boolean] = None,
  maxExpansions: Option[Int] = None,
  operator: Option[Operator] = None,
  prefixLength: Option[Int] = None,
  queryName: Option[String] = None,
  slop: Option[Int] = None,
  tieBreaker: Option[Double] = None,
  zeroTermsQuery: Option[ZeroTermsQuery] = None
) extends MultiMatchQuery[S] { self =>

  def analyzer(value: String): MultiMatchQuery[S] =
    self.copy(analyzer = Some(value))

  def autoGenerateSynonymsPhraseQuery(value: Boolean): MultiMatchQuery[S] =
    self.copy(autoGenerateSynonymsPhraseQuery = Some(value))

  def boost(value: Double): MultiMatchQuery[S] =
    self.copy(boost = Some(value))

  def fields(field: String, fields: String*): MultiMatchQuery[S] =
    copy(fields = Chunk.fromIterable(field +: fields))

  def fields[S1 <: S: Schema](fields: Chunk[Field[S1, _]]): MultiMatchQuery[S1] =
    copy(fields = fields.map(_.toString))

  def fields[S1 <: S: Schema](field: Field[S1, _], fields: Field[S1, _]*): MultiMatchQuery[S1] =
    self.copy(fields = Chunk.fromIterable((field +: fields).map(_.toString)))

  def fuzziness(value: Fuzziness): MultiMatchQuery[S] =
    self.copy(fuzziness = Some(value))

  def fuzzyRewrite(value: RewriteMethod): MultiMatchQuery[S] =
    self.copy(fuzzyRewrite = Some(value))

  def fuzzyTranspositions(value: Boolean): MultiMatchQuery[S] =
    self.copy(fuzzyTranspositions = Some(value))

  def lenient(value: Boolean): MultiMatchQuery[S] =
    self.copy(lenient = Some(value))

  def matchingType(matchingType: MultiMatchType): MultiMatchQuery[S] =
    self.copy(matchingType = Some(matchingType))

  def maxExpansions(value: Int): MultiMatchQuery[S] =
    self.copy(maxExpansions = Some(value))

  def minimumShouldMatch(minimumShouldMatch: MinimumShouldMatch): MultiMatchQuery[S] =
    self.copy(minimumShouldMatch = Some(minimumShouldMatch))

  def name(value: String): MultiMatchQuery[S] =
    self.copy(queryName = Some(value))

  def operator(value: Operator): MultiMatchQuery[S] =
    self.copy(operator = Some(value))

  def prefixLength(value: Int): MultiMatchQuery[S] =
    self.copy(prefixLength = Some(value))

  def slop(value: Int): MultiMatchQuery[S] =
    self.copy(slop = Some(value))

  def tieBreaker(value: Double): MultiMatchQuery[S] =
    self.copy(tieBreaker = Some(value))

  def zeroTermsQuery(value: ZeroTermsQuery): MultiMatchQuery[S] =
    self.copy(zeroTermsQuery = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "multi_match" -> Obj(
        Chunk(
          Some("query" -> value.toJson),
          if (fields.nonEmpty) Some("fields" -> Arr(fields.map(field => withPath(fieldPath, field).toJson))) else None,
          analyzer.map("analyzer" -> _.toJson),
          autoGenerateSynonymsPhraseQuery.map("auto_generate_synonyms_phrase_query" -> _.toJson),
          boost.map("boost" -> _.toJson),
          fuzziness.map("fuzziness" -> _.toString.toJson),
          fuzzyRewrite.map("fuzzy_rewrite" -> _.toString.toJson),
          fuzzyTranspositions.map("fuzzy_transpositions" -> _.toJson),
          lenient.map("lenient" -> _.toJson),
          matchingType.map("type" -> _.toString.toJson),
          maxExpansions.map("max_expansions" -> _.toJson),
          minimumShouldMatch.map("minimum_should_match" -> _.toJson),
          operator.map("operator" -> _.toString.toJson),
          prefixLength.map("prefix_length" -> _.toJson),
          queryName.map("_name" -> _.toJson),
          slop.map("slop" -> _.toJson),
          tieBreaker.map("tie_breaker" -> _.toJson),
          zeroTermsQuery.map("zero_terms_query" -> _.toString.toJson)
        ).flatten
      )
    )
}

sealed trait NestedQuery[S]
    extends ElasticQuery[S]
    with HasIgnoreUnmapped[NestedQuery[S]]
    with HasInnerHits[NestedQuery[S]]
    with HasQueryName[NestedQuery[S]]
    with HasScoreMode[NestedQuery[S]]

private[elasticsearch] final case class Nested[S](
  path: String,
  query: ElasticQuery[_],
  ignoreUnmapped: Option[Boolean],
  innerHitsField: Option[InnerHits],
  scoreMode: Option[ScoreMode],
  queryName: Option[String] = None
) extends NestedQuery[S] { self =>

  def ignoreUnmapped(value: Boolean): NestedQuery[S] =
    self.copy(ignoreUnmapped = Some(value))

  def innerHits(innerHits: InnerHits): NestedQuery[S] =
    self.copy(innerHitsField = Some(innerHits))

  def name(value: String): NestedQuery[S] =
    self.copy(queryName = Some(value))

  def scoreMode(scoreMode: ScoreMode): NestedQuery[S] =
    self.copy(scoreMode = Some(scoreMode))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "nested" -> Obj(
        Chunk(
          Some("path"  -> fieldPath.map(_ + "." + path).map(_.toJson).getOrElse(path.toJson)),
          Some("query" -> query.toJson(fieldPath.map(_ + "." + path).orElse(Some(path)))),
          scoreMode.map("score_mode" -> _.toString.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          innerHitsField.map(_.toStringJsonPair(fieldPath.map(_ + "." + path).orElse(Some(path)))),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait ParentIdQuery
    extends ElasticQuery[Any]
    with HasIgnoreUnmapped[ParentIdQuery]
    with HasQueryName[ParentIdQuery]

private[elasticsearch] final case class ParentId(
  childType: String,
  id: String,
  ignoreUnmapped: Option[Boolean],
  queryName: Option[String] = None
) extends ParentIdQuery { self =>

  def ignoreUnmapped(value: Boolean): ParentIdQuery =
    self.copy(ignoreUnmapped = Some(value))

  def name(value: String): ParentIdQuery =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "parent_id" -> Obj(
        Chunk(
          Some("type" -> childType.toJson),
          Some("id"   -> id.toJson),
          ignoreUnmapped.map("ignore_unmapped" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait LowerBound {

  private[elasticsearch] def toJson: Option[(String, Json)]
}

private[elasticsearch] final case class GreaterThan[A: ElasticPrimitive](value: A) extends LowerBound {

  private[elasticsearch] def toJson: Option[(String, Json)] =
    Some("gt" -> value.toJson)
}

private[elasticsearch] final case class GreaterThanOrEqualTo[A: ElasticPrimitive](value: A) extends LowerBound {

  private[elasticsearch] def toJson: Option[(String, Json)] =
    Some("gte" -> value.toJson)
}

sealed trait UpperBound {

  private[elasticsearch] def toJson: Option[(String, Json)]
}

private[elasticsearch] final case class LessThan[A: ElasticPrimitive](value: A) extends UpperBound {

  private[elasticsearch] def toJson: Option[(String, Json)] =
    Some("lt" -> value.toJson)
}

private[elasticsearch] final case class LessThanOrEqualTo[A: ElasticPrimitive](value: A) extends UpperBound {

  private[elasticsearch] def toJson: Option[(String, Json)] =
    Some("lte" -> value.toJson)
}

private[elasticsearch] case object Unbounded extends LowerBound with UpperBound {

  private[elasticsearch] def toJson: Option[(String, Json)] =
    None
}

sealed trait PinnedQuery[S] extends ElasticQuery[S] with HasQueryName[PinnedQuery[S]]

private[elasticsearch] final case class Pinned[S](
  organic: ElasticQuery[S],
  pinned: Either[Chunk[DocumentId], Chunk[PinnedDocument]],
  queryName: Option[String]
) extends PinnedQuery[S] { self =>

  def name(value: String): PinnedQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "pinned" -> Obj(
        Chunk(
          Some(
            pinned.fold(
              ids => "ids"        -> Arr(ids.map(id => DocumentId.unwrap(id).toJson)),
              documents => "docs" -> Arr(documents.map(_.toJson))
            )
          ),
          Some("organic" -> organic.toJson(fieldPath)),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait PrefixQuery[S]
    extends ElasticQuery[S]
    with HasBoost[PrefixQuery[S]]
    with HasCaseInsensitive[PrefixQuery[S]]
    with HasQueryName[PrefixQuery[S]] {

  /**
   * Sets the `rewrite` parameter for the [[zio.elasticsearch.query.PrefixQuery]]. It defines how the terms to which the
   * query expands are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.PrefixQuery]] enriched with the `rewrite` parameter.
   */
  def rewrite(value: RewriteMethod): PrefixQuery[S]
}

private[elasticsearch] final case class Prefix[S](
  field: String,
  value: String,
  caseInsensitive: Option[Boolean],
  boost: Option[Double] = None,
  queryName: Option[String] = None,
  rewrite: Option[RewriteMethod] = None
) extends PrefixQuery[S] { self =>

  def boost(value: Double): PrefixQuery[S] =
    self.copy(boost = Some(value))

  def caseInsensitive(value: Boolean): PrefixQuery[S] =
    self.copy(caseInsensitive = Some(value))

  def name(value: String): PrefixQuery[S] =
    self.copy(queryName = Some(value))

  def rewrite(value: RewriteMethod): PrefixQuery[S] =
    self.copy(rewrite = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "prefix" -> Obj(
        withPath(fieldPath, field) -> Obj(
          Chunk(
            Some("value" -> value.toJson),
            boost.map("boost" -> _.toJson),
            caseInsensitive.map("case_insensitive" -> _.toJson),
            queryName.map("_name" -> _.toJson),
            rewrite.map("rewrite" -> _.toString.toJson)
          ).flatten
        )
      )
    )
}

sealed trait QueryStringQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[QueryStringQuery[S]]
    with HasBoost[QueryStringQuery[S]]
    with HasFields[QueryStringQuery, S]
    with HasMinimumShouldMatch[QueryStringQuery[S]]
    with HasQueryName[QueryStringQuery[S]] {

  /**
   * Sets the `allow_leading_wildcard` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If `true`, `*`
   * and `?` are allowed as the first character of a term. Defaults to `true`.
   *
   * @param value
   *   whether to allow a wildcard as the first character
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `allow_leading_wildcard`
   *   parameter.
   */
  def allowLeadingWildcard(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `analyze_wildcard` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If `true`, terms that
   * contain wildcards are analyzed as well. Defaults to `false`.
   *
   * @param value
   *   whether to analyze terms that contain wildcards
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `analyze_wildcard` parameter.
   */
  def analyzeWildcard(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `auto_generate_synonyms_phrase_query` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If
   * `true`, match phrase queries are automatically created for multi-term synonyms. Defaults to `true`.
   *
   * @param value
   *   whether to create match phrase queries for multi-term synonyms
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the
   *   `auto_generate_synonyms_phrase_query` parameter.
   */
  def autoGenerateSynonymsPhraseQuery(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `default_field` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It is the field searched
   * when the query string does not specify one.
   *
   * Elasticsearch does not allow `default_field` to be used together with `fields`, so setting `default_field` clears
   * any previously set `fields`, and setting `fields` clears any previously set `default_field`.
   *
   * @param value
   *   the [[scala.Predef.String]] value for `default_field` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `default_field` parameter.
   */
  def defaultField(value: String): QueryStringQuery[S]

  /**
   * Sets the `default_operator` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It is used between the
   * terms for which the query string does not specify an operator. Defaults to `Operator.Or`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `default_operator` parameter.
   */
  def defaultOperator(value: Operator): QueryStringQuery[S]

  /**
   * Sets the `enable_position_increments` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If `true`,
   * positions of the terms removed by the analyzer (e.g. stop words) are taken into account in phrases. Defaults to
   * `true`.
   *
   * @param value
   *   whether to enable position increments
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `enable_position_increments`
   *   parameter.
   */
  def enablePositionIncrements(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `fuzziness` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines how different a
   * term can be from the searched one and still match, for the terms that are marked as fuzzy without an edit distance
   * (e.g. `test~`). Defaults to `Fuzziness.Auto`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `fuzziness` parameter.
   */
  def fuzziness(value: Fuzziness): QueryStringQuery[S]

  /**
   * Sets the `fuzzy_max_expansions` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines the
   * maximum number of terms to which fuzzy matching expands each searched term. Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `fuzzy_max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `fuzzy_max_expansions`
   *   parameter.
   */
  def fuzzyMaxExpansions(value: Int): QueryStringQuery[S]

  /**
   * Sets the `fuzzy_prefix_length` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines the
   * number of beginning characters that fuzzy matching leaves unchanged. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `fuzzy_prefix_length` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `fuzzy_prefix_length`
   *   parameter.
   */
  def fuzzyPrefixLength(value: Int): QueryStringQuery[S]

  /**
   * Sets the `fuzzy_transpositions` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If `true`, swapping
   * two adjacent characters (e.g. `ab` and `ba`) counts as one edit in fuzzy matching, otherwise as two. Defaults to
   * `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `fuzzy_transpositions`
   *   parameter.
   */
  def fuzzyTranspositions(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `lenient` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. If `true`, errors caused by a
   * value that does not match the type of the field (e.g. a text for a numeric field) are ignored. Defaults to `true`
   * if the query searches all fields (no fields are set and the `index.query.default_field` setting is unchanged, or
   * the field is `*`), and to `false` otherwise.
   *
   * @param value
   *   whether to ignore format-based errors
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `lenient` parameter.
   */
  def lenient(value: Boolean): QueryStringQuery[S]

  /**
   * Sets the `type` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines how the query matches
   * and scores documents when it searches multiple fields. Defaults to `MultiMatchType.BestFields`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.MultiMatchType]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `type` parameter.
   */
  def matchingType(value: MultiMatchType): QueryStringQuery[S]

  /**
   * Sets the `max_determinized_states` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It limits the
   * number of automaton states that a regular expression can require, which protects Elasticsearch from too expensive
   * expressions. Defaults to `10000`.
   *
   * @param value
   *   a positive number to set the `max_determinized_states` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `max_determinized_states`
   *   parameter.
   */
  def maxDeterminizedStates(value: Int): QueryStringQuery[S]

  /**
   * Sets the `phrase_slop` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines the maximum
   * number of positions allowed between the matching terms of a phrase. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `phrase_slop` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `phrase_slop` parameter.
   */
  def phraseSlop(value: Int): QueryStringQuery[S]

  /**
   * Sets the `quote_analyzer` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines how quoted
   * text is converted to terms, and overrides the `analyzer` for it.
   *
   * @param value
   *   the name of the analyzer to use for quoted text
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `quote_analyzer` parameter.
   */
  def quoteAnalyzer(value: String): QueryStringQuery[S]

  /**
   * Sets the `quote_field_suffix` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It is appended to the
   * names of the searched fields for quoted text, so that it can be searched in a differently analyzed field (e.g.
   * `.exact`).
   *
   * @param value
   *   the suffix to append
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `quote_field_suffix` parameter.
   */
  def quoteFieldSuffix(value: String): QueryStringQuery[S]

  /**
   * Sets the `rewrite` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It defines how the terms to
   * which the query expands are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `rewrite` parameter.
   */
  def rewrite(value: RewriteMethod): QueryStringQuery[S]

  /**
   * Sets the `tie_breaker` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It is a number between `0`
   * and `1` by which the scores of the fields other than the best matching one are multiplied before they are added to
   * its score. The default depends on the type: it is `1` for `BoolPrefix` and `MostFields`, so the scores of all
   * fields are fully added, and `0` for the other types, so only the best matching field counts.
   *
   * @param value
   *   a number to set the `tie_breaker` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `tie_breaker` parameter.
   */
  def tieBreaker(value: Double): QueryStringQuery[S]

  /**
   * Sets the `time_zone` parameter for the [[zio.elasticsearch.query.QueryStringQuery]]. It is used to convert dates
   * without a time zone in the query string to UTC, and it does not affect `now`.
   *
   * @param value
   *   the time zone, or an offset from UTC
   * @return
   *   an instance of the [[zio.elasticsearch.query.QueryStringQuery]] enriched with the `time_zone` parameter.
   */
  def timeZone(value: ZoneId): QueryStringQuery[S]
}

private[elasticsearch] final case class QueryString[S](
  defaultField: Option[String],
  fields: Chunk[String],
  query: String,
  boost: Option[Double],
  minimumShouldMatch: Option[MinimumShouldMatch],
  allowLeadingWildcard: Option[Boolean] = None,
  analyzeWildcard: Option[Boolean] = None,
  analyzer: Option[String] = None,
  autoGenerateSynonymsPhraseQuery: Option[Boolean] = None,
  defaultOperator: Option[Operator] = None,
  enablePositionIncrements: Option[Boolean] = None,
  fuzziness: Option[Fuzziness] = None,
  fuzzyMaxExpansions: Option[Int] = None,
  fuzzyPrefixLength: Option[Int] = None,
  fuzzyTranspositions: Option[Boolean] = None,
  lenient: Option[Boolean] = None,
  matchingType: Option[MultiMatchType] = None,
  maxDeterminizedStates: Option[Int] = None,
  phraseSlop: Option[Int] = None,
  queryName: Option[String] = None,
  quoteAnalyzer: Option[String] = None,
  quoteFieldSuffix: Option[String] = None,
  rewrite: Option[RewriteMethod] = None,
  tieBreaker: Option[Double] = None,
  timeZone: Option[ZoneId] = None
) extends QueryStringQuery[S] { self =>

  def allowLeadingWildcard(value: Boolean): QueryStringQuery[S] =
    self.copy(allowLeadingWildcard = Some(value))

  def analyzer(value: String): QueryStringQuery[S] =
    self.copy(analyzer = Some(value))

  def analyzeWildcard(value: Boolean): QueryStringQuery[S] =
    self.copy(analyzeWildcard = Some(value))

  def autoGenerateSynonymsPhraseQuery(value: Boolean): QueryStringQuery[S] =
    self.copy(autoGenerateSynonymsPhraseQuery = Some(value))

  def boost(value: Double): QueryStringQuery[S] =
    self.copy(boost = Some(value))

  def defaultField(value: String): QueryStringQuery[S] =
    self.copy(defaultField = Some(value), fields = Chunk.empty)

  def defaultOperator(value: Operator): QueryStringQuery[S] =
    self.copy(defaultOperator = Some(value))

  def enablePositionIncrements(value: Boolean): QueryStringQuery[S] =
    self.copy(enablePositionIncrements = Some(value))

  def fields(field: String, fields: String*): QueryStringQuery[S] =
    self.copy(defaultField = None, fields = Chunk.fromIterable(field +: fields))

  def fields[S1 <: S: Schema](fields: Chunk[Field[S1, _]]): QueryStringQuery[S1] =
    self.copy(defaultField = None, fields = fields.map(_.toString))

  def fields[S1 <: S: Schema](field: Field[S1, _], fields: Field[S1, _]*): QueryStringQuery[S1] =
    self.copy(defaultField = None, fields = Chunk.fromIterable((field +: fields).map(_.toString)))

  def fuzziness(value: Fuzziness): QueryStringQuery[S] =
    self.copy(fuzziness = Some(value))

  def fuzzyMaxExpansions(value: Int): QueryStringQuery[S] =
    self.copy(fuzzyMaxExpansions = Some(value))

  def fuzzyPrefixLength(value: Int): QueryStringQuery[S] =
    self.copy(fuzzyPrefixLength = Some(value))

  def fuzzyTranspositions(value: Boolean): QueryStringQuery[S] =
    self.copy(fuzzyTranspositions = Some(value))

  def lenient(value: Boolean): QueryStringQuery[S] =
    self.copy(lenient = Some(value))

  def matchingType(value: MultiMatchType): QueryStringQuery[S] =
    self.copy(matchingType = Some(value))

  def maxDeterminizedStates(value: Int): QueryStringQuery[S] =
    self.copy(maxDeterminizedStates = Some(value))

  def minimumShouldMatch(value: MinimumShouldMatch): QueryStringQuery[S] =
    self.copy(minimumShouldMatch = Some(value))

  def name(value: String): QueryStringQuery[S] =
    self.copy(queryName = Some(value))

  def phraseSlop(value: Int): QueryStringQuery[S] =
    self.copy(phraseSlop = Some(value))

  def quoteAnalyzer(value: String): QueryStringQuery[S] =
    self.copy(quoteAnalyzer = Some(value))

  def quoteFieldSuffix(value: String): QueryStringQuery[S] =
    self.copy(quoteFieldSuffix = Some(value))

  def rewrite(value: RewriteMethod): QueryStringQuery[S] =
    self.copy(rewrite = Some(value))

  def tieBreaker(value: Double): QueryStringQuery[S] =
    self.copy(tieBreaker = Some(value))

  def timeZone(value: ZoneId): QueryStringQuery[S] =
    self.copy(timeZone = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val fieldsJson =
      if (fields.nonEmpty) Some("fields" -> Arr(fields.map(field => withPath(fieldPath, field).toJson)))
      else None

    val params = Chunk(
      Some("query" -> query.toJson),
      defaultField.map(field => "default_field" -> withPath(fieldPath, field).toJson),
      fieldsJson,
      boost.map("boost" -> _.toJson),
      minimumShouldMatch.map("minimum_should_match" -> _.toJson),
      allowLeadingWildcard.map("allow_leading_wildcard" -> _.toJson),
      analyzeWildcard.map("analyze_wildcard" -> _.toJson),
      analyzer.map("analyzer" -> _.toJson),
      autoGenerateSynonymsPhraseQuery.map("auto_generate_synonyms_phrase_query" -> _.toJson),
      defaultOperator.map("default_operator" -> _.toString.toJson),
      enablePositionIncrements.map("enable_position_increments" -> _.toJson),
      fuzziness.map("fuzziness" -> _.toString.toJson),
      fuzzyMaxExpansions.map("fuzzy_max_expansions" -> _.toJson),
      fuzzyPrefixLength.map("fuzzy_prefix_length" -> _.toJson),
      fuzzyTranspositions.map("fuzzy_transpositions" -> _.toJson),
      lenient.map("lenient" -> _.toJson),
      matchingType.map("type" -> _.toString.toJson),
      maxDeterminizedStates.map("max_determinized_states" -> _.toJson),
      phraseSlop.map("phrase_slop" -> _.toJson),
      queryName.map("_name" -> _.toJson),
      quoteAnalyzer.map("quote_analyzer" -> _.toJson),
      quoteFieldSuffix.map("quote_field_suffix" -> _.toJson),
      rewrite.map("rewrite" -> _.toString.toJson),
      tieBreaker.map("tie_breaker" -> _.toJson),
      timeZone.map("time_zone" -> _.getId.toJson)
    ).flatten

    Obj("query_string" -> Obj(params))
  }
}

sealed trait RangeQuery[S, A, LB <: LowerBound, UB <: UpperBound]
    extends ElasticQuery[S]
    with HasBoost[RangeQuery[S, A, LB, UB]]
    with HasFormat[RangeQuery[S, A, LB, UB]]
    with HasQueryName[RangeQuery[S, A, LB, UB]] {

  /**
   * Sets the greater-than bound for the [[zio.elasticsearch.query.RangeQuery]].
   *
   * @param value
   *   the value for the greater-than bound
   * @tparam B
   *   the type of the value, constrained by the [[zio.elasticsearch.ElasticPrimitive]]
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] enriched with the greater-than bound set.
   */
  def gt[B <: A: ElasticPrimitive](value: B)(implicit
    ev: LB =:= Unbounded.type
  ): RangeQuery[S, B, GreaterThan[B], UB]

  /**
   * Sets the greater-than-or-equal-to bound for the [[zio.elasticsearch.query.RangeQuery]].
   *
   * @param value
   *   the value for the greater-than-or-equal-to bound
   * @tparam B
   *   the type of the value, constrained by the [[zio.elasticsearch.ElasticPrimitive]]
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] enriched with the greater-than-or-equal-to bound set.
   */
  def gte[B <: A: ElasticPrimitive](value: B)(implicit
    ev: LB =:= Unbounded.type
  ): RangeQuery[S, B, GreaterThanOrEqualTo[B], UB]

  /**
   * Sets the less-than bound for the [[zio.elasticsearch.query.RangeQuery]].
   *
   * @param value
   *   the value for the less-than bound
   * @tparam B
   *   the type of the value, constrained by the [[zio.elasticsearch.ElasticPrimitive]]
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] enriched with the less-than bound set.
   */
  def lt[B <: A: ElasticPrimitive](value: B)(implicit
    ev: UB =:= Unbounded.type
  ): RangeQuery[S, B, LB, LessThan[B]]

  /**
   * Sets the less-than-or-equal-to bound for the [[zio.elasticsearch.query.RangeQuery]].
   *
   * @param value
   *   the value for the less-than-or-equal-to bound
   * @tparam B
   *   the type of the value, constrained by the [[zio.elasticsearch.ElasticPrimitive]]
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] enriched with the less-than-or-equal-to bound set.
   */
  def lte[B <: A: ElasticPrimitive](value: B)(implicit
    ev: UB =:= Unbounded.type
  ): RangeQuery[S, B, LB, LessThanOrEqualTo[B]]

  /**
   * Sets the `relation` parameter for the [[zio.elasticsearch.query.RangeQuery]]. It defines how the range of the query
   * has to relate to the values of a range field (e.g. `integer_range`). Elasticsearch does not use it for other
   * fields. Defaults to `RangeRelation.Intersects`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RangeRelation]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.RangeQuery]] enriched with the `relation` parameter.
   */
  def relation(value: RangeRelation): RangeQuery[S, A, LB, UB]

  /**
   * Sets the `time_zone` parameter for the [[zio.elasticsearch.query.RangeQuery]]. It is used to convert dates without
   * a time zone to UTC, and it does not affect `now`.
   *
   * @param value
   *   the time zone, or an offset from UTC
   * @return
   *   an instance of the [[zio.elasticsearch.query.RangeQuery]] enriched with the `time_zone` parameter.
   */
  def timeZone(value: ZoneId): RangeQuery[S, A, LB, UB]
}

private[elasticsearch] final case class Range[S, A, LB <: LowerBound, UB <: UpperBound](
  field: String,
  lower: LB,
  upper: UB,
  boost: Option[Double],
  format: Option[String],
  queryName: Option[String] = None,
  relation: Option[RangeRelation] = None,
  timeZone: Option[ZoneId] = None
) extends RangeQuery[S, A, LB, UB] { self =>

  def boost(value: Double): RangeQuery[S, A, LB, UB] =
    self.copy(boost = Some(value))

  def format(value: String): RangeQuery[S, A, LB, UB] =
    self.copy(format = Some(value))

  def gt[B <: A: ElasticPrimitive](value: B)(implicit
    ev: LB =:= Unbounded.type
  ): RangeQuery[S, B, GreaterThan[B], UB] =
    self.copy(lower = GreaterThan(value))

  def gte[B <: A: ElasticPrimitive](value: B)(implicit
    ev: LB =:= Unbounded.type
  ): RangeQuery[S, B, GreaterThanOrEqualTo[B], UB] =
    self.copy(lower = GreaterThanOrEqualTo(value))

  def lt[B <: A: ElasticPrimitive](value: B)(implicit
    ev: UB =:= Unbounded.type
  ): RangeQuery[S, B, LB, LessThan[B]] =
    self.copy(upper = LessThan(value))

  def lte[B <: A: ElasticPrimitive](value: B)(implicit
    ev: UB =:= Unbounded.type
  ): RangeQuery[S, B, LB, LessThanOrEqualTo[B]] =
    self.copy(upper = LessThanOrEqualTo(value))

  def name(value: String): RangeQuery[S, A, LB, UB] =
    self.copy(queryName = Some(value))

  def relation(value: RangeRelation): RangeQuery[S, A, LB, UB] =
    self.copy(relation = Some(value))

  def timeZone(value: ZoneId): RangeQuery[S, A, LB, UB] =
    self.copy(timeZone = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "range" -> Obj(
        withPath(fieldPath, field) -> Obj(
          Chunk(
            lower.toJson,
            upper.toJson,
            boost.map("boost" -> _.toJson),
            format.map("format" -> _.toJson),
            queryName.map("_name" -> _.toJson),
            relation.map("relation" -> _.toString.toJson),
            timeZone.map("time_zone" -> _.getId.toJson)
          ).flatten
        )
      )
    )
}

private[elasticsearch] object Range {
  def empty[S, A](field: String): Range[S, A, Unbounded.type, Unbounded.type] =
    Range[S, A, Unbounded.type, Unbounded.type](
      field = field,
      lower = Unbounded,
      upper = Unbounded,
      boost = None,
      format = None
    )
}

/**
 * The functions that compute the score of a [[zio.elasticsearch.query.RankFeatureQuery]] are mutually exclusive:
 * setting one of them replaces the one set before.
 */
sealed trait RankFeatureQuery[S]
    extends ElasticQuery[S]
    with HasBoost[RankFeatureQuery[S]]
    with HasQueryName[RankFeatureQuery[S]] {

  /**
   * Computes the score with the `linear` function, which uses the indexed value of the feature as the score. Requires
   * Elasticsearch 7.12 or newer.
   *
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] enriched with the `linear` function.
   */
  def linear: RankFeatureQuery[S]

  /**
   * Computes the score with the `log` function, as `log(scalingFactor + value)`. It can not be used with features that
   * have a negative score impact.
   *
   * @param scalingFactor
   *   a number, not lower than `1`, that is added to the value of the feature
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] enriched with the `log` function.
   */
  def log(scalingFactor: Double): RankFeatureQuery[S]

  /**
   * Computes the score with the `saturation` function, as `value / (value + pivot)`. The score is always between 0 and 1.
   * This is the default function, so it has to be set only to choose the `pivot`.
   *
   * @param pivot
   *   a positive number, the value of the feature for which the score is 0.5
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] enriched with the `saturation` function.
   */
  def saturation(pivot: Double): RankFeatureQuery[S]

  /**
   * Computes the score with the `sigmoid` function, as `value^exponent / (value^exponent + pivot^exponent)`. The score
   * is always between 0 and 1.
   *
   * @param pivot
   *   a positive number, the value of the feature for which the score is 0.5
   * @param exponent
   *   a positive number, usually between 0.5 and 1
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] enriched with the `sigmoid` function.
   */
  def sigmoid(pivot: Double, exponent: Double): RankFeatureQuery[S]
}

private[elasticsearch] final case class RankFeature[S](
  field: String,
  boost: Option[Double],
  function: Option[RankFeatureFunction],
  queryName: Option[String]
) extends RankFeatureQuery[S] { self =>

  def boost(value: Double): RankFeatureQuery[S] =
    self.copy(boost = Some(value))

  def linear: RankFeatureQuery[S] =
    self.copy(function = Some(RankFeatureFunction.Linear))

  def log(scalingFactor: Double): RankFeatureQuery[S] =
    self.copy(function = Some(RankFeatureFunction.Log(scalingFactor)))

  def name(value: String): RankFeatureQuery[S] =
    self.copy(queryName = Some(value))

  def saturation(pivot: Double): RankFeatureQuery[S] =
    self.copy(function = Some(RankFeatureFunction.Saturation(pivot)))

  def sigmoid(pivot: Double, exponent: Double): RankFeatureQuery[S] =
    self.copy(function = Some(RankFeatureFunction.Sigmoid(pivot = pivot, exponent = exponent)))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "rank_feature" -> Obj(
        Chunk(
          Some("field" -> withPath(fieldPath, field).toJson),
          function.map(_.toJsonField),
          boost.map("boost" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

private[elasticsearch] sealed trait RankFeatureFunction {
  def toJsonField: (String, Json)
}

private[elasticsearch] object RankFeatureFunction {
  case object Linear extends RankFeatureFunction {
    def toJsonField: (String, Json) = "linear" -> Obj()
  }

  final case class Log(scalingFactor: Double) extends RankFeatureFunction {
    def toJsonField: (String, Json) = "log" -> Obj("scaling_factor" -> scalingFactor.toJson)
  }

  final case class Saturation(pivot: Double) extends RankFeatureFunction {
    def toJsonField: (String, Json) = "saturation" -> Obj("pivot" -> pivot.toJson)
  }

  final case class Sigmoid(pivot: Double, exponent: Double) extends RankFeatureFunction {
    def toJsonField: (String, Json) = "sigmoid" -> Obj("pivot" -> pivot.toJson, "exponent" -> exponent.toJson)
  }
}

sealed trait RegexpQuery[S]
    extends ElasticQuery[S]
    with HasBoost[RegexpQuery[S]]
    with HasCaseInsensitive[RegexpQuery[S]]
    with HasQueryName[RegexpQuery[S]] {

  /**
   * Sets the `flags` parameter for the [[zio.elasticsearch.query.RegexpQuery]]. It enables only the given optional
   * operators of the regular expression. By default, all of them are enabled.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RegexpFlag]] to enable
   * @param values
   *   the rest of the flags to enable
   * @return
   *   an instance of the [[zio.elasticsearch.query.RegexpQuery]] enriched with the `flags` parameter.
   */
  def flags(value: RegexpFlag, values: RegexpFlag*): RegexpQuery[S]

  /**
   * Sets the `max_determinized_states` parameter for the [[zio.elasticsearch.query.RegexpQuery]]. It limits the number
   * of automaton states that a regular expression can require, which protects Elasticsearch from too expensive
   * expressions. Defaults to `10000`.
   *
   * @param value
   *   a positive number to set the `max_determinized_states` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.RegexpQuery]] enriched with the `max_determinized_states` parameter.
   */
  def maxDeterminizedStates(value: Int): RegexpQuery[S]

  /**
   * Sets the `rewrite` parameter for the [[zio.elasticsearch.query.RegexpQuery]]. It defines how the terms to which the
   * query expands are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.RegexpQuery]] enriched with the `rewrite` parameter.
   */
  def rewrite(value: RewriteMethod): RegexpQuery[S]
}

private[elasticsearch] final case class Regexp[S](
  field: String,
  value: String,
  caseInsensitive: Option[Boolean],
  boost: Option[Double] = None,
  flags: Chunk[RegexpFlag] = Chunk.empty,
  maxDeterminizedStates: Option[Int] = None,
  queryName: Option[String] = None,
  rewrite: Option[RewriteMethod] = None
) extends RegexpQuery[S] { self =>

  def boost(value: Double): RegexpQuery[S] =
    self.copy(boost = Some(value))

  def caseInsensitive(value: Boolean): RegexpQuery[S] =
    self.copy(caseInsensitive = Some(value))

  def flags(value: RegexpFlag, values: RegexpFlag*): RegexpQuery[S] =
    self.copy(flags = value +: Chunk.fromIterable(values))

  def maxDeterminizedStates(value: Int): RegexpQuery[S] =
    self.copy(maxDeterminizedStates = Some(value))

  def name(value: String): RegexpQuery[S] =
    self.copy(queryName = Some(value))

  def rewrite(value: RewriteMethod): RegexpQuery[S] =
    self.copy(rewrite = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "regexp" -> Obj(
        withPath(fieldPath, field) -> Obj(
          Chunk(
            Some("value" -> value.toJson),
            boost.map("boost" -> _.toJson),
            caseInsensitive.map("case_insensitive" -> _.toJson),
            if (flags.nonEmpty) Some("flags" -> flags.mkString("|").toJson) else None,
            maxDeterminizedStates.map("max_determinized_states" -> _.toJson),
            queryName.map("_name" -> _.toJson),
            rewrite.map("rewrite" -> _.toString.toJson)
          ).flatten
        )
      )
    )
}

sealed trait ScriptQuery extends ElasticQuery[Any] with HasBoost[ScriptQuery] with HasQueryName[ScriptQuery]

private[elasticsearch] final case class Script(
  script: ScriptDefinition,
  boost: Option[Double],
  queryName: Option[String] = None
) extends ScriptQuery { self =>

  def boost(value: Double): ScriptQuery =
    self.copy(boost = Some(value))

  def name(value: String): ScriptQuery =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "script" -> Obj(
        Chunk(
          Some("script" -> script.toJson),
          boost.map("boost" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait ScriptScoreQuery[S]
    extends ElasticQuery[S]
    with HasBoost[ScriptScoreQuery[S]]
    with HasQueryName[ScriptScoreQuery[S]] {

  /**
   * Sets the `minScore` parameter for the [[zio.elasticsearch.query.ScriptScoreQuery]]. To exclude documents that do
   * not meet a certain score threshold, the `minScore` parameter can be set to the desired score threshold.
   *
   * @param value
   *   a non-negative real number used for the `minScore`
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreQuery]] enriched with the `minScore` parameter.
   */
  def minScore(value: Double): ScriptScoreQuery[S]
}

private[elasticsearch] final case class ScriptScore[S](
  query: ElasticQuery[S],
  script: ScriptDefinition,
  boost: Option[Double],
  minScore: Option[Double],
  queryName: Option[String] = None
) extends ScriptScoreQuery[S] { self =>

  def boost(value: Double): ScriptScoreQuery[S] =
    self.copy(boost = Some(value))

  def minScore(value: Double): ScriptScoreQuery[S] =
    self.copy(minScore = Some(value))

  def name(value: String): ScriptScoreQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json =
    Obj(
      "script_score" -> Obj(
        Chunk(
          Some("query"  -> query.toJson(fieldPath)),
          Some("script" -> script.toJson),
          boost.map("boost" -> _.toJson),
          minScore.map("min_score" -> _.toJson),
          queryName.map("_name" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait SimpleQueryStringQuery[S]
    extends ElasticQuery[S]
    with HasAnalyzer[SimpleQueryStringQuery[S]]
    with HasBoost[SimpleQueryStringQuery[S]]
    with HasFields[SimpleQueryStringQuery, S]
    with HasMinimumShouldMatch[SimpleQueryStringQuery[S]]
    with HasQueryName[SimpleQueryStringQuery[S]] {

  /**
   * Sets the `analyze_wildcard` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. If `true`, terms
   * that contain wildcards are analyzed as well. Defaults to `false`.
   *
   * @param value
   *   whether to analyze terms that contain wildcards
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `analyze_wildcard`
   *   parameter.
   */
  def analyzeWildcard(value: Boolean): SimpleQueryStringQuery[S]

  /**
   * Sets the `auto_generate_synonyms_phrase_query` parameter for the
   * [[zio.elasticsearch.query.SimpleQueryStringQuery]]. If `true`, match phrase queries are automatically created for
   * multi-term synonyms. Defaults to `true`.
   *
   * @param value
   *   whether to create match phrase queries for multi-term synonyms
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the
   *   `auto_generate_synonyms_phrase_query` parameter.
   */
  def autoGenerateSynonymsPhraseQuery(value: Boolean): SimpleQueryStringQuery[S]

  /**
   * Sets the `default_operator` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. It is used
   * between the terms for which the query string does not specify an operator. Defaults to `Operator.Or`.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Operator]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `default_operator`
   *   parameter.
   */
  def defaultOperator(value: Operator): SimpleQueryStringQuery[S]

  /**
   * Sets the `flags` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. It enables only the given
   * operators of the query string. By default, all of them are enabled.
   *
   * @param value
   *   the [[zio.elasticsearch.query.SimpleQueryStringFlag]] to enable
   * @param values
   *   the rest of the flags to enable
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `flags` parameter.
   */
  def flags(value: SimpleQueryStringFlag, values: SimpleQueryStringFlag*): SimpleQueryStringQuery[S]

  /**
   * Sets the `fuzzy_max_expansions` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. It defines
   * the maximum number of terms to which fuzzy matching expands each searched term. Defaults to `50`.
   *
   * @param value
   *   a positive number to set the `fuzzy_max_expansions` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `fuzzy_max_expansions`
   *   parameter.
   */
  def fuzzyMaxExpansions(value: Int): SimpleQueryStringQuery[S]

  /**
   * Sets the `fuzzy_prefix_length` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. It defines the
   * number of beginning characters that fuzzy matching leaves unchanged. Defaults to `0`.
   *
   * @param value
   *   a non-negative number to set the `fuzzy_prefix_length` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `fuzzy_prefix_length`
   *   parameter.
   */
  def fuzzyPrefixLength(value: Int): SimpleQueryStringQuery[S]

  /**
   * Sets the `fuzzy_transpositions` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. If `true`,
   * swapping two adjacent characters (e.g. `ab` and `ba`) counts as one edit in fuzzy matching, otherwise as two.
   * Defaults to `true`.
   *
   * @param value
   *   whether a transposition counts as one edit
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `fuzzy_transpositions`
   *   parameter.
   */
  def fuzzyTranspositions(value: Boolean): SimpleQueryStringQuery[S]

  /**
   * Sets the `lenient` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. If `true`, errors caused
   * by a value that does not match the type of the field (e.g. a text for a numeric field) are ignored. Defaults to
   * `true` if the query searches all fields (no fields are set and the `index.query.default_field` setting is
   * unchanged, or the field is `*`), and to `false` otherwise.
   *
   * @param value
   *   whether to ignore format-based errors
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `lenient` parameter.
   */
  def lenient(value: Boolean): SimpleQueryStringQuery[S]

  /**
   * Sets the `quote_field_suffix` parameter for the [[zio.elasticsearch.query.SimpleQueryStringQuery]]. It is appended
   * to the names of the searched fields for quoted text, so that it can be searched in a differently analyzed field
   * (e.g. `.exact`).
   *
   * @param value
   *   the suffix to append
   * @return
   *   an instance of the [[zio.elasticsearch.query.SimpleQueryStringQuery]] enriched with the `quote_field_suffix`
   *   parameter.
   */
  def quoteFieldSuffix(value: String): SimpleQueryStringQuery[S]
}

private[elasticsearch] final case class SimpleQueryString[S](
  query: String,
  fields: Chunk[String],
  minimumShouldMatch: Option[MinimumShouldMatch],
  analyzeWildcard: Option[Boolean] = None,
  analyzer: Option[String] = None,
  autoGenerateSynonymsPhraseQuery: Option[Boolean] = None,
  boost: Option[Double] = None,
  defaultOperator: Option[Operator] = None,
  flags: Chunk[SimpleQueryStringFlag] = Chunk.empty,
  fuzzyMaxExpansions: Option[Int] = None,
  fuzzyPrefixLength: Option[Int] = None,
  fuzzyTranspositions: Option[Boolean] = None,
  lenient: Option[Boolean] = None,
  queryName: Option[String] = None,
  quoteFieldSuffix: Option[String] = None
) extends SimpleQueryStringQuery[S] { self =>

  def analyzer(value: String): SimpleQueryStringQuery[S] =
    self.copy(analyzer = Some(value))

  def analyzeWildcard(value: Boolean): SimpleQueryStringQuery[S] =
    self.copy(analyzeWildcard = Some(value))

  def autoGenerateSynonymsPhraseQuery(value: Boolean): SimpleQueryStringQuery[S] =
    self.copy(autoGenerateSynonymsPhraseQuery = Some(value))

  def boost(value: Double): SimpleQueryStringQuery[S] =
    self.copy(boost = Some(value))

  def defaultOperator(value: Operator): SimpleQueryStringQuery[S] =
    self.copy(defaultOperator = Some(value))

  def fields(field: String, fields: String*): SimpleQueryStringQuery[S] =
    copy(fields = Chunk.fromIterable(field +: fields))

  def fields[S1 <: S: Schema](fields: Chunk[Field[S1, _]]): SimpleQueryStringQuery[S1] =
    copy(fields = fields.map(_.toString))

  def fields[S1 <: S: Schema](field: Field[S1, _], fields: Field[S1, _]*): SimpleQueryStringQuery[S1] =
    self.copy(fields = Chunk.fromIterable((field +: fields).map(_.toString)))

  def flags(value: SimpleQueryStringFlag, values: SimpleQueryStringFlag*): SimpleQueryStringQuery[S] =
    self.copy(flags = value +: Chunk.fromIterable(values))

  def fuzzyMaxExpansions(value: Int): SimpleQueryStringQuery[S] =
    self.copy(fuzzyMaxExpansions = Some(value))

  def fuzzyPrefixLength(value: Int): SimpleQueryStringQuery[S] =
    self.copy(fuzzyPrefixLength = Some(value))

  def fuzzyTranspositions(value: Boolean): SimpleQueryStringQuery[S] =
    self.copy(fuzzyTranspositions = Some(value))

  def lenient(value: Boolean): SimpleQueryStringQuery[S] =
    self.copy(lenient = Some(value))

  def minimumShouldMatch(value: MinimumShouldMatch): SimpleQueryStringQuery[S] =
    copy(minimumShouldMatch = Some(value))

  def name(value: String): SimpleQueryStringQuery[S] =
    self.copy(queryName = Some(value))

  def quoteFieldSuffix(value: String): SimpleQueryStringQuery[S] =
    self.copy(quoteFieldSuffix = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val fieldsJson =
      if (fields.nonEmpty) Some("fields" -> Arr(fields.map(field => withPath(fieldPath, field).toJson)))
      else None

    val params = Chunk(
      Some("query" -> query.toJson),
      fieldsJson,
      minimumShouldMatch.map("minimum_should_match" -> _.toJson),
      analyzeWildcard.map("analyze_wildcard" -> _.toJson),
      analyzer.map("analyzer" -> _.toJson),
      autoGenerateSynonymsPhraseQuery.map("auto_generate_synonyms_phrase_query" -> _.toJson),
      boost.map("boost" -> _.toJson),
      defaultOperator.map("default_operator" -> _.toString.toJson),
      if (flags.nonEmpty) Some("flags" -> flags.mkString("|").toJson) else None,
      fuzzyMaxExpansions.map("fuzzy_max_expansions" -> _.toJson),
      fuzzyPrefixLength.map("fuzzy_prefix_length" -> _.toJson),
      fuzzyTranspositions.map("fuzzy_transpositions" -> _.toJson),
      lenient.map("lenient" -> _.toJson),
      queryName.map("_name" -> _.toJson),
      quoteFieldSuffix.map("quote_field_suffix" -> _.toJson)
    ).flatten

    Obj("simple_query_string" -> Obj(params))
  }
}

sealed trait TermQuery[S]
    extends ElasticQuery[S]
    with HasBoost[TermQuery[S]]
    with HasCaseInsensitive[TermQuery[S]]
    with HasQueryName[TermQuery[S]]

private[elasticsearch] final case class Term[S, A: ElasticPrimitive](
  field: String,
  value: A,
  boost: Option[Double],
  caseInsensitive: Option[Boolean],
  queryName: Option[String] = None
) extends TermQuery[S] { self =>

  def boost(value: Double): TermQuery[S] =
    self.copy(boost = Some(value))

  def caseInsensitive(value: Boolean): TermQuery[S] =
    self.copy(caseInsensitive = Some(value))

  def name(value: String): TermQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val termFields = Some("value" -> value.toJson) ++ boost.map("boost" -> _.toJson) ++ caseInsensitive.map(
      "case_insensitive" -> _.toJson
    )

    Obj(
      "term" -> Obj(
        withPath(fieldPath, field) -> Obj(Chunk.fromIterable(termFields ++ queryName.map("_name" -> _.toJson)))
      )
    )
  }
}

sealed trait TermsQuery[S] extends ElasticQuery[S] with HasBoost[TermsQuery[S]] with HasQueryName[TermsQuery[S]]

private[elasticsearch] final case class Terms[S, A: ElasticPrimitive](
  field: String,
  values: Chunk[A],
  boost: Option[Double],
  queryName: Option[String] = None
) extends TermsQuery[S] { self =>

  def boost(value: Double): TermsQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): TermsQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val termsFields =
      Some(withPath(fieldPath, field) -> Arr(values.map(_.toJson))) ++ boost.map("boost" -> _.toJson)

    Obj("terms" -> Obj(Chunk.fromIterable(termsFields ++ queryName.map("_name" -> _.toJson))))
  }
}

sealed trait TermsSetQuery[S]
    extends ElasticQuery[S]
    with HasBoost[TermsSetQuery[S]]
    with HasQueryName[TermsSetQuery[S]]

private[elasticsearch] final case class TermsSet[S, A: ElasticPrimitive](
  field: String,
  terms: Chunk[A],
  boost: Option[Double],
  minimumShouldMatchField: Option[String],
  minimumShouldMatchScript: Option[ScriptDefinition],
  queryName: Option[String] = None
) extends TermsSetQuery[S] { self =>

  def boost(value: Double): TermsSetQuery[S] =
    self.copy(boost = Some(value))

  def name(value: String): TermsSetQuery[S] =
    self.copy(queryName = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val termsSetFields =
      Some("terms" -> Arr(terms.map(_.toJson))) ++ minimumShouldMatchField.map(field =>
        "minimum_should_match_field" -> withPath(fieldPath, field).toJson
      ) ++ minimumShouldMatchScript.map("minimum_should_match_script" -> _.toJson) ++ boost.map("boost" -> _.toJson)

    Obj(
      "terms_set" -> Obj(
        withPath(fieldPath, field) -> Obj(Chunk.fromIterable(termsSetFields ++ queryName.map("_name" -> _.toJson)))
      )
    )
  }
}

sealed trait WildcardQuery[S]
    extends ElasticQuery[S]
    with HasBoost[WildcardQuery[S]]
    with HasCaseInsensitive[WildcardQuery[S]]
    with HasQueryName[WildcardQuery[S]] {

  /**
   * Sets the `rewrite` parameter for the [[zio.elasticsearch.query.WildcardQuery]]. It defines how the terms to which
   * the query expands are scored.
   *
   * @param value
   *   the [[zio.elasticsearch.query.RewriteMethod]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.query.WildcardQuery]] enriched with the `rewrite` parameter.
   */
  def rewrite(value: RewriteMethod): WildcardQuery[S]
}

private[elasticsearch] final case class Wildcard[S](
  field: String,
  value: String,
  boost: Option[Double],
  caseInsensitive: Option[Boolean],
  queryName: Option[String] = None,
  rewrite: Option[RewriteMethod] = None
) extends WildcardQuery[S] { self =>

  def boost(value: Double): WildcardQuery[S] =
    self.copy(boost = Some(value))

  def caseInsensitive(value: Boolean): WildcardQuery[S] =
    self.copy(caseInsensitive = Some(value))

  def name(value: String): WildcardQuery[S] =
    self.copy(queryName = Some(value))

  def rewrite(value: RewriteMethod): WildcardQuery[S] =
    self.copy(rewrite = Some(value))

  private[elasticsearch] def toJson(fieldPath: Option[String]): Json = {
    val wildcardFields = Chunk(
      Some("value" -> value.toJson),
      boost.map("boost" -> _.toJson),
      caseInsensitive.map("case_insensitive" -> _.toJson),
      queryName.map("_name" -> _.toJson),
      rewrite.map("rewrite" -> _.toString.toJson)
    ).flatten

    Obj("wildcard" -> Obj(withPath(fieldPath, field) -> Obj(wildcardFields)))
  }
}
