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

package zio.elasticsearch.aggregation

import zio.elasticsearch.ElasticAggregation.multipleAggregations
import zio.elasticsearch.ElasticPrimitive.{ElasticPrimitive, ElasticPrimitiveOps}
import zio.elasticsearch.aggregation.options._
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.query.sort.Sort
import zio.elasticsearch.script.Script
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}
import zio.{Chunk, NonEmptyChunk}

import java.time.{Duration, ZoneId}

/**
 * An aggregation that can be used at the top level of a request: either a
 * [[zio.elasticsearch.aggregation.MultipleAggregations]] or a single
 * [[zio.elasticsearch.aggregation.MetricAggregation]], [[zio.elasticsearch.aggregation.BucketAggregation]] or
 * [[zio.elasticsearch.aggregation.SiblingPipelineAggregation]].
 */
sealed trait ElasticAggregation { self =>

  /**
   * Adds an aggregation on the same level, combining both into [[zio.elasticsearch.aggregation.MultipleAggregations]].
   * Aggregations are kept in the order in which they are added. Aggregations on the same level must have unique names.
   *
   * @param agg
   *   the [[zio.elasticsearch.aggregation.ElasticAggregation]] to add
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.MultipleAggregations]] that contains both aggregations.
   */
  final def withAgg(agg: ElasticAggregation): MultipleAggregations =
    multipleAggregations.aggregations(self, agg)

  /**
   * The single aggregations that this aggregation consists of.
   */
  private[elasticsearch] def singleAggregations: Chunk[SingleElasticAggregation]

  private[elasticsearch] def toJson: Json
}

/**
 * A single named aggregation. Any [[zio.elasticsearch.aggregation.HistogramSubAggregation]] can be used as a
 * sub-aggregation of a `histogram` or a `date_histogram` aggregation, any
 * [[zio.elasticsearch.aggregation.MultiBucketSubAggregation]] can be used as a sub-aggregation of the other
 * multi-bucket aggregations, while only metric, bucket, `composite` and sibling pipeline aggregations can be used at
 * the top level of a request or as a sub-aggregation of a [[zio.elasticsearch.aggregation.SingleBucketAggregation]].
 *
 * Each aggregation declares its name, type, parameters and optional sub-aggregations, from which the JSON is built.
 */
sealed trait SingleElasticAggregation {
  private[elasticsearch] def aggregationType: String

  private[elasticsearch] def meta: Chunk[(String, Json)]

  private[elasticsearch] def name: String

  private[elasticsearch] def params: Json

  private[elasticsearch] def subAggregations: Chunk[SingleElasticAggregation]

  private[elasticsearch] final def toJson: Json =
    Obj(
      name -> Obj(
        Chunk(
          Some(aggregationType -> params),
          if (meta.nonEmpty) Some("meta" -> Obj(meta)) else None,
          if (subAggregations.nonEmpty) Some("aggs" -> subAggregations.map(_.toJson).foldLeft[Json](Obj())(_.merge(_)))
          else None
        ).flatten
      )
    )
}

/**
 * A single aggregation that can be used as a sub-aggregation of a `histogram` or a `date_histogram` aggregation: every
 * single aggregation except a [[zio.elasticsearch.aggregation.CompositeAggregation]].
 */
sealed trait HistogramSubAggregation extends SingleElasticAggregation

/**
 * A single aggregation that can be used as a sub-aggregation of any
 * [[zio.elasticsearch.aggregation.MultiBucketAggregation]]: every single aggregation except a
 * [[zio.elasticsearch.aggregation.CompositeAggregation]] and a
 * [[zio.elasticsearch.aggregation.SequentialPipelineAggregation]], which requires a `histogram` or a `date_histogram`
 * parent.
 */
sealed trait MultiBucketSubAggregation extends HistogramSubAggregation

/**
 * An aggregation that computes metrics from the values of the aggregated documents.
 */
sealed trait MetricAggregation extends MultiBucketSubAggregation with ElasticAggregation { self =>
  private[elasticsearch] final def singleAggregations: Chunk[SingleElasticAggregation] = Chunk.single(self)

  private[elasticsearch] final def subAggregations: Chunk[SingleElasticAggregation] = Chunk.empty
}

/**
 * An aggregation that groups documents into buckets, and can have sub-aggregations that are computed for each bucket.
 */
sealed trait BucketAggregation extends MultiBucketSubAggregation with ElasticAggregation { self =>
  private[elasticsearch] final def singleAggregations: Chunk[SingleElasticAggregation] = Chunk.single(self)
}

/**
 * A bucket aggregation that creates multiple buckets (e.g. `terms` or `range`). Parent pipeline aggregations can be
 * used as its sub-aggregations, but a [[zio.elasticsearch.aggregation.SequentialPipelineAggregation]] only under a
 * `histogram` or a `date_histogram` aggregation.
 */
sealed trait MultiBucketAggregation extends BucketAggregation

/**
 * A bucket aggregation that creates a single bucket (e.g. `filter` or `missing`). Since a
 * [[zio.elasticsearch.aggregation.ParentPipelineAggregation]] requires a multi-bucket parent, only aggregations that
 * can be used at the top level can be used as its sub-aggregations.
 */
sealed trait SingleBucketAggregation extends BucketAggregation

/**
 * An aggregation that works on the outputs of other aggregations instead of on documents.
 */
sealed trait PipelineAggregation extends HistogramSubAggregation {
  private[elasticsearch] final def subAggregations: Chunk[SingleElasticAggregation] = Chunk.empty
}

/**
 * A pipeline aggregation that works on the buckets of its parent aggregation, so it can only be used as a
 * sub-aggregation of a [[zio.elasticsearch.aggregation.MultiBucketAggregation]].
 */
sealed trait ParentPipelineAggregation extends PipelineAggregation

/**
 * A parent pipeline aggregation that works on consecutive buckets of its parent aggregation (e.g. `cumulative_sum` or
 * `derivative`), so it can only be used as a sub-aggregation of a `histogram` or a `date_histogram` aggregation.
 */
sealed trait SequentialPipelineAggregation extends ParentPipelineAggregation

/**
 * A pipeline aggregation that works on the output of a sibling aggregation, so it can be used on the same level as the
 * aggregation it refers to.
 */
sealed trait SiblingPipelineAggregation
    extends PipelineAggregation
    with MultiBucketSubAggregation
    with ElasticAggregation { self =>
  private[elasticsearch] final def singleAggregations: Chunk[SingleElasticAggregation] = Chunk.single(self)
}

/**
 * The implementation shared by the sibling pipeline aggregations that compute a metric across the buckets of a sibling
 * aggregation (`avg_bucket`, `max_bucket`, `min_bucket`, `stats_bucket` and `sum_bucket`), which only differ in their
 * type.
 *
 * @tparam A
 *   the type of the aggregation returned by the option methods
 */
private[elasticsearch] sealed trait BucketMetricsPipeline[A] extends SiblingPipelineAggregation {
  private[elasticsearch] def bucketsPath: String

  private[elasticsearch] def format: Option[String]

  private[elasticsearch] def gapPolicy: Option[GapPolicy]

  final def format(value: String): A =
    withOptions(format = Some(value), gapPolicy = gapPolicy, meta = meta)

  final def gapPolicy(value: GapPolicy): A =
    withOptions(format = format, gapPolicy = Some(value), meta = meta)

  final def meta[B: ElasticPrimitive](key: String, value: B): A =
    withOptions(format = format, gapPolicy = gapPolicy, meta = Params.addMeta(meta, key, value.toJson))

  protected def withOptions(format: Option[String], gapPolicy: Option[GapPolicy], meta: Chunk[(String, Json)]): A

  private[elasticsearch] final def params: Json =
    Params.pipeline(bucketsPath = bucketsPath.toJson, format = format, gapPolicy = gapPolicy)
}

sealed trait AvgAggregation
    extends MetricAggregation
    with HasFormat[AvgAggregation]
    with HasMeta[AvgAggregation]
    with HasNumericOrDateMissing[AvgAggregation]
    with HasScript[AvgAggregation]

private[elasticsearch] final case class Avg(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script]
) extends AvgAggregation { self =>

  def format(value: String): AvgAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): AvgAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): AvgAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): AvgAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "avg"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = format, missing = missing, script = script)
}

sealed trait AvgBucketAggregation
    extends SiblingPipelineAggregation
    with HasFormat[AvgBucketAggregation]
    with HasGapPolicy[AvgBucketAggregation]
    with HasMeta[AvgBucketAggregation]

private[elasticsearch] final case class AvgBucket(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends AvgBucketAggregation
    with BucketMetricsPipeline[AvgBucketAggregation] {

  private[elasticsearch] def aggregationType: String = "avg_bucket"

  protected def withOptions(
    format: Option[String],
    gapPolicy: Option[GapPolicy],
    meta: Chunk[(String, Json)]
  ): AvgBucketAggregation =
    copy(format = format, gapPolicy = gapPolicy, meta = meta)
}

sealed trait BucketScriptAggregation
    extends ParentPipelineAggregation
    with MultiBucketSubAggregation
    with HasFormat[BucketScriptAggregation]
    with HasGapPolicy[BucketScriptAggregation]
    with HasMeta[BucketScriptAggregation]

private[elasticsearch] final case class BucketScript(
  name: String,
  script: Script,
  bucketsPath: Map[String, String],
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends BucketScriptAggregation { self =>

  def format(value: String): BucketScriptAggregation =
    self.copy(format = Some(value))

  def gapPolicy(value: GapPolicy): BucketScriptAggregation =
    self.copy(gapPolicy = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): BucketScriptAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  private[elasticsearch] def aggregationType: String = "bucket_script"

  private[elasticsearch] def params: Json =
    Params
      .pipeline(bucketsPath = Params.bucketsPath(bucketsPath), format = format, gapPolicy = gapPolicy)
      .merge(Obj("script" -> script.toJson))
}

sealed trait BucketSelectorAggregation
    extends ParentPipelineAggregation
    with MultiBucketSubAggregation
    with HasGapPolicy[BucketSelectorAggregation]
    with HasMeta[BucketSelectorAggregation]

private[elasticsearch] final case class BucketSelector(
  name: String,
  script: Script,
  bucketsPath: Map[String, String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends BucketSelectorAggregation { self =>

  def gapPolicy(value: GapPolicy): BucketSelectorAggregation =
    self.copy(gapPolicy = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): BucketSelectorAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  private[elasticsearch] def aggregationType: String = "bucket_selector"

  private[elasticsearch] def params: Json =
    Params
      .pipeline(bucketsPath = Params.bucketsPath(bucketsPath), format = None, gapPolicy = gapPolicy)
      .merge(Obj("script" -> script.toJson))
}

sealed trait BucketSortAggregation
    extends ParentPipelineAggregation
    with MultiBucketSubAggregation
    with HasGapPolicy[BucketSortAggregation]
    with HasMeta[BucketSortAggregation]
    with HasSize[BucketSortAggregation] {

  /**
   * Sets the starting offset from where the [[zio.elasticsearch.aggregation.BucketSortAggregation]] returns results.
   *
   * @param value
   *   a non-negative number to set the `from` parameter in the [[zio.elasticsearch.aggregation.BucketSortAggregation]]
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.BucketSortAggregation]] enriched with the `from` parameter.
   */
  def from(value: Int): BucketSortAggregation

  /**
   * Sets the sorting criteria for the [[zio.elasticsearch.aggregation.BucketSortAggregation]].
   *
   * @param sort
   *   required [[zio.elasticsearch.query.sort.Sort]] object that define the sorting criteria
   * @param sorts
   *   rest of the [[zio.elasticsearch.query.sort.Sort]] objects that define the sorting criteria
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.BucketSortAggregation]] enriched with the sorting criteria.
   */
  def sort(sort: Sort, sorts: Sort*): BucketSortAggregation
}

private[elasticsearch] final case class BucketSort(
  name: String,
  from: Option[Int],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)],
  size: Option[Int],
  sortBy: Chunk[Sort]
) extends BucketSortAggregation { self =>

  def from(value: Int): BucketSortAggregation =
    self.copy(from = Some(value))

  def gapPolicy(value: GapPolicy): BucketSortAggregation =
    self.copy(gapPolicy = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): BucketSortAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def size(value: Int): BucketSortAggregation =
    self.copy(size = Some(value))

  def sort(sort: Sort, sorts: Sort*): BucketSortAggregation =
    self.copy(sortBy = sortBy ++ (sort +: Chunk.fromIterable(sorts)))

  private[elasticsearch] def aggregationType: String = "bucket_sort"

  private[elasticsearch] def params: Json =
    Params(
      self.from.map("from" -> _.toJson),
      gapPolicy.map(policy => "gap_policy" -> policy.toString.toJson),
      size.map("size" -> _.toJson),
      if (sortBy.nonEmpty) Some("sort" -> Arr(sortBy.map(_.toJson))) else None
    )
}

sealed trait CardinalityAggregation
    extends MetricAggregation
    with HasMeta[CardinalityAggregation]
    with HasMissing[CardinalityAggregation]
    with HasScript[CardinalityAggregation] {

  /**
   * Sets the `precision_threshold` parameter for the [[zio.elasticsearch.aggregation.CardinalityAggregation]]. Counts
   * below the threshold are expected to be close to accurate, while counts above it can be less accurate. A higher
   * threshold uses more memory.
   *
   * @param value
   *   a non-negative number to set the `precision_threshold` parameter. Elasticsearch supports thresholds up to
   *   `40000`, and higher ones have the same effect as `40000`
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.CardinalityAggregation]] enriched with the
   *   `precision_threshold` parameter.
   */
  def precisionThreshold(value: Int): CardinalityAggregation
}

private[elasticsearch] final case class Cardinality(
  name: String,
  field: String,
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  precisionThreshold: Option[Int],
  script: Option[Script]
) extends CardinalityAggregation { self =>

  def meta[B: ElasticPrimitive](key: String, value: B): CardinalityAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive](value: B): CardinalityAggregation =
    self.copy(missing = Some(value.toJson))

  def precisionThreshold(value: Int): CardinalityAggregation =
    self.copy(precisionThreshold = Some(value))

  def script(script: Script): CardinalityAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "cardinality"

  private[elasticsearch] def params: Json =
    Params(
      Some("field" -> field.toJson),
      missing.map("missing" -> _),
      precisionThreshold.map("precision_threshold" -> _.toJson),
      script.map("script" -> _.toJson)
    )
}

/**
 * A multi-bucket aggregation that creates a bucket for each combination of the values of its sources, and pages through
 * all of them.
 *
 * It is not a [[zio.elasticsearch.aggregation.MultiBucketAggregation]], because Elasticsearch does not allow it as a
 * sub-aggregation of other multi-bucket aggregations. It can be used at the top level of a request, or as a
 * sub-aggregation of a `filter` or a `nested` aggregation that is not inside of a multi-bucket aggregation.
 * Elasticsearch rejects it under other single-bucket aggregations, such as `missing` and `sampler`, and under a
 * `filter` or a `nested` aggregation inside of a multi-bucket aggregation, which is not checked at compile time.
 */
sealed trait CompositeAggregation
    extends SingleElasticAggregation
    with ElasticAggregation
    with HasMeta[CompositeAggregation]
    with HasSize[CompositeAggregation]
    with WithSubAgg[CompositeAggregation, MultiBucketSubAggregation] { self =>

  /**
   * Sets the `after` parameter for the [[zio.elasticsearch.aggregation.CompositeAggregation]], which returns only the
   * buckets that come after the given key. To get the next page, pass the `afterKey` of the previous
   * [[zio.elasticsearch.result.CompositeAggregationResult]], and keep the sources unchanged. To page through all
   * buckets, use [[zio.elasticsearch.Elasticsearch.streamAggregation]].
   *
   * @param key
   *   the value of each source, by source name
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.CompositeAggregation]] enriched with the `after` parameter.
   */
  def after(key: Map[String, Json]): CompositeAggregation

  private[elasticsearch] final def singleAggregations: Chunk[SingleElasticAggregation] = Chunk.single(self)
}

private[elasticsearch] final case class Composite(
  name: String,
  sources: NonEmptyChunk[CompositeSource],
  afterKey: Option[Map[String, Json]],
  meta: Chunk[(String, Json)],
  size: Option[Int],
  subAggregations: Chunk[SingleElasticAggregation]
) extends CompositeAggregation { self =>

  def after(key: Map[String, Json]): CompositeAggregation =
    self.copy(afterKey = Some(key))

  def meta[B: ElasticPrimitive](key: String, value: B): CompositeAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def size(value: Int): CompositeAggregation =
    self.copy(size = Some(value))

  def withSubAgg(aggregation: MultiBucketSubAggregation): CompositeAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "composite"

  private[elasticsearch] def params: Json =
    Params(
      Some("sources" -> Arr(sources.toChunk.map(_.toJson))),
      afterKey.map(key => "after" -> Obj(Chunk.fromIterable(key))),
      size.map("size" -> _.toJson)
    )
}

sealed trait CumulativeSumAggregation
    extends SequentialPipelineAggregation
    with HasFormat[CumulativeSumAggregation]
    with HasMeta[CumulativeSumAggregation]

private[elasticsearch] final case class CumulativeSum(
  name: String,
  bucketsPath: String,
  format: Option[String],
  meta: Chunk[(String, Json)]
) extends CumulativeSumAggregation { self =>

  def format(value: String): CumulativeSumAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): CumulativeSumAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  private[elasticsearch] def aggregationType: String = "cumulative_sum"

  private[elasticsearch] def params: Json =
    Params.pipeline(bucketsPath = bucketsPath.toJson, format = format, gapPolicy = None)
}

sealed trait DateHistogramAggregation
    extends MultiBucketAggregation
    with HasFormat[DateHistogramAggregation]
    with HasKeyed[DateHistogramAggregation]
    with HasMeta[DateHistogramAggregation]
    with HasMinDocCount[DateHistogramAggregation]
    with HasNumericOrDateMissing[DateHistogramAggregation]
    with HasOrder[DateHistogramAggregation]
    with WithSubAgg[DateHistogramAggregation, HistogramSubAggregation] {

  /**
   * Sets the `extended_bounds` parameter for the [[zio.elasticsearch.aggregation.DateHistogramAggregation]]. Buckets
   * are created for the whole range of the bounds, even if they contain no documents, which requires `min_doc_count` to
   * be `0` (the default).
   *
   * @param bounds
   *   the [[zio.elasticsearch.aggregation.DateHistogramBounds]] to extend the buckets to
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DateHistogramAggregation]] enriched with the `extended_bounds`
   *   parameter.
   */
  def extendedBounds(bounds: DateHistogramBounds): DateHistogramAggregation

  /**
   * Sets the `hard_bounds` parameter for the [[zio.elasticsearch.aggregation.DateHistogramAggregation]]. Buckets
   * outside of the bounds are not returned, even if they contain documents.
   *
   * @param bounds
   *   the [[zio.elasticsearch.aggregation.DateHistogramBounds]] to limit the buckets to
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DateHistogramAggregation]] enriched with the `hard_bounds`
   *   parameter.
   */
  def hardBounds(bounds: DateHistogramBounds): DateHistogramAggregation

  /**
   * Sets the `offset` parameter for the [[zio.elasticsearch.aggregation.DateHistogramAggregation]], which shifts the
   * start of each bucket by the given duration (e.g. to start daily buckets at 6 AM). The offset is sent in
   * milliseconds, so any sub-millisecond part of the duration is dropped, and it can be negative.
   *
   * @param value
   *   the duration by which to shift the buckets
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DateHistogramAggregation]] enriched with the `offset`
   *   parameter.
   */
  def offset(value: Duration): DateHistogramAggregation

  /**
   * Sets the `time_zone` parameter for the [[zio.elasticsearch.aggregation.DateHistogramAggregation]]. Dates are stored
   * in UTC, and the time zone is used to compute the bucket boundaries and keys.
   *
   * @param value
   *   the time zone, either a region (e.g. `ZoneId.of("Europe/Belgrade")`) or an offset (e.g. `ZoneOffset.ofHours(1)`)
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DateHistogramAggregation]] enriched with the `time_zone`
   *   parameter.
   */
  def timeZone(value: ZoneId): DateHistogramAggregation
}

private[elasticsearch] final case class DateHistogram(
  name: String,
  field: String,
  interval: DateHistogramInterval,
  extendedBounds: Option[DateHistogramBounds],
  format: Option[String],
  hardBounds: Option[DateHistogramBounds],
  isKeyed: Boolean,
  meta: Chunk[(String, Json)],
  minDocCount: Option[Int],
  missing: Option[Json],
  offset: Option[Duration],
  order: Chunk[AggregationOrder],
  subAggregations: Chunk[SingleElasticAggregation],
  timeZone: Option[ZoneId]
) extends DateHistogramAggregation { self =>

  def extendedBounds(bounds: DateHistogramBounds): DateHistogramAggregation =
    self.copy(extendedBounds = Some(bounds))

  def format(value: String): DateHistogramAggregation =
    self.copy(format = Some(value))

  def hardBounds(bounds: DateHistogramBounds): DateHistogramAggregation =
    self.copy(hardBounds = Some(bounds))

  def keyed: DateHistogramAggregation =
    self.copy(isKeyed = true)

  def meta[B: ElasticPrimitive](key: String, value: B): DateHistogramAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def minDocCount(value: Int): DateHistogramAggregation =
    self.copy(minDocCount = Some(value))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): DateHistogramAggregation =
    self.copy(missing = Some(value.toJson))

  def offset(value: Duration): DateHistogramAggregation =
    self.copy(offset = Some(value))

  def orderBy(order: AggregationOrder, orders: AggregationOrder*): DateHistogramAggregation =
    self.copy(order = self.order ++ (order +: Chunk.fromIterable(orders)))

  def timeZone(value: ZoneId): DateHistogramAggregation =
    self.copy(timeZone = Some(value))

  def withSubAgg(aggregation: HistogramSubAggregation): DateHistogramAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "date_histogram"

  private[elasticsearch] def params: Json =
    Params(
      Some("field"            -> field.toJson),
      Some(interval.paramName -> interval.value.toJson),
      extendedBounds.map("extended_bounds" -> _.toJson),
      format.map("format" -> _.toJson),
      hardBounds.map("hard_bounds" -> _.toJson),
      if (isKeyed) Some("keyed" -> Json.Bool(true)) else None,
      minDocCount.map("min_doc_count" -> _.toJson),
      missing.map("missing" -> _),
      offset.map(value => "offset" -> s"${value.toMillis}ms".toJson),
      Params.order(order),
      timeZone.map("time_zone" -> _.getId.toJson)
    )
}

/**
 * The bounds of a [[zio.elasticsearch.aggregation.DateHistogramAggregation]], used for its `extended_bounds` and
 * `hard_bounds`, created with `DateHistogramBounds()`. Each bound is either a date, a number of milliseconds since the
 * epoch or a date math expression (e.g. `now-1M`), and either of them can be omitted. Dates are sent as strings, so
 * they have to match the `format` of the aggregation, if one is set.
 */
final case class DateHistogramBounds private[elasticsearch] (
  private[elasticsearch] val min: Option[Json],
  private[elasticsearch] val max: Option[Json]
) { self =>

  /**
   * Sets the upper bound to the given date or number of milliseconds since the epoch.
   *
   * @param value
   *   the upper bound
   * @tparam A
   *   the type of the bound, a numeric or a date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramBounds]] with the given upper bound.
   */
  def max[A: ElasticPrimitive: NumericOrDate](value: A): DateHistogramBounds =
    self.copy(max = Some(value.toJson))

  /**
   * Sets the upper bound to the given date string or date math expression (e.g. `now-1M`). A date string has to match
   * the `format` of the aggregation, if one is set.
   *
   * @param value
   *   the upper bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramBounds]] with the given upper bound.
   */
  def max(value: String): DateHistogramBounds =
    self.copy(max = Some(value.toJson))

  /**
   * Sets the lower bound to the given date or number of milliseconds since the epoch.
   *
   * @param value
   *   the lower bound
   * @tparam A
   *   the type of the bound, a numeric or a date type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramBounds]] with the given lower bound.
   */
  def min[A: ElasticPrimitive: NumericOrDate](value: A): DateHistogramBounds =
    self.copy(min = Some(value.toJson))

  /**
   * Sets the lower bound to the given date string or date math expression (e.g. `now-1M`). A date string has to match
   * the `format` of the aggregation, if one is set.
   *
   * @param value
   *   the lower bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramBounds]] with the given lower bound.
   */
  def min(value: String): DateHistogramBounds =
    self.copy(min = Some(value.toJson))

  private[elasticsearch] def copy(min: Option[Json] = self.min, max: Option[Json] = self.max): DateHistogramBounds =
    new DateHistogramBounds(min, max)

  private[elasticsearch] def toJson: Json =
    Params(min.map("min" -> _), max.map("max" -> _))
}

object DateHistogramBounds {

  /**
   * Creates [[zio.elasticsearch.aggregation.DateHistogramBounds]] without bounds, which are then set with `min` and
   * `max`.
   */
  def apply(): DateHistogramBounds =
    new DateHistogramBounds(None, None)

  private[elasticsearch] def apply(min: Option[Json], max: Option[Json]): DateHistogramBounds =
    new DateHistogramBounds(min, max)
}

sealed trait DateRangeAggregation
    extends MultiBucketAggregation
    with HasFormat[DateRangeAggregation]
    with HasKeyed[DateRangeAggregation]
    with HasMeta[DateRangeAggregation]
    with HasNumericOrDateMissing[DateRangeAggregation]
    with WithSubAgg[DateRangeAggregation, MultiBucketSubAggregation] {

  /**
   * Sets the `time_zone` parameter for the [[zio.elasticsearch.aggregation.DateRangeAggregation]]. Dates are stored in
   * UTC, and the time zone is used to convert dates and date math expressions (e.g. `now/d`) of the ranges that have no
   * time zone of their own. It also changes how `from_as_string`, `to_as_string` and the generated bucket keys are
   * formatted, while `from` and `to` of the result stay in UTC milliseconds since the epoch.
   *
   * @param value
   *   the time zone, either a region (e.g. `ZoneId.of("Europe/Belgrade")`) or an offset (e.g. `ZoneOffset.ofHours(1)`)
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DateRangeAggregation]] enriched with the `time_zone`
   *   parameter.
   */
  def timeZone(value: ZoneId): DateRangeAggregation
}

private[elasticsearch] final case class DateRange(
  name: String,
  field: String,
  format: Option[String],
  isKeyed: Boolean,
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  ranges: NonEmptyChunk[DateRangeBound],
  subAggregations: Chunk[SingleElasticAggregation],
  timeZone: Option[ZoneId]
) extends DateRangeAggregation { self =>

  def format(value: String): DateRangeAggregation =
    self.copy(format = Some(value))

  def keyed: DateRangeAggregation =
    self.copy(isKeyed = true)

  def meta[B: ElasticPrimitive](key: String, value: B): DateRangeAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): DateRangeAggregation =
    self.copy(missing = Some(value.toJson))

  def timeZone(value: ZoneId): DateRangeAggregation =
    self.copy(timeZone = Some(value))

  def withSubAgg(aggregation: MultiBucketSubAggregation): DateRangeAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "date_range"

  private[elasticsearch] def params: Json =
    Params.ranges(field = field, ranges = ranges.map(_.toJson), isKeyed = isKeyed) merge Params(
      format.map("format" -> _.toJson),
      missing.map("missing" -> _),
      timeZone.map("time_zone" -> _.getId.toJson)
    )
}

/**
 * A range of a [[zio.elasticsearch.aggregation.DateRangeAggregation]], created with `DateRangeBound()`. Each range
 * includes the `from` value and excludes the `to` value. Each bound is either a date, a number of milliseconds since
 * the epoch or a date math expression (e.g. `now-10d/d`), and either of them can be omitted. Dates are sent as strings,
 * so they have to match the `format` of the aggregation, if one is set.
 */
final case class DateRangeBound private[elasticsearch] (
  private[elasticsearch] val from: Option[Json],
  private[elasticsearch] val key: Option[String],
  private[elasticsearch] val to: Option[Json]
) { self =>

  /**
   * Sets the lower bound (inclusive) of the range to the given date or `Long` number of milliseconds since the epoch.
   *
   * @param value
   *   the lower bound
   * @tparam A
   *   the type of the bound, a date type or `Long`
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeBound]] with the given lower bound.
   */
  def from[A: ElasticPrimitive: DateOrEpochMillis](value: A): DateRangeBound =
    self.copy(from = Some(value.toJson))

  /**
   * Sets the lower bound (inclusive) of the range to the given date string or date math expression (e.g. `now-10d/d`).
   * A date string has to match the `format` of the aggregation, if one is set.
   *
   * @param value
   *   the lower bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeBound]] with the given lower bound.
   */
  def from(value: String): DateRangeBound =
    self.copy(from = Some(value.toJson))

  /**
   * Sets the `key` of the range, which is used as the key of its bucket instead of the one Elasticsearch generates.
   *
   * @param value
   *   the key of the range
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeBound]] with the given key.
   */
  def key(value: String): DateRangeBound =
    self.copy(key = Some(value))

  /**
   * Sets the upper bound (exclusive) of the range to the given date or `Long` number of milliseconds since the epoch.
   *
   * @param value
   *   the upper bound
   * @tparam A
   *   the type of the bound, a date type or `Long`
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeBound]] with the given upper bound.
   */
  def to[A: ElasticPrimitive: DateOrEpochMillis](value: A): DateRangeBound =
    self.copy(to = Some(value.toJson))

  /**
   * Sets the upper bound (exclusive) of the range to the given date string or date math expression (e.g. `now/d`). A
   * date string has to match the `format` of the aggregation, if one is set.
   *
   * @param value
   *   the upper bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateRangeBound]] with the given upper bound.
   */
  def to(value: String): DateRangeBound =
    self.copy(to = Some(value.toJson))

  private[elasticsearch] def copy(
    from: Option[Json] = self.from,
    key: Option[String] = self.key,
    to: Option[Json] = self.to
  ): DateRangeBound =
    new DateRangeBound(from, key, to)

  private[elasticsearch] def toJson: Json =
    Params(from.map("from" -> _), key.map("key" -> _.toJson), to.map("to" -> _))
}

object DateRangeBound {

  /**
   * Creates an unbounded [[zio.elasticsearch.aggregation.DateRangeBound]], whose bounds are then set with `from` and
   * `to`.
   */
  def apply(): DateRangeBound =
    new DateRangeBound(None, None, None)

  private[elasticsearch] def apply(from: Option[Json], key: Option[String], to: Option[Json]): DateRangeBound =
    new DateRangeBound(from, key, to)
}

sealed trait DerivativeAggregation
    extends SequentialPipelineAggregation
    with HasFormat[DerivativeAggregation]
    with HasGapPolicy[DerivativeAggregation]
    with HasMeta[DerivativeAggregation] {

  /**
   * Sets the `unit` parameter for the [[zio.elasticsearch.aggregation.DerivativeAggregation]]. When the parent is a
   * [[zio.elasticsearch.aggregation.DateHistogramAggregation]], the derivative is then also returned per the given unit
   * of time as `normalizedValue` (e.g. per day for monthly buckets).
   *
   * @param value
   *   the [[zio.elasticsearch.aggregation.DateHistogramInterval]] to normalize the derivative to
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.DerivativeAggregation]] enriched with the `unit` parameter.
   */
  def unit(value: DateHistogramInterval): DerivativeAggregation
}

private[elasticsearch] final case class Derivative(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)],
  unit: Option[DateHistogramInterval]
) extends DerivativeAggregation { self =>

  def format(value: String): DerivativeAggregation =
    self.copy(format = Some(value))

  def gapPolicy(value: GapPolicy): DerivativeAggregation =
    self.copy(gapPolicy = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): DerivativeAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def unit(value: DateHistogramInterval): DerivativeAggregation =
    self.copy(unit = Some(value))

  private[elasticsearch] def aggregationType: String = "derivative"

  private[elasticsearch] def params: Json =
    Params
      .pipeline(bucketsPath = bucketsPath.toJson, format = format, gapPolicy = gapPolicy)
      .merge(Params(unit.map("unit" -> _.value.toJson)))
}

sealed trait ExtendedStatsAggregation
    extends MetricAggregation
    with HasFormat[ExtendedStatsAggregation]
    with HasMeta[ExtendedStatsAggregation]
    with HasNumericMissing[ExtendedStatsAggregation]
    with HasScript[ExtendedStatsAggregation] {

  /**
   * Sets the `sigma` parameter for the [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]]. The`sigma` parameter
   * controls how many standard deviations plus/minus from the mean should std_deviation_bounds object display.
   *
   * @param value
   *   the value to use for sigma parameter
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.ExtendedStatsAggregation]] enriched with the `sigma`
   *   parameter.
   */
  def sigma(value: Double): ExtendedStatsAggregation
}

private[elasticsearch] final case class ExtendedStats(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script],
  sigma: Option[Double]
) extends ExtendedStatsAggregation { self =>

  def format(value: String): ExtendedStatsAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): ExtendedStatsAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: Numeric](value: B): ExtendedStatsAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): ExtendedStatsAggregation =
    self.copy(script = Some(script))

  def sigma(value: Double): ExtendedStatsAggregation =
    self.copy(sigma = Some(value))

  private[elasticsearch] def aggregationType: String = "extended_stats"

  private[elasticsearch] def params: Json =
    Params
      .field(field = field, format = format, missing = missing, script = script)
      .merge(
        Params(sigma.map("sigma" -> _.toJson))
      )
}

sealed trait FilterAggregation
    extends SingleBucketAggregation
    with HasMeta[FilterAggregation]
    with WithSubAgg[FilterAggregation, ElasticAggregation]

private[elasticsearch] final case class Filter(
  name: String,
  query: ElasticQuery[_],
  meta: Chunk[(String, Json)],
  subAggregations: Chunk[SingleElasticAggregation]
) extends FilterAggregation { self =>

  def meta[B: ElasticPrimitive](key: String, value: B): FilterAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def withSubAgg(aggregation: ElasticAggregation): FilterAggregation =
    self.copy(subAggregations = subAggregations ++ aggregation.singleAggregations)

  private[elasticsearch] def aggregationType: String = "filter"

  private[elasticsearch] def params: Json =
    query.toJson(fieldPath = None)
}

sealed trait FiltersAggregation
    extends MultiBucketAggregation
    with HasMeta[FiltersAggregation]
    with WithSubAgg[FiltersAggregation, MultiBucketSubAggregation] {

  /**
   * Sets the `other_bucket` parameter to `true` for the [[zio.elasticsearch.aggregation.FiltersAggregation]]. An
   * additional bucket is then returned for the documents that do not match any of the filters. For named filters, the
   * key of the bucket is `_other_`, unless it is changed with `otherBucketKey`.
   *
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.FiltersAggregation]] enriched with the `other_bucket`
   *   parameter.
   */
  def otherBucket: FiltersAggregation

  /**
   * Sets the `other_bucket_key` parameter for the [[zio.elasticsearch.aggregation.FiltersAggregation]], which is the
   * key of the bucket for the documents that do not match any of the named filters. Setting it also enables that
   * bucket. Buckets of anonymous filters have no keys, so for them it only enables the bucket, which is returned last.
   *
   * @param value
   *   the key of the bucket for the documents that do not match any of the filters
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.FiltersAggregation]] enriched with the `other_bucket_key`
   *   parameter.
   */
  def otherBucketKey(value: String): FiltersAggregation
}

private[elasticsearch] final case class Filters(
  name: String,
  filters: Filters.Queries,
  hasOtherBucket: Boolean,
  meta: Chunk[(String, Json)],
  otherBucketKey: Option[String],
  subAggregations: Chunk[SingleElasticAggregation]
) extends FiltersAggregation { self =>

  def meta[B: ElasticPrimitive](key: String, value: B): FiltersAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def otherBucket: FiltersAggregation =
    self.copy(hasOtherBucket = true)

  def otherBucketKey(value: String): FiltersAggregation =
    self.copy(otherBucketKey = Some(value))

  def withSubAgg(aggregation: MultiBucketSubAggregation): FiltersAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "filters"

  private[elasticsearch] def params: Json =
    Params(
      Some("filters" -> filters.toJson),
      if (hasOtherBucket) Some("other_bucket" -> Json.Bool(true)) else None,
      otherBucketKey.map("other_bucket_key" -> _.toJson)
    )
}

private[elasticsearch] object Filters {

  /**
   * The filters of a [[zio.elasticsearch.aggregation.FiltersAggregation]], which are either all named or all anonymous.
   */
  sealed trait Queries {
    private[elasticsearch] def toJson: Json
  }

  final case class Anonymous(queries: NonEmptyChunk[ElasticQuery[_]]) extends Queries {
    private[elasticsearch] def toJson: Json =
      Arr(queries.map(_.toJson(fieldPath = None)))
  }

  final case class Named(queries: NonEmptyChunk[(String, ElasticQuery[_])]) extends Queries {
    private[elasticsearch] def toJson: Json =
      Obj(queries.map { case (key, query) => key -> query.toJson(fieldPath = None) })
  }
}

sealed trait HistogramAggregation
    extends MultiBucketAggregation
    with HasKeyed[HistogramAggregation]
    with HasMeta[HistogramAggregation]
    with HasMinDocCount[HistogramAggregation]
    with HasNumericMissing[HistogramAggregation]
    with HasOrder[HistogramAggregation]
    with WithSubAgg[HistogramAggregation, HistogramSubAggregation] {

  /**
   * Sets the `extended_bounds` parameter for the [[zio.elasticsearch.aggregation.HistogramAggregation]]. Buckets are
   * created for the whole range of the bounds, even if they contain no documents, which requires `min_doc_count` to be
   * `0` (the default).
   *
   * @param bounds
   *   the [[zio.elasticsearch.aggregation.HistogramBounds]] to extend the buckets to
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.HistogramAggregation]] enriched with the `extended_bounds`
   *   parameter.
   */
  def extendedBounds(bounds: HistogramBounds): HistogramAggregation

  /**
   * Sets the `hard_bounds` parameter for the [[zio.elasticsearch.aggregation.HistogramAggregation]]. Buckets outside of
   * the bounds are not returned, even if they contain documents.
   *
   * @param bounds
   *   the [[zio.elasticsearch.aggregation.HistogramBounds]] to limit the buckets to
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.HistogramAggregation]] enriched with the `hard_bounds`
   *   parameter.
   */
  def hardBounds(bounds: HistogramBounds): HistogramAggregation

  /**
   * Sets the `offset` parameter for the [[zio.elasticsearch.aggregation.HistogramAggregation]], which shifts the bucket
   * boundaries by the given value (e.g. with an interval of `10` and an offset of `5`, buckets start at `5`, `15`,
   * ...).
   *
   * @param value
   *   the value by which to shift the buckets, between `0` (inclusive) and the interval (exclusive)
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.HistogramAggregation]] enriched with the `offset` parameter.
   */
  def offset(value: Double): HistogramAggregation
}

private[elasticsearch] final case class Histogram(
  name: String,
  field: String,
  interval: Double,
  extendedBounds: Option[HistogramBounds],
  hardBounds: Option[HistogramBounds],
  isKeyed: Boolean,
  meta: Chunk[(String, Json)],
  minDocCount: Option[Int],
  missing: Option[Json],
  offset: Option[Double],
  order: Chunk[AggregationOrder],
  subAggregations: Chunk[SingleElasticAggregation]
) extends HistogramAggregation { self =>

  def extendedBounds(bounds: HistogramBounds): HistogramAggregation =
    self.copy(extendedBounds = Some(bounds))

  def hardBounds(bounds: HistogramBounds): HistogramAggregation =
    self.copy(hardBounds = Some(bounds))

  def keyed: HistogramAggregation =
    self.copy(isKeyed = true)

  def meta[B: ElasticPrimitive](key: String, value: B): HistogramAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def minDocCount(value: Int): HistogramAggregation =
    self.copy(minDocCount = Some(value))

  def missing[B: ElasticPrimitive: Numeric](value: B): HistogramAggregation =
    self.copy(missing = Some(value.toJson))

  def offset(value: Double): HistogramAggregation =
    self.copy(offset = Some(value))

  def orderBy(order: AggregationOrder, orders: AggregationOrder*): HistogramAggregation =
    self.copy(order = self.order ++ (order +: Chunk.fromIterable(orders)))

  def withSubAgg(aggregation: HistogramSubAggregation): HistogramAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "histogram"

  private[elasticsearch] def params: Json =
    Params(
      Some("field"    -> field.toJson),
      Some("interval" -> interval.toJson),
      extendedBounds.map("extended_bounds" -> _.toJson),
      hardBounds.map("hard_bounds" -> _.toJson),
      if (isKeyed) Some("keyed" -> Json.Bool(true)) else None,
      minDocCount.map("min_doc_count" -> _.toJson),
      missing.map("missing" -> _),
      offset.map("offset" -> _.toJson),
      Params.order(order)
    )
}

/**
 * The bounds of a [[zio.elasticsearch.aggregation.HistogramAggregation]], used for its `extended_bounds` and
 * `hard_bounds`, created with `HistogramBounds()`. Either of the bounds can be omitted.
 */
final case class HistogramBounds private[elasticsearch] (
  private[elasticsearch] val min: Option[Double],
  private[elasticsearch] val max: Option[Double]
) { self =>

  /**
   * Sets the upper bound.
   *
   * @param value
   *   the upper bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramBounds]] with the given upper bound.
   */
  def max(value: Double): HistogramBounds =
    self.copy(max = Some(value))

  /**
   * Sets the lower bound.
   *
   * @param value
   *   the lower bound
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramBounds]] with the given lower bound.
   */
  def min(value: Double): HistogramBounds =
    self.copy(min = Some(value))

  private[elasticsearch] def copy(min: Option[Double] = self.min, max: Option[Double] = self.max): HistogramBounds =
    new HistogramBounds(min, max)

  private[elasticsearch] def toJson: Json =
    Params(min.map("min" -> _.toJson), max.map("max" -> _.toJson))
}

object HistogramBounds {

  /**
   * Creates [[zio.elasticsearch.aggregation.HistogramBounds]] without bounds, which are then set with `min` and `max`.
   */
  def apply(): HistogramBounds =
    new HistogramBounds(None, None)

  private[elasticsearch] def apply(min: Option[Double], max: Option[Double]): HistogramBounds =
    new HistogramBounds(min, max)
}

sealed trait IpRangeAggregation
    extends MultiBucketAggregation
    with HasKeyed[IpRangeAggregation]
    with HasMeta[IpRangeAggregation]
    with WithSubAgg[IpRangeAggregation, MultiBucketSubAggregation]

private[elasticsearch] final case class IpRange(
  name: String,
  field: String,
  isKeyed: Boolean,
  meta: Chunk[(String, Json)],
  ranges: NonEmptyChunk[IpRangeBound],
  subAggregations: Chunk[SingleElasticAggregation]
) extends IpRangeAggregation { self =>

  def keyed: IpRangeAggregation =
    self.copy(isKeyed = true)

  def meta[B: ElasticPrimitive](key: String, value: B): IpRangeAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def withSubAgg(aggregation: MultiBucketSubAggregation): IpRangeAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "ip_range"

  private[elasticsearch] def params: Json =
    Params.ranges(field = field, ranges = ranges.map(_.toJson), isKeyed = isKeyed)
}

/**
 * A range of an [[zio.elasticsearch.aggregation.IpRangeAggregation]]. A range is defined either with `from` and/or `to`
 * IP addresses, or with a CIDR `mask`.
 */
final case class IpRangeBound(
  from: Option[String] = None,
  key: Option[String] = None,
  mask: Option[String] = None,
  to: Option[String] = None
) { self =>

  def from(value: String): IpRangeBound =
    self.copy(from = Some(value))

  def key(value: String): IpRangeBound =
    self.copy(key = Some(value))

  def mask(value: String): IpRangeBound =
    self.copy(mask = Some(value))

  def to(value: String): IpRangeBound =
    self.copy(to = Some(value))

  private[elasticsearch] def toJson: Json =
    Params(
      from.map("from" -> _.toJson),
      key.map("key" -> _.toJson),
      mask.map("mask" -> _.toJson),
      to.map("to" -> _.toJson)
    )
}

sealed trait MaxAggregation
    extends MetricAggregation
    with HasFormat[MaxAggregation]
    with HasMeta[MaxAggregation]
    with HasNumericOrDateMissing[MaxAggregation]
    with HasScript[MaxAggregation]

private[elasticsearch] final case class Max(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script]
) extends MaxAggregation { self =>

  def format(value: String): MaxAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): MaxAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): MaxAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): MaxAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "max"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = format, missing = missing, script = script)
}

sealed trait MaxBucketAggregation
    extends SiblingPipelineAggregation
    with HasFormat[MaxBucketAggregation]
    with HasGapPolicy[MaxBucketAggregation]
    with HasMeta[MaxBucketAggregation]

private[elasticsearch] final case class MaxBucket(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends MaxBucketAggregation
    with BucketMetricsPipeline[MaxBucketAggregation] {

  private[elasticsearch] def aggregationType: String = "max_bucket"

  protected def withOptions(
    format: Option[String],
    gapPolicy: Option[GapPolicy],
    meta: Chunk[(String, Json)]
  ): MaxBucketAggregation =
    copy(format = format, gapPolicy = gapPolicy, meta = meta)
}

sealed trait MinAggregation
    extends MetricAggregation
    with HasFormat[MinAggregation]
    with HasMeta[MinAggregation]
    with HasNumericOrDateMissing[MinAggregation]
    with HasScript[MinAggregation]

private[elasticsearch] final case class Min(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script]
) extends MinAggregation { self =>

  def format(value: String): MinAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): MinAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): MinAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): MinAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "min"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = format, missing = missing, script = script)
}

sealed trait MinBucketAggregation
    extends SiblingPipelineAggregation
    with HasFormat[MinBucketAggregation]
    with HasGapPolicy[MinBucketAggregation]
    with HasMeta[MinBucketAggregation]

private[elasticsearch] final case class MinBucket(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends MinBucketAggregation
    with BucketMetricsPipeline[MinBucketAggregation] {

  private[elasticsearch] def aggregationType: String = "min_bucket"

  protected def withOptions(
    format: Option[String],
    gapPolicy: Option[GapPolicy],
    meta: Chunk[(String, Json)]
  ): MinBucketAggregation =
    copy(format = format, gapPolicy = gapPolicy, meta = meta)
}

sealed trait MissingAggregation
    extends SingleBucketAggregation
    with HasMeta[MissingAggregation]
    with WithSubAgg[MissingAggregation, ElasticAggregation]

private[elasticsearch] final case class Missing(
  name: String,
  field: String,
  meta: Chunk[(String, Json)],
  subAggregations: Chunk[SingleElasticAggregation]
) extends MissingAggregation { self =>

  def meta[B: ElasticPrimitive](key: String, value: B): MissingAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def withSubAgg(aggregation: ElasticAggregation): MissingAggregation =
    self.copy(subAggregations = subAggregations ++ aggregation.singleAggregations)

  private[elasticsearch] def aggregationType: String = "missing"

  private[elasticsearch] def params: Json =
    Obj("field" -> field.toJson)
}

sealed trait MultipleAggregations extends ElasticAggregation {

  /**
   * Adds the given aggregations to the [[zio.elasticsearch.aggregation.MultipleAggregations]]. Aggregations are kept in
   * the order in which they are added.
   *
   * @param aggregations
   *   the aggregations to be added
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.MultipleAggregations]] with the specified aggregations.
   */
  def aggregations(aggregations: ElasticAggregation*): MultipleAggregations
}

private[elasticsearch] final case class Multiple(aggregations: Chunk[ElasticAggregation]) extends MultipleAggregations {
  self =>

  def aggregations(aggregations: ElasticAggregation*): MultipleAggregations =
    self.copy(aggregations = self.aggregations ++ Chunk.fromIterable(aggregations).flatMap {
      case Multiple(aggs) => aggs
      case agg            => Chunk.single(agg)
    })

  private[elasticsearch] def singleAggregations: Chunk[SingleElasticAggregation] =
    aggregations.flatMap(_.singleAggregations)

  private[elasticsearch] def toJson: Json =
    aggregations.map(_.toJson).foldLeft[Json](Obj())(_.merge(_))
}

sealed trait NestedAggregation
    extends SingleBucketAggregation
    with HasMeta[NestedAggregation]
    with WithSubAgg[NestedAggregation, ElasticAggregation]

private[elasticsearch] final case class Nested(
  name: String,
  path: String,
  meta: Chunk[(String, Json)],
  subAggregations: Chunk[SingleElasticAggregation]
) extends NestedAggregation { self =>
  def meta[B: ElasticPrimitive](key: String, value: B): NestedAggregation =
    self.copy(meta = Params.addMeta(meta, key, value.toJson))

  def withSubAgg(aggregation: ElasticAggregation): NestedAggregation =
    self.copy(subAggregations = subAggregations ++ aggregation.singleAggregations)

  private[elasticsearch] def aggregationType: String = "nested"

  private[elasticsearch] def params: Json = Obj("path" -> path.toJson)
}

sealed trait PercentileRanksAggregation
    extends MetricAggregation
    with HasMeta[PercentileRanksAggregation]
    with HasNumericMissing[PercentileRanksAggregation]
    with HasPercentilesOptions[PercentileRanksAggregation]
    with HasScript[PercentileRanksAggregation]

private[elasticsearch] final case class PercentileRanks(
  name: String,
  field: String,
  keyed: Option[Boolean],
  meta: Chunk[(String, Json)],
  method: Option[PercentilesMethod],
  missing: Option[Json],
  script: Option[Script],
  values: Chunk[BigDecimal]
) extends PercentileRanksAggregation { self =>

  def hdr(numberOfSignificantValueDigits: Int): PercentileRanksAggregation =
    self.copy(method = Some(PercentilesMethod.Hdr(numberOfSignificantValueDigits)))

  def keyed(value: Boolean): PercentileRanksAggregation =
    self.copy(keyed = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): PercentileRanksAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: Numeric](value: B): PercentileRanksAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): PercentileRanksAggregation =
    self.copy(script = Some(script))

  def tdigest(compression: Double): PercentileRanksAggregation =
    self.copy(method = Some(PercentilesMethod.TDigest(compression)))

  private[elasticsearch] def aggregationType: String = "percentile_ranks"

  private[elasticsearch] def params: Json =
    Params(
      Some("field" -> field.toJson),
      keyed.map("keyed" -> Json.Bool(_)),
      method.map(_.toJsonPair),
      missing.map("missing" -> _),
      script.map("script" -> _.toJson),
      Some("values" -> Arr(values.map(_.toJson)))
    )
}

sealed trait PercentilesAggregation
    extends MetricAggregation
    with HasMeta[PercentilesAggregation]
    with HasNumericMissing[PercentilesAggregation]
    with HasPercentilesOptions[PercentilesAggregation]
    with HasScript[PercentilesAggregation] {

  /**
   * Sets the `percents` parameter for the [[zio.elasticsearch.aggregation.PercentilesAggregation]].
   *
   * @param percents
   *   an array of percentiles to be calculated for [[zio.elasticsearch.aggregation.PercentilesAggregation]]
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.PercentilesAggregation]] enriched with the `percents`
   *   parameter.
   */
  def percents(percent: Double, percents: Double*): PercentilesAggregation
}

private[elasticsearch] final case class Percentiles(
  name: String,
  field: String,
  keyed: Option[Boolean],
  meta: Chunk[(String, Json)],
  method: Option[PercentilesMethod],
  missing: Option[Json],
  percents: Chunk[Double],
  script: Option[Script]
) extends PercentilesAggregation { self =>

  def hdr(numberOfSignificantValueDigits: Int): PercentilesAggregation =
    self.copy(method = Some(PercentilesMethod.Hdr(numberOfSignificantValueDigits)))

  def keyed(value: Boolean): PercentilesAggregation =
    self.copy(keyed = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): PercentilesAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: Numeric](value: B): PercentilesAggregation =
    self.copy(missing = Some(value.toJson))

  def percents(percent: Double, percents: Double*): PercentilesAggregation =
    self.copy(percents = percent +: Chunk.fromIterable(percents))

  def script(script: Script): PercentilesAggregation =
    self.copy(script = Some(script))

  def tdigest(compression: Double): PercentilesAggregation =
    self.copy(method = Some(PercentilesMethod.TDigest(compression)))

  private[elasticsearch] def aggregationType: String = "percentiles"

  private[elasticsearch] def params: Json =
    Params(
      Some("field" -> field.toJson),
      keyed.map("keyed" -> Json.Bool(_)),
      method.map(_.toJsonPair),
      missing.map("missing" -> _),
      if (percents.nonEmpty) Some("percents" -> Arr(percents.map(_.toJson))) else None,
      script.map("script" -> _.toJson)
    )
}

sealed trait RangeAggregation
    extends MultiBucketAggregation
    with HasKeyed[RangeAggregation]
    with HasMeta[RangeAggregation]
    with WithSubAgg[RangeAggregation, MultiBucketSubAggregation]

private[elasticsearch] final case class Range(
  name: String,
  field: String,
  isKeyed: Boolean,
  meta: Chunk[(String, Json)],
  ranges: NonEmptyChunk[RangeBound],
  subAggregations: Chunk[SingleElasticAggregation]
) extends RangeAggregation { self =>

  def keyed: RangeAggregation =
    self.copy(isKeyed = true)

  def meta[B: ElasticPrimitive](key: String, value: B): RangeAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def withSubAgg(aggregation: MultiBucketSubAggregation): RangeAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "range"

  private[elasticsearch] def params: Json =
    Params.ranges(field = field, ranges = ranges.map(_.toJson), isKeyed = isKeyed)
}

/**
 * A range of a range aggregation. Each range includes the `from` value and excludes the `to` value. The bounds can be
 * of any numeric type, and the two bounds of a range can be of different numeric types (e.g.
 * `RangeBound().from(0).to(99.5)`).
 */
final case class RangeBound(
  from: Option[BigDecimal] = None,
  key: Option[String] = None,
  to: Option[BigDecimal] = None
) { self =>

  def from[A: Numeric](value: A): RangeBound =
    self.copy(from = Some(RangeBound.toBigDecimal(value)))

  def key(value: String): RangeBound =
    self.copy(key = Some(value))

  def to[A: Numeric](value: A): RangeBound =
    self.copy(to = Some(RangeBound.toBigDecimal(value)))

  private[elasticsearch] def toJson: Json =
    Params(
      from.map("from" -> _.toJson),
      key.map("key" -> _.toJson),
      to.map("to" -> _.toJson)
    )
}

object RangeBound {

  /**
   * Converts a numeric value to `BigDecimal` without losing precision, so that integral values are encoded as integers
   * and large `Long` values are kept exact.
   */
  private def toBigDecimal[A](value: A)(implicit N: Numeric[A]): BigDecimal =
    value match {
      case v: BigDecimal                                   => v
      case v: BigInt                                       => BigDecimal(v)
      case v: Double                                       => BigDecimal(v)
      case v: Float                                        => BigDecimal.decimal(v)
      case _: Byte | _: Short | _: Int | _: Long | _: Char => BigDecimal(N.toLong(value))
      case _                                               => BigDecimal(N.toDouble(value))
    }
}

/** Elasticsearch requires a nested ancestor, optionally separated by other buckets. */
sealed trait ReverseNestedAggregation
    extends SingleBucketAggregation
    with HasMeta[ReverseNestedAggregation]
    with WithSubAgg[ReverseNestedAggregation, ElasticAggregation]

private[elasticsearch] final case class ReverseNested(
  name: String,
  path: Option[String],
  meta: Chunk[(String, Json)],
  subAggregations: Chunk[SingleElasticAggregation]
) extends ReverseNestedAggregation { self =>
  def meta[B: ElasticPrimitive](key: String, value: B): ReverseNestedAggregation =
    self.copy(meta = Params.addMeta(meta, key, value.toJson))

  def withSubAgg(aggregation: ElasticAggregation): ReverseNestedAggregation =
    self.copy(subAggregations = subAggregations ++ aggregation.singleAggregations)

  private[elasticsearch] def aggregationType: String = "reverse_nested"

  private[elasticsearch] def params: Json = path.fold[Json](Obj())(value => Obj("path" -> value.toJson))
}

sealed trait SamplerAggregation
    extends SingleBucketAggregation
    with HasMeta[SamplerAggregation]
    with WithSubAgg[SamplerAggregation, ElasticAggregation] {

  /**
   * Sets the `shard_size` parameter for the [[zio.elasticsearch.aggregation.SamplerAggregation]]. This parameter
   * controls the maximum number of documents to be returned per shard.
   *
   * @param value
   *   the maximum number of documents per shard
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.SamplerAggregation]] enriched with the `shard_size` parameter.
   */
  def maxDocumentsPerShard(value: Int): SamplerAggregation
}

private[elasticsearch] final case class Sampler(
  name: String,
  meta: Chunk[(String, Json)],
  shardSize: Int,
  subAggregations: Chunk[SingleElasticAggregation]
) extends SamplerAggregation { self =>

  def maxDocumentsPerShard(value: Int): SamplerAggregation =
    self.copy(shardSize = value)

  def meta[B: ElasticPrimitive](key: String, value: B): SamplerAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def withSubAgg(aggregation: ElasticAggregation): SamplerAggregation =
    self.copy(subAggregations = subAggregations ++ aggregation.singleAggregations)

  private[elasticsearch] def aggregationType: String = "sampler"

  private[elasticsearch] def params: Json =
    Obj("shard_size" -> shardSize.toJson)
}

sealed trait StatsAggregation
    extends MetricAggregation
    with HasFormat[StatsAggregation]
    with HasMeta[StatsAggregation]
    with HasNumericOrDateMissing[StatsAggregation]
    with HasScript[StatsAggregation]

private[elasticsearch] final case class Stats(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script]
) extends StatsAggregation { self =>

  def format(value: String): StatsAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): StatsAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): StatsAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): StatsAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "stats"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = format, missing = missing, script = script)
}

sealed trait StatsBucketAggregation
    extends SiblingPipelineAggregation
    with HasFormat[StatsBucketAggregation]
    with HasGapPolicy[StatsBucketAggregation]
    with HasMeta[StatsBucketAggregation]

private[elasticsearch] final case class StatsBucket(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends StatsBucketAggregation
    with BucketMetricsPipeline[StatsBucketAggregation] {

  private[elasticsearch] def aggregationType: String = "stats_bucket"

  protected def withOptions(
    format: Option[String],
    gapPolicy: Option[GapPolicy],
    meta: Chunk[(String, Json)]
  ): StatsBucketAggregation =
    copy(format = format, gapPolicy = gapPolicy, meta = meta)
}

sealed trait SumAggregation
    extends MetricAggregation
    with HasFormat[SumAggregation]
    with HasMeta[SumAggregation]
    with HasNumericOrDateMissing[SumAggregation]
    with HasScript[SumAggregation]

private[elasticsearch] final case class Sum(
  name: String,
  field: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  missing: Option[Json],
  script: Option[Script]
) extends SumAggregation { self =>

  def format(value: String): SumAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): SumAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def missing[B: ElasticPrimitive: NumericOrDate](value: B): SumAggregation =
    self.copy(missing = Some(value.toJson))

  def script(script: Script): SumAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "sum"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = format, missing = missing, script = script)
}

sealed trait SumBucketAggregation
    extends SiblingPipelineAggregation
    with HasFormat[SumBucketAggregation]
    with HasGapPolicy[SumBucketAggregation]
    with HasMeta[SumBucketAggregation]

private[elasticsearch] final case class SumBucket(
  name: String,
  bucketsPath: String,
  format: Option[String],
  gapPolicy: Option[GapPolicy],
  meta: Chunk[(String, Json)]
) extends SumBucketAggregation
    with BucketMetricsPipeline[SumBucketAggregation] {

  private[elasticsearch] def aggregationType: String = "sum_bucket"

  protected def withOptions(
    format: Option[String],
    gapPolicy: Option[GapPolicy],
    meta: Chunk[(String, Json)]
  ): SumBucketAggregation =
    copy(format = format, gapPolicy = gapPolicy, meta = meta)
}

sealed trait TermsAggregation
    extends MultiBucketAggregation
    with HasMeta[TermsAggregation]
    with HasMinDocCount[TermsAggregation]
    with HasMissing[TermsAggregation]
    with HasOrder[TermsAggregation]
    with HasScript[TermsAggregation]
    with HasSize[TermsAggregation]
    with WithSubAgg[TermsAggregation, MultiBucketSubAggregation] {

  /**
   * Sets the `collect_mode` parameter for the [[zio.elasticsearch.aggregation.TermsAggregation]], which defines when
   * sub-aggregations are calculated.
   *
   * @param value
   *   the [[zio.elasticsearch.aggregation.CollectMode]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `collect_mode` parameter.
   */
  def collectMode(value: CollectMode): TermsAggregation

  /**
   * Omits buckets of the given terms. Setting `exclude` again, in any form, replaces the previous one. Elasticsearch
   * does not allow it together with `includePartition`.
   *
   * Elasticsearch compares terms of a `float` field as doubles, so they have to be given as the returned bucket keys
   * (e.g. `0.10000000149011612` instead of `0.1`).
   *
   * @param value
   *   the term to exclude
   * @param values
   *   the rest of the terms to exclude
   * @tparam A
   *   the type of the terms, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]] is in scope
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `exclude` parameter.
   */
  def exclude[A: ElasticPrimitive](value: A, values: A*): TermsAggregation

  /**
   * Omits buckets of the terms that match the given regular expression. It can be used only on string fields. Setting
   * `exclude` again, in any form, replaces the previous one.
   *
   * @param pattern
   *   the regular expression, in the Lucene syntax, that has to match the whole term
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `exclude` parameter.
   */
  def excludeRegex(pattern: String): TermsAggregation

  /**
   * Sets the `execution_hint` parameter for the [[zio.elasticsearch.aggregation.TermsAggregation]], which defines how
   * terms are collected. Elasticsearch ignores the hint when it cannot be applied.
   *
   * @param value
   *   the [[zio.elasticsearch.aggregation.ExecutionHint]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `execution_hint`
   *   parameter.
   */
  def executionHint(value: ExecutionHint): TermsAggregation

  /**
   * Returns buckets only for the given terms. Setting `include` again, in any form, replaces the previous one.
   *
   * Elasticsearch compares terms of a `float` field as doubles, so they have to be given as the returned bucket keys
   * (e.g. `0.10000000149011612` instead of `0.1`).
   *
   * @param value
   *   the term to include
   * @param values
   *   the rest of the terms to include
   * @tparam A
   *   the type of the terms, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]] is in scope
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `include` parameter.
   */
  def include[A: ElasticPrimitive](value: A, values: A*): TermsAggregation

  /**
   * Splits the terms into the given number of partitions, and returns buckets only for the terms of one of them, so
   * that all terms can be processed with multiple requests. Elasticsearch does not allow it together with `exclude`.
   * Setting `include` again, in any form, replaces the previous one.
   *
   * @param partition
   *   the partition to return, from `0` to `numPartitions - 1`
   * @param numPartitions
   *   the number of partitions
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `include` parameter.
   */
  def includePartition(partition: Int, numPartitions: Int): TermsAggregation

  /**
   * Returns buckets only for the terms that match the given regular expression. It can be used only on string fields.
   * Setting `include` again, in any form, replaces the previous one.
   *
   * @param pattern
   *   the regular expression, in the Lucene syntax, that has to match the whole term
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `include` parameter.
   */
  def includeRegex(pattern: String): TermsAggregation

  /**
   * Sets the `shard_min_doc_count` parameter for the [[zio.elasticsearch.aggregation.TermsAggregation]], which defines
   * how many documents a term must have on a shard to be returned by that shard.
   *
   * @param value
   *   a non-negative number to set the `shard_min_doc_count` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `shard_min_doc_count`
   *   parameter.
   */
  def shardMinDocCount(value: Int): TermsAggregation

  /**
   * Sets the `shard_size` parameter for the [[zio.elasticsearch.aggregation.TermsAggregation]], which defines how many
   * terms each shard returns. A higher value makes the counts more accurate, but the request more expensive.
   * Elasticsearch does not use a value lower than `size`.
   *
   * @param value
   *   a positive number to set the `shard_size` parameter
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `shard_size` parameter.
   */
  def shardSize(value: Int): TermsAggregation

  /**
   * Sets the `show_term_doc_count_error` parameter to `true` for the
   * [[zio.elasticsearch.aggregation.TermsAggregation]]. The worst case error of the document count is then returned as
   * `docCountErrorUpperBound` of each bucket. It is `-1` when Elasticsearch can't calculate the error, e.g. when
   * buckets are ordered by ascending `_count` or by a sub-aggregation.
   *
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the
   *   `show_term_doc_count_error` parameter.
   */
  def showTermDocCountError: TermsAggregation

  /**
   * Sets the `value_type` parameter for the [[zio.elasticsearch.aggregation.TermsAggregation]], which defines the type
   * of the values of an unmapped field.
   *
   * @param value
   *   the [[zio.elasticsearch.aggregation.ValueType]] of the values
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.TermsAggregation]] enriched with the `value_type` parameter.
   */
  def valueType(value: ValueType): TermsAggregation
}

private[elasticsearch] final case class Terms(
  name: String,
  field: String,
  collectMode: Option[CollectMode],
  exclude: Option[Json],
  executionHint: Option[ExecutionHint],
  include: Option[Json],
  meta: Chunk[(String, Json)],
  minDocCount: Option[Int],
  missing: Option[Json],
  order: Chunk[AggregationOrder],
  script: Option[Script],
  shardMinDocCount: Option[Int],
  shardSize: Option[Int],
  isTermDocCountErrorShown: Boolean,
  size: Option[Int],
  subAggregations: Chunk[SingleElasticAggregation],
  valueType: Option[ValueType]
) extends TermsAggregation { self =>

  def collectMode(value: CollectMode): TermsAggregation =
    self.copy(collectMode = Some(value))

  def exclude[A: ElasticPrimitive](value: A, values: A*): TermsAggregation =
    self.copy(exclude = Some(Arr((value +: Chunk.fromIterable(values)).map(_.toJson))))

  def excludeRegex(pattern: String): TermsAggregation =
    self.copy(exclude = Some(pattern.toJson))

  def executionHint(value: ExecutionHint): TermsAggregation =
    self.copy(executionHint = Some(value))

  def include[A: ElasticPrimitive](value: A, values: A*): TermsAggregation =
    self.copy(include = Some(Arr((value +: Chunk.fromIterable(values)).map(_.toJson))))

  def includePartition(partition: Int, numPartitions: Int): TermsAggregation =
    self.copy(include = Some(Obj("partition" -> partition.toJson, "num_partitions" -> numPartitions.toJson)))

  def includeRegex(pattern: String): TermsAggregation =
    self.copy(include = Some(pattern.toJson))

  def meta[B: ElasticPrimitive](key: String, value: B): TermsAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def minDocCount(value: Int): TermsAggregation =
    self.copy(minDocCount = Some(value))

  def missing[B: ElasticPrimitive](value: B): TermsAggregation =
    self.copy(missing = Some(value.toJson))

  def orderBy(order: AggregationOrder, orders: AggregationOrder*): TermsAggregation =
    self.copy(order = self.order ++ (order +: Chunk.fromIterable(orders)))

  def script(script: Script): TermsAggregation =
    self.copy(script = Some(script))

  def shardMinDocCount(value: Int): TermsAggregation =
    self.copy(shardMinDocCount = Some(value))

  def shardSize(value: Int): TermsAggregation =
    self.copy(shardSize = Some(value))

  def showTermDocCountError: TermsAggregation =
    self.copy(isTermDocCountErrorShown = true)

  def size(value: Int): TermsAggregation =
    self.copy(size = Some(value))

  def valueType(value: ValueType): TermsAggregation =
    self.copy(valueType = Some(value))

  def withSubAgg(aggregation: MultiBucketSubAggregation): TermsAggregation =
    self.copy(subAggregations = subAggregations :+ aggregation)

  private[elasticsearch] def aggregationType: String = "terms"

  private[elasticsearch] def params: Json =
    Params(
      Some("field" -> field.toJson),
      collectMode.map("collect_mode" -> _.toString.toJson),
      exclude.map("exclude" -> _),
      executionHint.map("execution_hint" -> _.toString.toJson),
      include.map("include" -> _),
      minDocCount.map("min_doc_count" -> _.toJson),
      missing.map("missing" -> _),
      Params.order(order),
      script.map("script" -> _.toJson),
      shardMinDocCount.map("shard_min_doc_count" -> _.toJson),
      shardSize.map("shard_size" -> _.toJson),
      if (isTermDocCountErrorShown) Some("show_term_doc_count_error" -> Json.Bool(true)) else None,
      size.map("size" -> _.toJson),
      valueType.map("value_type" -> _.toString.toJson)
    )
}

sealed trait ValueCountAggregation
    extends MetricAggregation
    with HasMeta[ValueCountAggregation]
    with HasScript[ValueCountAggregation]

private[elasticsearch] final case class ValueCount(
  name: String,
  field: String,
  meta: Chunk[(String, Json)],
  script: Option[Script]
) extends ValueCountAggregation { self =>

  def meta[B: ElasticPrimitive](key: String, value: B): ValueCountAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def script(script: Script): ValueCountAggregation =
    self.copy(script = Some(script))

  private[elasticsearch] def aggregationType: String = "value_count"

  private[elasticsearch] def params: Json =
    Params.field(field = field, format = None, missing = None, script = script)
}

sealed trait WeightedAvgAggregation
    extends MetricAggregation
    with HasFormat[WeightedAvgAggregation]
    with HasMeta[WeightedAvgAggregation] {

  /**
   * Sets the `format` parameter for the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]], which defines how
   * `valueAsString` of the result is formatted. Elasticsearch supports only decimal patterns here, even for `date`
   * fields, and ignores the format when `valueType` is also set.
   *
   * @param value
   *   the decimal pattern (e.g. `0.00`)
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `format` parameter.
   */
  def format(value: String): WeightedAvgAggregation

  /**
   * Sets the `valueMissing` parameter for the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]].
   * The`valueMissing` parameter provides a value to use when a document is missing the value field that the aggregation
   * is running on.
   *
   * @param value
   *   the value to use for missing documents
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `valueMissing`
   *   parameter.
   */
  def valueMissing(value: Double): WeightedAvgAggregation

  /**
   * Sets a script that provides the value of each document for the
   * [[zio.elasticsearch.aggregation.WeightedAvgAggregation]]. Elasticsearch does not allow a field together with a
   * script, so the script is used instead of the value field, whose value the script can read from the document (e.g.
   * `doc['intField'].value`).
   *
   * @param script
   *   the [[zio.elasticsearch.script.Script]] that returns the value
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `script` parameter
   *   of the value.
   */
  def valueScript(script: Script): WeightedAvgAggregation

  /**
   * Sets the `value_type` parameter for the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]], which defines the
   * type of the values and weights that are provided by a script or by an unmapped field. Elasticsearch ignores the
   * `format` of the aggregation when the value type is set.
   *
   * @param value
   *   the [[zio.elasticsearch.aggregation.NumericValueType]] of the values and weights
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `value_type`
   *   parameter.
   */
  def valueType(value: NumericValueType): WeightedAvgAggregation

  /**
   * Sets the `weightMissing` parameter for the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]].
   * The`weightMissing` parameter provides a value to use when a document is missing the weight field that the
   * aggregation is running on.
   *
   * @param value
   *   the value to use for missing documents
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `weightMissing`
   *   parameter.
   */
  def weightMissing(value: Double): WeightedAvgAggregation

  /**
   * Sets a script that provides the weight of each document for the
   * [[zio.elasticsearch.aggregation.WeightedAvgAggregation]]. Elasticsearch does not allow a field together with a
   * script, so the script is used instead of the weight field, whose value the script can read from the document (e.g.
   * `doc['intField'].value`).
   *
   * @param script
   *   the [[zio.elasticsearch.script.Script]] that returns the weight
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.WeightedAvgAggregation]] enriched with the `script` parameter
   *   of the weight.
   */
  def weightScript(script: Script): WeightedAvgAggregation
}

private[elasticsearch] final case class WeightedAvg(
  name: String,
  valueField: String,
  weightField: String,
  format: Option[String],
  meta: Chunk[(String, Json)],
  valueMissing: Option[Double],
  valueScript: Option[Script],
  valueType: Option[NumericValueType],
  weightMissing: Option[Double],
  weightScript: Option[Script]
) extends WeightedAvgAggregation { self =>

  def format(value: String): WeightedAvgAggregation =
    self.copy(format = Some(value))

  def meta[B: ElasticPrimitive](key: String, value: B): WeightedAvgAggregation =
    self.copy(meta = Params.addMeta(self.meta, key, value.toJson))

  def valueMissing(value: Double): WeightedAvgAggregation =
    self.copy(valueMissing = Some(value))

  def valueScript(script: Script): WeightedAvgAggregation =
    self.copy(valueScript = Some(script))

  def valueType(value: NumericValueType): WeightedAvgAggregation =
    self.copy(valueType = Some(value))

  def weightMissing(value: Double): WeightedAvgAggregation =
    self.copy(weightMissing = Some(value))

  def weightScript(script: Script): WeightedAvgAggregation =
    self.copy(weightScript = Some(script))

  private[elasticsearch] def aggregationType: String = "weighted_avg"

  private[elasticsearch] def params: Json =
    Params(
      format.map("format" -> _.toJson),
      Some("value" -> source(field = valueField, missing = valueMissing, script = valueScript)),
      valueType.map("value_type" -> _.toString.toJson),
      Some("weight" -> source(field = weightField, missing = weightMissing, script = weightScript))
    )

  private def source(field: String, missing: Option[Double], script: Option[Script]): Json =
    Params(
      Some(script.fold[(String, Json)]("field" -> field.toJson)("script" -> _.toJson)),
      missing.map("missing" -> _.toJson)
    )
}

private[aggregation] object Params {

  def apply(params: Option[(String, Json)]*): Obj =
    Obj(Chunk.fromIterable(params.flatten))

  def addMeta(meta: Chunk[(String, Json)], key: String, value: Json): Chunk[(String, Json)] =
    meta.filterNot { case (k, _) => k == key } :+ (key -> value)

  def bucketsPath(paths: Map[String, String]): Obj =
    Obj(Chunk.fromIterable(paths).map { case (variable, path) => variable -> path.toJson })

  def field(field: String, format: Option[String], missing: Option[Json], script: Option[Script]): Obj =
    Params(
      Some("field" -> field.toJson),
      format.map("format" -> _.toJson),
      missing.map("missing" -> _),
      script.map("script" -> _.toJson)
    )

  def order(order: Chunk[AggregationOrder]): Option[(String, Json)] = {
    def toJson(o: AggregationOrder): Json = Obj(o.value -> o.order.toString.toJson)

    order.toList match {
      case Nil      => None
      case o :: Nil => Some("order" -> toJson(o))
      case orders   => Some("order" -> Arr(Chunk.fromIterable(orders).map(toJson)))
    }
  }

  def pipeline(bucketsPath: Json, format: Option[String], gapPolicy: Option[GapPolicy]): Obj =
    Params(
      Some("buckets_path" -> bucketsPath),
      format.map("format" -> _.toJson),
      gapPolicy.map(policy => "gap_policy" -> policy.toString.toJson)
    )

  def ranges(field: String, ranges: Chunk[Json], isKeyed: Boolean): Obj =
    Params(
      Some("field" -> field.toJson),
      if (isKeyed) Some("keyed" -> Json.Bool(true)) else None,
      Some("ranges" -> Arr(ranges))
    )
}
