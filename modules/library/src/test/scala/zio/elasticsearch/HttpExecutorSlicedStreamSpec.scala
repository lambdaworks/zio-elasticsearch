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
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.result.{ElasticException, Item}
import zio.json.DecoderOps
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Bool, Num, Obj, Str}
import zio.stream.ZStream
import zio.test.Assertion._
import zio.test._
import zio.{Chunk, Promise, Task, TaskLayer, UIO, ZIO, ZLayer, durationInt}

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

object HttpExecutorSlicedStreamSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("HttpExecutor sliced streaming")(
      test("withSlices keeps the other settings of the stream config") {
        val config = StreamConfig.Scroll.withPageSize(10).keepAliveFor("5m").withSlices(4)

        assert(config.slices)(isSome(equalTo(4))) &&
        assert(config.pageSize)(isSome(equalTo(10))) &&
        assert(config.keepAlive)(equalTo("5m")) &&
        assert(StreamConfig.Scroll.slices)(isNone) &&
        assert(StreamConfig.SearchAfter.withSlices(2).searchAfter)(isTrue)
      },
      suite("scroll")(
        test("reads every slice and clears every scroll context") {
          for {
            backend  <- SliceBackend.make(pagesPerSlice = 2)
            items    <- backend.stream(StreamConfig.Scroll.withPageSize(5).withSlices(3)).runCollect
            requests <- backend.requests
            initial   = requests.filter(r => r.method == Method.POST && r.uri.contains(s"/$index/_search"))
            clears    = requests.filter(_.method == Method.DELETE)
          } yield assert(keysOf(items).sorted)(equalTo(Chunk("0-1", "0-2", "1-1", "1-2", "2-1", "2-2"))) &&
            assert(initial.flatMap(_.body.flatMap(sliceOf)).sorted)(equalTo(Chunk((0, 3), (1, 3), (2, 3)))) &&
            assert(initial.flatMap(_.body.flatMap(sizeOf)))(equalTo(Chunk(5, 5, 5))) &&
            assert(clears.flatMap(_.body.flatMap(scrollIdOf)).sorted)(equalTo(Chunk("s0-4", "s1-4", "s2-4")))
        },
        test("sends no slice when the stream is not sliced or has a single slice") {
          for {
            backend     <- SliceBackend.make(pagesPerSlice = 1)
            unsliced    <- backend.stream(StreamConfig.Scroll).runCollect
            singleSlice <- backend.stream(StreamConfig.Scroll.withSlices(1)).runCollect
            requests    <- backend.requests
          } yield assert(keysOf(unsliced ++ singleSlice))(equalTo(Chunk("x-1", "x-1"))) &&
            assert(requests.flatMap(_.body.flatMap(sliceOf)))(isEmpty)
        },
        test("reads the slices concurrently") {
          for {
            backend <- SliceBackend.make(pagesPerSlice = 1, gate = Some(2))
            items   <- backend.stream(StreamConfig.Scroll.withSlices(2)).runCollect.timeout(30.seconds)
          } yield assert(items.map(keysOf(_).sorted))(isSome(equalTo(Chunk("0-1", "1-1"))))
        } @@ TestAspect.withLiveClock,
        test("clears every opened scroll context when the stream is terminated early") {
          for {
            backend  <- SliceBackend.make(pagesPerSlice = 50)
            items    <- backend.stream(StreamConfig.Scroll.withSlices(3)).take(2).runCollect
            _        <- ZIO.sleep(200.millis)
            requests <- backend.requests
          } yield assert(items.size)(equalTo(2)) &&
            assert(openedScrollSlices(requests).toSet.subsetOf(clearedScrollSlices(requests).toSet))(isTrue)
        } @@ TestAspect.withLiveClock,
        test("fails when a slice fails and clears the scroll contexts of the other slices") {
          for {
            backend  <- SliceBackend.make(pagesPerSlice = 50, failingSlice = Some(1))
            exit     <- backend.stream(StreamConfig.Scroll.withSlices(3)).runCollect.exit
            _        <- ZIO.sleep(200.millis)
            requests <- backend.requests
          } yield assert(exit)(fails(isSubtype[ElasticException](anything))) &&
            assert(
              openedScrollSlices(requests).filterNot(_ == 1).toSet.subsetOf(clearedScrollSlices(requests).toSet)
            )(isTrue)
        } @@ TestAspect.withLiveClock
      ),
      suite("search_after")(
        test("opens one point in time, slices the searches and closes the point in time once") {
          for {
            backend  <- SliceBackend.make(pagesPerSlice = 2)
            items    <- backend.stream(StreamConfig.SearchAfter.withSlices(2)).runCollect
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
        test("closes the point in time when a slice fails") {
          for {
            backend  <- SliceBackend.make(pagesPerSlice = 5, failingSlice = Some(0))
            exit     <- backend.stream(StreamConfig.SearchAfter.withSlices(2)).runCollect.exit
            requests <- backend.requests
          } yield assert(exit)(fails(anything)) &&
            assert(requests.count(_.method == Method.DELETE))(equalTo(1))
        }
      )
    )

  private final case class RecordedRequest(method: Method, uri: String, body: Option[Json])

  /**
   * Stub of Elasticsearch which serves `pagesPerSlice` pages with a single hit each (followed by an empty page) per
   * slice for both streaming modes and records every request it receives. Hits have a `key` of `<slice>-<page>`, where
   * the slice is `x` when the stream is not sliced, and scroll IDs are `s<slice>-<page>`. It fails from the second page
   * of `failingSlice` on. With `gate`, the first page of a slice is served only once `gate` first pages have been
   * requested, so the slices must be read concurrently.
   */
  private final class SliceBackend(
    pagesPerSlice: Int,
    failingSlice: Option[Int],
    gate: Option[(Promise[Nothing, Unit], Int)]
  ) {
    private val recorded       = new ConcurrentLinkedQueue[RecordedRequest]()
    private val firstPageCount = new AtomicInteger(0)

    def requests: UIO[Chunk[RecordedRequest]] =
      ZIO.succeed(Chunk.fromArray(recorded.toArray(Array.empty[RecordedRequest])))

    def stream(config: StreamConfig): ZStream[Any, Throwable, Item] =
      Elasticsearch.stream(ElasticRequest.search(index, matchAll), config).provideLayer(layer)

    private def respond(request: GenericRequest[_, _]): Task[Response[StubBody]] = {
      val body = request.body match {
        case StringBody(s, _, _) => s.fromJson[Json].toOption
        case _                   => None
      }
      recorded.add(RecordedRequest(request.method, request.uri.toString, body))

      val slice                       = body.flatMap(sliceOf).map(_._1.toString).getOrElse("x")
      val failure                     = ZIO.succeed(ResponseStub.adjust("""{"error":"failure"}""", StatusCode.InternalServerError))
      def fails(s: String, page: Int) = failingSlice.map(_.toString).contains(s) && page >= 2

      def awaitGate(response: Response[StubBody]): Task[Response[StubBody]] =
        gate match {
          case Some((promise, size)) =>
            ZIO.succeed(firstPageCount.incrementAndGet()).flatMap(n => promise.succeed(()).when(n >= size)) *>
              promise.await.as(response)
          case None => ZIO.succeed(response)
        }

      (request.method, request.uri.path.lastOption) match {
        case (Method.POST, Some("_pit")) =>
          ZIO.succeed(ResponseStub.adjust(Obj("id" -> Str("pit-0")).toString))
        case (Method.DELETE, _) =>
          ZIO.succeed(ResponseStub.adjust("""{"succeeded":true}"""))
        case (Method.POST, Some("scroll")) =>
          val (s, page) = body.flatMap(scrollIdOf).map(parseScrollId).getOrElse(("x", 1))
          if (fails(s, page)) failure
          else ZIO.succeed(ResponseStub.adjust(searchResponse(s, page, Some("_scroll_id" -> s"s$s-${page + 1}"))))
        case (Method.POST, Some("_search")) if request.uri.path.contains(index.toString) =>
          awaitGate(ResponseStub.adjust(searchResponse(slice, 1, Some("_scroll_id" -> s"s$slice-2"))))
        case (Method.POST, Some("_search")) =>
          val page = body.flatMap(searchAfterOf).getOrElse(0) + 1
          if (fails(slice, page)) failure
          else ZIO.succeed(ResponseStub.adjust(searchResponse(slice, page, Some("pit_id" -> "pit-0"))))
        case _ =>
          ZIO.succeed(ResponseStub.adjust("", StatusCode.NotFound))
      }
    }

    private def searchResponse(slice: String, page: Int, id: Option[(String, String)]): String = {
      val hits =
        if (page > pagesPerSlice) Chunk.empty
        else
          Chunk(
            Obj(
              "_index"  -> Str(index.toString),
              "_id"     -> Str(s"$slice-$page"),
              "_source" -> Obj("key" -> Str(s"$slice-$page")),
              "sort"    -> Arr(Num(page))
            )
          )

      Obj(
        Chunk.fromIterable(id.map { case (field, value) => field -> Str(value) }) ++
          Chunk(
            "took"      -> Num(1),
            "timed_out" -> Bool(false),
            "_shards"   -> Obj("total" -> Num(1), "successful" -> Num(1), "failed" -> Num(0)),
            "hits"      -> Obj("hits" -> Arr(hits))
          )
      ).toString
    }

    private val layer: TaskLayer[Elasticsearch] = {
      val client: SttpClient = HttpClientZioBackend.stub.whenAnyRequest.thenRespondF(request => respond(request))
      (ZLayer.succeed(client) ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer
    }
  }

  private object SliceBackend {
    def make(pagesPerSlice: Int, failingSlice: Option[Int] = None, gate: Option[Int] = None): UIO[SliceBackend] =
      Promise.make[Nothing, Unit].map(promise => new SliceBackend(pagesPerSlice, failingSlice, gate.map((promise, _))))
  }

  private val index: IndexName = IndexName("repositories")

  private val url = "http://localhost:9200"

  private def clearedScrollSlices(requests: Chunk[RecordedRequest]): Chunk[Int] =
    requests
      .filter(_.method == Method.DELETE)
      .flatMap(_.body.flatMap(scrollIdOf))
      .map(parseScrollId(_)._1)
      .collect { case slice if slice.nonEmpty && slice.forall(_.isDigit) => slice.toInt }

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

  private def pitIdOf(body: Json): Option[String] =
    fieldOf(body, "pit").flatMap(fieldOf(_, "id")).collect { case Str(id) => id }

  private def scrollIdOf(body: Json): Option[String] =
    fieldOf(body, "scroll_id").collect { case Str(id) => id }

  private def searchAfterOf(body: Json): Option[Int] =
    fieldOf(body, "search_after").collect { case Arr(values) =>
      values.headOption.collect { case Num(n) => n.intValue }
    }.flatten

  private def sizeOf(body: Json): Option[Int] =
    fieldOf(body, "size").collect { case Num(n) => n.intValue }

  private def sliceOf(body: Json): Option[(Int, Int)] =
    fieldOf(body, "slice").flatMap(slice =>
      for {
        id  <- fieldOf(slice, "id").collect { case Num(n) => n.intValue }
        max <- fieldOf(slice, "max").collect { case Num(n) => n.intValue }
      } yield (id, max)
    )
}
