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
import zio.elasticsearch.domain.TestSubDocument
import zio.elasticsearch.executor.response.SearchWithAggregationsResponse
import zio.elasticsearch.result._
import zio.json.DecoderOps
import zio.json.ast.Json.{Num, Obj, Str}
import zio.test.Assertion._
import zio.test._

object SuggestionSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("Suggestion")(
      test("decodes the suggestions of every suggester type by suggester name") {
        val response =
          searchResponse(
            """
              |{
              |  "term#spelling": [
              |    {
              |      "text": "tset",
              |      "offset": 0,
              |      "length": 4,
              |      "options": [
              |        { "text": "test", "score": 0.75, "freq": 3 }
              |      ]
              |    },
              |    {
              |      "text": "words",
              |      "offset": 5,
              |      "length": 5,
              |      "options": []
              |    }
              |  ],
              |  "phrase#phrase": [
              |    {
              |      "text": "noble prize",
              |      "offset": 0,
              |      "length": 11,
              |      "options": [
              |        { "text": "nobel prize", "highlighted": "<em>nobel</em> prize", "score": 0.48 }
              |      ]
              |    }
              |  ],
              |  "completion#songs": [
              |    {
              |      "text": "nir",
              |      "offset": 0,
              |      "length": 3,
              |      "options": [
              |        {
              |          "text": "Nirvana",
              |          "_index": "music",
              |          "_type": "_doc",
              |          "_id": "1",
              |          "_score": 2.0,
              |          "_source": {
              |            "stringField": "Nirvana",
              |            "nestedField": { "stringField": "nested", "longField": 1 },
              |            "intField": 1,
              |            "intFieldList": []
              |          }
              |        }
              |      ]
              |    }
              |  ]
              |}
              |""".stripMargin
          )

        val expectedSource =
          Obj(
            "stringField"  -> Str("Nirvana"),
            "nestedField"  -> Obj("stringField" -> Str("nested"), "longField" -> Num(1)),
            "intField"     -> Num(1),
            "intFieldList" -> zio.json.ast.Json.Arr()
          )

        val suggestions = response.flatMap(_.suggestions)

        assert(suggestions)(
          isRight(
            equalTo(
              Map(
                "spelling" -> Chunk(
                  Suggestion(
                    text = "tset",
                    offset = 0,
                    length = 4,
                    options = Chunk(TermSuggestOption(text = "test", score = 0.75, freq = 3))
                  ),
                  Suggestion(text = "words", offset = 5, length = 5, options = Chunk.empty)
                ),
                "phrase" -> Chunk(
                  Suggestion(
                    text = "noble prize",
                    offset = 0,
                    length = 11,
                    options = Chunk(
                      PhraseSuggestOption(
                        text = "nobel prize",
                        score = 0.48,
                        highlighted = Some("<em>nobel</em> prize")
                      )
                    )
                  )
                ),
                "songs" -> Chunk(
                  Suggestion(
                    text = "nir",
                    offset = 0,
                    length = 3,
                    options = Chunk(
                      CompletionSuggestOption(
                        text = "Nirvana",
                        score = 2.0,
                        index = "music",
                        id = DocumentId("1"),
                        source = Some(expectedSource)
                      )
                    )
                  )
                )
              )
            )
          )
        )
      },
      test("decodes a response without suggestions as no suggestions") {
        assert(searchResponse(suggest = None).flatMap(_.suggestions))(isRight(isEmpty))
      },
      test("keeps the part of the suggester name after the type") {
        val response =
          searchResponse("""{ "term#name#with#hashes": [] }""")

        assert(response.flatMap(_.suggestions))(isRight(equalTo(Map("name#with#hashes" -> Chunk.empty[Suggestion]))))
      },
      test("fails to decode suggestions of an unsupported suggester type") {
        assert(searchResponse("""{ "custom#name": [] }""").flatMap(_.suggestions))(
          isLeft(equalTo("Unsupported suggester: custom#name"))
        )
      },
      test("fails to decode suggestions without a type") {
        assert(searchResponse("""{ "spelling": [] }""").flatMap(_.suggestions))(
          isLeft(equalTo("Missing the type of the suggester: spelling (the search must be sent with typed_keys)"))
        )
      },
      test("fails to decode malformed options and reports every suggester") {
        val response =
          searchResponse(
            """
              |{
              |  "term#first": [ { "text": "a", "offset": 0, "length": 1, "options": [ { "text": "b" } ] } ],
              |  "phrase#second": {}
              |}
              |""".stripMargin
          )

        assert(response.flatMap(_.suggestions))(
          isLeft(containsString("term#first: ") && containsString("phrase#second: "))
        )
      },
      test("decodes the document of a completion option") {
        val subDocument = TestSubDocument(
          stringField = "Nirvana",
          nestedField = domain.TestNestedField("nested", 1),
          intField = 1,
          intFieldList = Nil
        )
        val source =
          Obj(
            "stringField"  -> Str("Nirvana"),
            "nestedField"  -> Obj("stringField" -> Str("nested"), "longField" -> Num(1)),
            "intField"     -> Num(1),
            "intFieldList" -> zio.json.ast.Json.Arr()
          )
        val option =
          CompletionSuggestOption(text = "Nirvana", score = 1.0, index = "music", id = DocumentId("1"), source = None)

        assert(option.copy(source = Some(source)).documentAs[TestSubDocument])(isRight(equalTo(subDocument))) &&
        assert(option.copy(source = Some(Obj("intField" -> Str("one")))).documentAs[TestSubDocument])(
          isLeft(hasField("message", _.message, startsWithString("Could not parse the document: ")))
        ) &&
        assert(option.documentAs[TestSubDocument])(
          isLeft(equalTo(DecodingException("The source of the document [music/1] is not available.")))
        )
      }
    )

  private def searchResponse(suggest: String): Either[String, SearchWithAggregationsResponse] =
    searchResponse(Some(suggest))

  private def searchResponse(suggest: Option[String]): Either[String, SearchWithAggregationsResponse] =
    s"""
       |{
       |  "took": 1,
       |  "timed_out": false,
       |  "_shards": { "total": 1, "successful": 1, "failed": 0 },
       |  "hits": { "hits": [] }
       |  ${suggest.fold("")(json => s""", "suggest": $json""")}
       |}
       |""".stripMargin.fromJson[SearchWithAggregationsResponse]
}
