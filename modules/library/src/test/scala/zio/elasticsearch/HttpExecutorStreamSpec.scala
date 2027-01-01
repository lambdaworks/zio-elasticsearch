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
import zio.elasticsearch.ElasticQuery.{matchAll, term}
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
import zio.{Chunk, Duration, Fiber, Promise, Task, TaskLayer, UIO, ZIO, ZLayer, durationInt}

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
        test("sends the search execution parameters with the first request, except the ones of a single search") {
          val request =
            ElasticRequest
              .search(index, matchAll)
              .allowPartialSearchResults(false)
              .explain(true)
              .preference("_local")
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(1)
              .timeout(1.second)
              .trackTotalHits(true)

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
        test("fails when the request contains a non-finite number") {
          for {
            backend <- RecordingBackend.make(pages = 1)
            result  <-
              backend
                .stream(ElasticRequest.search(index, term("field", Double.NaN)), StreamConfig.Scroll)
                .runCollect
                .exit
          } yield assert(result)(fails(isSubtype[IllegalArgumentException](hasMessage(containsString("NaN")))))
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
        test("doesn't slice a collapsed request") {
          val request = ElasticRequest.search(index, matchAll).collapse(collapse("group"))

          check(Gen.fromIterable(List(StreamConfig.Scroll, StreamConfig.SearchAfter))) { config =>
            for {
              backend  <- RecordingBackend.make(pages = 2)
              items    <- runStream(backend, request, config.withSlices(3))
              requests <- backend.requests
            } yield assert(pagesOf(items))(equalTo(Chunk(1, 2))) &&
              assert(requests.flatMap(_.body.flatMap(sliceOf)))(isEmpty)
          }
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
        test("fails when the request contains a non-finite number") {
          for {
            backend <- RecordingBackend.make(pages = 1)
            result  <-
              backend
                .stream(ElasticRequest.search(index, term("field", Double.NaN)), StreamConfig.SearchAfter)
                .runCollect
                .exit
          } yield assert(result)(fails(isSubtype[IllegalArgumentException](hasMessage(containsString("NaN")))))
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
      ),
      suite("sliced")(
        test("withSlices keeps the other settings of the stream config") {
          val config = StreamConfig.Scroll.withPageSize(10).keepAliveFor("5m").withSlices(4)

          assert(config.slices)(isSome(equalTo(4))) &&
          assert(config.pageSize)(isSome(equalTo(10))) &&
          assert(config.keepAlive)(equalTo("5m")) &&
          assert(StreamConfig.Scroll.slices)(isNone) &&
          assert(StreamConfig.SearchAfter.withSlices(2).searchAfter)(isTrue)
        },
        test("sends no slice when slices are not set or are 1 or less") {
          val configs =
            for {
              config <- List(StreamConfig.Scroll, StreamConfig.SearchAfter)
              slices <- List(None, Some(1), Some(0), Some(-1))
            } yield slices.fold(config)(config.withSlices)

          check(Gen.fromIterable(configs)) { config =>
            for {
              backend  <- RecordingBackend.sliced(pages = 1)
              items    <- backend.stream(ElasticRequest.search(index, matchAll), config).runCollect
              requests <- backend.requests
            } yield assert(keysOf(items))(equalTo(Chunk("x-1"))) &&
              assert(requests.flatMap(_.body.flatMap(sliceOf)))(isEmpty)
          }
        },
        suite("scroll")(
          test("reads every slice and clears every scroll context") {
            for {
              backend <- RecordingBackend.sliced(pages = 2)
              items   <-
                backend
                  .stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll.withPageSize(5).withSlices(3))
                  .runCollect
              requests <- backend.requests
              initial   = requests.filter(r => r.method == Method.POST && r.uri.contains(s"/$index/_search"))
              clears    = requests.filter(_.method == Method.DELETE)
            } yield assert(keysOf(items).sorted)(equalTo(Chunk("0-1", "0-2", "1-1", "1-2", "2-1", "2-2"))) &&
              assert(initial.flatMap(_.body.flatMap(sliceOf)).sorted)(equalTo(Chunk((0, 3), (1, 3), (2, 3)))) &&
              assert(initial.flatMap(_.body.flatMap(sizeOf)))(equalTo(Chunk(5, 5, 5))) &&
              assert(clears.flatMap(_.body.flatMap(scrollIdOf)).sorted)(equalTo(Chunk("s0-4", "s1-4", "s2-4")))
          },
          test("reads the slices concurrently") {
            for {
              backend <- RecordingBackend.sliced(pages = 1, gate = Some(2))
              items   <- backend
                         .stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll.withSlices(2))
                         .runCollect
                         .timeout(30.seconds)
            } yield assert(items.map(keysOf(_).sorted))(isSome(equalTo(Chunk("0-1", "1-1"))))
          } @@ TestAspect.withLiveClock,
          test("clears every opened scroll context when the stream is terminated early") {
            for {
              backend <- RecordingBackend.sliced(pages = 50)
              items   <- backend
                         .stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll.withSlices(3))
                         .take(2)
                         .runCollect
              requests <- backend.requests
            } yield assert(items.size)(equalTo(2)) &&
              assert(clearedScrollSlices(requests).sorted)(equalTo(openedScrollSlices(requests).sorted))
          } @@ TestAspect.nonFlaky(200),
          test("fails when a slice fails and clears the scroll contexts of the other slices") {
            for {
              backend <- RecordingBackend.sliced(pages = 50, failingSlice = Some(1), gate = Some(3))
              exit    <- backend
                        .stream(ElasticRequest.search(index, matchAll), StreamConfig.Scroll.withSlices(3))
                        .runCollect
                        .exit
              requests <- backend.requests
            } yield assert(exit)(fails(isSubtype[ElasticException](anything))) &&
              assert(clearedScrollSlices(requests).sorted)(equalTo(openedScrollSlices(requests).sorted))
          } @@ TestAspect.nonFlaky(200)
        ),
        suite("search_after")(
          test("opens one point in time, slices the searches and closes the point in time once") {
            for {
              backend <- RecordingBackend.sliced(pages = 2)
              items   <- backend
                         .stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter.withSlices(2))
                         .runCollect
              requests <- backend.requests
              opens     = requests.filter(r => r.method == Method.POST && r.uri.contains("_pit"))
              searches  = requests.filter(r => r.method == Method.POST && r.uri == s"$url/_search")
              closes    = requests.filter(_.method == Method.DELETE)
            } yield assert(keysOf(items).sorted)(equalTo(Chunk("0-1", "0-2", "1-1", "1-2"))) &&
              assert(opens.size)(equalTo(1)) &&
              assert(closes.map(_.uri))(equalTo(Chunk(s"$url/_pit"))) &&
              assert(searches.flatMap(_.body.flatMap(sliceOf)).distinct.sorted)(equalTo(Chunk((0, 2), (1, 2)))) &&
              assert(searches.forall(_.body.exists(pitIdOf(_).contains("pit-0"))))(isTrue)
          },
          test("keeps the latest point in time ID when a slower slice returns an outdated one") {
            check(Gen.fromIterable(List("pit-0", "pit-1"))) { outdatedPitId =>
              for {
                rotation <- PitRotation.make(latest = "pit-2", outdated = outdatedPitId)
                backend  <- RecordingBackend.sliced(pages = 1, gate = Some(2), rotatePit = Some(rotation))
                result   <- backend
                            .stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter.withSlices(2))
                            .runCollect
                            .timeout(5.seconds)
                requests           <- backend.requests
                secondSliceNextPage =
                  requests.find(r =>
                    r.body.flatMap(sliceOf).contains((1, 2)) && r.body.flatMap(searchAfterOf).isDefined
                  )
              } yield assert(result.map(keysOf(_).sorted))(isSome(equalTo(Chunk("0-1", "1-1")))) &&
                assert(secondSliceNextPage.flatMap(_.body).flatMap(pitIdOf))(isSome(equalTo("pit-2"))) &&
                assert(requests.lastOption.flatMap(_.body))(isSome(equalTo(Obj("id" -> Str("pit-2")))))
            }
          } @@ TestAspect.withLiveClock,
          test("closes the point in time once when the stream is terminated early") {
            for {
              backend <- RecordingBackend.sliced(pages = 50)
              items   <- backend
                         .stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter.withSlices(2))
                         .take(2)
                         .runCollect
              requests <- backend.requests
              closes    = requests.filter(_.method == Method.DELETE)
            } yield assert(items.size)(equalTo(2)) &&
              assert(closes)(equalTo(Chunk(closePointInTimeRequest("pit-0"))))
          },
          test("closes the point in time once when the consuming fiber is interrupted") {
            for {
              backend <- RecordingBackend.sliced(pages = Int.MaxValue)
              fiber   <- backend
                         .stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter.withSlices(2))
                         .runDrain
                         .fork
              _        <- backend.requests.repeatUntil(_.exists(_.body.flatMap(searchAfterOf).isDefined))
              _        <- fiber.interrupt
              requests <- backend.requests
              closes    = requests.filter(_.method == Method.DELETE)
            } yield assert(closes)(equalTo(Chunk(closePointInTimeRequest("pit-0"))))
          } @@ TestAspect.withLiveClock @@ TestAspect.nonFlaky(200),
          test("closes the point in time once when a slice fails") {
            for {
              backend <- RecordingBackend.sliced(pages = 5, failingSlice = Some(0))
              exit    <- backend
                        .stream(ElasticRequest.search(index, matchAll), StreamConfig.SearchAfter.withSlices(2))
                        .runCollect
                        .exit
              requests <- backend.requests
              closes    = requests.filter(_.method == Method.DELETE)
            } yield assert(exit)(fails(isSubtype[ElasticException](anything))) &&
              assert(closes)(equalTo(Chunk(closePointInTimeRequest("pit-0"))))
          }
        )
      )
    )

  private final case class RecordedRequest(method: Method, uri: String, body: Option[Json])

  /**
   * Stub of Elasticsearch which serves `pages` pages with a single hit each (followed by an empty page) for both
   * streaming modes and records every request it receives. It fails when serving `failingPage`, serves a response that
   * can't be decoded for `undecodablePage`, leaves out `pit_id` from search responses when `omitPitId` is set, never
   * responds to release requests when `hangOnRelease` is set, and delays the first page by `firstPageDelay`. Each hit
   * has an inner hit named `top`, and its sort values end with a `_shard_doc` tiebreaker when `pitTiebreaker` is set.
   * The search fails on one of the two shards when serving `partialPage`. When `slicedResponses` is set, it serves the
   * searches instead, with `pages` pages per slice.
   */
  private final class RecordingBackend(
    pages: Int,
    failingPage: Option[Int],
    undecodablePage: Option[Int],
    omitPitId: Boolean,
    hangOnRelease: Boolean,
    firstPageDelay: Option[Duration],
    pitTiebreaker: Boolean,
    partialPage: Option[Int],
    slicedResponses: Option[SlicedResponses]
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
          slicedResponses match {
            case Some(responses) => responses.search(request.uri.path, body, searchResponse)
            case None            => unslicedSearch(request)
          }
        case _ =>
          ZIO.succeed(ResponseStub.adjust("", StatusCode.NotFound))
      }
    }

    private def unslicedSearch(request: GenericRequest[_, _]): Task[Response[StubBody]] = {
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
    }

    private def searchResponse(page: Int, id: Option[(String, String)]): String =
      searchResponse(page, id, page.toString, Obj("page" -> Num(page)))

    private def searchResponse(page: Int, id: Option[(String, String)], key: String, source: Json): String = {
      val hits =
        if (page > pages) Chunk.empty
        else
          Chunk(
            Obj(
              "_index"     -> Str(index.toString),
              "_id"        -> Str(key),
              "_source"    -> source,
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
          partialPage,
          None
        )
      )

    def sliced(
      pages: Int,
      failingSlice: Option[Int] = None,
      gate: Option[Int] = None,
      rotatePit: Option[PitRotation] = None
    ): UIO[RecordingBackend] =
      Promise.make[Nothing, Unit].map { ready =>
        val responses = new SlicedResponses(failingSlice, gate.map((ready, _)), rotatePit)
        new RecordingBackend(pages, None, None, false, false, None, false, None, Some(responses))
      }
  }

  /**
   * Makes the first response of slice `0` return the `latest` point in time ID, and the slower first response of slice
   * `1` return the `outdated` one. `rotated` is completed once slice `0` uses the `latest` ID, and `nextPage` once
   * slice `1` requests its second page.
   */
  private final case class PitRotation(
    latest: String,
    outdated: String,
    rotated: Promise[Nothing, Unit],
    nextPage: Promise[Nothing, Unit]
  )

  private object PitRotation {
    def make(latest: String, outdated: String): UIO[PitRotation] =
      Promise.make[Nothing, Unit].zipWith(Promise.make[Nothing, Unit])(PitRotation(latest, outdated, _, _))
  }

  /**
   * Serves the pages of every slice separately. The `gate` holds the first pages until the given number of slices have
   * requested them, `failingSlice` fails from its second page on, and `rotatePit` orders the responses of two slices so
   * that an outdated point in time ID arrives after a newer one.
   */
  private final class SlicedResponses(
    failingSlice: Option[Int],
    gate: Option[(Promise[Nothing, Unit], Int)],
    rotatePit: Option[PitRotation]
  ) {
    private val firstPageCount = new AtomicInteger(0)

    private def awaitFirstPages: UIO[Unit] =
      ZIO.foreachDiscard(gate) { case (ready, size) =>
        ZIO.succeed(firstPageCount.incrementAndGet()).flatMap(n => ready.succeed(()).when(n >= size)) *> ready.await
      }

    def search(
      path: Seq[String],
      body: Option[Json],
      searchResponse: (Int, Option[(String, String)], String, Json) => String
    ): Task[Response[StubBody]] = {
      val slice = body.flatMap(sliceOf).map(_._1.toString).getOrElse("x")

      def response(slice: String, page: Int, id: (String, String)): Response[StubBody] = {
        val key = s"$slice-$page"
        if (failingSlice.exists(_.toString == slice) && page > 1)
          ResponseStub.adjust("""{"error":"failure"}""", StatusCode.InternalServerError)
        else ResponseStub.adjust(searchResponse(page, Some(id), key, Obj("key" -> Str(key))))
      }

      if (path.lastOption.contains("scroll")) {
        val (id, page) = body.flatMap(scrollIdOf).map(parseScrollId).getOrElse(("x", 1))
        ZIO.succeed(response(id, page, "_scroll_id" -> s"s$id-${page + 1}"))
      } else if (path.contains(index.toString)) {
        awaitFirstPages.as(response(slice, 1, "_scroll_id" -> s"s$slice-2"))
      } else {
        val page = body
          .flatMap(searchAfterOf)
          .collect { case Arr(values) => values.headOption }
          .flatten
          .collect { case Num(n) => n.intValue }
          .getOrElse(0) + 1
        val id = body.flatMap(pitIdOf).getOrElse("pit-0")
        rotatePit match {
          case Some(PitRotation(latest, outdated, rotated, nextPage)) =>
            (slice, page) match {
              case ("0", 1) => awaitFirstPages.as(response(slice, page, "pit_id" -> latest))
              // Wait until slice 1 has sent its second request before allowing any other PIT response through.
              case ("0", 2) => rotated.succeed(()) *> nextPage.await.as(response(slice, page, "pit_id" -> id))
              case ("1", 1) => (awaitFirstPages *> rotated.await).as(response(slice, page, "pit_id" -> outdated))
              case ("1", 2) => nextPage.succeed(()).as(response(slice, page, "pit_id" -> id))
              case _        => ZIO.succeed(response(slice, page, "pit_id" -> id))
            }
          case None => ZIO.succeed(response(slice, page, "pit_id" -> id))
        }
      }
    }
  }

  private val index: IndexName = IndexName("repositories")

  private val url = "http://localhost:9200"

  private def clearedScrollSlices(requests: Chunk[RecordedRequest]): Chunk[Int] =
    requests
      .filter(_.method == Method.DELETE)
      .flatMap(_.body.flatMap(scrollIdOf))
      .map(parseScrollId(_)._1)
      .collect { case slice if slice.nonEmpty && slice.forall(_.isDigit) => slice.toInt }

  private def closePointInTimeRequest(pitId: String): RecordedRequest =
    RecordedRequest(Method.DELETE, s"$url/_pit", Some(Obj("id" -> Str(pitId))))

  private def fieldOf(body: Json, name: String): Option[Json] =
    body match {
      case Obj(fields) => fields.collectFirst { case (`name`, value) => value }
      case _           => None
    }

  private def keysOf(items: Chunk[Item]): Chunk[String] =
    items.flatMap(item => Chunk.fromIterable(fieldOf(item.raw, "key").collect { case Str(key) => key }))

  private def openedScrollSlices(requests: Chunk[RecordedRequest]): Chunk[Int] =
    requests
      .filter(r => r.method == Method.POST && r.uri.contains(s"/$index/_search"))
      .flatMap(_.body.flatMap(sliceOf).map(_._1))

  private def parseScrollId(scrollId: String): (String, Int) = {
    val (slice, page) = scrollId.drop(1).span(_ != '-')
    (slice, page.drop(1).toInt)
  }

  private def scrollIdOf(body: Json): Option[String] =
    fieldOf(body, "scroll_id").collect { case Str(id) => id }

  private def sizeOf(body: Json): Option[Int] =
    fieldOf(body, "size").collect { case Num(n) => n.intValue }

  private def sliceOf(body: Json): Option[(Int, Int)] =
    fieldOf(body, "slice").flatMap(slice =>
      for {
        id  <- fieldOf(slice, "id").collect { case Num(n) => n.intValue }
        max <- fieldOf(slice, "max").collect { case Num(n) => n.intValue }
      } yield (id, max)
    )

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
