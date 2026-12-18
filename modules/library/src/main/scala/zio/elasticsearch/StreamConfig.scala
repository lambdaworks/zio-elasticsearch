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

final case class StreamConfig(
  searchAfter: Boolean,
  keepAlive: String,
  pageSize: Option[Int] = None,
  slices: Option[Int] = None
) { self =>

  def keepAliveFor(s: String): StreamConfig = self.copy(keepAlive = s)

  def withPageSize(n: Int): StreamConfig = self.copy(pageSize = Some(n))

  /**
   * Splits the stream into `n` slices that are read concurrently, each with its own scroll context or, when streaming
   * with `search_after`, its own pagination over a shared point in time. Items of different slices are interleaved. A
   * value of `1` or less streams without slicing, and so does a collapsed request.
   */
  def withSlices(n: Int): StreamConfig = self.copy(slices = Some(n))
}

object StreamConfig {
  lazy val Default: StreamConfig     = StreamConfig(searchAfter = false, keepAlive = DefaultKeepAlive)
  lazy val Scroll: StreamConfig      = StreamConfig(searchAfter = false, keepAlive = DefaultKeepAlive)
  lazy val SearchAfter: StreamConfig = StreamConfig(searchAfter = true, keepAlive = DefaultKeepAlive)

  private val DefaultKeepAlive = "1m"
}
