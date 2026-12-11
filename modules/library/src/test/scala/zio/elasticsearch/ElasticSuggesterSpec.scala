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
import zio.elasticsearch.ElasticAggregation.maxAggregation
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.ElasticRequest.{Search, SearchAndAggregate, search}
import zio.elasticsearch.ElasticSuggester._
import zio.elasticsearch.domain.TestDocument
import zio.elasticsearch.query.Fuzziness
import zio.elasticsearch.suggester._
import zio.elasticsearch.utils.RichString
import zio.test.Assertion.equalTo
import zio.test._

object ElasticSuggesterSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticSuggester")(
      suite("constructing")(
        test("completionSuggester") {
          val suggester               = completionSuggester(name = "songs", field = "suggest", prefix = "nir")
          val suggesterTs             = completionSuggester(name = "songs", field = TestDocument.stringField, prefix = "nir")
          val suggesterWithAllOptions =
            completionSuggester(name = "songs", field = "suggest", prefix = "nir")
              .fuzziness(Fuzziness.Auto)
              .size(3)
              .skipDuplicates(true)

          assert(suggester)(
            equalTo(
              CompletionSuggesterOptions(
                name = "songs",
                field = "suggest",
                prefix = "nir",
                fuzziness = None,
                size = None,
                skipDuplicates = None
              )
            )
          ) && assert(suggesterTs)(
            equalTo(
              CompletionSuggesterOptions(
                name = "songs",
                field = "stringField",
                prefix = "nir",
                fuzziness = None,
                size = None,
                skipDuplicates = None
              )
            )
          ) && assert(suggesterWithAllOptions)(
            equalTo(
              CompletionSuggesterOptions(
                name = "songs",
                field = "suggest",
                prefix = "nir",
                fuzziness = Some(Fuzziness.Auto),
                size = Some(3),
                skipDuplicates = Some(true)
              )
            )
          )
        },
        test("phraseSuggester") {
          val suggester               = phraseSuggester(name = "phrase", field = "title", text = "noble prize")
          val suggesterTs             = phraseSuggester(name = "phrase", field = TestDocument.stringField, text = "noble prize")
          val suggesterWithAllOptions =
            phraseSuggester(name = "phrase", field = "title", text = "noble prize")
              .analyzer("standard")
              .confidence(0.0)
              .gramSize(3)
              .highlight(preTag = "<em>", postTag = "</em>")
              .maxErrors(2.0)
              .realWordErrorLikelihood(0.9)
              .separator("|")
              .size(5)

          assert(suggester)(
            equalTo(
              PhraseSuggesterOptions(
                name = "phrase",
                field = "title",
                text = "noble prize",
                analyzer = None,
                confidence = None,
                gramSize = None,
                highlight = None,
                maxErrors = None,
                realWordErrorLikelihood = None,
                separator = None,
                size = None
              )
            )
          ) && assert(suggesterTs)(
            equalTo(
              PhraseSuggesterOptions(
                name = "phrase",
                field = "stringField",
                text = "noble prize",
                analyzer = None,
                confidence = None,
                gramSize = None,
                highlight = None,
                maxErrors = None,
                realWordErrorLikelihood = None,
                separator = None,
                size = None
              )
            )
          ) && assert(suggesterWithAllOptions)(
            equalTo(
              PhraseSuggesterOptions(
                name = "phrase",
                field = "title",
                text = "noble prize",
                analyzer = Some("standard"),
                confidence = Some(0.0),
                gramSize = Some(3),
                highlight = Some(("<em>", "</em>")),
                maxErrors = Some(2.0),
                realWordErrorLikelihood = Some(0.9),
                separator = Some("|"),
                size = Some(5)
              )
            )
          )
        },
        test("termSuggester") {
          val suggester               = termSuggester(name = "spelling", field = "message", text = "tset")
          val suggesterTs             = termSuggester(name = "spelling", field = TestDocument.stringField, text = "tset")
          val suggesterWithAllOptions =
            termSuggester(name = "spelling", field = "message", text = "tset")
              .analyzer("standard")
              .maxEdits(1)
              .minWordLength(3)
              .prefixLength(0)
              .size(2)
              .sort(SuggestSort.Frequency)
              .suggestMode(SuggestMode.Always)

          assert(suggester)(
            equalTo(
              TermSuggesterOptions(
                name = "spelling",
                field = "message",
                text = "tset",
                analyzer = None,
                maxEdits = None,
                minWordLength = None,
                prefixLength = None,
                size = None,
                sort = None,
                suggestMode = None
              )
            )
          ) && assert(suggesterTs)(
            equalTo(
              TermSuggesterOptions(
                name = "spelling",
                field = "stringField",
                text = "tset",
                analyzer = None,
                maxEdits = None,
                minWordLength = None,
                prefixLength = None,
                size = None,
                sort = None,
                suggestMode = None
              )
            )
          ) && assert(suggesterWithAllOptions)(
            equalTo(
              TermSuggesterOptions(
                name = "spelling",
                field = "message",
                text = "tset",
                analyzer = Some("standard"),
                maxEdits = Some(1),
                minWordLength = Some(3),
                prefixLength = Some(0),
                size = Some(2),
                sort = Some(SuggestSort.Frequency),
                suggestMode = Some(SuggestMode.Always)
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        test("completionSuggester") {
          val suggester               = completionSuggester(name = "songs", field = "suggest", prefix = "nir")
          val suggesterWithAllOptions =
            completionSuggester(name = "songs", field = "suggest", prefix = "nir")
              .fuzziness(Fuzziness.AutoLength(lowLength = 2, highLength = 5))
              .size(3)
              .skipDuplicates(true)

          val expected =
            """
              |{
              |  "prefix": "nir",
              |  "completion": {
              |    "field": "suggest"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllOptions =
            """
              |{
              |  "prefix": "nir",
              |  "completion": {
              |    "field": "suggest",
              |    "size": 3,
              |    "skip_duplicates": true,
              |    "fuzzy": {
              |      "fuzziness": "AUTO:2,5"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(suggester.toJson)(equalTo(expected.toJson)) &&
          assert(suggesterWithAllOptions.toJson)(equalTo(expectedWithAllOptions.toJson))
        },
        test("phraseSuggester") {
          val suggester               = phraseSuggester(name = "phrase", field = "title", text = "noble prize")
          val suggesterWithAllOptions =
            phraseSuggester(name = "phrase", field = "title", text = "noble prize")
              .analyzer("standard")
              .confidence(0.5)
              .gramSize(3)
              .highlight(preTag = "<em>", postTag = "</em>")
              .maxErrors(2.0)
              .realWordErrorLikelihood(0.9)
              .separator("|")
              .size(5)

          val expected =
            """
              |{
              |  "text": "noble prize",
              |  "phrase": {
              |    "field": "title"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllOptions =
            """
              |{
              |  "text": "noble prize",
              |  "phrase": {
              |    "field": "title",
              |    "analyzer": "standard",
              |    "confidence": 0.5,
              |    "gram_size": 3,
              |    "highlight": {
              |      "pre_tag": "<em>",
              |      "post_tag": "</em>"
              |    },
              |    "max_errors": 2.0,
              |    "real_word_error_likelihood": 0.9,
              |    "separator": "|",
              |    "size": 5
              |  }
              |}
              |""".stripMargin

          assert(suggester.toJson)(equalTo(expected.toJson)) &&
          assert(suggesterWithAllOptions.toJson)(equalTo(expectedWithAllOptions.toJson))
        },
        test("termSuggester") {
          val suggester               = termSuggester(name = "spelling", field = "message", text = "tset")
          val suggesterWithAllOptions =
            termSuggester(name = "spelling", field = "message", text = "tset")
              .analyzer("standard")
              .maxEdits(1)
              .minWordLength(3)
              .prefixLength(0)
              .size(2)
              .sort(SuggestSort.Frequency)
              .suggestMode(SuggestMode.Popular)

          val expected =
            """
              |{
              |  "text": "tset",
              |  "term": {
              |    "field": "message"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllOptions =
            """
              |{
              |  "text": "tset",
              |  "term": {
              |    "field": "message",
              |    "analyzer": "standard",
              |    "max_edits": 1,
              |    "min_word_length": 3,
              |    "prefix_length": 0,
              |    "size": 2,
              |    "sort": "frequency",
              |    "suggest_mode": "popular"
              |  }
              |}
              |""".stripMargin

          assert(suggester.toJson)(equalTo(expected.toJson)) &&
          assert(suggesterWithAllOptions.toJson)(equalTo(expectedWithAllOptions.toJson))
        },
        test("a suggester replaces a suggester with the same name") {
          val first  = termSuggester(name = "spelling", field = "message", text = "tset")
          val second = termSuggester(name = "spelling", field = "message", text = "tset").size(3)
          val other  = completionSuggester(name = "songs", field = "suggest", prefix = "nir")

          (
            search(selectors = IndexName("index"), query = matchAll).suggest(first, other).suggest(second),
            search(selectors = IndexName("index"), query = matchAll).suggest(first, second)
          ) match {
            case (searchRequest: Search, sameCallRequest: Search) =>
              assert(searchRequest.params.suggesters)(equalTo(Chunk(other, second))) &&
              assert(sameCallRequest.params.suggesters)(equalTo(Chunk(second)))
            case (searchRequest, sameCallRequest) =>
              assertNever(s"Unexpected request types: ${searchRequest.getClass}, ${sameCallRequest.getClass}")
          }
        },
        test("search and search + aggregate with suggesters") {
          val term       = termSuggester(name = "spelling", field = "message", text = "tset")
          val completion = completionSuggester(name = "songs", field = "suggest", prefix = "nir")
          val request    = search(selectors = IndexName("index"), query = matchAll).suggest(term).suggest(completion)

          val expected =
            """
              |{
              |  "query": {
              |    "match_all": {}
              |  },
              |  "suggest": {
              |    "spelling": {
              |      "text": "tset",
              |      "term": {
              |        "field": "message"
              |      }
              |    },
              |    "songs": {
              |      "prefix": "nir",
              |      "completion": {
              |        "field": "suggest"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          (request, request.aggregate(maxAggregation(name = "max", field = "intField"))) match {
            case (searchRequest: Search, searchAndAggregateRequest: SearchAndAggregate) =>
              assert(searchRequest.toJson)(equalTo(expected.toJson)) &&
              assert(searchRequest.params.suggesters)(equalTo(Chunk(term, completion))) &&
              assert(searchAndAggregateRequest.params)(equalTo(searchRequest.params)) &&
              assert(search(selectors = IndexName("index"), query = matchAll).suggest(term, completion))(
                equalTo(request)
              )
            case (searchRequest, searchAndAggregateRequest) =>
              assertNever(
                s"Unexpected request types: ${searchRequest.getClass}, ${searchAndAggregateRequest.getClass}"
              )
          }
        }
      )
    )
}
