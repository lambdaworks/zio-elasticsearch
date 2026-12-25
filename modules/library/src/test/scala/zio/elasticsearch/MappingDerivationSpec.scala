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

import zio.Chunk
import zio.elasticsearch.ElasticMapping._
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.domain._
import zio.elasticsearch.mappings.{DynamicMapping, Mapping, Property}
import zio.elasticsearch.utils._
import zio.json.ast.Json
import zio.schema.annotation.{fieldName, transientField}
import zio.schema.{DeriveSchema, Schema}
import zio.test.Assertion._
import zio.test._

import java.time._
import java.util.UUID

object MappingDerivationSpec extends ZIOSpecDefault {

  sealed trait Color
  object Color {
    case object Red  extends Color
    case object Blue extends Color

    implicit val schema: Schema[Color] = DeriveSchema.gen[Color]
  }

  sealed trait Shape
  object Shape {
    final case class Circle(radius: Double) extends Shape
    final case class Square(side: Double)   extends Shape

    implicit val schema: Schema[Shape] = DeriveSchema.gen[Shape]
  }

  final case class Email(value: String)
  object Email {
    implicit val schema: Schema[Email] = Schema[String].transform(Email(_), _.value)
  }

  final case class Numbers(
    byte: Byte,
    short: Short,
    int: Int,
    long: Long,
    float: Float,
    double: Double,
    bigInt: BigInt,
    bigDecimal: BigDecimal
  )
  object Numbers {
    implicit val schema: Schema[Numbers] = DeriveSchema.gen[Numbers]
  }

  final case class Times(
    instant: Instant,
    localDate: LocalDate,
    localDateTime: LocalDateTime,
    offsetDateTime: OffsetDateTime,
    localTime: LocalTime,
    duration: Duration
  )
  object Times {
    implicit val schema: Schema[Times] = DeriveSchema.gen[Times]
  }

  final case class Others(
    flag: Boolean,
    uuid: UUID,
    color: Color,
    email: Email,
    location: GeoPoint,
    optional: Option[Int],
    chunk: Chunk[Long],
    bytes: Chunk[Byte],
    set: Set[UUID],
    locations: List[GeoPoint],
    matrix: Option[List[List[Int]]]
  )
  object Others {
    implicit val schema: Schema[Others] = DeriveSchema.gen[Others]
  }

  final case class Annotated(@fieldName("user_id") id: Int, @transientField secret: String = "")
  object Annotated {
    implicit val schema: Schema.CaseClass2[Int, String, Annotated] = DeriveSchema.gen[Annotated]

    val (id, secret) = schema.makeAccessors(FieldAccessorBuilder)
  }

  final case class Unsupported(
    ok: Int,
    map: Map[String, Int],
    either: Either[String, Int],
    tuple: (String, Int),
    shape: Shape,
    zoned: ZonedDateTime
  )
  object Unsupported {
    implicit val schema: Schema[Unsupported] = DeriveSchema.gen[Unsupported]
  }

  final case class Comment(text: String, replies: List[Comment])
  object Comment {
    implicit lazy val schema: Schema[Comment] = DeriveSchema.gen[Comment]
  }

  final case class Tree[A](value: A, left: Option[Tree[A]], right: Option[Tree[A]])
  object Tree {
    implicit def schema[A: Schema]: Schema[Tree[A]] = DeriveSchema.gen[Tree[A]]
  }

  final case class Endless(items: List[Endless])
  object Endless {
    implicit lazy val schema: Schema[Endless] =
      Schema.list(Schema.defer(schema)).transform(Endless(_), _.items)
  }

  final case class WithEndless(endless: Endless)
  object WithEndless {
    implicit val schema: Schema[WithEndless] = DeriveSchema.gen[WithEndless]
  }

  final case class Host(ip: String)
  object Host {
    implicit val schema: Schema[Host] = DeriveSchema.gen[Host]
  }

  final case class Dotted(host: Host, @fieldName("host.name") hostName: String)
  object Dotted {
    implicit val schema: Schema[Dotted] = DeriveSchema.gen[Dotted]
  }

  final case class Box[A](value: A)

  final case class Boxes(box: Box[Box[Int]])
  object Boxes {
    implicit val inner: Schema[Box[Int]]      = DeriveSchema.gen[Box[Int]]
    implicit val outer: Schema[Box[Box[Int]]] = DeriveSchema.gen[Box[Box[Int]]]
    implicit val schema: Schema[Boxes]        = DeriveSchema.gen[Boxes]
  }

  private val string = """{ "type": "text", "fields": { "keyword": { "type": "keyword", "ignore_above": 256 } } }"""

  private def derive[A: Schema](overrides: Property*): Either[String, Json] =
    Mapping.fromSchema[A](overrides: _*).map(_.toJson).left.map(_.message)

  private def properties(json: String): Assertion[Either[String, Json]] =
    isRight(equalTo(s"""{ "properties": $json }""".toJson))

  def spec: Spec[TestEnvironment, Any] =
    suite("Mapping.fromSchema")(
      suite("deriving types")(
        test("numbers") {
          assert(derive[Numbers]())(properties("""{
            "byte": { "type": "byte" },
            "short": { "type": "short" },
            "int": { "type": "integer" },
            "long": { "type": "long" },
            "float": { "type": "float" },
            "double": { "type": "double" },
            "bigInt": { "type": "long" },
            "bigDecimal": { "type": "double" }
          }"""))
        },
        test("date and time types") {
          assert(derive[Times]())(properties("""{
            "instant": { "type": "date" },
            "localDate": { "type": "date" },
            "localDateTime": { "type": "date" },
            "offsetDateTime": { "type": "date" },
            "localTime": { "type": "keyword" },
            "duration": { "type": "keyword" }
          }"""))
        },
        test("other primitives, enumerations, newtypes, geo points, optional values and collections") {
          assert(derive[Others]())(properties(s"""{
            "flag": { "type": "boolean" },
            "uuid": { "type": "keyword" },
            "color": { "type": "keyword" },
            "email": $string,
            "location": { "type": "geo_point" },
            "optional": { "type": "integer" },
            "chunk": { "type": "long" },
            "bytes": { "type": "byte" },
            "set": { "type": "keyword" },
            "locations": { "type": "geo_point" },
            "matrix": { "type": "integer" }
          }"""))
        },
        test("records as objects") {
          assert(derive[TestSubDocument]())(properties(s"""{
            "stringField": $string,
            "nestedField": {
              "type": "object",
              "properties": { "stringField": $string, "longField": { "type": "long" } }
            },
            "intField": { "type": "integer" },
            "intFieldList": { "type": "integer" }
          }"""))
        },
        test("a generic type nested in itself is not recursive") {
          assert(derive[Boxes]())(properties("""{
            "box": {
              "type": "object",
              "properties": { "value": { "type": "object", "properties": { "value": { "type": "integer" } } } }
            }
          }"""))
        },
        test("annotated fields") {
          assert(derive[Annotated]())(properties("""{ "user_id": { "type": "integer" } }""")) &&
          assert(derive[Annotated](longProperty(Annotated.id)))(properties("""{ "user_id": { "type": "long" } }"""))
        }
      ),
      suite("overriding")(
        test("fields by their paths") {
          assert(
            derive[TestSubDocument](
              keywordProperty(TestSubDocument.stringField),
              textProperty(TestSubDocument.nestedField / TestNestedField.stringField).analyzer("english"),
              keywordProperty("intFieldList"),
              longProperty(TestSubDocument.intField),
              shortProperty(TestSubDocument.intField)
            )
          )(properties("""{
            "stringField": { "type": "keyword" },
            "nestedField": {
              "type": "object",
              "properties": {
                "stringField": { "type": "text", "analyzer": "english" },
                "longField": { "type": "long" }
              }
            },
            "intField": { "type": "short" },
            "intFieldList": { "type": "keyword" }
          }"""))
        },
        test("object and nested properties keep the derived properties") {
          assert(
            derive[PartialTestDocument](
              nestedProperty(
                PartialTestDocument.subDocumentList,
                keywordProperty(PartialTestSubDocument.stringField)
              ).dynamic(DynamicMapping.Strict),
              longProperty("subDocumentList.intFieldList")
            )
          )(properties(s"""{
            "stringField": $string,
            "subDocumentList": {
              "type": "nested",
              "dynamic": "strict",
              "properties": { "stringField": { "type": "keyword" }, "intFieldList": { "type": "long" } }
            },
            "intField": { "type": "integer" }
          }"""))
        },
        test("types without a default mapping") {
          assert(
            derive[Unsupported](
              objectProperty("map").dynamic(DynamicMapping.True),
              objectProperty("either", integerProperty("Right")),
              keywordProperty("tuple"),
              objectProperty("shape"),
              keywordProperty("zoned")
            )
          )(properties("""{
            "ok": { "type": "integer" },
            "map": { "type": "object", "dynamic": "true", "properties": {} },
            "either": { "type": "object", "properties": { "Right": { "type": "integer" } } },
            "tuple": { "type": "keyword" },
            "shape": { "type": "object", "properties": {} },
            "zoned": { "type": "keyword" }
          }"""))
        },
        test("the last override wins regardless of how it is given") {
          def code(overrides: Property*): Either[String, Json] =
            derive[TestSubDocument](overrides: _*).map { json =>
              List("properties", "nestedField", "properties", "longField", "type")
                .foldLeft(Option(json))((acc, key) => acc.flatMap(_.asObject).flatMap(_.get(key)))
                .getOrElse(Json.Null)
            }

          val byPath   = keywordProperty("nestedField.longField")
          val inObject = objectProperty("nestedField", shortProperty("longField"))

          assert(code(byPath, inObject))(isRight(equalTo(Json.Str("short")))) &&
          assert(code(inObject, byPath))(isRight(equalTo(Json.Str("keyword"))))
        },
        test("fields with dots in their names") {
          assert(derive[Dotted](keywordProperty("host.name"), keywordProperty("host.ip")))(properties("""{
            "host": { "type": "object", "properties": { "ip": { "type": "keyword" } } },
            "host.name": { "type": "keyword" }
          }"""))
        },
        test("recursive types whose schema is created at every level") {
          assert(
            derive[Tree[Int]](nestedProperty("left", integerProperty("value")), objectProperty("right"))
          )(properties("""{
            "value": { "type": "integer" },
            "left": { "type": "nested", "properties": { "value": { "type": "integer" } } },
            "right": { "type": "object", "properties": {} }
          }"""))
        },
        test("types that are collections of themselves") {
          assert(derive[WithEndless](keywordProperty("endless")))(
            properties("""{ "endless": { "type": "keyword" } }""")
          )
        },
        test("recursive types use only the given properties") {
          assert(derive[Comment](nestedProperty("replies", keywordProperty("text"))))(properties(s"""{
            "text": $string,
            "replies": { "type": "nested", "properties": { "text": { "type": "keyword" } } }
          }"""))
        }
      ),
      suite("failing")(
        test("reports all types without a default mapping") {
          val message = derive[Unsupported]().left.toOption.getOrElse("")

          assert(message)(not(containsString("`ok`"))) &&
          assert(List("map", "either", "tuple", "shape", "zoned").filterNot(f => message.contains(s"`$f`")))(
            isEmpty
          )
        },
        test("reports recursive types") {
          assert(derive[Comment]())(isLeft(containsString("`replies` has a recursive"))) &&
          assert(derive[Tree[Int]]())(
            isLeft(containsString("`left` has a recursive") && containsString("`right` has a recursive"))
          ) &&
          assert(derive[WithEndless]())(isLeft(containsString("`endless`")))
        },
        test("reports overrides that do not match a field") {
          assert(
            derive[TestSubDocument](
              keywordProperty("missing"),
              keywordProperty("nestedField.missing"),
              keywordProperty(TestSubDocument.stringField.keyword)
            )
          )(
            isLeft(
              containsString("`missing`") && containsString("`nestedField.missing`") &&
                containsString("`stringField.keyword`")
            )
          ) &&
          assert(derive[Comment](nestedProperty("replies", keywordProperty("txt"))))(
            isLeft(containsString("`replies.txt`"))
          ) &&
          assert(derive[Annotated](keywordProperty(Annotated.secret)))(isLeft(containsString("`secret`")))
        },
        test("reports properties inside of primitives and simple enumerations") {
          assert(
            derive[Others](
              objectProperty("optional", keywordProperty("first")),
              nestedProperty("chunk", keywordProperty("second")),
              objectProperty("color", keywordProperty("third")),
              objectProperty("email"),
              keywordProperty("email.fourth")
            )
          )(
            isLeft(
              containsString("`optional.first`") && containsString("`chunk.second`") &&
                containsString("`color.third`") && containsString("`email.fourth`")
            )
          )
        },
        test("reports document types that are not records") {
          assert(derive[String]())(isLeft(containsString("must be a case class"))) &&
          assert(derive[Shape]())(isLeft(containsString("must be a case class")))
        }
      )
    )
}
