package zio.elasticsearch

import zio.elasticsearch.ElasticAggregation.avgAggregation
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.ElasticQuery._
import zio.elasticsearch.query.Match
import zio.json.ast.Json.{Num, Obj, Str}
import zio.test.Assertion.equalTo
import zio.test._

import java.time.{Instant, LocalDate, LocalDateTime, OffsetDateTime, ZoneId, ZoneOffset, ZonedDateTime}
import java.util.UUID

object ElasticPrimitiveSpec extends ZIOSpecDefault {
  override def spec: Spec[TestEnvironment, Any] =
    suite("ElasticPrimitive")(
      test("BigDecimal") {
        assert(matches(FieldName, BigDecimal(1)))(
          equalTo(Match[Any, BigDecimal](FieldName, BigDecimal(1)))
        )
      },
      test("BigInt") {
        val maxUnsignedLong = BigInt("18446744073709551615")

        assert(matches(FieldName, maxUnsignedLong))(equalTo(Match[Any, BigInt](FieldName, maxUnsignedLong))) &&
        assert(maxUnsignedLong.toJson)(equalTo(Num(BigDecimal(maxUnsignedLong)))) &&
        assert(range(FieldName).gte(BigInt(1)).lt(maxUnsignedLong).toJson(fieldPath = None))(
          equalTo(
            Obj(
              "range" -> Obj(FieldName -> Obj("gte" -> Num(1), "lt" -> Num(BigDecimal(maxUnsignedLong))))
            )
          )
        ) &&
        assert(avgAggregation("avg", FieldName).missing(BigInt(10)).toJson)(
          equalTo(Obj("avg" -> Obj("avg" -> Obj("field" -> Str(FieldName), "missing" -> Num(10)))))
        )
      },
      test("Byte") {
        assert(matches(FieldName, 1.toByte))(equalTo(Match[Any, Byte](FieldName, 1.toByte))) &&
        assert(1.toByte.toJson)(equalTo(Num(1)))
      },
      test("Boolean") {
        assert(matches(FieldName, true))(equalTo(Match[Any, Boolean](FieldName, true)))
      },
      test("Double") {
        assert(matches(FieldName, 1.00))(equalTo(Match[Any, Double](FieldName, 1.00)))
      },
      test("Int") {
        assert(matches(FieldName, 1))(equalTo(Match[Any, Int](FieldName, 1)))
      },
      test("Long") {
        assert(matches(FieldName, 1L))(equalTo(Match[Any, Long](FieldName, 1L)))
      },
      test("Short") {
        assert(matches(FieldName, 1.toShort))(equalTo(Match[Any, Short](FieldName, 1.toShort))) &&
        assert(1.toShort.toJson)(equalTo(Num(1))) &&
        assert(range(FieldName).gt(1.toShort).lte(5.toShort).toJson(fieldPath = None))(
          equalTo(Obj("range" -> Obj(FieldName -> Obj("gt" -> Num(1), "lte" -> Num(5)))))
        ) &&
        assert(avgAggregation("avg", FieldName).missing(10.toShort).toJson)(
          equalTo(Obj("avg" -> Obj("avg" -> Obj("field" -> Str(FieldName), "missing" -> Num(10)))))
        )
      },
      test("String") {
        assert(matches(FieldName, "string"))(equalTo(Match[Any, String](FieldName, "string")))
      },
      test("UUID") {
        val uuid = UUID.randomUUID()
        assert(matches(FieldName, uuid))(equalTo(Match[Any, UUID](FieldName, uuid)))
      },
      suite("encoding date and time values")(
        test("Instant") {
          assert(Instant.parse("2024-01-01T10:00:00Z").toJson)(equalTo(Str("2024-01-01T10:00:00Z")))
        },
        test("LocalDate") {
          assert(LocalDate.of(2024, 1, 1).toJson)(equalTo(Str("2024-01-01")))
        },
        test("LocalDateTime") {
          assert(LocalDateTime.of(2024, 1, 1, 10, 0).toJson)(equalTo(Str("2024-01-01T10:00:00")))
        },
        test("OffsetDateTime") {
          assert(OffsetDateTime.of(2024, 1, 1, 10, 0, 0, 0, ZoneOffset.ofHours(2)).toJson)(
            equalTo(Str("2024-01-01T10:00:00+02:00"))
          )
        },
        test("ZonedDateTime") {
          assert(ZonedDateTime.of(2024, 1, 1, 10, 0, 0, 0, ZoneId.of("Europe/Belgrade")).toJson)(
            equalTo(Str("2024-01-01T10:00:00+01:00"))
          )
        }
      )
    )

  private val FieldName = "fieldName"
}
