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

import zio.Duration

/**
 * The configuration of a stream of search results.
 *
 * @param searchAfter
 *   whether the stream uses `search_after` with a point in time, instead of the Scroll API
 * @param keepAlive
 *   how long Elasticsearch keeps the scroll context or the point in time between two pages, as an Elasticsearch time
 *   value (e.g. `1m`)
 * @param pageSize
 *   the number of documents fetched with each page, or `None` for the default of Elasticsearch
 * @param slices
 *   the number of slices that are read concurrently, or `None` to stream without slicing
 */
final case class StreamConfig(
  searchAfter: Boolean,
  keepAlive: String,
  pageSize: Option[Int] = None,
  slices: Option[Int] = None
) { self =>

  /**
   * Sets how long Elasticsearch keeps the scroll context or the point in time between two pages.
   *
   * The duration must be positive and finite, otherwise an `IllegalArgumentException` is thrown.
   */
  def keepAliveFor(value: Duration): StreamConfig = {
    require(
      !value.isNegative && !value.isZero && value.compareTo(Duration.Infinity) < 0,
      s"The keep alive must be positive and finite, but was $value."
    )
    keepAliveFor(TimeValue(value))
  }

  /**
   * Sets how long Elasticsearch keeps the scroll context or the point in time between two pages, as an Elasticsearch
   * time value (e.g. `1m`).
   */
  def keepAliveFor(value: String): StreamConfig = self.copy(keepAlive = value)

  /**
   * Sets the number of documents fetched with each page.
   */
  def withPageSize(value: Int): StreamConfig = self.copy(pageSize = Some(value))

  /**
   * Splits the stream into `value` slices that are read concurrently, each with its own scroll context or, when
   * streaming with `search_after`, its own pagination over a shared point in time. Items of different slices are
   * interleaved. A value of `1` or less streams without slicing, and so does a collapsed request.
   */
  def withSlices(value: Int): StreamConfig = self.copy(slices = Some(value))
}

object StreamConfig {

  /**
   * The configuration used when none is given, same as [[Scroll]].
   */
  lazy val Default: StreamConfig = Scroll

  /**
   * Streams with the Scroll API.
   */
  lazy val Scroll: StreamConfig = StreamConfig(searchAfter = false, keepAlive = DefaultKeepAlive)

  /**
   * Streams with `search_after` and a point in time.
   */
  lazy val SearchAfter: StreamConfig = StreamConfig(searchAfter = true, keepAlive = DefaultKeepAlive)

  private val DefaultKeepAlive = "1m"
}
