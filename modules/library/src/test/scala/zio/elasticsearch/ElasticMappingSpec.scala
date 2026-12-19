package zio.elasticsearch

import zio.elasticsearch.ElasticMapping._
import zio.elasticsearch.domain._
import zio.elasticsearch.mappings.{DynamicMapping, Property}
import zio.elasticsearch.utils._
import zio.test.Assertion.equalTo
import zio.test._

object ElasticMappingSpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticMapping")(
      suite("constructing")(
        test("property names from fields and strings") {
          assert(keywordProperty(TestDocument.stringField).name)(equalTo("stringField")) &&
          assert(keywordProperty("name").name)(equalTo("name")) &&
          assert(keywordProperty(TestSubDocument.nestedField / TestNestedField.stringField).name)(
            equalTo("nestedField.stringField")
          ) &&
          assert(nestedProperty(TestDocument.subDocumentList).name)(equalTo("subDocumentList")) &&
          assert(objectProperty(TestSubDocument.nestedField).name)(equalTo("nestedField"))
        }
      ),
      suite("encoding as JSON")(
        test("property types") {
          def json(property: Property): String = property.toJson.toString

          assert(json(booleanProperty("p")))(equalTo("""{"type":"boolean"}""")) &&
          assert(json(booleanProperty(TestDocument.booleanField)))(equalTo("""{"type":"boolean"}""")) &&
          assert(json(byteProperty("p")))(equalTo("""{"type":"byte"}""")) &&
          assert(json(shortProperty("p")))(equalTo("""{"type":"short"}""")) &&
          assert(json(integerProperty("p")))(equalTo("""{"type":"integer"}""")) &&
          assert(json(integerProperty(TestDocument.intField)))(equalTo("""{"type":"integer"}""")) &&
          assert(json(longProperty("p")))(equalTo("""{"type":"long"}""")) &&
          assert(json(floatProperty("p")))(equalTo("""{"type":"float"}""")) &&
          assert(json(doubleProperty("p")))(equalTo("""{"type":"double"}""")) &&
          assert(json(doubleProperty(TestDocument.doubleField)))(equalTo("""{"type":"double"}""")) &&
          assert(json(dateProperty("p")))(equalTo("""{"type":"date"}""")) &&
          assert(json(dateProperty(TestDocument.dateField)))(equalTo("""{"type":"date"}""")) &&
          assert(json(keywordProperty("p")))(equalTo("""{"type":"keyword"}""")) &&
          assert(json(textProperty("p")))(equalTo("""{"type":"text"}""")) &&
          assert(json(textProperty(TestDocument.stringField)))(equalTo("""{"type":"text"}""")) &&
          assert(json(geoPointProperty("p")))(equalTo("""{"type":"geo_point"}""")) &&
          assert(json(geoPointProperty(TestDocument.geoPointField)))(equalTo("""{"type":"geo_point"}""")) &&
          assert(json(geoShapeProperty("p")))(equalTo("""{"type":"geo_shape"}""")) &&
          assert(json(denseVectorProperty("p", dims = 3)))(equalTo("""{"type":"dense_vector","dims":3}""")) &&
          assert(json(denseVectorProperty(TestDocument.vectorField, dims = 5)))(
            equalTo("""{"type":"dense_vector","dims":5}""")
          ) &&
          assert(json(objectProperty("p")))(equalTo("""{"type":"object","properties":{}}""")) &&
          assert(json(nestedProperty("p")))(equalTo("""{"type":"nested","properties":{}}"""))
        },
        test("property options") {
          def json(property: Property): String = property.toJson.toString

          assert(json(booleanProperty("p").docValues(false).index(false).store(true)))(
            equalTo("""{"type":"boolean","doc_values":false,"index":false,"store":true}""")
          ) &&
          assert(json(longProperty("p").index(false).store(true).docValues(true)))(
            equalTo("""{"type":"long","index":false,"store":true,"doc_values":true}""")
          ) &&
          assert(json(dateProperty("p").format("yyyy-MM-dd").index(true)))(
            equalTo("""{"type":"date","format":"yyyy-MM-dd","index":true}""")
          ) &&
          assert(json(keywordProperty("p").ignoreAbove(256).normalizer("lowercase").docValues(false)))(
            equalTo("""{"type":"keyword","ignore_above":256,"normalizer":"lowercase","doc_values":false}""")
          ) &&
          assert(json(textProperty("p").analyzer("english").searchAnalyzer("standard").store(true)))(
            equalTo("""{"type":"text","analyzer":"english","search_analyzer":"standard","store":true}""")
          ) &&
          assert(json(geoPointProperty("p").docValues(false).index(false).store(true)))(
            equalTo("""{"type":"geo_point","doc_values":false,"index":false,"store":true}""")
          ) &&
          assert(json(keywordProperty("p").index(true).index(false)))(
            equalTo("""{"type":"keyword","index":false}""")
          )
        },
        test("multi-fields") {
          val text =
            textProperty(TestDocument.stringField)
              .analyzer("english")
              .fields(keywordProperty("raw").ignoreAbove(256))
              .fields(textProperty("standard").analyzer("standard"))
          val keyword = keywordProperty("p").fields(textProperty("text"), keywordProperty("lower").normalizer("lc"))

          val expectedText =
            """
              |{
              |  "type": "text",
              |  "analyzer": "english",
              |  "fields": {
              |    "raw": { "type": "keyword", "ignore_above": 256 },
              |    "standard": { "type": "text", "analyzer": "standard" }
              |  }
              |}
              |""".stripMargin

          val expectedKeyword =
            """
              |{
              |  "type": "keyword",
              |  "fields": {
              |    "text": { "type": "text" },
              |    "lower": { "type": "keyword", "normalizer": "lc" }
              |  }
              |}
              |""".stripMargin

          assert(text.toJson)(equalTo(expectedText.toJson)) &&
          assert(keyword.toJson)(equalTo(expectedKeyword.toJson))
        },
        test("options after multi-fields") {
          def json(property: Property): String = property.toJson.toString

          assert(json(keywordProperty("p").fields(keywordProperty("lower")).ignoreAbove(256).normalizer("lc")))(
            equalTo(
              """{"type":"keyword","ignore_above":256,"normalizer":"lc","fields":{"lower":{"type":"keyword"}}}"""
            )
          ) &&
          assert(json(textProperty("p").fields(keywordProperty("raw")).analyzer("english").store(true)))(
            equalTo("""{"type":"text","analyzer":"english","store":true,"fields":{"raw":{"type":"keyword"}}}""")
          )
        },
        test("object and nested properties use the names of their own properties") {
          val nested =
            nestedProperty(
              TestDocument.subDocumentList,
              longProperty(TestSubDocument.intField),
              objectProperty(TestSubDocument.nestedField, keywordProperty(TestNestedField.stringField))
                .dynamic(DynamicMapping.Strict)
            ).dynamic(DynamicMapping.False)

          val expected =
            """
              |{
              |  "type": "nested",
              |  "dynamic": "false",
              |  "properties": {
              |    "intField": { "type": "long" },
              |    "nestedField": {
              |      "type": "object",
              |      "dynamic": "strict",
              |      "properties": {
              |        "stringField": { "type": "keyword" }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(nested.toJson)(equalTo(expected.toJson))
        },
        test("mapping") {
          val empty = mapping()
          val full  =
            mapping(
              keywordProperty(TestDocument.stringField).ignoreAbove(256),
              dateProperty(TestDocument.dateField).format("yyyy-MM-dd"),
              nestedProperty(TestDocument.subDocumentList, integerProperty(TestSubDocument.intField))
            ).dynamic(DynamicMapping.Strict)

          val expected =
            """
              |{
              |  "dynamic": "strict",
              |  "properties": {
              |    "stringField": { "type": "keyword", "ignore_above": 256 },
              |    "dateField": { "type": "date", "format": "yyyy-MM-dd" },
              |    "subDocumentList": {
              |      "type": "nested",
              |      "properties": {
              |        "intField": { "type": "integer" }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(empty.toJson.toString)(equalTo("""{"properties":{}}""")) &&
          assert(full.toJson)(equalTo(expected.toJson))
        },
        test("the last property with the same name wins") {
          val withDuplicates =
            mapping(
              keywordProperty("name"),
              longProperty("count"),
              textProperty("name").fields(keywordProperty("raw")).fields(keywordProperty("raw").ignoreAbove(10))
            )

          assert(withDuplicates.toJson.toString)(
            equalTo(
              """{"properties":{"name":{"type":"text","fields":{"raw":{"type":"keyword","ignore_above":10}}},"count":{"type":"long"}}}"""
            )
          )
        },
        test("multi-fields cannot have multi-fields") {
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{keywordProperty, textProperty}

              textProperty("title").fields(keywordProperty("raw").ignoreAbove(256), textProperty("english"))
            """
          })(Assertion.isRight) &&
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{keywordProperty, textProperty}

              textProperty("title").fields(keywordProperty("raw").fields(keywordProperty("extra")))
            """
          })(Assertion.isLeft) &&
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.keywordProperty

              keywordProperty("tag").fields(keywordProperty("raw").fields(keywordProperty("extra")).ignoreAbove(10))
            """
          })(Assertion.isLeft) &&
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{keywordProperty, textProperty}

              keywordProperty("tag").fields(textProperty("text").fields(keywordProperty("raw")).analyzer("english"))
            """
          })(Assertion.isLeft)
        },
        test("dense_vector and geo_shape properties cannot be multi-fields") {
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{booleanProperty, geoPointProperty, textProperty}

              textProperty("title").fields(geoPointProperty("point"), booleanProperty("flag"))
            """
          })(Assertion.isRight) &&
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{denseVectorProperty, textProperty}

              textProperty("title").fields(denseVectorProperty("vector", 3))
            """
          })(Assertion.isLeft) &&
          assertZIO(typeCheck {
            """
              import zio.elasticsearch.ElasticMapping.{geoShapeProperty, keywordProperty}

              keywordProperty("tag").fields(geoShapeProperty("shape"))
            """
          })(Assertion.isLeft)
        },
        test("dynamic mapping values") {
          def json(value: DynamicMapping): String = mapping().dynamic(value).toJson.toString

          assert(json(DynamicMapping.True))(equalTo("""{"dynamic":"true","properties":{}}""")) &&
          assert(json(DynamicMapping.False))(equalTo("""{"dynamic":"false","properties":{}}""")) &&
          assert(json(DynamicMapping.Strict))(equalTo("""{"dynamic":"strict","properties":{}}""")) &&
          assert(json(DynamicMapping.Runtime))(equalTo("""{"dynamic":"runtime","properties":{}}"""))
        }
      )
    )
}
