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

import sttp.client4.StringBody
import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import sttp.client4.testing.ResponseStub
import sttp.model.StatusCode
import zio.elasticsearch.ElasticAggregation.compositeAggregation
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.ElasticSuggester.termSuggester
import zio.elasticsearch.aggregation.{CompositeAggregation, CompositeSource}
import zio.elasticsearch.result.{CompositeAggregationBucketResult, ElasticHttpException}
import zio.elasticsearch.utils._
import zio.json.DecoderOps
import zio.json.ast.Json
import zio.json.ast.Json.{Num, Str}
import zio.test.Assertion._
import zio.test._
import zio.{Chunk, Exit, Ref, UIO, ZLayer, durationInt}

object HttpExecutorCompositeStreamSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("HttpExecutor composite aggregation streaming")(
      test("pages with the after key until Elasticsearch returns none, keeping the options of the request") {
        val request = ElasticRequest.search(index, matchAll).size(5).routing(Routing("route"))

        run(
          request,
          aggregation.size(2),
          page(afterKey = Some("b"), "a", "b"),
          page(afterKey = Some("c"), "c"),
          page(afterKey = None)
        ).map { case (exit, requests) =>
          def body(after: String) =
            s"""
               |{
               |  "query": { "match_all": {} },
               |  "size": 0,
               |  "aggs": {
               |    "aggregation": {
               |      "composite": { "sources": [{ "name": { "terms": { "field": "stringField" } } }], $after "size": 2 }
               |    }
               |  }
               |}
               |""".stripMargin.toJson

          assert(keysOf(exit))(succeeds(equalTo(Chunk("a", "b", "c").map(keyOf)))) &&
          assert(requests.map(_._2))(
            equalTo(Chunk(body(""), body(""""after": { "name": "b" },"""), body(""""after": { "name": "c" },""")))
          ) &&
          assert(requests.map(_._1))(forall(containsString("routing=route")))
        }
      },
      test("continues after a page without buckets that has an after key") {
        run(
          ElasticRequest.search(index, matchAll),
          aggregation,
          page(afterKey = Some("b")),
          page(afterKey = Some("c"), "c"),
          page(afterKey = None)
        ).map { case (exit, requests) =>
          assert(keysOf(exit))(succeeds(equalTo(Chunk(keyOf("c"))))) &&
          assert(requests.size)(equalTo(3))
        }
      },
      test("starts from the after key of the aggregation") {
        run(
          ElasticRequest.search(index, matchAll),
          aggregation.after(Map("name" -> Str("x"))),
          page(afterKey = None)
        ).map { case (exit, requests) =>
          assert(exit)(succeeds(isEmpty)) && assert(requests.size)(equalTo(1)) &&
          assert(requests.head._2.toString)(containsString(""""after":{"name":"x"}"""))
        }
      },
      test("sends only the options that affect which documents are aggregated") {
        val request =
          ElasticRequest
            .search(index, matchAll)
            .allowPartialSearchResults(false)
            .collapse(collapse("intField"))
            .explain(true)
            .from(20000)
            .highlights(highlight("stringField"))
            .includes("intField")
            .minScore(0.5)
            .preference("_local")
            .searchAfter(Num(1))
            .sort(sortBy("intField"))
            .suggest(termSuggester("suggester", "stringField", "text"))
            .terminateAfter(1)
            .timeout(1.second)
            .trackTotalHits(true)

        run(request, aggregation, page(afterKey = None)).map { case (exit, requests) =>
          assert(exit)(succeeds(isEmpty)) &&
          assert(requests.head._1)(
            containsString("allow_partial_search_results=false") && containsString("preference=_local")
          ) &&
          assert(requests.head._2)(
            equalTo(
              """
                |{
                |  "query": { "match_all": {} },
                |  "size": 0,
                |  "min_score": 0.5,
                |  "aggs": {
                |    "aggregation": { "composite": { "sources": [{ "name": { "terms": { "field": "stringField" } } }] } }
                |  }
                |}
                |""".stripMargin.toJson
            )
          )
        }
      },
      test("fails when a page cannot be fetched") {
        run(ElasticRequest.search(index, matchAll), aggregation, page(afterKey = Some("a"), "a")).map {
          case (exit, _) => assert(exit)(fails(isSubtype[ElasticHttpException](anything)))
        }
      }
    )

  private val index: IndexName = IndexName("repositories")

  private val aggregation: CompositeAggregation =
    compositeAggregation("aggregation", CompositeSource.terms("name", "stringField"))

  private def keyOf(name: String): Map[String, Json] = Map("name" -> Str(name))

  private def keysOf(
    exit: Exit[Throwable, Chunk[CompositeAggregationBucketResult]]
  ): Exit[Throwable, Chunk[Map[String, Json]]] =
    exit.mapExit(_.map(_.key))

  private def page(afterKey: Option[String], keys: String*): String = {
    val after   = afterKey.map(key => s""""after_key": { "name": "$key" },""").getOrElse("")
    val buckets = keys.map(key => s"""{ "key": { "name": "$key" }, "doc_count": 1 }""").mkString(",")

    s"""
       |{
       |  "took": 1,
       |  "timed_out": false,
       |  "_shards": { "total": 1, "successful": 1, "skipped": 0, "failed": 0 },
       |  "hits": { "hits": [] },
       |  "aggregations": { "composite#aggregation": { $after "buckets": [$buckets] } }
       |}
       |""".stripMargin
  }

  /**
   * Streams the buckets from a backend that responds with the given pages in order, and with an error after the last
   * one. Returns the outcome together with the URI and the body of each request.
   */
  private def run(
    request: ElasticRequest.SearchRequest,
    aggregation: CompositeAggregation,
    pages: String*
  ): UIO[(Exit[Throwable, Chunk[CompositeAggregationBucketResult]], Chunk[(String, Json)])] =
    Ref.make(Chunk.empty[(String, Json)]).flatMap { recorded =>
      val client: SttpClient = HttpClientZioBackend.stub.whenAnyRequest.thenRespondF { request =>
        val body = request.body match {
          case StringBody(content, _, _) => content.fromJson[Json].getOrElse(Json.Null)
          case _                         => Json.Null
        }

        recorded.modify { requests =>
          val response = pages.lift(requests.size) match {
            case Some(page) => ResponseStub.adjust(page)
            case None       => ResponseStub.adjust("""{ "error": "failure" }""", StatusCode.InternalServerError)
          }
          (response, requests :+ (request.uri.toString -> body))
        }
      }
      val layer =
        (ZLayer
          .succeed(client) ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer

      Elasticsearch.streamAggregation(request, aggregation).runCollect.provide(layer).exit <*> recorded.get
    }
}
