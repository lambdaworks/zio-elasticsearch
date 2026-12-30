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

import zio.elasticsearch.ElasticPrimitive.ElasticPrimitive
import zio.elasticsearch.data.{GeoPoint, GeoShape, IndexedShape, PinnedDocument}
import zio.elasticsearch.query._
import zio.elasticsearch.script.Script
import zio.schema.Schema
import zio.{Chunk, Duration}

import java.time.temporal.Temporal

object ElasticQuery {

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoostingQuery]] with queries that must satisfy the criteria
   * using the specified parameters. [[zio.elasticsearch.query.BoostingQuery]] returns documents that match the query
   * marked as positive while reducing the relevance score of documents that also match a query which is marked as
   * negative query.
   *
   * @param negativeBoost
   *   the number between 0 and 1.0 used to decrease the relevance score of documents matching the negative query
   * @param negativeQuery
   *   the query that decreases the relevance score of matching documents
   * @param positiveQuery
   *   the query that must be satisfied
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.BoostingQuery]] that represents the boost query to be performed.
   */
  final def boosting[S: Schema](
    negativeBoost: Double,
    negativeQuery: ElasticQuery[S],
    positiveQuery: ElasticQuery[S]
  ): BoostingQuery[S] =
    Boosting(negativeBoost = negativeBoost, negativeQuery = negativeQuery, positiveQuery = positiveQuery)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoostingQuery]] with queries that must satisfy the criteria
   * using the specified parameters. [[zio.elasticsearch.query.BoostingQuery]] returns documents that match the query
   * marked as positive while reducing the relevance score of documents that also match a query which is marked as
   * negative query.
   *
   * @param negativeBoost
   *   the number between 0 and 1.0 used to decrease the relevance score of documents matching the negative query
   * @param negativeQuery
   *   the query that decreases the relevance score of matching documents
   * @param positiveQuery
   *   the query that must be satisfied
   * @return
   *   an instance of [[zio.elasticsearch.query.BoostingQuery]] that represents the boost query to be performed.
   */
  final def boosting(
    negativeBoost: Double,
    negativeQuery: ElasticQuery[Any],
    positiveQuery: ElasticQuery[Any]
  ): BoostingQuery[Any] =
    Boosting(negativeBoost = negativeBoost, negativeQuery = negativeQuery, positiveQuery = positiveQuery)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.CombinedFieldsQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.CombinedFieldsQuery]] analyzes the query text and searches it across multiple text fields
   * as if their contents had been indexed into one combined field. Fields can be optional or multi-valued in the
   * document (e.g. `Option[String]` or `List[String]`), as long as they are mapped as `text`.
   *
   * @param value
   *   the text value to be matched
   * @param field
   *   the first type-safe text field to search in
   * @param fields
   *   additional type-safe text fields to search in
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope; it ensures that all
   *   fields are defined for the same document type
   * @return
   *   an instance of [[zio.elasticsearch.query.CombinedFieldsQuery]] that represents the combined fields query to be
   *   performed.
   */
  final def combinedFields[S: Schema](
    value: String,
    field: Field[S, _],
    fields: Field[S, _]*
  ): CombinedFieldsQuery[S] =
    CombinedFields(
      fields = Chunk.fromIterable((field +: fields).map(_.toString)),
      value = value,
      autoGenerateSynonymsPhraseQuery = None,
      boost = None,
      minimumShouldMatch = None,
      operator = None,
      queryName = None,
      zeroTermsQuery = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.CombinedFieldsQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.CombinedFieldsQuery]] analyzes the query text and searches it across multiple text fields
   * as if their contents had been indexed into one combined field.
   *
   * @param value
   *   the text value to be matched
   * @param field
   *   the first text field to search in, optionally with a boost, which must not be lower than 1 (e.g. `title^2`)
   * @param fields
   *   additional text fields to search in, optionally with boosts, which must not be lower than 1 (e.g. `title^2`)
   * @return
   *   an instance of [[zio.elasticsearch.query.CombinedFieldsQuery]] that represents the combined fields query to be
   *   performed.
   */
  final def combinedFields(value: String, field: String, fields: String*): CombinedFieldsQuery[Any] =
    CombinedFields(
      fields = Chunk.fromIterable(field +: fields),
      value = value,
      autoGenerateSynonymsPhraseQuery = None,
      boost = None,
      minimumShouldMatch = None,
      operator = None,
      queryName = None,
      zeroTermsQuery = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.ConstantScoreQuery]] with a specified query.
   * [[zio.elasticsearch.query.ConstantScoreQuery]] wraps a filter query and returns every matching document with a
   * relevance score equal to the boost parameter value.
   *
   * @param query
   *   query to be wrapped inside of constant score query
   * @tparam S
   *   document for which field query is specified for. An implicit `Schema` instance must be provided in the scope
   * @return
   *   an instance of [[zio.elasticsearch.query.ConstantScoreQuery]] that represents the constant score query with query
   *   that must satisfy the criteria to be performed.
   */
  final def constantScore[S: Schema](query: ElasticQuery[S]): ConstantScoreQuery[S] =
    ConstantScore[S](query = query, boost = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ConstantScoreQuery]] with a specified query.
   * [[zio.elasticsearch.query.ConstantScoreQuery]] wraps a filter query and returns every matching document with a
   * relevance score equal to the boost parameter value.
   *
   * @param query
   *   query to be wrapped inside of constant score query
   * @return
   *   an instance of [[zio.elasticsearch.query.ConstantScoreQuery]] that represents the constant score query with query
   *   that must satisfy the criteria to be performed.
   */
  final def constantScore(query: ElasticQuery[Any]): ConstantScoreQuery[Any] =
    ConstantScore[Any](query = query, boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that contains the
   * specified value in the specified field.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query in the pattern that represents `contains` (wildcard characters `*` and
   *   `?` are matched literally)
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def contains[S](field: Field[S, String], value: String): WildcardQuery[S] =
    Wildcard(field = field.toString, value = s"*${escapeWildcard(value)}*", boost = None, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that contains the
   * specified value in the specified field.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query in the pattern that represents `contains` (wildcard characters `*` and
   *   `?` are matched literally)
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def contains(field: String, value: String): WildcardQuery[Any] =
    Wildcard(field = field, value = s"*${escapeWildcard(value)}*", boost = None, caseInsensitive = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DisjunctionMax]] using the specified parameters.
   *
   * @param queries
   *   the rest of the queries to be wrapped inside of disjunction max query
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.DisjunctionMax]] that represents the `disjunction max` query to be
   *   performed.
   */
  final def disjunctionMax[S: Schema](query: ElasticQuery[S], queries: ElasticQuery[S]*): DisjunctionMaxQuery[S] =
    DisjunctionMax[S](queries = query +: Chunk.fromIterable(queries), tieBreaker = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DisjunctionMax]] using the specified parameters.
   *
   * @param queries
   *   the rest of the queries to be wrapped inside of disjunction max query
   * @return
   *   an instance of [[zio.elasticsearch.query.DisjunctionMax]] that represents the `disjunction max` query to be
   *   performed.
   */
  final def disjunctionMax(query: ElasticQuery[Any], queries: ElasticQuery[Any]*): DisjunctionMaxQuery[Any] =
    DisjunctionMax[Any](queries = query +: Chunk.fromIterable(queries), tieBreaker = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose date is closer to
   * the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the type-safe field for which the query is specified. It has to be mapped as `date` or `date_nanos`, and it can
   *   be optional or multi-valued in the document
   * @param origin
   *   the date from which the distance should be measured. It is sent in the ISO 8601 format, with nine fraction digits
   *   if it has a time (e.g. `2024-10-10T10:15:30.000000000Z`), which has to fit the `format` of the field. For a field
   *   with a different `format`, use the overload with a `String` origin. Elasticsearch rounds a date without a time up
   *   to the end of that day, while a date with a time is an exact moment
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive, and at least one millisecond for a `date` field
   * @tparam S
   *   document for which field query is executed
   * @tparam A
   *   the type of the date used as the `origin`
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature[S, A <: Temporal: ElasticPrimitive](
    field: Field[S, _],
    origin: A,
    pivot: Duration
  ): DistanceFeatureQuery[S] =
    DistanceFeature(
      field = field.toString,
      origin = DistanceFeature.encodeOrigin(origin),
      pivot = TimeValue(pivot),
      boost = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose date is closer to
   * the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the field for which the query is specified. It has to be mapped as `date` or `date_nanos`
   * @param origin
   *   the date from which the distance should be measured. It is sent in the ISO 8601 format, with nine fraction digits
   *   if it has a time (e.g. `2024-10-10T10:15:30.000000000Z`), which has to fit the `format` of the field. For a field
   *   with a different `format`, use the overload with a `String` origin. Elasticsearch rounds a date without a time up
   *   to the end of that day, while a date with a time is an exact moment
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive, and at least one millisecond for a `date` field
   * @tparam A
   *   the type of the date used as the `origin`
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature[A <: Temporal: ElasticPrimitive](
    field: String,
    origin: A,
    pivot: Duration
  ): DistanceFeatureQuery[Any] =
    DistanceFeature(
      field = field,
      origin = DistanceFeature.encodeOrigin(origin),
      pivot = TimeValue(pivot),
      boost = None,
      queryName = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose date is closer to
   * the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the type-safe field for which the query is specified. It has to be mapped as `date` or `date_nanos`, and it can
   *   be optional or multi-valued in the document
   * @param origin
   *   the date from which the distance should be measured, either formatted as the `format` of the field defines, or as
   *   a date math expression (e.g. `now-1d`). Elasticsearch rounds missing parts of the date up, e.g. to the end of the
   *   day for a date without a time, or by 999 milliseconds for a time without a fraction of a second
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive, and at least one millisecond for a `date` field
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature[S](
    field: Field[S, _],
    origin: String,
    pivot: Duration
  ): DistanceFeatureQuery[S] =
    DistanceFeature(
      field = field.toString,
      origin = origin,
      pivot = TimeValue(pivot),
      boost = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose date is closer to
   * the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the field for which the query is specified. It has to be mapped as `date` or `date_nanos`
   * @param origin
   *   the date from which the distance should be measured, either formatted as the `format` of the field defines, or as
   *   a date math expression (e.g. `now-1d`). Elasticsearch rounds missing parts of the date up, e.g. to the end of the
   *   day for a date without a time, or by 999 milliseconds for a time without a fraction of a second
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive, and at least one millisecond for a `date` field
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature(
    field: String,
    origin: String,
    pivot: Duration
  ): DistanceFeatureQuery[Any] =
    DistanceFeature(
      field = field,
      origin = origin,
      pivot = TimeValue(pivot),
      boost = None,
      queryName = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose location is closer
   * to the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the type-safe field for which the query is specified. It has to be mapped as `geo_point`, and it can be optional
   *   or multi-valued in the document
   * @param origin
   *   the geo-point from which the distance should be measured
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature[S](
    field: Field[S, _],
    origin: GeoPoint,
    pivot: Distance
  ): DistanceFeatureQuery[S] =
    DistanceFeature(
      field = field.toString,
      origin = s"${origin.lat},${origin.lon}",
      pivot = pivot.toString,
      boost = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose location is closer
   * to the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the field for which the query is specified. It has to be mapped as `geo_point`
   * @param origin
   *   the geo-point from which the distance should be measured
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature(
    field: String,
    origin: GeoPoint,
    pivot: Distance
  ): DistanceFeatureQuery[Any] =
    DistanceFeature(
      field = field,
      origin = s"${origin.lat},${origin.lon}",
      pivot = pivot.toString,
      boost = None,
      queryName = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose location is closer
   * to the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the type-safe field for which the query is specified. It has to be mapped as `geo_point`, and it can be optional
   *   or multi-valued in the document
   * @param origin
   *   the geo-point from which the distance should be measured, defined as geo-hash
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature[S](
    field: Field[S, _],
    origin: GeoHash,
    pivot: Distance
  ): DistanceFeatureQuery[S] =
    DistanceFeature(
      field = field.toString,
      origin = GeoHash.unwrap(origin),
      pivot = pivot.toString,
      boost = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.DistanceFeatureQuery]] boosts the relevance score of documents whose location is closer
   * to the `origin`. Documents without a value of the field are not matched.
   *
   * @param field
   *   the field for which the query is specified. It has to be mapped as `geo_point`
   * @param origin
   *   the geo-point from which the distance should be measured, defined as geo-hash
   * @param pivot
   *   the distance from the `origin` at which documents receive half of the `boost` as their score. It has to be
   *   positive
   * @return
   *   an instance of [[zio.elasticsearch.query.DistanceFeatureQuery]] that represents the `distance_feature` query to
   *   be performed.
   */
  final def distanceFeature(
    field: String,
    origin: GeoHash,
    pivot: Distance
  ): DistanceFeatureQuery[Any] =
    DistanceFeature(
      field = field,
      origin = GeoHash.unwrap(origin),
      pivot = pivot.toString,
      boost = None,
      queryName = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.ExistsQuery]], that checks existence of the field,
   * using the specified parameters.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.ExistsQuery]] that represents the exists query to be performed.
   */
  final def exists[S](field: Field[S, _]): ExistsQuery[S] =
    Exists(field = field.toString, boost = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ExistsQuery]], that checks existence of the field, using the
   * specified parameters.
   *
   * @param field
   *   the field for which query is specified for
   * @return
   *   an instance of [[zio.elasticsearch.query.ExistsQuery]] that represents the exists query to be performed.
   */
  final def exists(field: String): ExistsQuery[Any] =
    Exists(field = field, boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must satisfy the
   * criteria using the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `filter` inside of the `Bool` query
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must
   *   satisfy the criteria.
   */
  final def filter[S: Schema](queries: ElasticQuery[S]*): BoolQuery[S] =
    Bool[S](
      filter = Chunk.fromIterable(queries),
      must = Chunk.empty,
      mustNot = Chunk.empty,
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must satisfy the criteria using
   * the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `filter` inside of the `Bool` query
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must
   *   satisfy the criteria.
   */
  final def filter(queries: ElasticQuery[Any]*): BoolQuery[Any] =
    Bool[Any](
      filter = Chunk.fromIterable(queries),
      must = Chunk.empty,
      mustNot = Chunk.empty,
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.FunctionScore]] query with one or multiple
   * [[zio.elasticsearch.query.FunctionScoreFunction]].
   *
   * @param functions
   *   [[zio.elasticsearch.query.FunctionScoreFunction]] functions that will be part of
   *   [[zio.elasticsearch.query.FunctionScore]] query
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScore]] that represents the Function Score Query with functions
   *   that are used to calculate score for result.
   */
  final def functionScore[S: Schema](
    functions: FunctionScoreFunction[S]*
  ): FunctionScoreQuery[S] =
    FunctionScore[S](
      functionScoreFunctions = Chunk.fromIterable(functions),
      boost = None,
      boostMode = None,
      maxBoost = None,
      minScore = None,
      query = None,
      scoreMode = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.FunctionScore]] query with one or multiple
   * [[zio.elasticsearch.query.FunctionScoreFunction]].
   *
   * @param functions
   *   [[zio.elasticsearch.query.FunctionScoreFunction]] functions that will be part of
   *   [[zio.elasticsearch.query.FunctionScore]] query
   * @return
   *   an instance of [[zio.elasticsearch.query.FunctionScore]] that represents the Function Score Query with functions
   *   that are used to calculate score for result.
   */
  final def functionScore(
    functions: FunctionScoreFunction[Any]*
  ): FunctionScoreQuery[Any] =
    FunctionScore[Any](
      functionScoreFunctions = Chunk.fromIterable(functions),
      boost = None,
      boostMode = None,
      maxBoost = None,
      minScore = None,
      query = None,
      scoreMode = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.FuzzyQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.FuzzyQuery]] returns documents that contain terms similar to the search term, as measured
   * by a Levenshtein edit distance.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.FuzzyQuery]] that represents the `fuzzy` query to be performed.
   */
  final def fuzzy[S](field: Field[S, String], value: String): FuzzyQuery[S] =
    Fuzzy(field = field.toString, value = value, fuzziness = None, maxExpansions = None, prefixLength = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.FuzzyQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.FuzzyQuery]] returns documents that contain terms similar to the search term, as measured
   * by a Levenshtein edit distance.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.FuzzyQuery]] that represents the `fuzzy` query to be performed.
   */
  final def fuzzy(field: String, value: String): FuzzyQuery[Any] =
    Fuzzy(field = field, value = value, fuzziness = None, maxExpansions = None, prefixLength = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoBoundingBoxQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe GeoPoint field for which the bounding box query is specified
   * @param topLeft
   *   the geo-point representing the top-left corner of the bounding box
   * @param bottomRight
   *   the geo-point representing the bottom-right corner of the bounding box
   * @tparam S
   *   the type of document on which the query is defined
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoBoundingBoxQuery]] that represents the `geo_bounding_box` query to be
   *   performed.
   */
  final def geoBoundingBox[S](
    field: Field[S, GeoPoint],
    topLeft: GeoPoint,
    bottomRight: GeoPoint
  ): GeoBoundingBoxQuery[S] =
    GeoBoundingBox(
      field = field.toString,
      bottomRight = bottomRight,
      topLeft = topLeft,
      boost = None,
      ignoreUnmapped = None,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoBoundingBoxQuery]] using the specified parameters.
   *
   * @param field
   *   the name of the GeoPoint field for which the bounding box query is specified
   * @param topLeft
   *   the geo-point representing the top-left corner of the bounding box
   * @param bottomRight
   *   the geo-point representing the bottom-right corner of the bounding box
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoBoundingBoxQuery]] that represents the `geo_bounding_box` query to be
   *   performed.
   */
  final def geoBoundingBox(
    field: String,
    topLeft: GeoPoint,
    bottomRight: GeoPoint
  ): GeoBoundingBoxQuery[Any] =
    GeoBoundingBox(
      field = field,
      bottomRight = bottomRight,
      topLeft = topLeft,
      boost = None,
      ignoreUnmapped = None,
      queryName = None,
      validationMethod = None
    )

  @deprecated("Use `geoBoundingBox` instead, which is named like the other queries.", "0.7.0")
  final def geoBoundingBoxQuery[S](
    field: Field[S, GeoPoint],
    topLeft: GeoPoint,
    bottomRight: GeoPoint
  ): GeoBoundingBoxQuery[S] =
    geoBoundingBox(field = field, topLeft = topLeft, bottomRight = bottomRight)

  @deprecated("Use `geoBoundingBox` instead, which is named like the other queries.", "0.7.0")
  final def geoBoundingBoxQuery(
    field: String,
    topLeft: GeoPoint,
    bottomRight: GeoPoint
  ): GeoBoundingBoxQuery[Any] =
    geoBoundingBox(field = field, topLeft = topLeft, bottomRight = bottomRight)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoDistanceQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe GeoPoint field for which the query is specified
   * @param point
   *   the geo-point from which the distance should be measured
   * @param distance
   *   the distance within which values should be matched
   * @tparam S
   *   the type of document on which the query is defined
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] that represents the `geo_distance` query to be
   *   performed.
   */
  final def geoDistance[S](field: Field[S, GeoPoint], point: GeoPoint, distance: Distance): GeoDistanceQuery[S] =
    GeoDistance(
      field = field.toString,
      point = s"${point.lat},${point.lon}",
      distance = distance,
      distanceType = None,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which the query is specified
   * @param point
   *   the geo-point from which the distance should be measured
   * @param distance
   *   the distance within which values should be matched
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] that represents the `geo_distance` query to be
   *   performed.
   */
  final def geoDistance(field: String, point: GeoPoint, distance: Distance): GeoDistanceQuery[Any] =
    GeoDistance(
      field = field,
      point = s"${point.lat},${point.lon}",
      distance = distance,
      distanceType = None,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoDistanceQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe field for which the query is specified
   * @param point
   *   the geo-point from which the distance should be measured, defined as geo-hash
   * @param distance
   *   the distance within which values should be matched
   * @tparam S
   *   the type of document on which the query is defined
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] that represents the `geo_distance` query to be
   *   performed.
   */
  final def geoDistance[S](field: Field[S, GeoPoint], point: GeoHash, distance: Distance): GeoDistanceQuery[S] =
    GeoDistance(
      field = field.toString,
      point = GeoHash.unwrap(point),
      distance = distance,
      distanceType = None,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which the query is specified
   * @param point
   *   the geo-point from which the distance should be measured, defined as geo-hash
   * @param distance
   *   the distance within which values should be matched
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoDistanceQuery]] that represents the `geo_distance` query to be
   *   performed.
   */
  final def geoDistance(field: String, point: GeoHash, distance: Distance): GeoDistanceQuery[Any] =
    GeoDistance(
      field = field,
      point = GeoHash.unwrap(point),
      distance = distance,
      distanceType = None,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoPolygonQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param coordinates
   *   list of longitudes and latitudes of the desired points written as string (e.g. ["40, 31", "25, 31"]) or geo hash
   *   (e.g. ["drm3btev3e86", "drm3btev3e87"])
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoPolygonQuery]] that represents `geo_polygon` query to be performed.
   */
  @deprecated(
    "Elasticsearch deprecated the `geo_polygon` query in 7.12. Use `geoShape` with `GeoShape.Polygon` instead.",
    "0.7.0"
  )
  final def geoPolygon[S](field: Field[S, _], coordinates: Chunk[String]): GeoPolygonQuery[S] =
    GeoPolygon(
      field = field.toString,
      points = coordinates,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoPolygonQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which query is specified for
   * @param coordinates
   *   list of longitudes and latitudes of the desired points written as string (e.g. ["40, 31", "25, 31"]) or geo hash
   *   (e.g. ["drm3btev3e86", "drm3btev3e87"])
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoPolygonQuery]] that represents `geo_polygon` query to be performed.
   */
  @deprecated(
    "Elasticsearch deprecated the `geo_polygon` query in 7.12. Use `geoShape` with `GeoShape.Polygon` instead.",
    "0.7.0"
  )
  final def geoPolygon(field: String, coordinates: Chunk[String]): GeoPolygonQuery[Any] =
    GeoPolygon(
      field = field,
      points = coordinates,
      queryName = None,
      validationMethod = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoShapeQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe field for which the query is specified
   * @param shape
   *   the shape to match documents against
   * @tparam S
   *   the type of document on which the query is defined
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoShapeQuery]] that represents the `geo_shape` query to be performed.
   */
  final def geoShape[S](field: Field[S, _], shape: GeoShape): GeoShapeQuery[S] =
    GeoShapeMatch(
      field = field.toString,
      shape = Right(shape),
      relation = None,
      boost = None,
      ignoreUnmapped = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoShapeQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which the query is specified
   * @param shape
   *   the shape to match documents against
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoShapeQuery]] that represents the `geo_shape` query to be performed.
   */
  final def geoShape(field: String, shape: GeoShape): GeoShapeQuery[Any] =
    GeoShapeMatch(
      field = field,
      shape = Right(shape),
      relation = None,
      boost = None,
      ignoreUnmapped = None,
      queryName = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.GeoShapeQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe field for which the query is specified
   * @param indexedShape
   *   the reference to a shape stored in another document
   * @tparam S
   *   the type of document on which the query is defined
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoShapeQuery]] that represents the `geo_shape` query to be performed.
   */
  final def geoShape[S](field: Field[S, _], indexedShape: IndexedShape): GeoShapeQuery[S] =
    GeoShapeMatch(
      field = field.toString,
      shape = Left(indexedShape),
      relation = None,
      boost = None,
      ignoreUnmapped = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.GeoShapeQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which the query is specified
   * @param indexedShape
   *   the reference to a shape stored in another document
   * @return
   *   an instance of [[zio.elasticsearch.query.GeoShapeQuery]] that represents the `geo_shape` query to be performed.
   */
  final def geoShape(field: String, indexedShape: IndexedShape): GeoShapeQuery[Any] =
    GeoShapeMatch(
      field = field,
      shape = Left(indexedShape),
      relation = None,
      boost = None,
      ignoreUnmapped = None,
      queryName = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.HasChildQuery]] using the specified parameters.
   *
   * @param childType
   *   a name of the child relationship mapped for the join field
   * @param query
   *   the type-safe [[zio.elasticsearch.ElasticQuery]] object representing query you wish to run on child documents of
   *   the child `type` field
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.HasChildQuery]] that represents the `has child query` to be performed.
   */
  final def hasChild[S: Schema](childType: String, query: ElasticQuery[S]): HasChildQuery[S] =
    HasChild(
      childType = childType,
      query = query,
      ignoreUnmapped = None,
      innerHitsField = None,
      maxChildren = None,
      minChildren = None,
      scoreMode = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.HasChildQuery]] using the specified parameters.
   *
   * @param childType
   *   a name of the child relationship mapped for the join field
   * @param query
   *   the [[zio.elasticsearch.ElasticQuery]] object representing query you wish to run on child documents of the child
   *   `type` field
   * @return
   *   an instance of [[zio.elasticsearch.query.HasChildQuery]] that represents the `has child query` to be performed.
   */
  final def hasChild(childType: String, query: ElasticQuery[Any]): HasChildQuery[Any] =
    HasChild(
      childType = childType,
      query = query,
      ignoreUnmapped = None,
      innerHitsField = None,
      maxChildren = None,
      minChildren = None,
      scoreMode = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.HasParentQuery]] using the specified parameters.
   *
   * @param parentType
   *   a name of the parent relationship mapped for the join field
   * @param query
   *   the type-safe [[zio.elasticsearch.ElasticQuery]] object representing query you wish to run on parent documents of
   *   the `parent_type` field
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.HasParentQuery]] that represents the has parent query to be performed.
   */
  final def hasParent[S: Schema](parentType: String, query: ElasticQuery[S]): HasParentQuery[S] =
    HasParent(
      parentType = parentType,
      query = query,
      boost = None,
      ignoreUnmapped = None,
      innerHitsField = None,
      score = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.HasParentQuery]] using the specified parameters.
   *
   * @param parentType
   *   a name of the parent relationship mapped for the join field
   * @param query
   *   the [[zio.elasticsearch.ElasticQuery]] object representing query you wish to run on parent documents of the
   *   `parent_type` field
   * @return
   *   an instance of [[zio.elasticsearch.query.HasParentQuery]] that represents the has parent query to be performed.
   */
  final def hasParent(parentType: String, query: ElasticQuery[Any]): HasParentQuery[Any] =
    HasParent(
      parentType = parentType,
      query = query,
      boost = None,
      ignoreUnmapped = None,
      innerHitsField = None,
      score = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.IdsQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.IdsQuery]] is used for matching documents containing a value that matches a provided
   * pattern value.
   *
   * @param value
   *   value that will be used for the query
   * @param values
   *   array of optional values that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.IdsQuery]] that represents the ids query to be performed.
   */
  final def ids(value: String, values: String*): IdsQuery[Any] =
    Ids(values = Chunk.fromIterable(value +: values))

  /**
   * Constructs a type-safe intervals query by combining a field and an interval rule.
   *
   * The resulting query wraps the specified interval query under the given type-safe field in the intervals query
   * structure.
   *
   * @param field
   *   the type-safe field on which the query is executed
   * @param rule
   *   an instance of [[zio.elasticsearch.query.IntervalRule]] representing the interval query rule, defined for the
   *   same document type as the `field`
   * @tparam S
   *   the document type for which the query is defined. An implicit `Schema` instance must be in scope; it ensures that
   *   the `field` and the `rule` are defined for the same document type
   * @return
   *   an [[zio.elasticsearch.ElasticQuery]] instance representing the intervals query.
   */
  final def intervals[S: Schema](field: Field[S, _], rule: IntervalRule[S]): IntervalsQuery[S] =
    Intervals(field = field.toString, rule = rule)

  /**
   * Constructs an intervals query by combining a field and an interval query.
   *
   * The resulting query wraps the specified interval query under the given field in the intervals query structure.
   *
   * @param field
   *   the name of the field to be queried
   * @param rule
   *   an instance of [[zio.elasticsearch.query.IntervalRule]] representing the interval query rule
   * @return
   *   an [[zio.elasticsearch.ElasticQuery]] instance representing the intervals query.
   */
  final def intervals(field: String, rule: IntervalRule[Any]): IntervalsQuery[Any] =
    Intervals(field = field, rule = rule)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.KNNQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.KNNQuery]] is used to perform a k-nearest neighbor (kNN) search and returns the matching
   * documents.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param k
   *   number of nearest neighbors to return as top hits (must be less than `numCandidates`)
   * @param numCandidates
   *   number of nearest neighbor candidates to consider per shard
   * @param queryVector
   *   query vector
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.KNNQuery]] that represents the kNN query to be performed.
   */
  final def kNN[S](field: Field[S, _], k: Int, numCandidates: Int, queryVector: Chunk[Double]): KNNQuery[S] =
    KNN(field = field.toString, k = k, numCandidates = numCandidates, queryVector = queryVector, similarity = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.KNNQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.KNNQuery]] is used to perform a k-nearest neighbor (kNN) search and returns the matching
   * documents.
   *
   * @param field
   *   the field for which query is specified for
   * @param k
   *   number of nearest neighbors to return as top hits (must be less than `numCandidates`)
   * @param numCandidates
   *   number of nearest neighbor candidates to consider per shard
   * @param queryVector
   *   query vector
   * @return
   *   an instance of [[zio.elasticsearch.query.KNNQuery]] that represents the kNN query to be performed.
   */
  final def kNN(field: String, k: Int, numCandidates: Int, queryVector: Chunk[Double]): KNNQuery[Any] =
    KNN(field = field, k = k, numCandidates = numCandidates, queryVector = queryVector, similarity = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchAllQuery]] used for matching all documents.
   *
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchAllQuery]] that represents the match all query to be performed.
   */
  final def matchAll: MatchAllQuery =
    MatchAll(boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] using the specified
   * parameters. [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] analyzes its input and constructs a
   * [[zio.elasticsearch.query.BoolQuery]] from the terms. Each term except the last is used in a
   * [[zio.elasticsearch.query.TermQuery]]. The last term is used in a [[zio.elasticsearch.query.PrefixQuery]] query.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @tparam S
   *   document for which field query is executed
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] that represents the match boolean prefix query
   *   to be performed.
   */
  final def matchBooleanPrefix[S, A: ElasticPrimitive](field: Field[S, A], value: A): MatchBooleanPrefixQuery[S] =
    MatchBooleanPrefix(field = field.toString, value, minimumShouldMatch = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] analyzes its input and constructs a
   * [[zio.elasticsearch.query.BoolQuery]] from the terms. Each term except the last is used in a
   * [[zio.elasticsearch.query.TermQuery]]. The last term is used in a [[zio.elasticsearch.query.PrefixQuery]].
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchBooleanPrefixQuery]] that represents the match boolean prefix query
   *   to be performed.
   */
  final def matchBooleanPrefix[A: ElasticPrimitive](field: String, value: A): MatchBooleanPrefixQuery[Any] =
    MatchBooleanPrefix(field = field, value = value, minimumShouldMatch = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.MatchQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchQuery]] is used for matching a provided text, number, date or boolean value.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @tparam S
   *   document for which field query is executed
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchQuery]] that represents the match query to be performed.
   */
  final def matches[S, A: ElasticPrimitive](field: Field[S, A], value: A): MatchQuery[S] =
    Match(field = field.toString, value = value)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchQuery]] is used for matching a provided text, number, date or boolean value.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchQuery]] that represents the match query to be performed.
   */
  final def matches[A: ElasticPrimitive](field: String, value: A): MatchQuery[Any] =
    Match(field = field, value = value)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchNoneQuery]] used for matching no documents. It is the
   * inverse of [[zio.elasticsearch.query.MatchAllQuery]].
   *
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchNoneQuery]] that represents the match none query to be performed.
   */
  final def matchNone: MatchNoneQuery =
    MatchNone()

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.MatchPhraseQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchPhraseQuery]] analyzes the text and creates a phrase query out of the analyzed text.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchPhraseQuery]] that represents the match phrase query to be
   *   performed.
   */
  final def matchPhrase[S](field: Field[S, String], value: String): MatchPhraseQuery[S] =
    MatchPhrase(field = field.toString, value = value, boost = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchPhraseQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchPhraseQuery]] analyzes the text and creates a phrase query out of the analyzed text.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   the value to be matched, represented by an instance of type `A`
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchPhraseQuery]] that represents the match phrase query to be
   *   performed.
   */
  final def matchPhrase(field: String, value: String): MatchPhraseQuery[Any] =
    MatchPhrase(field = field, value = value, boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] using the specified
   * parameters. [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] returns documents that contain the words of a
   * provided text, in the same order as provided. The last term of the provided text is treated as a prefix, matching
   * any words that begin with that term.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   the text value to be matched
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] that represents the match phrase prefix query
   *   to be performed.
   */
  final def matchPhrasePrefix[S](field: Field[S, String], value: String): MatchPhrasePrefixQuery[S] =
    MatchPhrasePrefix(field = field.toString, value = value)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] returns documents that contain the words of a provided text, in
   * the same order as provided. The last term of the provided text is treated as a prefix, matching any words that
   * begin with that term.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   the text value to be matched
   * @return
   *   an instance of [[zio.elasticsearch.query.MatchPhrasePrefixQuery]] that represents the match phrase prefix query
   *   to be performed.
   */
  final def matchPhrasePrefix(field: String, value: String): MatchPhrasePrefixQuery[Any] =
    MatchPhrasePrefix(field = field, value = value)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.MultiMatchQuery]] using the specified parameter.
   * [[zio.elasticsearch.query.MultiMatchQuery]] query builds on the `match` query to allow multi-field queries.
   *
   * @param value
   *   the text value to be matched
   * @return
   *   an instance of [[zio.elasticsearch.query.MultiMatchQuery]] that represents the multi match query to be performed.
   */
  final def multiMatch(value: String): MultiMatchQuery[Any] =
    MultiMatch(fields = Chunk.empty, value = value, boost = None, matchingType = None, minimumShouldMatch = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must satisfy the
   * criteria using the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `must` inside of the `Bool` query
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must
   *   satisfy the criteria.
   */
  final def must[S: Schema](queries: ElasticQuery[S]*): BoolQuery[S] =
    Bool[S](
      filter = Chunk.empty,
      must = Chunk.fromIterable(queries),
      mustNot = Chunk.empty,
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must satisfy the criteria using
   * the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `must` inside of the `Bool` query
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must
   *   satisfy the criteria.
   */
  final def must(queries: ElasticQuery[Any]*): BoolQuery[Any] =
    Bool[Any](
      filter = Chunk.empty,
      must = Chunk.fromIterable(queries),
      mustNot = Chunk.empty,
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must not satisfy the
   * criteria using the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `mustNot` inside of the `Bool` query
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must not
   *   satisfy the criteria.
   */
  final def mustNot[S: Schema](queries: ElasticQuery[S]*): BoolQuery[S] =
    Bool[S](
      filter = Chunk.empty,
      must = Chunk.empty,
      mustNot = Chunk.fromIterable(queries),
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoolQuery]] with queries that must not satisfy the criteria
   * using the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `mustNot` inside of the `Bool` query
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that must not
   *   satisfy the criteria.
   */
  final def mustNot(queries: ElasticQuery[Any]*): BoolQuery[Any] =
    Bool[Any](
      filter = Chunk.empty,
      must = Chunk.empty,
      mustNot = Chunk.fromIterable(queries),
      should = Chunk.empty,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.NestedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.NestedQuery]] wraps another query to search nested fields.
   *
   * @param path
   *   the type-safe path to the field for which query is specified for
   * @param query
   *   the [[zio.elasticsearch.ElasticQuery]] object representing the query to execute on nested objects.
   * @tparam S
   *   document for which field query is executed
   * @tparam A
   *   the type of the value that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.NestedQuery]] that represents the nested query to be performed.
   */
  final def nested[S, A](path: Field[S, Seq[A]], query: ElasticQuery[A]): NestedQuery[S] =
    Nested(path = path.toString, query = query, scoreMode = None, ignoreUnmapped = None, innerHitsField = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.NestedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.NestedQuery]] wraps another query to search nested fields.
   *
   * @param path
   *   the path to the field for which query is specified for
   * @param query
   *   the [[zio.elasticsearch.ElasticQuery]] object representing the query to execute on nested objects.
   * @return
   *   an instance of [[zio.elasticsearch.query.NestedQuery]] that represents the nested query to be performed.
   */
  final def nested(path: String, query: ElasticQuery[_]): NestedQuery[Any] =
    Nested(path = path, query = query, scoreMode = None, ignoreUnmapped = None, innerHitsField = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ParentIdQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.ParentIdQuery]] returns child documents joined to a specific parent document.
   *
   * @param childType
   *   a name of the child relationship mapped for the join field
   * @param id
   *   the ID of the parent document
   * @return
   *   an instance of [[zio.elasticsearch.query.ParentIdQuery]] that represents the parent id query to be performed.
   */
  final def parentId(childType: String, id: String): ParentIdQuery =
    ParentId(childType = childType, id = id, ignoreUnmapped = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.PinnedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PinnedQuery]] returns the specified documents first, in the given order, followed by the
   * documents that match the `organic` query.
   *
   * @param organic
   *   the query that finds the documents returned after the pinned ones
   * @param ids
   *   the IDs of the documents to pin, without duplicates (Elasticsearch allows at most 100)
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.PinnedQuery]] that represents the pinned query to be performed.
   */
  final def pinned[S: Schema](organic: ElasticQuery[S], ids: DocumentId*): PinnedQuery[S] =
    Pinned[S](organic = organic, pinned = Left(Chunk.fromIterable(ids)), queryName = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.PinnedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PinnedQuery]] returns the specified documents first, in the given order, followed by the
   * documents that match the `organic` query.
   *
   * @param organic
   *   the query that finds the documents returned after the pinned ones
   * @param ids
   *   the IDs of the documents to pin, without duplicates (Elasticsearch allows at most 100)
   * @return
   *   an instance of [[zio.elasticsearch.query.PinnedQuery]] that represents the pinned query to be performed.
   */
  final def pinned(organic: ElasticQuery[Any], ids: DocumentId*): PinnedQuery[Any] =
    Pinned[Any](organic = organic, pinned = Left(Chunk.fromIterable(ids)), queryName = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.PinnedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PinnedQuery]] returns the specified documents of specific indices first, in the given
   * order, followed by the documents that match the `organic` query.
   *
   * @param organic
   *   the query that finds the documents returned after the pinned ones
   * @param documents
   *   the documents to pin, without duplicates (Elasticsearch allows at most 100)
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.PinnedQuery]] that represents the pinned query to be performed.
   */
  final def pinnedDocuments[S: Schema](organic: ElasticQuery[S], documents: PinnedDocument*): PinnedQuery[S] =
    Pinned[S](organic = organic, pinned = Right(Chunk.fromIterable(documents)), queryName = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.PinnedQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PinnedQuery]] returns the specified documents of specific indices first, in the given
   * order, followed by the documents that match the `organic` query.
   *
   * @param organic
   *   the query that finds the documents returned after the pinned ones
   * @param documents
   *   the documents to pin, without duplicates (Elasticsearch allows at most 100)
   * @return
   *   an instance of [[zio.elasticsearch.query.PinnedQuery]] that represents the pinned query to be performed.
   */
  final def pinnedDocuments(organic: ElasticQuery[Any], documents: PinnedDocument*): PinnedQuery[Any] =
    Pinned[Any](organic = organic, pinned = Right(Chunk.fromIterable(documents)), queryName = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.PrefixQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PrefixQuery]] is used for matching documents that contain a specific prefix in a provided
   * field.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.PrefixQuery]] that represents the prefix query to be performed.
   */
  final def prefix[S](field: Field[S, String], value: String): PrefixQuery[S] =
    Prefix(field = field.toString, value = value, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.PrefixQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.PrefixQuery]] is used for matching documents that contain a specific prefix in a provided
   * field.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.PrefixQuery]] that represents the prefix query to be performed.
   */
  final def prefix(field: String, value: String): PrefixQuery[Any] =
    Prefix(field = field, value = value, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.QueryStringQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.QueryStringQuery]] parses the query string using a strict Lucene-like syntax, supporting
   * operators, wildcards, fuzzy matching and field names within the query string, and returns an error for invalid
   * syntax.
   *
   * @param query
   *   the query string to search for
   * @return
   *   an instance of [[zio.elasticsearch.query.QueryStringQuery]] that represents the query to be performed.
   */
  final def queryString(query: String): QueryStringQuery[Any] =
    QueryString(
      query = query,
      fields = Chunk.empty,
      defaultField = None,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.QueryStringQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.QueryStringQuery]] parses the query string using a strict Lucene-like syntax, supporting
   * operators, wildcards, fuzzy matching and field names within the query string, and returns an error for invalid
   * syntax.
   *
   * @param query
   *   the query string to search for
   * @param field
   *   the first type-safe field to be searched
   * @param fields
   *   remaining type-safe fields to be searched
   * @tparam S
   *   the document type on which the query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.QueryStringQuery]] that represents the query to be performed.
   */
  final def queryString[S: Schema](query: String, field: Field[S, _], fields: Field[S, _]*): QueryStringQuery[S] =
    QueryString[S](
      query = query,
      fields = Chunk.fromIterable((field +: fields).map(_.toString)),
      defaultField = None,
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe unbounded instance of [[zio.elasticsearch.query.RangeQuery]] using the specified parameters.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @tparam S
   *   document for which field query is executed
   * @tparam A
   *   the type of the value that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] that represents the range query to be performed.
   */
  final def range[S, A](field: Field[S, A]): RangeQuery[S, A, Unbounded.type, Unbounded.type] =
    Range.empty(field.toString)

  /**
   * Constructs an unbounded instance of [[zio.elasticsearch.query.RangeQuery]] using the specified parameters.
   *
   * @param field
   *   the field for which query is specified for
   * @return
   *   an instance of [[zio.elasticsearch.query.RangeQuery]] that represents the range query to be performed.
   */
  final def range(field: String): RangeQuery[Any, Any, Unbounded.type, Unbounded.type] =
    Range.empty[Any, Any](field = field)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.RankFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.RankFeatureQuery]] boosts the relevance score of documents based on the numeric value of
   * a `rank_feature` or `rank_features` field. By default, the score is computed with the `saturation` function, whose
   * `pivot` is approximated by Elasticsearch from the values in the index.
   *
   * @param field
   *   the type-safe field for which the query is specified. It has to be mapped as `rank_feature`, and it can be
   *   optional in the document. For a feature of a `rank_features` field, pass the field name as a `String`
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] that represents the `rank_feature` query to be
   *   performed.
   */
  final def rankFeature[S](field: Field[S, _]): RankFeatureQuery[S] =
    RankFeature(field = field.toString, boost = None, function = None, queryName = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RankFeatureQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.RankFeatureQuery]] boosts the relevance score of documents based on the numeric value of
   * a `rank_feature` or `rank_features` field. By default, the score is computed with the `saturation` function, whose
   * `pivot` is approximated by Elasticsearch from the values in the index.
   *
   * @param field
   *   the field for which the query is specified. It has to be mapped as `rank_feature`, or to be a feature of a
   *   `rank_features` field (e.g. `topics.sports`)
   * @return
   *   an instance of [[zio.elasticsearch.query.RankFeatureQuery]] that represents the `rank_feature` query to be
   *   performed.
   */
  final def rankFeature(field: String): RankFeatureQuery[Any] =
    RankFeature(field = field, boost = None, function = None, queryName = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.RegexpQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.RegexpQuery]] returns documents that contain terms matching a regular expression.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   regular expression that will be used for the query
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.RegexpQuery]] that represents the regexp query to be performed.
   */
  final def regexp[S](field: Field[S, String], value: String): RegexpQuery[S] =
    Regexp(field = field.toString, value = value, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.RegexpQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.RegexpQuery]] returns documents that contain terms matching a regular expression.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   regular expression that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.RegexpQuery]] that represents the regexp query to be performed.
   */
  final def regexp(field: String, value: String): RegexpQuery[Any] =
    Regexp(field = field, value = value, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ScriptQuery]] with the provided script.
   * @param script
   *   the script that is used by the query
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptQuery]] that represents the script query to be performed.
   */
  final def script(script: Script): ScriptQuery =
    query.Script(script = script, boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.ScriptScoreQuery]] with a specified query and script.
   * [[zio.elasticsearch.query.ScriptScoreQuery]] uses a script to provide a custom score for the returned documents.
   *
   * @param query
   *   query to be wrapped inside a script score query
   * @param script
   *   the script that is used to compute the score of matching documents
   * @tparam S
   *   document for which field query is specified for. An implicit `Schema` instance must be provided in the scope
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreQuery]] that represents the script score query to be
   *   performed.
   */
  final def scriptScore[S: Schema](query: ElasticQuery[S], script: Script): ScriptScoreQuery[S] =
    ScriptScore[S](query = query, script = script, boost = None, minScore = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.ScriptScoreQuery]] with a specified query and script.
   * [[zio.elasticsearch.query.ScriptScoreQuery]] uses a script to provide a custom score for the returned documents.
   *
   * @param query
   *   query to be wrapped inside a script score query
   * @param script
   *   the script that is used to compute the score of matching documents
   * @return
   *   an instance of [[zio.elasticsearch.query.ScriptScoreQuery]] that represents the script score query to be
   *   performed.
   */
  final def scriptScore(query: ElasticQuery[Any], script: Script): ScriptScoreQuery[Any] =
    ScriptScore[Any](query = query, script = script, boost = None, minScore = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoolQuery]] with queries that should satisfy the criteria using
   * the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `should` inside of the `Bool` query
   * @tparam S
   *   document for which field query is executed. An implicit `Schema` instance must be in scope
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that should
   *   satisfy the criteria.
   */
  final def should[S: Schema](queries: ElasticQuery[S]*): BoolQuery[S] =
    Bool[S](
      filter = Chunk.empty,
      must = Chunk.empty,
      mustNot = Chunk.empty,
      should = Chunk.fromIterable(queries),
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.BoolQuery]] with queries that should satisfy the criteria using
   * the specified parameters.
   *
   * @param queries
   *   a list of queries to add to `should` inside of the `Bool` query
   * @return
   *   an instance of [[zio.elasticsearch.query.BoolQuery]] that represents the bool query with queries that should
   *   satisfy the criteria.
   */
  final def should(queries: ElasticQuery[Any]*): BoolQuery[Any] =
    Bool[Any](
      filter = Chunk.empty,
      must = Chunk.empty,
      mustNot = Chunk.empty,
      should = Chunk.fromIterable(queries),
      boost = None,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.SimpleQueryStringQuery]] using the specified
   * parameters. [[zio.elasticsearch.query.SimpleQueryStringQuery]] supports query strings with simple syntax for
   * searching multiple fields.
   *
   * @param fields
   *   the type-safe fields to be searched
   * @param query
   *   the query string to search for
   * @tparam S
   *   the document type on which the query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.SimpleQueryStringQuery]] that represents the query to be performed.
   */
  final def simpleQueryString[S: Schema](query: String, fields: Field[S, _]*): SimpleQueryStringQuery[S] =
    SimpleQueryString[S](
      query = query,
      fields = Chunk.fromIterable(fields.map(_.toString)),
      minimumShouldMatch = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.SimpleQueryStringQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.SimpleQueryStringQuery]] supports query strings with simple syntax for searching multiple
   * fields.
   *
   * @param query
   *   the query string to search for
   * @return
   *   an instance of [[zio.elasticsearch.query.SimpleQueryStringQuery]] that represents the query to be performed.
   */
  final def simpleQueryString(query: String): SimpleQueryStringQuery[Any] =
    SimpleQueryString(
      query = query,
      fields = Chunk.empty,
      minimumShouldMatch = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that starts with the
   * specified value in the specified field.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query in the pattern that represents `startsWith` (wildcard characters `*`
   *   and `?` are matched literally)
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def startsWith[S](field: Field[S, String], value: String): WildcardQuery[S] =
    Wildcard(field = field.toString, value = s"${escapeWildcard(value)}*", boost = None, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that starts with the
   * specified value in the specified field.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query in the pattern that represents `startsWith` (wildcard characters `*`
   *   and `?` are matched literally)
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def startsWith(field: String, value: String): WildcardQuery[Any] =
    Wildcard(field = field, value = s"${escapeWildcard(value)}*", boost = None, caseInsensitive = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.TermQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermQuery]] is used for matching documents that contain an exact term in a provided
   * field.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.TermQuery]] that represents the term query to be performed.
   */
  final def term[S, A: ElasticPrimitive](field: Field[S, A], value: A): TermQuery[S] =
    Term(field = field.toString, value = value, boost = None, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.TermQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermQuery]] is used for matching documents that contain an exact term in a provided
   * field.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.TermQuery]] that represents the term query to be performed.
   */
  final def term[A: ElasticPrimitive](field: String, value: A): TermQuery[Any] =
    Term(field = field, value = value, boost = None, caseInsensitive = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.TermsQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsQuery]] is used for matching documents that contain one or more term in a provided
   * field. The terms query is the same as [[zio.elasticsearch.query.TermQuery]], except you can search for multiple
   * values.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param values
   *   a list of terms that should be find in the provided field
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsQuery]] that represents the terms query to be performed.
   */
  final def terms[S, A: ElasticPrimitive](field: Field[S, A], values: A*): TermsQuery[S] =
    Terms(field = field.toString, values = Chunk.fromIterable(values), boost = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.TermsQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsQuery]] is used for matching documents that contain one or more term in a provided
   * field. The terms query is the same as [[zio.elasticsearch.query.TermQuery]], except you can search for multiple
   * values.
   *
   * @param field
   *   the field for which query is specified for
   * @param values
   *   a list of terms that should be find in the provided field
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsQuery]] that represents the terms query to be performed.
   */
  final def terms[A: ElasticPrimitive](field: String, values: A*): TermsQuery[Any] =
    Terms(field = field, values = Chunk.fromIterable(values), boost = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.TermsSetQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsSetQuery]] is used for matching documents that contain the minimum amount of exact
   * terms in a provided field. The terms set query is the same as [[zio.elasticsearch.query.TermsQuery]], except you
   * can define the number of matching terms required to return a document.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param terms
   *   a list of terms that should be find in the provided field
   * @param minimumShouldMatchField
   *   the type-safe field representing the number of matching terms required to return a document
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsSetQuery]] that represents the terms set query to be performed.
   */
  final def termsSet[S, A: ElasticPrimitive](
    field: Field[S, A],
    minimumShouldMatchField: Field[S, _],
    terms: A*
  ): TermsSetQuery[S] =
    TermsSet(
      field = field.toString,
      terms = Chunk.fromIterable(terms),
      boost = None,
      minimumShouldMatchField = Some(minimumShouldMatchField.toString),
      minimumShouldMatchScript = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.TermsSetQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsSetQuery]] is used for matching documents that contain the minimum amount of exact
   * terms in a provided field. The terms set query is the same as [[zio.elasticsearch.query.TermsQuery]], except you
   * can define the number of matching terms required to return a document.
   *
   * @param field
   *   the field for which query is specified for
   * @param terms
   *   a list of terms that should be find in the provided field
   * @param minimumShouldMatchField
   *   the number of matching terms required to return a document
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsSetQuery]] that represents the terms set query to be performed.
   */
  final def termsSet[A: ElasticPrimitive](
    field: String,
    minimumShouldMatchField: String,
    terms: A*
  ): TermsSetQuery[Any] =
    TermsSet(
      field = field,
      terms = Chunk.fromIterable(terms),
      boost = None,
      minimumShouldMatchField = Some(minimumShouldMatchField),
      minimumShouldMatchScript = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.TermsSetQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsSetQuery]] is used for matching documents that contain the minimum amount of exact
   * terms in a provided field. The terms set query is the same as [[zio.elasticsearch.query.TermsQuery]], except you
   * can define the number of matching terms required to return a document.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param terms
   *   a list of terms that should be find in the provided field
   * @param minimumShouldMatchScript
   *   custom script containing the number of matching terms required to return a document
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsSetQuery]] that represents the terms set query to be performed.
   */
  final def termsSetScript[S, A: ElasticPrimitive](
    field: Field[S, A],
    minimumShouldMatchScript: Script,
    terms: A*
  ): TermsSetQuery[S] =
    TermsSet(
      field = field.toString,
      terms = Chunk.fromIterable(terms),
      boost = None,
      minimumShouldMatchField = None,
      minimumShouldMatchScript = Some(minimumShouldMatchScript)
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.query.TermsSetQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.TermsSetQuery]] is used for matching documents that contain the minimum amount of exact
   * terms in a provided field. The terms set query is the same as [[zio.elasticsearch.query.TermsQuery]], except you
   * can define the number of matching terms required to return a document.
   *
   * @param field
   *   the field for which query is specified for
   * @param terms
   *   a list of terms that should be find in the provided field
   * @param minimumShouldMatchScript
   *   custom script containing the number of matching terms required to return a document
   * @tparam A
   *   the type of value to be matched. A JSON decoder must be provided in the scope for this type
   * @return
   *   an instance of [[zio.elasticsearch.query.TermsSetQuery]] that represents the terms set query to be performed.
   */
  final def termsSetScript[A: ElasticPrimitive](
    field: String,
    minimumShouldMatchScript: Script,
    terms: A*
  ): TermsSetQuery[Any] =
    TermsSet(
      field = field,
      terms = Chunk.fromIterable(terms),
      boost = None,
      minimumShouldMatchField = None,
      minimumShouldMatchScript = Some(minimumShouldMatchScript)
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that matches a provided
   * pattern value.
   *
   * @param field
   *   the type-safe field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @tparam S
   *   document for which field query is executed
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def wildcard[S](field: Field[S, String], value: String): WildcardQuery[S] =
    Wildcard(field = field.toString, value = value, boost = None, caseInsensitive = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.query.WildcardQuery]] using the specified parameters.
   * [[zio.elasticsearch.query.WildcardQuery]] is used for matching documents containing a value that matches a provided
   * pattern value.
   *
   * @param field
   *   the field for which query is specified for
   * @param value
   *   text value that will be used for the query
   * @return
   *   an instance of [[zio.elasticsearch.query.WildcardQuery]] that represents the wildcard query to be performed.
   */
  final def wildcard(field: String, value: String): WildcardQuery[Any] =
    Wildcard(field = field, value = value, boost = None, caseInsensitive = None)

}
