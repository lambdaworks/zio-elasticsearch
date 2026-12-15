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

import java.time.{Instant, LocalDate, LocalDateTime, OffsetDateTime, ZonedDateTime}

/**
 * Evidence that a value of type `A` is a date or a `Long` number of milliseconds since the epoch, which is required by
 * the bounds of a [[zio.elasticsearch.aggregation.DateRangeAggregation]]. Other numeric types are not accepted, because
 * e.g. a `Float` or an `Int` cannot hold current epoch milliseconds exactly.
 *
 * @tparam A
 *   the type of the value
 */
sealed trait DateOrEpochMillis[A]

object DateOrEpochMillis {

  private object Evidence extends DateOrEpochMillis[Any]

  private def evidence[A]: DateOrEpochMillis[A] = Evidence.asInstanceOf[DateOrEpochMillis[A]]

  implicit val epochMillis: DateOrEpochMillis[Long] = evidence[Long]

  implicit val instant: DateOrEpochMillis[Instant] = evidence[Instant]

  implicit val localDate: DateOrEpochMillis[LocalDate] = evidence[LocalDate]

  implicit val localDateTime: DateOrEpochMillis[LocalDateTime] = evidence[LocalDateTime]

  implicit val offsetDateTime: DateOrEpochMillis[OffsetDateTime] = evidence[OffsetDateTime]

  implicit val zonedDateTime: DateOrEpochMillis[ZonedDateTime] = evidence[ZonedDateTime]
}
