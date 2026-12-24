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

import zio.elasticsearch.ElasticPrimitive.{ElasticPrimitive, ElasticPrimitiveOps}
import zio.elasticsearch.Field
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.query.sort.{Missing => MissingOrder, SortOrder}
import zio.json.ast.Json
import zio.json.ast.Json.Obj

import java.time.{Duration, ZoneId}

/**
 * A value source of a [[zio.elasticsearch.aggregation.CompositeAggregation]]. Each combination of the values of all
 * sources creates a bucket, whose key contains the value of each source under the name of the source.
 */
sealed trait CompositeSource {
  private[elasticsearch] def name: String

  private[elasticsearch] def options: CompositeSourceOptions

  private[elasticsearch] def params: Obj

  private[elasticsearch] def sourceType: String

  private[elasticsearch] final def toJson: Json =
    Obj(name -> Obj(sourceType -> Obj(params.fields ++ options.toJson.fields)))
}

object CompositeSource {

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]], which groups
   * documents by date intervals.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the type-safe field to take the values from
   * @param interval
   *   the [[zio.elasticsearch.aggregation.DateHistogramInterval]], either a
   *   [[zio.elasticsearch.aggregation.CalendarInterval]] or a [[zio.elasticsearch.aggregation.FixedInterval]]
   * @tparam A
   *   expected date or number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]].
   */
  final def dateHistogram[A: NumericOrDate](
    name: String,
    field: Field[_, A],
    interval: DateHistogramInterval
  ): DateHistogramCompositeSource =
    dateHistogram(name = name, field = field.toString, interval = interval)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]], which groups documents by
   * date intervals.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the field to take the values from
   * @param interval
   *   the [[zio.elasticsearch.aggregation.DateHistogramInterval]], either a
   *   [[zio.elasticsearch.aggregation.CalendarInterval]] or a [[zio.elasticsearch.aggregation.FixedInterval]]
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]].
   */
  final def dateHistogram(name: String, field: String, interval: DateHistogramInterval): DateHistogramCompositeSource =
    DateHistogramSource(
      name = name,
      field = field,
      interval = interval,
      format = None,
      offset = None,
      options = CompositeSourceOptions.Empty,
      timeZone = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]], which groups
   * documents by map tiles.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the type-safe `geo_point` field to take the values from
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]].
   */
  final def geotileGrid(name: String, field: Field[_, GeoPoint]): GeotileGridCompositeSource =
    geotileGrid(name = name, field = field.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]], which groups documents by
   * map tiles.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the `geo_point` field to take the values from
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]].
   */
  final def geotileGrid(name: String, field: String): GeotileGridCompositeSource =
    GeotileGridSource(
      name = name,
      field = field,
      bounds = None,
      options = CompositeSourceOptions.Empty,
      precision = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.HistogramCompositeSource]], which groups
   * documents by numeric intervals.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the type-safe field to take the values from
   * @param interval
   *   the positive size of each interval
   * @tparam A
   *   expected number type
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramCompositeSource]].
   */
  final def histogram[A: Numeric](name: String, field: Field[_, A], interval: Double): HistogramCompositeSource =
    histogram(name = name, field = field.toString, interval = interval)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.HistogramCompositeSource]], which groups documents by
   * numeric intervals.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the field to take the values from
   * @param interval
   *   the positive size of each interval
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.HistogramCompositeSource]].
   */
  final def histogram(name: String, field: String, interval: Double): HistogramCompositeSource =
    HistogramSource(name = name, field = field, interval = interval, options = CompositeSourceOptions.Empty)

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.aggregation.TermsCompositeSource]], which groups documents
   * by the values of a field.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the type-safe field to take the values from
   * @tparam A
   *   expected type of the field values, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]]
   *   is in scope
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.TermsCompositeSource]].
   */
  final def terms[A: ElasticPrimitive](name: String, field: Field[_, A]): TermsCompositeSource =
    terms(name = name, field = field.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.aggregation.TermsCompositeSource]], which groups documents by the
   * values of a field.
   *
   * @param name
   *   the name of the source, unique within the aggregation
   * @param field
   *   the field to take the values from
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.TermsCompositeSource]].
   */
  final def terms(name: String, field: String): TermsCompositeSource =
    TermsSource(name = name, field = field, options = CompositeSourceOptions.Empty)
}

/**
 * The options that all value sources of a [[zio.elasticsearch.aggregation.CompositeAggregation]] have in common.
 *
 * @tparam A
 *   the type of the source returned by the option methods
 */
private[elasticsearch] sealed trait HasCompositeSourceOptions[A <: HasCompositeSourceOptions[A]]
    extends CompositeSource {

  /**
   * Enables the `missing_bucket` parameter, which includes documents without a value for the source. The value of the
   * source is `null` in the keys of their buckets. Without it, such documents are ignored by the whole aggregation.
   *
   * @return
   *   the source with the `missing_bucket` parameter enabled.
   */
  final def missingBucket: A =
    withOptions(options.copy(missingBucket = true))

  /**
   * Sets the `missing_order` parameter, the position of the `null` value among the values of the source. By default,
   * `null` is first in ascending, and last in descending order. Elasticsearch supports it since version 7.16, and
   * requires [[missingBucket]] to be enabled.
   *
   * @param value
   *   whether the `null` value comes first or last
   * @return
   *   the source with the `missing_order` parameter.
   */
  final def missingOrder(value: MissingOrder): A =
    withOptions(options.copy(missingOrder = Some(value)))

  /**
   * Sets the `order` parameter, the order of the values of the source, which is ascending by default. Buckets are
   * sorted by the values of the first source, then of the second one, and so on.
   *
   * @param value
   *   the [[zio.elasticsearch.query.sort.SortOrder]] of the values
   * @return
   *   the source with the `order` parameter.
   */
  final def order(value: SortOrder): A =
    withOptions(options.copy(order = Some(value)))

  protected def withOptions(options: CompositeSourceOptions): A
}

private[elasticsearch] final case class CompositeSourceOptions(
  missingBucket: Boolean,
  missingOrder: Option[MissingOrder],
  order: Option[SortOrder]
) {
  private[elasticsearch] def toJson: Obj =
    Params(
      if (missingBucket) Some("missing_bucket" -> Json.Bool(true)) else None,
      missingOrder.map {
        case MissingOrder.First => "missing_order" -> "first".toJson
        case MissingOrder.Last  => "missing_order" -> "last".toJson
      },
      order.map("order" -> _.toString.toJson)
    )
}

private[elasticsearch] object CompositeSourceOptions {
  val Empty: CompositeSourceOptions =
    CompositeSourceOptions(missingBucket = false, missingOrder = None, order = None)
}

sealed trait DateHistogramCompositeSource extends HasCompositeSourceOptions[DateHistogramCompositeSource] {

  /**
   * Sets the `format` parameter. The dates in bucket keys are formatted with it, instead of being returned as
   * milliseconds since the epoch.
   *
   * @param value
   *   the date format pattern (e.g. `yyyy-MM-dd`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]] enriched with the `format`
   *   parameter.
   */
  def format(value: String): DateHistogramCompositeSource

  /**
   * Sets the `offset` parameter, which shifts the start of each bucket by the given duration (e.g. to start daily
   * buckets at 6 AM). The offset is sent in milliseconds, so any sub-millisecond part of the duration is dropped, and
   * it can be negative.
   *
   * @param value
   *   the duration by which to shift the buckets
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]] enriched with the `offset`
   *   parameter.
   */
  def offset(value: Duration): DateHistogramCompositeSource

  /**
   * Sets the `time_zone` parameter. Dates are stored in UTC, and the time zone is used to compute the bucket boundaries
   * and to format the keys.
   *
   * @param value
   *   the time zone, either a region (e.g. `ZoneId.of("Europe/Belgrade")`) or an offset (e.g. `ZoneOffset.ofHours(1)`)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.DateHistogramCompositeSource]] enriched with the `time_zone`
   *   parameter.
   */
  def timeZone(value: ZoneId): DateHistogramCompositeSource
}

private[elasticsearch] final case class DateHistogramSource(
  name: String,
  field: String,
  interval: DateHistogramInterval,
  format: Option[String],
  offset: Option[Duration],
  options: CompositeSourceOptions,
  timeZone: Option[ZoneId]
) extends DateHistogramCompositeSource { self =>

  def format(value: String): DateHistogramCompositeSource =
    self.copy(format = Some(value))

  def offset(value: Duration): DateHistogramCompositeSource =
    self.copy(offset = Some(value))

  def timeZone(value: ZoneId): DateHistogramCompositeSource =
    self.copy(timeZone = Some(value))

  protected def withOptions(options: CompositeSourceOptions): DateHistogramCompositeSource =
    self.copy(options = options)

  private[elasticsearch] def params: Obj =
    Params(
      Some("field"            -> field.toJson),
      Some(interval.paramName -> interval.value.toJson),
      format.map("format" -> _.toJson),
      offset.map(value => "offset" -> s"${value.toMillis}ms".toJson),
      timeZone.map("time_zone" -> _.getId.toJson)
    )

  private[elasticsearch] def sourceType: String = "date_histogram"
}

sealed trait GeotileGridCompositeSource extends HasCompositeSourceOptions[GeotileGridCompositeSource] {

  /**
   * Sets the `bounds` parameter, which limits the tiles to the ones that intersect the given bounding box.
   *
   * @param topLeft
   *   the top left corner of the bounding box
   * @param bottomRight
   *   the bottom right corner of the bounding box
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]] enriched with the `bounds` parameter.
   */
  def bounds(topLeft: GeoPoint, bottomRight: GeoPoint): GeotileGridCompositeSource

  /**
   * Sets the `precision` parameter, the zoom level of the tiles.
   *
   * @param value
   *   the zoom level, between `0` and `29` (`7` by default)
   * @return
   *   an instance of [[zio.elasticsearch.aggregation.GeotileGridCompositeSource]] enriched with the `precision`
   *   parameter.
   */
  def precision(value: Int): GeotileGridCompositeSource
}

private[elasticsearch] final case class GeotileGridSource(
  name: String,
  field: String,
  bounds: Option[(GeoPoint, GeoPoint)],
  options: CompositeSourceOptions,
  precision: Option[Int]
) extends GeotileGridCompositeSource { self =>

  def bounds(topLeft: GeoPoint, bottomRight: GeoPoint): GeotileGridCompositeSource =
    self.copy(bounds = Some((topLeft, bottomRight)))

  def precision(value: Int): GeotileGridCompositeSource =
    self.copy(precision = Some(value))

  protected def withOptions(options: CompositeSourceOptions): GeotileGridCompositeSource =
    self.copy(options = options)

  private[elasticsearch] def params: Obj = {
    def pointToJson(point: GeoPoint): Json =
      Obj("lat" -> point.lat.toJson, "lon" -> point.lon.toJson)

    Params(
      Some("field" -> field.toJson),
      bounds.map { case (topLeft, bottomRight) =>
        "bounds" -> Obj("top_left" -> pointToJson(topLeft), "bottom_right" -> pointToJson(bottomRight))
      },
      precision.map("precision" -> _.toJson)
    )
  }

  private[elasticsearch] def sourceType: String = "geotile_grid"
}

sealed trait HistogramCompositeSource extends HasCompositeSourceOptions[HistogramCompositeSource]

private[elasticsearch] final case class HistogramSource(
  name: String,
  field: String,
  interval: Double,
  options: CompositeSourceOptions
) extends HistogramCompositeSource { self =>

  protected def withOptions(options: CompositeSourceOptions): HistogramCompositeSource =
    self.copy(options = options)

  private[elasticsearch] def params: Obj =
    Obj("field" -> field.toJson, "interval" -> interval.toJson)

  private[elasticsearch] def sourceType: String = "histogram"
}

sealed trait TermsCompositeSource extends HasCompositeSourceOptions[TermsCompositeSource]

private[elasticsearch] final case class TermsSource(
  name: String,
  field: String,
  options: CompositeSourceOptions
) extends TermsCompositeSource { self =>

  protected def withOptions(options: CompositeSourceOptions): TermsCompositeSource =
    self.copy(options = options)

  private[elasticsearch] def params: Obj =
    Obj("field" -> field.toJson)

  private[elasticsearch] def sourceType: String = "terms"
}
