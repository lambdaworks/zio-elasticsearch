package zio.elasticsearch

import zio.elasticsearch.script._
import zio.elasticsearch.utils.RichString
import zio.json.ast.Json
import zio.test.Assertion.equalTo
import zio.test._

import scala.annotation.nowarn

object ScriptSpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("Script")(
      suite("constructing")(
        test("script") {
          val source           = "doc['day_of_week'].value"
          val sourceWithParams = "doc['day_of_week'].value * params['factor']"
          val params           = "factor" -> 2
          val lang             = Painless

          val script                  = Script(source)
          val scriptWithParams        = Script(sourceWithParams).params(params)
          val scriptWithLang          = Script(sourceWithParams).lang(lang)
          val scriptWithLangAndParams =
            Script(sourceWithParams).params(params).lang(lang)

          assert(script)(equalTo(Script(source, Map.empty, None))) && assert(
            scriptWithParams
          )(
            equalTo(
              Script(source = sourceWithParams, params = Map(params), lang = None)
            )
          ) && assert(scriptWithLang)(
            equalTo(
              Script(source = sourceWithParams, params = Map.empty, lang = Some(lang))
            )
          ) && assert(scriptWithLangAndParams)(
            equalTo(
              Script(
                source = sourceWithParams,
                params = Map(params),
                lang = Some(lang)
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        test("script") {
          val source           = "doc['day_of_week'].value"
          val sourceWithParams = "doc['day_of_week'].value * params['factor']"
          val params           = "factor" -> 2
          val lang             = Painless

          val script                  = Script(source)
          val scriptWithParams        = Script(sourceWithParams).params(params)
          val scriptWithLang          = Script(source).lang(lang)
          val scriptWithLangAndParams =
            Script(sourceWithParams).params(params).lang(lang)

          val expected =
            """
              |{
              |  "source": "doc['day_of_week'].value"
              |}
              |""".stripMargin

          val expectedWithParams =
            """
              |{
              |  "source": "doc['day_of_week'].value * params['factor']",
              |  "params": {
              |    "factor": 2
              |  }
              |}
              |""".stripMargin

          val expectedWithLang =
            """
              |{
              |  "lang": "painless",
              |  "source": "doc['day_of_week'].value"
              |}
              |""".stripMargin

          val expectedWithLangAndParams =
            """
              |{
              |  "lang": "painless",
              |  "source": "doc['day_of_week'].value * params['factor']",
              |  "params": {
              |    "factor": 2
              |  }
              |}
              |""".stripMargin

          assert(script.toJson)(equalTo(expected.toJson)) && assert(scriptWithParams.toJson)(
            equalTo(expectedWithParams.toJson)
          ) && assert(scriptWithLang.toJson)(equalTo(expectedWithLang.toJson)) && assert(
            scriptWithLangAndParams.toJson
          )(equalTo(expectedWithLangAndParams.toJson))
        },
        test("numeric params") {
          val script =
            Script("params['a']").params(
              "byte"   -> 1.toByte,
              "short"  -> 2.toShort,
              "float"  -> 3.5f,
              "bigInt" -> BigInt("18446744073709551615")
            )

          val expected =
            """
              |{
              |  "source": "params['a']",
              |  "params": {
              |    "byte": 1,
              |    "short": 2,
              |    "float": 3.5,
              |    "bigInt": 18446744073709551615
              |  }
              |}
              |""".stripMargin

          assert(script.toJson)(equalTo(expected.toJson))
        },
        test("params of other types") {
          val script =
            Script("params['a']").params(
              "array"      -> Array(1, 2),
              "boolean"    -> true,
              "collection" -> List(1, 2),
              "json"       -> Json.Obj("key" -> Json.Num(1)),
              "map"        -> Map("key" -> Some(false)),
              "none"       -> None,
              "string"     -> "value"
            )

          val expected =
            """
              |{
              |  "source": "params['a']",
              |  "params": {
              |    "array": [1, 2],
              |    "boolean": true,
              |    "collection": [1, 2],
              |    "json": { "key": 1 },
              |    "map": { "key": false },
              |    "none": null,
              |    "string": "value"
              |  }
              |}
              |""".stripMargin

          assert(script.toJson)(equalTo(expected.toJson))
        },
        test("lang values") {
          val langs = List[(ScriptLang, String)](
            Expression -> "expression",
            JavaLang   -> "java",
            Mustache   -> "mustache",
            Painless   -> "painless"
          )

          assert(langs.map { case (lang, _) => Script("source").lang(lang).toJson })(
            equalTo(langs.map { case (_, value) =>
              Json.Obj("lang" -> Json.Str(value), "source" -> Json.Str("source"))
            })
          )
        }
      )
    )

  // `Java` is deprecated, but it is still encoded until it is removed.
  @nowarn("cat=deprecation")
  private val JavaLang: ScriptLang = Java
}
