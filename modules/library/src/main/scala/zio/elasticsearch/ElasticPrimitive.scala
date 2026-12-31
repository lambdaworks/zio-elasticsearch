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

import zio.json.ast.Json
import zio.json.ast.Json.{Num, Str}

import java.time.format.DateTimeFormatter
import java.time.{Instant, LocalDate, LocalDateTime, OffsetDateTime, ZonedDateTime}
import java.util.UUID

object ElasticPrimitive {
  sealed trait ElasticPrimitive[A] {
    def toJson(value: A): Json
  }

  implicit object ElasticBigDecimal extends ElasticPrimitive[BigDecimal] {
    def toJson(value: BigDecimal): Json = Num(value)
  }

  /**
   * Elasticsearch numeric fields hold at most a `long` (or an `unsigned_long`, up to 2^64 - 1), so Elasticsearch
   * rejects a `BigInt` outside of that range.
   */
  implicit object ElasticBigInt extends ElasticPrimitive[BigInt] {
    def toJson(value: BigInt): Json = Num(value)
  }

  implicit object ElasticBool extends ElasticPrimitive[Boolean] {
    def toJson(value: Boolean): Json = Json.Bool(value)
  }

  implicit object ElasticByte extends ElasticPrimitive[Byte] {
    def toJson(value: Byte): Json = Num(value)
  }

  implicit object ElasticDouble extends ElasticPrimitive[Double] {
    def toJson(value: Double): Json =
      if (value.isNaN || value.isInfinite)
        throw new IllegalArgumentException(s"JSON cannot represent $value, a number has to be finite")
      else Num(value)
  }

  implicit object ElasticFloat extends ElasticPrimitive[Float] {
    def toJson(value: Float): Json =
      if (value.isNaN || value.isInfinite)
        throw new IllegalArgumentException(s"JSON cannot represent $value, a number has to be finite")
      else Num(value)
  }

  implicit object ElasticInstant extends ElasticPrimitive[Instant] {
    def toJson(value: Instant): Json = Str(DateTimeFormatter.ISO_INSTANT.format(value))
  }

  implicit object ElasticInt extends ElasticPrimitive[Int] {
    def toJson(value: Int): Json = Num(value)
  }

  implicit object ElasticLocalDate extends ElasticPrimitive[LocalDate] {
    def toJson(value: LocalDate): Json = Str(value.toString)
  }

  implicit object ElasticLocalDateTime extends ElasticPrimitive[LocalDateTime] {
    def toJson(value: LocalDateTime): Json = Str(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(value))
  }

  implicit object ElasticLong extends ElasticPrimitive[Long] {
    def toJson(value: Long): Json = Num(value)
  }

  implicit object ElasticOffsetDateTime extends ElasticPrimitive[OffsetDateTime] {
    def toJson(value: OffsetDateTime): Json = Str(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value))
  }

  implicit object ElasticShort extends ElasticPrimitive[Short] {
    def toJson(value: Short): Json = Num(value)
  }

  implicit object ElasticString extends ElasticPrimitive[String] {
    def toJson(value: String): Json = Str(value)
  }

  implicit object ElasticUUID extends ElasticPrimitive[UUID] {
    def toJson(value: UUID): Json = Str(value.toString)
  }

  implicit object ElasticZonedDateTime extends ElasticPrimitive[ZonedDateTime] {
    def toJson(value: ZonedDateTime): Json = Str(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value))
  }

  final implicit class ElasticPrimitiveOps[A](private val value: A) extends AnyVal {
    def toJson(implicit EP: ElasticPrimitive[A]): Json = EP.toJson(value)
  }
}
