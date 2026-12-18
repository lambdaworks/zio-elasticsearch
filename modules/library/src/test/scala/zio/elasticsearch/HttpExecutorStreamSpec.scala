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

import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import sttp.client4.testing.{ResponseStub, StubBody}
import sttp.client4.{GenericRequest, Response, StringBody}
import sttp.model.{Method, StatusCode}
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.query.InnerHits
import zio.elasticsearch.request.SearchType
import zio.elasticsearch.result.{ElasticException, Item}
import zio.elasticsearch.utils._
import zio.json.DecoderOps
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Bool, Num, Obj, Str}
import zio.stream.ZStream
import zio.test.Assertion._
import zio.test._
import zio.{Chunk, Duration, Fiber, Task, TaskLayer, UIO, ZIO, ZLayer, durationInt}

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

object HttpExecutorStreamSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("HttpExecutor streaming")(
      suite("scroll")(
        test("sends the request options and clears the scroll context once completed") {
          val request =
            ElasticRequest
              .search(index, matchAll)
              .includes("intField")
              .excludes("stringField")
              .highlights(highlight("stringField"))
              .from(5)
              .size(3)

          for {
            backend  <- RecordingBackend.make(pages = 2)
            items    <- runStream(backend, request, StreamConfig.Scroll.withPageSize(2))
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1, 2))) &&
            assert(requests.map(r => (r.method, r.uri)))(
              equalTo(
                Chunk(
                  (Method.POST, s"$url/repositories/_search?scroll=1m"),
                  (Method.POST, s"$url/_search/scroll?scroll=1m"),
                  (Method.POST, s"$url/_search/scroll?scroll=1m"),
                  (Method.DELETE, s"$url/_search/scroll")
                )
              )
            ) &&
            assert(requests.head.body)(
              isSome(
                equalTo(
                  """
                    |{
                    |  "query": { "match_all": {} },
                    |  "size": 2,
                    |  "highlight": { "fields": { "stringField": {} } },
                    |  "sort": ["_doc"],
                    |  "_source": { "includes": ["intField"], "excludes": ["stringField"] }
                    |}
                    |""".stripMargin.toJson
                )
              )
            ) &&
            assert(requests.map(_.body).slice(1, 3))(
              equalTo(Chunk(Some(Obj("scroll_id" -> Str("scroll-1"))), Some(Obj("scroll_id" -> Str("scroll-2")))))
            ) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-3")))))
        },
        test("sends the search execution parameters with the first request, except terminate_after and timeout") {
          val request =
            ElasticRequest
              .search(index, matchAll)
              .allowPartialSearchResults(false)
              .explain(true)
              .preference("_local")
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(1)
              .timeout(1.second)

          for {
            backend  <- RecordingBackend.make(pages = 1)
            _        <- runStream(backend, request, StreamConfig.Scroll)
            requests <- backend.requests
          } yield assert(requests.head.uri)(
            equalTo(
              s"$url/repositories/_search?scroll=1m&allow_partial_search_results=false&preference=_local&search_type=dfs_query_then_fetch"
            )
          ) &&
            assert(requests.head.body)(
              isSome(equalTo("""{ "query": { "match_all": {} }, "explain": true, "sort": ["_doc"] }""".toJson))
            )
        },
        test("fails on a page with failed shards when partial search results are not allowed and clears its scroll") {
          for {
            backend <- RecordingBackend.make(pages = 3, partialPage = Some(2))
            strict  <- runStream(
                        backend,
                        ElasticRequest.search(index, matchAll).allowPartialSearchResults(false),
                        StreamConfig.Scroll
                      ).exit
            requests <- backend.requests
            lenient  <- RecordingBackend.make(pages = 3, partialPage = Some(2))
            items    <- runStream(lenient, ElasticRequest.search(index, matchAll), StreamConfig.Scroll)
          } yield assert(strict)(fails(isSubtype[ElasticException](anything))) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-2"))))) &&
            assert(pagesOf(items))(equalTo(Chunk(1, 2, 3)))
        },
        test("uses the sort of the request and ignores its size") {
          val request = ElasticRequest.search(index, matchAll).size(0).sort(sortBy("intField"))

          for {
            backend  <- RecordingBackend.make(pages = 1)
            items    <- runStream(backend, request, StreamConfig.Scroll)
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests.head.body)(
              isSome(equalTo("""{ "query": { "match_all": {} }, "sort": ["intField"] }""".toJson))
            )
        },
        test("streams a collapsed request with search_after, since collapsing doesn't support scroll") {
          for {
            backend <- RecordingBackend.make(pages = 1)
            items   <- runStream(
                       backend,
                       ElasticRequest.search(index, matchAll).collapse(collapse("group")),
                       StreamConfig.Scroll
                     )
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests.map(r => (r.method, r.uri)))(
              equalTo(
                Chunk(
                  (Method.POST, s"$url/repositories/_pit?keep_alive=1m"),
                  (Method.POST, s"$url/_search"),
                  (Method.POST, s"$url/_search"),
                  (Method.DELETE, s"$url/_pit")
                )
              )
            )
        },
        test("keeps the inner hits of the streamed documents") {
          for {
            backend <- RecordingBackend.make(pages = 2)
            items   <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.Scroll)
          } yield assert(items.map(_.innerHit("top").map(_.map(_.id))))(
            equalTo(Chunk(Some(Chunk(DocumentId("1-inner"))), Some(Chunk(DocumentId("2-inner")))))
          )
        },
        test("clears the scroll context when the stream is terminated early") {
          for {
            backend  <- RecordingBackend.make(pages = 5)
            items    <- backend.stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll).take(1).runCollect
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-1")))))
        },
        test("clears the scroll context when the stream is interrupted during the first request") {
          for {
            backend  <- RecordingBackend.make(pages = 5, firstPageDelay = Some(1.second))
            fiber    <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.Scroll).fork
            _        <- backend.requests.repeatUntil(_.nonEmpty)
            _        <- fiber.interruptFork
            exit     <- awaitWithTestClock(fiber)
            requests <- backend.requests
          } yield assert(exit.isInterrupted)(isTrue) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-1")))))
        },
        test("clears the scroll context when the stream fails") {
          for {
            backend  <- RecordingBackend.make(pages = 5, failingPage = Some(2))
            result   <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.Scroll).exit
            requests <- backend.requests
          } yield assert(result)(fails(isSubtype[ElasticException](anything))) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-1")))))
        },
        test("clears the scroll context when the first response can't be decoded") {
          for {
            backend  <- RecordingBackend.make(pages = 5, undecodablePage = Some(1))
            result   <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.Scroll).exit
            requests <- backend.requests
          } yield assert(result)(fails(isSubtype[ElasticException](anything))) &&
            assert(requests.map(_.method))(equalTo(Chunk(Method.POST, Method.DELETE))) &&
            assert(requests.last.body)(isSome(equalTo(Obj("scroll_id" -> Str("scroll-1")))))
        },
        test("stops waiting for the scroll context to be cleared after a timeout") {
          for {
            backend  <- RecordingBackend.make(pages = 5, hangOnRelease = true)
            fiber    <- backend.stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll).take(1).runCollect.fork
            exit     <- awaitWithTestClock(fiber)
            requests <- backend.requests
          } yield assert(exit.toEither.map(pagesOf))(isRight(equalTo(Chunk(1)))) &&
            assert(requests.last.method)(equalTo(Method.DELETE))
        }
      ),
      suite("search_after")(
        test("sends the request options and closes the point in time once completed") {
          val request =
            ElasticRequest
              .search(index, matchAll)
              .includes("intField")
              .excludes("stringField")
              .highlights(highlight("stringField"))
              .from(5)
              .routing(Routing("routing"))

          for {
            backend  <- RecordingBackend.make(pages = 2)
            items    <- runStream(backend, request, StreamConfig.SearchAfter.withPageSize(2))
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1, 2))) &&
            assert(requests.map(r => (r.method, r.uri)))(
              equalTo(
                Chunk(
                  (Method.POST, s"$url/repositories/_pit?keep_alive=1m&routing=routing"),
                  (Method.POST, s"$url/_search"),
                  (Method.POST, s"$url/_search"),
                  (Method.POST, s"$url/_search"),
                  (Method.DELETE, s"$url/_pit")
                )
              )
            ) &&
            assert(requests(1).body)(
              isSome(
                equalTo(
                  """
                    |{
                    |  "query": { "match_all": {} },
                    |  "size": 2,
                    |  "highlight": { "fields": { "stringField": {} } },
                    |  "_source": { "includes": ["intField"], "excludes": ["stringField"] },
                    |  "pit": { "id": "pit-0", "keep_alive": "1m" },
                    |  "sort": ["_shard_doc"],
                    |  "track_total_hits": false
                    |}
                    |""".stripMargin.toJson
                )
              )
            ) &&
            assert(requests.slice(2, 4).map(_.body.flatMap(searchAfterOf)))(
              equalTo(Chunk(Some(Arr(Num(1))), Some(Arr(Num(2)))))
            ) &&
            assert(requests.slice(2, 4).map(_.body.flatMap(pitIdOf)))(equalTo(Chunk(Some("pit-1"), Some("pit-2")))) &&
            assert(requests.last.body)(isSome(equalTo(Obj("id" -> Str("pit-3")))))
        },
        test("sends the preference when opening the point in time and the other parameters with each search") {
          val request =
            ElasticRequest
              .search(index, matchAll)
              .allowPartialSearchResults(false)
              .preference("_local")
              .searchType(SearchType.DfsQueryThenFetch)

          for {
            backend  <- RecordingBackend.make(pages = 1)
            _        <- runStream(backend, request, StreamConfig.SearchAfter)
            requests <- backend.requests
          } yield assert(requests.map(_.uri).take(3))(
            equalTo(
              Chunk(
                s"$url/repositories/_pit?keep_alive=1m&preference=_local",
                s"$url/_search?allow_partial_search_results=false&search_type=dfs_query_then_fetch",
                s"$url/_search?allow_partial_search_results=false&search_type=dfs_query_then_fetch"
              )
            )
          )
        },
        test("uses the sort and search_after of the request and ignores its size") {
          val request =
            ElasticRequest.search(index, matchAll).size(0).sort(sortBy("intField")).searchAfter(Arr(Num(10)))

          for {
            backend  <- RecordingBackend.make(pages = 1)
            items    <- runStream(backend, request, StreamConfig.SearchAfter)
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests(1).body)(
              isSome(
                equalTo(
                  """
                    |{
                    |  "query": { "match_all": {} },
                    |  "sort": ["intField"],
                    |  "pit": { "id": "pit-0", "keep_alive": "1m" },
                    |  "search_after": [10]
                    |}
                    |""".stripMargin.toJson
                )
              )
            )
        },
        test("fails without opening a point in time when search_after is set on an unsorted request") {
          for {
            backend <- RecordingBackend.make(pages = 1)
            result  <-
              runStream(
                backend,
                ElasticRequest.search(index, matchAll).searchAfter(Arr(Num(10))),
                StreamConfig.SearchAfter
              ).exit
            requests <- backend.requests
          } yield assert(result)(
            fails(isSubtype[ElasticException](hasMessage(containsString("requires the request to be sorted"))))
          ) && assert(requests)(isEmpty)
        },
        test("sorts a collapsed request on the collapse field and pages on its value") {
          val request =
            ElasticRequest.search(index, matchAll).collapse(collapse("group").innerHits(InnerHits().name("top")))

          for {
            backend  <- RecordingBackend.make(pages = 2, pitTiebreaker = true)
            items    <- runStream(backend, request, StreamConfig.SearchAfter)
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1, 2))) &&
            assert(items.map(_.innerHit("top").map(_.map(_.id))))(
              equalTo(Chunk(Some(Chunk(DocumentId("1-inner"))), Some(Chunk(DocumentId("2-inner")))))
            ) &&
            assert(requests(1).body)(
              isSome(
                equalTo(
                  """
                    |{
                    |  "query": { "match_all": {} },
                    |  "collapse": { "field": "group", "inner_hits": { "name": "top" } },
                    |  "pit": { "id": "pit-0", "keep_alive": "1m" },
                    |  "sort": ["group"],
                    |  "track_total_hits": false
                    |}
                    |""".stripMargin.toJson
                )
              )
            ) &&
            assert(requests.slice(2, 4).map(_.body.flatMap(searchAfterOf)))(
              equalTo(Chunk(Some(Arr(Num(1))), Some(Arr(Num(2)))))
            )
        },
        test("streams a collapsed request with search_after set without a sort") {
          val request = ElasticRequest.search(index, matchAll).collapse(collapse("group")).searchAfter(Arr(Num(10)))

          for {
            backend  <- RecordingBackend.make(pages = 1)
            items    <- runStream(backend, request, StreamConfig.SearchAfter)
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests(1).body.flatMap(searchAfterOf))(isSome(equalTo(Arr(Num(10))))) &&
            assert(requests(1).body.flatMap(sortOf))(isSome(equalTo(Arr(Str("group")))))
        },
        test("keeps the previous point in time ID when the response doesn't contain one") {
          for {
            backend  <- RecordingBackend.make(pages = 2, omitPitId = true)
            items    <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter)
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1, 2))) &&
            assert(requests.slice(1, 4).map(_.body.flatMap(pitIdOf)))(
              equalTo(Chunk(Some("pit-0"), Some("pit-0"), Some("pit-0")))
            ) &&
            assert(requests.last.body)(isSome(equalTo(Obj("id" -> Str("pit-0")))))
        },
        test("closes the point in time when the stream is terminated early") {
          for {
            backend <- RecordingBackend.make(pages = 5)
            items   <-
              backend.stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter).take(1).runCollect
            requests <- backend.requests
          } yield assert(pagesOf(items))(equalTo(Chunk(1))) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("id" -> Str("pit-1")))))
        },
        test("closes the point in time when the stream fails") {
          for {
            backend  <- RecordingBackend.make(pages = 5, failingPage = Some(2))
            result   <- runStream(backend, ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter).exit
            requests <- backend.requests
          } yield assert(result)(fails(isSubtype[ElasticException](anything))) &&
            assert(requests.last.method)(equalTo(Method.DELETE)) &&
            assert(requests.last.body)(isSome(equalTo(Obj("id" -> Str("pit-1")))))
        },
        test("stops waiting for the point in time to be closed after a timeout") {
          for {
            backend <- RecordingBackend.make(pages = 5, hangOnRelease = true)
            fiber   <-
              backend.stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter).take(1).runCollect.fork
            exit     <- awaitWithTestClock(fiber)
            requests <- backend.requests
          } yield assert(exit.toEither.map(pagesOf))(isRight(equalTo(Chunk(1)))) &&
            assert(requests.last.method)(equalTo(Method.DELETE))
        }
      )
    )

  private final case class RecordedRequest(method: Method, uri: String, body: Option[Json])

  /**
   * Stub of Elasticsearch which serves `pages` pages with a single hit each (followed by an empty page) for both
   * streaming modes and records every request it receives. It fails when serving `failingPage`, serves a response that
   * can't be decoded for `undecodablePage`, leaves out `pit_id` from search responses when `omitPitId` is set, never
   * responds to release requests when `hangOnRelease` is set, and delays the first page by `firstPageDelay`. Each hit
   * has an inner hit named `top`, and its sort values end with a `_shard_doc` tiebreaker when `pitTiebreaker` is set.
   * The search fails on one of the two shards when serving `partialPage`.
   */
  private final class RecordingBackend(
    pages: Int,
    failingPage: Option[Int],
    undecodablePage: Option[Int],
    omitPitId: Boolean,
    hangOnRelease: Boolean,
    firstPageDelay: Option[Duration],
    pitTiebreaker: Boolean,
    partialPage: Option[Int]
  ) {
    private val recorded = new ConcurrentLinkedQueue[RecordedRequest]()
    private val served   = new AtomicInteger(0)

    def requests: UIO[Chunk[RecordedRequest]] =
      ZIO.succeed(Chunk.fromArray(recorded.toArray(Array.empty[RecordedRequest])))

    def stream(request: ElasticRequest.SearchRequest, config: StreamConfig): ZStream[Any, Throwable, Item] =
      Elasticsearch.stream(request, config).provideLayer(layer)

    private def respond(request: GenericRequest[_, _]): Task[Response[StubBody]] = {
      val body = request.body match {
        case StringBody(s, _, _) => s.fromJson[Json].toOption
        case _                   => None
      }
      recorded.add(RecordedRequest(request.method, request.uri.toString, body))

      (request.method, request.uri.path.lastOption) match {
        case (Method.POST, Some("_pit")) =>
          ZIO.succeed(ResponseStub.adjust(Obj("id" -> Str("pit-0")).toString))
        case (Method.DELETE, _) =>
          if (hangOnRelease) ZIO.never else ZIO.succeed(ResponseStub.adjust("""{"succeeded":true}"""))
        case (Method.POST, Some("_search") | Some("scroll")) =>
          val page     = served.incrementAndGet()
          val response =
            if (failingPage.contains(page)) {
              ResponseStub.adjust("""{"error":"failure"}""", StatusCode.InternalServerError)
            } else if (undecodablePage.contains(page)) {
              ResponseStub.adjust(Obj("_scroll_id" -> Str(s"scroll-$page"), "hits" -> Str("undecodable")).toString)
            } else if (request.uri.path.contains("repositories") || request.uri.path.lastOption.contains("scroll")) {
              ResponseStub.adjust(searchResponse(page, Some("_scroll_id" -> s"scroll-$page")))
            } else {
              ResponseStub.adjust(searchResponse(page, Some("pit_id" -> s"pit-$page").filterNot(_ => omitPitId)))
            }

          firstPageDelay.filter(_ => page == 1).fold(ZIO.succeed(response))(ZIO.sleep(_).as(response))
        case _ =>
          ZIO.succeed(ResponseStub.adjust("", StatusCode.NotFound))
      }
    }

    private def searchResponse(page: Int, id: Option[(String, String)]): String = {
      val hits =
        if (page > pages) Chunk.empty
        else
          Chunk(
            Obj(
              "_index"     -> Str("repositories"),
              "_id"        -> Str(page.toString),
              "_source"    -> Obj("page" -> Num(page)),
              "sort"       -> (if (pitTiebreaker) Arr(Num(page), Num(0)) else Arr(Num(page))),
              "inner_hits" -> Obj(
                "top" -> Obj(
                  "hits" -> Obj(
                    "hits" -> Arr(
                      Obj("_index" -> Str("repositories"), "_id" -> Str(s"$page-inner"), "_source" -> Obj())
                    )
                  )
                )
              )
            )
          )

      Obj(
        Chunk.fromIterable(id.map { case (field, value) => field -> Str(value) }) ++
          Chunk(
            "took"      -> Num(1),
            "timed_out" -> Bool(false),
            "_shards"   -> Obj(
              "total"      -> Num(2),
              "successful" -> Num(if (partialPage.contains(page)) 1 else 2),
              "failed"     -> Num(if (partialPage.contains(page)) 1 else 0)
            ),
            "hits" -> Obj("hits" -> Arr(hits))
          )
      ).toString
    }

    private val layer: TaskLayer[Elasticsearch] = {
      val client: SttpClient = HttpClientZioBackend.stub.whenAnyRequest.thenRespondF(request => respond(request))
      (ZLayer.succeed(client) ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer
    }
  }

  private object RecordingBackend {
    def make(
      pages: Int,
      failingPage: Option[Int] = None,
      undecodablePage: Option[Int] = None,
      omitPitId: Boolean = false,
      hangOnRelease: Boolean = false,
      firstPageDelay: Option[Duration] = None,
      pitTiebreaker: Boolean = false,
      partialPage: Option[Int] = None
    ): UIO[RecordingBackend] =
      ZIO.succeed(
        new RecordingBackend(
          pages,
          failingPage,
          undecodablePage,
          omitPitId,
          hangOnRelease,
          firstPageDelay,
          pitTiebreaker,
          partialPage
        )
      )
  }

  private val index: IndexName = IndexName("repositories")

  private val url = "http://localhost:9200"

  /**
   * Advances the test clock until the fiber is done, so that delayed responses and timeouts get a chance to fire.
   */
  private def awaitWithTestClock[E, A](fiber: Fiber[E, A]) =
    (TestClock.adjust(1.second) *> fiber.poll).repeatUntil(_.isDefined) *> fiber.await

  private def pagesOf(items: Chunk[Item]): Chunk[Int] =
    items.flatMap(_.raw match {
      case Obj(fields) => Chunk.fromIterable(fields.collectFirst { case ("page", Num(n)) => n.intValue })
      case _           => Chunk.empty
    })

  private def pitIdOf(body: Json): Option[String] =
    body match {
      case Obj(fields) =>
        fields.collectFirst { case ("pit", Obj(pit)) => pit.collectFirst { case ("id", Str(id)) => id } }.flatten
      case _ => None
    }

  private def runStream(backend: RecordingBackend, request: ElasticRequest.SearchRequest, config: StreamConfig) =
    backend.stream(request, config).runCollect

  private def searchAfterOf(body: Json): Option[Json] =
    body match {
      case Obj(fields) => fields.collectFirst { case ("search_after", searchAfter) => searchAfter }
      case _           => None
    }

  private def sortOf(body: Json): Option[Json] =
    body match {
      case Obj(fields) => fields.collectFirst { case ("sort", sort) => sort }
      case _           => None
    }
}
