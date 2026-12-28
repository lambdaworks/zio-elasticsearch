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
import zio.elasticsearch.aggregation._
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.script.Script
import zio.{Chunk, NonEmptyChunk}

object ElasticAggregation {

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.AvgAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which avg aggregation will be executed
   * @tparam A
   *   expected number or date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.AvgAggregation]] that represents avg aggregation to be performed.
   */
  final def avgAggregation[A: NumericOrDate](name: String, field: Field[_, A]): AvgAggregation =
    Avg(name = name, field = field.toString, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.AvgAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which avg aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.AvgAggregation]] that represents avg aggregation to be performed.
   */
  final def avgAggregation(name: String, field: String): AvgAggregation =
    Avg(name = name, field = field, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.AvgBucketAggregation]] using the specified parameters. It
   * calculates the average value of a metric across the buckets of a sibling multi-bucket aggregation.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to average (e.g. `"salesPerMonth>sales"`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.AvgBucketAggregation]] that represents avg bucket aggregation to
   *   be performed.
   */
  final def avgBucketAggregation(name: String, bucketsPath: String): AvgBucketAggregation =
    AvgBucket(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.BucketScriptAggregation]] using the specified parameters.
   * It executes a script for each bucket of its parent multi-bucket aggregation, using metrics of the bucket as script
   * variables, and returns the result as a new metric of the bucket.
   *
   * @param name
   *   aggregation name
   * @param script
   *   the script to run for each bucket, which returns a number
   * @param bucketsPath
   *   a map of script variables and the paths to the metrics they refer to
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.BucketScriptAggregation]] that represents bucket script
   *   aggregation to be performed.
   */
  final def bucketScriptAggregation(
    name: String,
    script: Script,
    bucketsPath: Map[String, String]
  ): BucketScriptAggregation =
    BucketScript(
      name = name,
      script = script,
      bucketsPath = bucketsPath,
      format = None,
      gapPolicy = None,
      meta = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.BucketSelectorAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param script
   *   The script to run for this aggregation. The script can be inline, file or indexed
   * @param bucketsPath
   *   A map of script variables and their associated path to the buckets we wish to use for the variable
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.BucketSelectorAggregation]] that represents bucket selector
   *   aggregation to be performed.
   */
  final def bucketSelectorAggregation(
    name: String,
    script: Script,
    bucketsPath: Map[String, String]
  ): BucketSelectorAggregation =
    BucketSelector(name = name, script = script, bucketsPath = bucketsPath, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.BucketSortAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.BucketSortAggregation]] that represents bucket sort aggregation to
   *   be performed.
   */
  final def bucketSortAggregation(name: String): BucketSortAggregation =
    BucketSort(name = name, from = None, gapPolicy = None, meta = Chunk.empty, size = None, sortBy = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.CardinalityAggregation]] using the specified
   * parameters. It calculates an approximate count of distinct values.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which cardinality aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.CardinalityAggregation]] that represents cardinality aggregation
   *   to be performed.
   */
  final def cardinalityAggregation(name: String, field: Field[_, Any]): CardinalityAggregation =
    Cardinality(
      name = name,
      field = field.toString,
      meta = Chunk.empty,
      missing = None,
      precisionThreshold = None,
      script = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.CardinalityAggregation]] using the specified parameters.
   * It calculates an approximate count of distinct values.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which cardinality aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.CardinalityAggregation]] that represents cardinality aggregation
   *   to be performed.
   */
  final def cardinalityAggregation(name: String, field: String): CardinalityAggregation =
    Cardinality(
      name = name,
      field = field,
      meta = Chunk.empty,
      missing = None,
      precisionThreshold = None,
      script = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.CompositeAggregation]] using the specified parameters. It
   * creates a bucket for each combination of the values of its sources.
   *
   * @param name
   *   aggregation name
   * @param source
   *   the first [[zio.elasticsearch.aggregation.CompositeSource]] of the aggregation
   * @param sources
   *   the rest of the [[zio.elasticsearch.aggregation.CompositeSource]]s of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.CompositeAggregation]] that represents composite aggregation to be
   *   performed.
   */
  final def compositeAggregation(
    name: String,
    source: CompositeSource,
    sources: CompositeSource*
  ): CompositeAggregation =
    Composite(
      name = name,
      sources = NonEmptyChunk(source, sources: _*),
      afterKey = None,
      meta = Chunk.empty,
      size = None,
      subAggregations = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.CumulativeSumAggregation]] using the specified
   * parameters. It calculates the cumulative sum of a metric in each bucket of its parent histogram or date histogram
   * aggregation.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to sum
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.CumulativeSumAggregation]] that represents cumulative sum
   *   aggregation to be performed.
   */
  final def cumulativeSumAggregation(name: String, bucketsPath: String): CumulativeSumAggregation =
    CumulativeSum(name = name, bucketsPath = bucketsPath, format = None, meta = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.DateHistogramAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which date histogram aggregation will be executed
   * @param interval
   *   the [[zio.elasticsearch.aggregation.DateHistogramInterval]] of the buckets, either a
   *   [[zio.elasticsearch.aggregation.CalendarInterval]] or a [[zio.elasticsearch.aggregation.FixedInterval]]
   * @tparam A
   *   expected date or number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramAggregation]] that represents date histogram
   *   aggregation to be performed.
   */
  final def dateHistogramAggregation[A: NumericOrDate](
    name: String,
    field: Field[_, A],
    interval: DateHistogramInterval
  ): DateHistogramAggregation =
    dateHistogramAggregation(name = name, field = field.toString, interval = interval)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.DateHistogramAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which date histogram aggregation will be executed
   * @param interval
   *   the [[zio.elasticsearch.aggregation.DateHistogramInterval]] of the buckets, either a
   *   [[zio.elasticsearch.aggregation.CalendarInterval]] or a [[zio.elasticsearch.aggregation.FixedInterval]]
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramAggregation]] that represents date histogram
   *   aggregation to be performed.
   */
  final def dateHistogramAggregation(
    name: String,
    field: String,
    interval: DateHistogramInterval
  ): DateHistogramAggregation =
    DateHistogram(
      name = name,
      field = field,
      interval = interval,
      extendedBounds = None,
      format = None,
      hardBounds = None,
      isKeyed = false,
      meta = Chunk.empty,
      minDocCount = None,
      missing = None,
      offset = None,
      order = Chunk.empty,
      subAggregations = Chunk.empty,
      timeZone = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.DateRangeAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which the date range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.DateRangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.DateRangeBound]]s of the aggregation
   * @tparam A
   *   expected date or number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeAggregation]] that represents date range aggregation to
   *   be performed.
   */
  final def dateRangeAggregation[A: NumericOrDate](
    name: String,
    field: Field[_, A],
    range: DateRangeBound,
    ranges: DateRangeBound*
  ): DateRangeAggregation =
    dateRangeAggregation(name, field.toString, range, ranges: _*)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.DateRangeAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which the date range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.DateRangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.DateRangeBound]]s of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeAggregation]] that represents date range aggregation to
   *   be performed.
   */
  final def dateRangeAggregation(
    name: String,
    field: String,
    range: DateRangeBound,
    ranges: DateRangeBound*
  ): DateRangeAggregation =
    DateRange(
      name = name,
      field = field,
      format = None,
      isKeyed = false,
      meta = Chunk.empty,
      missing = None,
      ranges = NonEmptyChunk(range, ranges: _*),
      subAggregations = Chunk.empty,
      timeZone = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.DerivativeAggregation]] using the specified parameters.
   * It calculates the derivative of a metric in each bucket of its parent histogram or date histogram aggregation.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to calculate the derivative of
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DerivativeAggregation]] that represents derivative aggregation to
   *   be performed.
   */
  final def derivativeAggregation(name: String, bucketsPath: String): DerivativeAggregation =
    Derivative(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty, unit = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which extended stats aggregation will be executed
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]] that represents extended stats
   *   aggregation to be performed.
   */
  final def extendedStatsAggregation[A: Numeric](name: String, field: Field[_, A]): ExtendedStatsAggregation =
    ExtendedStats(
      name = name,
      field = field.toString,
      format = None,
      meta = Chunk.empty,
      missing = None,
      script = None,
      sigma = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which extended stats aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]] that represents extended stats
   *   aggregation to be performed.
   */
  final def extendedStatsAggregation(name: String, field: String): ExtendedStatsAggregation =
    ExtendedStats(
      name = name,
      field = field,
      format = None,
      meta = Chunk.empty,
      missing = None,
      script = None,
      sigma = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.FilterAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param query
   *   a query which the documents must match
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.FilterAggregation]] that represents filter aggregation to be
   *   performed.
   */
  final def filterAggregation(name: String, query: ElasticQuery[_]): FilterAggregation =
    Filter(name = name, query = query, meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.FiltersAggregation]] with named filters. It creates a
   * bucket for each filter, with the documents that match its query, and the buckets of the result have the names of
   * the filters as keys.
   *
   * @param name
   *   aggregation name
   * @param filter
   *   the first filter, as the name of its bucket and the query which the documents of the bucket must match
   * @param filters
   *   the rest of the filters, as the names of their buckets and the queries which the documents of the buckets must
   *   match
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.FiltersAggregation]] that represents filters aggregation to be
   *   performed.
   */
  final def filtersAggregation(
    name: String,
    filter: (String, ElasticQuery[_]),
    filters: (String, ElasticQuery[_])*
  ): FiltersAggregation =
    Filters(
      name = name,
      filters = Filters.Named(NonEmptyChunk(filter, filters: _*)),
      hasOtherBucket = false,
      meta = Chunk.empty,
      otherBucketKey = None,
      subAggregations = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.FiltersAggregation]] with anonymous filters. It creates a
   * bucket for each filter, with the documents that match its query, and the buckets of the result are in the order of
   * the filters and have no keys.
   *
   * @param name
   *   aggregation name
   * @param query
   *   the query which the documents of the first bucket must match
   * @param queries
   *   the queries which the documents of the rest of the buckets must match
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.FiltersAggregation]] that represents filters aggregation to be
   *   performed.
   */
  final def filtersAggregation(name: String, query: ElasticQuery[_], queries: ElasticQuery[_]*): FiltersAggregation =
    Filters(
      name = name,
      filters = Filters.Anonymous(NonEmptyChunk(query, queries: _*)),
      hasOtherBucket = false,
      meta = Chunk.empty,
      otherBucketKey = None,
      subAggregations = Chunk.empty
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.HistogramAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which histogram aggregation will be executed
   * @param interval
   *   the interval of the buckets, a positive number
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramAggregation]] that represents histogram aggregation to be
   *   performed.
   */
  final def histogramAggregation[A: Numeric](name: String, field: Field[_, A], interval: Double): HistogramAggregation =
    histogramAggregation(name = name, field = field.toString, interval = interval)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.HistogramAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which histogram aggregation will be executed
   * @param interval
   *   the interval of the buckets, a positive number
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramAggregation]] that represents histogram aggregation to be
   *   performed.
   */
  final def histogramAggregation(name: String, field: String, interval: Double): HistogramAggregation =
    Histogram(
      name = name,
      field = field,
      interval = interval,
      extendedBounds = None,
      hardBounds = None,
      isKeyed = false,
      meta = Chunk.empty,
      minDocCount = None,
      missing = None,
      offset = None,
      order = Chunk.empty,
      subAggregations = Chunk.empty
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.IpRangeAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which the IP range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.IpRangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.IpRangeBound]]s of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.IpRangeAggregation]] that represents IP range aggregation to be
   *   performed.
   */
  final def ipRangeAggregation(
    name: String,
    field: Field[_, String],
    range: IpRangeBound,
    ranges: IpRangeBound*
  ): IpRangeAggregation =
    IpRange(
      name = name,
      field = field.toString,
      isKeyed = false,
      meta = Chunk.empty,
      ranges = NonEmptyChunk(range, ranges: _*),
      subAggregations = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.IpRangeAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which the IP range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.IpRangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.IpRangeBound]]s of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.IpRangeAggregation]] that represents IP range aggregation to be
   *   performed.
   */
  final def ipRangeAggregation(
    name: String,
    field: String,
    range: IpRangeBound,
    ranges: IpRangeBound*
  ): IpRangeAggregation =
    IpRange(
      name = name,
      field = field,
      isKeyed = false,
      meta = Chunk.empty,
      ranges = NonEmptyChunk(range, ranges: _*),
      subAggregations = Chunk.empty
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.MaxAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which max aggregation will be executed
   * @tparam A
   *   expected number or date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MaxAggregation]] that represents max aggregation to be performed.
   */
  final def maxAggregation[A: NumericOrDate](name: String, field: Field[_, A]): MaxAggregation =
    Max(name = name, field = field.toString, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.MaxAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which max aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MaxAggregation]] that represents max aggregation to be performed.
   */
  final def maxAggregation(name: String, field: String): MaxAggregation =
    Max(name = name, field = field, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.MaxBucketAggregation]] using the specified parameters. It
   * finds the buckets of a sibling multi-bucket aggregation with the maximum value of a metric.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to find the maximum of (e.g. `"salesPerMonth>sales"`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MaxBucketAggregation]] that represents max bucket aggregation to
   *   be performed.
   */
  final def maxBucketAggregation(name: String, bucketsPath: String): MaxBucketAggregation =
    MaxBucket(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.MinAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which min aggregation will be executed
   * @tparam A
   *   expected number or date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MinAggregation]] that represents min aggregation to be performed.
   */
  final def minAggregation[A: NumericOrDate](name: String, field: Field[_, A]): MinAggregation =
    Min(name = name, field = field.toString, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.MinAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which min aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MinAggregation]] that represents min aggregation to be performed.
   */
  final def minAggregation(name: String, field: String): MinAggregation =
    Min(name = name, field = field, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.MinBucketAggregation]] using the specified parameters. It
   * finds the buckets of a sibling multi-bucket aggregation with the minimum value of a metric.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to find the minimum of (e.g. `"salesPerMonth>sales"`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MinBucketAggregation]] that represents min bucket aggregation to
   *   be performed.
   */
  final def minBucketAggregation(name: String, bucketsPath: String): MinBucketAggregation =
    MinBucket(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.MissingAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which missing aggregation will be executed
   * @tparam A
   *   expected type of the field values, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]]
   *   is in scope
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MissingAggregation]] that represents missing aggregation to be
   *   performed.
   */
  final def missingAggregation[A: ElasticPrimitive](name: String, field: Field[_, A]): MissingAggregation =
    Missing(name = name, field = field.toString, meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.MissingAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which missing aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MissingAggregation]] that represents missing aggregation to be
   *   performed.
   */
  final def missingAggregation(name: String, field: String): MissingAggregation =
    Missing(name = name, field = field, meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs an empty instance of the [[zio.elasticsearch.aggregation.MultipleAggregations]].
   *
   * @return
   *   an instance of empty [[zio.elasticsearch.aggregation.MultipleAggregations]].
   */
  final def multipleAggregations: MultipleAggregations =
    Multiple(aggregations = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.NestedAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param path
   *   the nested document path
   * @tparam S
   *   the source document type
   * @tparam A
   *   the nested document type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.NestedAggregation]] that represents nested aggregation to be
   *   performed.
   */
  final def nestedAggregation[S, A](name: String, path: Field[S, Seq[A]]): NestedAggregation =
    nestedAggregation(name, path.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.NestedAggregation]] using the specified parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param path
   *   the nested document path
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.NestedAggregation]] that represents nested aggregation to be
   *   performed.
   */
  final def nestedAggregation(name: String, path: String): NestedAggregation =
    Nested(name = name, path = path, meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.PercentileRanksAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param field
   *   the type-safe field for which percentile ranks aggregation will be executed
   * @param value
   *   the first value to be calculated for [[zio.elasticsearch.aggregation.PercentileRanksAggregation]]
   * @param values
   *   an array of values to be calculated for [[zio.elasticsearch.aggregation.PercentileRanksAggregation]]
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.PercentileRanksAggregation]] that represents percentile ranks
   *   aggregation to be performed.
   */
  final def percentileRanksAggregation[A: Numeric](
    name: String,
    field: Field[_, A],
    value: BigDecimal,
    values: BigDecimal*
  ): PercentileRanksAggregation =
    PercentileRanks(
      name = name,
      field = field.toString,
      keyed = None,
      meta = Chunk.empty,
      method = None,
      missing = None,
      script = None,
      values = value +: Chunk.fromIterable(values)
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.PercentileRanksAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param field
   *   the field for which percentile ranks aggregation will be executed
   * @param value
   *   the first value to be calculated for [[zio.elasticsearch.aggregation.PercentileRanksAggregation]]
   * @param values
   *   an array of values to be calculated for [[zio.elasticsearch.aggregation.PercentileRanksAggregation]]
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.PercentileRanksAggregation]] that represents percentile ranks
   *   aggregation to be performed.
   */
  final def percentileRanksAggregation(
    name: String,
    field: String,
    value: BigDecimal,
    values: BigDecimal*
  ): PercentileRanksAggregation =
    PercentileRanks(
      name = name,
      field = field,
      keyed = None,
      meta = Chunk.empty,
      method = None,
      missing = None,
      script = None,
      values = value +: Chunk.fromIterable(values)
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.PercentilesAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which percentiles aggregation will be executed
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.PercentilesAggregation]] that represents percentiles aggregation
   *   to be performed.
   */
  final def percentilesAggregation[A: Numeric](name: String, field: Field[_, A]): PercentilesAggregation =
    Percentiles(
      name = name,
      field = field.toString,
      keyed = None,
      meta = Chunk.empty,
      method = None,
      missing = None,
      percents = Chunk.empty,
      script = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.PercentilesAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which percentiles aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.PercentilesAggregation]] that represents percentiles aggregation
   *   to be performed.
   */
  final def percentilesAggregation(name: String, field: String): PercentilesAggregation =
    Percentiles(
      name = name,
      field = field,
      keyed = None,
      meta = Chunk.empty,
      method = None,
      missing = None,
      percents = Chunk.empty,
      script = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.RangeAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which the range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.RangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.RangeBound]]s of the aggregation
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.RangeAggregation]] that represents range aggregation to be
   *   performed.
   */
  final def rangeAggregation[A: Numeric](
    name: String,
    field: Field[_, A],
    range: RangeBound,
    ranges: RangeBound*
  ): RangeAggregation =
    Range(
      name = name,
      field = field.toString,
      isKeyed = false,
      meta = Chunk.empty,
      ranges = NonEmptyChunk(range, ranges: _*),
      subAggregations = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.RangeAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which the range aggregation will be executed
   * @param range
   *   the first [[zio.elasticsearch.aggregation.RangeBound]] of the aggregation
   * @param ranges
   *   the rest of the [[zio.elasticsearch.aggregation.RangeBound]]s of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.RangeAggregation]] that represents range aggregation to be
   *   performed.
   */
  final def rangeAggregation(
    name: String,
    field: String,
    range: RangeBound,
    ranges: RangeBound*
  ): RangeAggregation =
    Range(
      name = name,
      field = field,
      isKeyed = false,
      meta = Chunk.empty,
      ranges = NonEmptyChunk(range, ranges: _*),
      subAggregations = Chunk.empty
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] that represents reverse nested
   *   aggregation to be performed.
   */
  final def reverseNestedAggregation(name: String): ReverseNestedAggregation =
    ReverseNested(name = name, path = None, meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param path
   *   the enclosing nested document path
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] that represents reverse nested
   *   aggregation to be performed.
   */
  final def reverseNestedAggregation(name: String, path: String): ReverseNestedAggregation =
    ReverseNested(name = name, path = Some(path), meta = Chunk.empty, subAggregations = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param path
   *   the enclosing nested document path
   * @tparam S
   *   the source document type
   * @tparam A
   *   the nested document type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ReverseNestedAggregation]] that represents reverse nested
   *   aggregation to be performed.
   */
  final def reverseNestedAggregation[S, A](name: String, path: Field[S, Seq[A]]): ReverseNestedAggregation =
    reverseNestedAggregation(name, path.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.SamplerAggregation]] using the specified parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param agg
   *   the first required sub-aggregation to be included in the sampler
   * @param aggs
   *   additional sub-aggregations to be included in the sampler
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.SamplerAggregation]] that represents sampler aggregation to be
   *   performed. This aggregation has a default `shard_size` of `100` documents per shard.
   */
  final def samplerAggregation(
    name: String,
    agg: ElasticAggregation,
    aggs: ElasticAggregation*
  ): SamplerAggregation =
    Sampler(
      name = name,
      meta = Chunk.empty,
      shardSize = 100,
      subAggregations = (agg +: Chunk.fromIterable(aggs)).flatMap(_.singleAggregations)
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.StatsAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param field
   *   the type-safe field for which stats aggregation will be executed
   * @tparam A
   *   expected number or date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.StatsAggregation]] that represents stats aggregation to be
   *   performed.
   */
  final def statsAggregation[A: NumericOrDate](name: String, field: Field[_, A]): StatsAggregation =
    Stats(name = name, field = field.toString, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.StatsAggregation]] using the specified parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param field
   *   the field for which stats aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.StatsAggregation]] that represents stats aggregation to be
   *   performed.
   */
  final def statsAggregation(name: String, field: String): StatsAggregation =
    Stats(name = name, field = field, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.StatsBucketAggregation]] using the specified parameters.
   * It calculates stats (`count`, `min`, `max`, `avg` and `sum`) of a metric across the buckets of a sibling
   * multi-bucket aggregation.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to calculate the stats of (e.g. `"salesPerMonth>sales"`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.StatsBucketAggregation]] that represents stats bucket aggregation
   *   to be performed.
   */
  final def statsBucketAggregation(name: String, bucketsPath: String): StatsBucketAggregation =
    StatsBucket(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.SumAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which sum aggregation will be executed
   * @tparam A
   *   expected number or date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.SumAggregation]] that represents sum aggregation to be performed.
   */
  final def sumAggregation[A: NumericOrDate](name: String, field: Field[_, A]): SumAggregation =
    Sum(name = name, field = field.toString, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.SumAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which sum aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.SumAggregation]] that represents sum aggregation to be performed.
   */
  final def sumAggregation(name: String, field: String): SumAggregation =
    Sum(name = name, field = field, format = None, meta = Chunk.empty, missing = None, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.SumBucketAggregation]] using the specified parameters. It
   * calculates the sum of a metric across the buckets of a sibling multi-bucket aggregation.
   *
   * @param name
   *   aggregation name
   * @param bucketsPath
   *   the path to the metric to sum (e.g. `"salesPerMonth>sales"`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.SumBucketAggregation]] that represents sum bucket aggregation to
   *   be performed.
   */
  final def sumBucketAggregation(name: String, bucketsPath: String): SumBucketAggregation =
    SumBucket(name = name, bucketsPath = bucketsPath, format = None, gapPolicy = None, meta = Chunk.empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.TermsAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   the name of the aggregation
   * @param field
   *   the type-safe field for which the aggregation will be executed
   * @tparam A
   *   expected type of the field values, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]]
   *   is in scope
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.TermsAggregation]] that represents terms aggregation to be
   *   performed.
   */
  final def termsAggregation[A: ElasticPrimitive](name: String, field: Field[_, A]): TermsAggregation =
    Terms(
      name = name,
      field = field.toString,
      collectMode = None,
      exclude = None,
      executionHint = None,
      include = None,
      meta = Chunk.empty,
      minDocCount = None,
      missing = None,
      order = Chunk.empty,
      script = None,
      shardMinDocCount = None,
      shardSize = None,
      isTermDocCountErrorShown = false,
      size = None,
      subAggregations = Chunk.empty,
      valueType = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.TermsAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which terms aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.TermsAggregation]] that represents terms aggregation to be
   *   performed.
   */
  final def termsAggregation(name: String, field: String): TermsAggregation =
    Terms(
      name = name,
      field = field,
      collectMode = None,
      exclude = None,
      executionHint = None,
      include = None,
      meta = Chunk.empty,
      minDocCount = None,
      missing = None,
      order = Chunk.empty,
      script = None,
      shardMinDocCount = None,
      shardSize = None,
      isTermDocCountErrorShown = false,
      size = None,
      subAggregations = Chunk.empty,
      valueType = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.ValueCountAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the type-safe field for which value count aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ValueCountAggregation]] that represents value count aggregation to
   *   be performed.
   */
  final def valueCountAggregation(name: String, field: Field[_, Any]): ValueCountAggregation =
    ValueCount(name = name, field = field.toString, meta = Chunk.empty, script = None)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.ValueCountAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param field
   *   the field for which value count aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.ValueCountAggregation]] that represents value count aggregation to
   *   be performed.
   */
  final def valueCountAggregation(name: String, field: String): ValueCountAggregation =
    ValueCount(name = name, field = field, meta = Chunk.empty, script = None)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] using the specified
   * parameters.
   *
   * @param name
   *   aggregation name
   * @param valueField
   *   the type-safe field that represents value for which weighted avg aggregation will be executed
   * @param weightField
   *   the type-safe field that represents weight for which weighted avg aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] that represents weighted avg aggregation
   *   to be performed.
   */
  final def weightedAvgAggregation(
    name: String,
    valueField: Field[_, Any],
    weightField: Field[_, Any]
  ): WeightedAvgAggregation =
    WeightedAvg(
      name = name,
      valueField = valueField.toString,
      weightField = weightField.toString,
      format = None,
      meta = Chunk.empty,
      valueMissing = None,
      valueScript = None,
      valueType = None,
      weightMissing = None,
      weightScript = None
    )

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] using the specified parameters.
   *
   * @param name
   *   aggregation name
   * @param valueField
   *   the field that represents value for which weighted avg aggregation will be executed
   * @param weightField
   *   the field that represents weight for which weighted avg aggregation will be executed
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] that represents weighted avg aggregation
   *   to be performed.
   */
  final def weightedAvgAggregation(name: String, valueField: String, weightField: String): WeightedAvgAggregation =
    WeightedAvg(
      name = name,
      valueField = valueField,
      weightField = weightField,
      format = None,
      meta = Chunk.empty,
      valueMissing = None,
      valueScript = None,
      valueType = None,
      weightMissing = None,
      weightScript = None
    )

}
