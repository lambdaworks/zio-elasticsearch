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

import zio.{Chunk, Duration}

private[elasticsearch] object TimeValue {

  private final val Units: Chunk[(Long, String)] =
    Chunk(
      86400000000000L -> "d",
      3600000000000L  -> "h",
      60000000000L    -> "m",
      1000000000L     -> "s",
      1000000L        -> "ms",
      1000L           -> "micros"
    )

  /**
   * Encodes a finite, non-negative duration as an Elasticsearch time value, in the largest unit that represents it
   * exactly (e.g. `90s`). Callers handle [[zio.Duration.Infinity]] and negative durations, whose meaning depends on the
   * setting.
   */
  def apply(value: Duration): String = {
    val nanos = value.toNanos

    if (nanos == 0) "0s"
    else
      Units.collectFirst { case (unit, suffix) if nanos % unit == 0 => s"${nanos / unit}$suffix" }
        .getOrElse(s"${nanos}nanos")
  }
}
