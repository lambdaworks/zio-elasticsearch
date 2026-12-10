package zio.elasticsearch

import zio.Chunk
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.domain.TestDocument
import zio.elasticsearch.query.InnerHits
import zio.elasticsearch.request.Collapse
import zio.elasticsearch.utils.RichString
import zio.test.Assertion.equalTo
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assert}

object ElasticCollapseSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticCollapse")(
      suite("constructing")(
        test("collapse") {
          val collapseWithString    = collapse("stringField.keyword")
          val collapseWithTypeSafe  = collapse(TestDocument.stringField.keyword)
          val collapseWithInnerHits =
            collapse("stringField.keyword").innerHits(InnerHits().name("first")).innerHits(InnerHits().name("second"))
          val collapseWithMultipleInnerHits =
            collapse("stringField.keyword").innerHits(InnerHits().name("first"), InnerHits().name("second"))
          val collapseWithMaxConcurrentGroupSearches = collapse("stringField.keyword").maxConcurrentGroupSearches(4)
          val collapseWithAllParams                  =
            collapse(TestDocument.intField).innerHits(InnerHits().name("first")).maxConcurrentGroupSearches(4)

          assert(collapseWithString)(
            equalTo(
              Collapse(
                field = "stringField.keyword",
                innerHitsField = Chunk.empty,
                maxConcurrentGroupSearchesField = None
              )
            )
          ) && assert(collapseWithTypeSafe)(equalTo(collapseWithString)) &&
          assert(collapseWithInnerHits)(
            equalTo(
              Collapse(
                field = "stringField.keyword",
                innerHitsField = Chunk(InnerHits().name("first"), InnerHits().name("second")),
                maxConcurrentGroupSearchesField = None
              )
            )
          ) && assert(collapseWithMultipleInnerHits)(equalTo(collapseWithInnerHits)) &&
          assert(collapseWithMaxConcurrentGroupSearches)(
            equalTo(
              Collapse(
                field = "stringField.keyword",
                innerHitsField = Chunk.empty,
                maxConcurrentGroupSearchesField = Some(4)
              )
            )
          ) && assert(collapseWithAllParams)(
            equalTo(
              Collapse(
                field = "intField",
                innerHitsField = Chunk(InnerHits().name("first")),
                maxConcurrentGroupSearchesField = Some(4)
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        test("collapse") {
          val collapseJson              = collapse(TestDocument.stringField.keyword).toJson
          val collapseWithInnerHitsJson =
            collapse("stringField.keyword")
              .innerHits(InnerHits().name("top").size(2).from(1).includes("intField"))
              .toJson
          val collapseWithMultipleInnerHitsJson =
            collapse("stringField.keyword")
              .innerHits(InnerHits().name("first").size(1), InnerHits().name("second").size(3))
              .toJson
          val collapseWithAllParamsJson =
            collapse(TestDocument.intField).innerHits(InnerHits().name("top")).maxConcurrentGroupSearches(4).toJson

          val expected =
            """
              |{
              |  "field": "stringField.keyword"
              |}
              |""".stripMargin

          val expectedWithInnerHits =
            """
              |{
              |  "field": "stringField.keyword",
              |  "inner_hits": {
              |    "from": 1,
              |    "size": 2,
              |    "name": "top",
              |    "_source": {
              |      "includes": ["intField"]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMultipleInnerHits =
            """
              |{
              |  "field": "stringField.keyword",
              |  "inner_hits": [
              |    {
              |      "size": 1,
              |      "name": "first"
              |    },
              |    {
              |      "size": 3,
              |      "name": "second"
              |    }
              |  ]
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "field": "intField",
              |  "inner_hits": {
              |    "name": "top"
              |  },
              |  "max_concurrent_group_searches": 4
              |}
              |""".stripMargin

          assert(collapseJson)(equalTo(expected.toJson)) &&
          assert(collapseWithInnerHitsJson)(equalTo(expectedWithInnerHits.toJson)) &&
          assert(collapseWithMultipleInnerHitsJson)(equalTo(expectedWithMultipleInnerHits.toJson)) &&
          assert(collapseWithAllParamsJson)(equalTo(expectedWithAllParams.toJson))
        }
      )
    )
}
