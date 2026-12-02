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

import sttp.client4.SttpClientException.{ConnectException, ReadException, TimeoutException}
import sttp.client4.httpclient.zio.HttpClientZioBackend
import sttp.client4.testing.ResponseStub
import sttp.client4.{GenericRequest, Response}
import zio.elasticsearch.executor.HttpExecutor
import zio.test.Assertion._
import zio.test.{Spec, TestClock, TestEnvironment, ZIOSpecDefault, assert, assertZIO}
import zio.{Ref, Task, TaskLayer, UIO, ZIO, ZLayer, durationInt}

import java.net.http.{HttpConnectTimeoutException, HttpTimeoutException}
import java.net.{ProtocolException, URISyntaxException}

object ElasticNodesSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticConfig with multiple nodes")(
      test("send requests to the nodes in round-robin order") {
        assertZIO(counts(4).provideLayer(executor(ElasticConfig.nodes(First, Second))))(equalTo(List(1L, 2L, 1L, 2L)))
      },
      test("send every request to the only node") {
        assertZIO(counts(3).provideLayer(executor(ElasticConfig(host = "first", port = 9200))))(
          equalTo(List(1L, 1L, 1L))
        )
      },
      test("send the request to the next node if a node cannot be connected to, and spread requests over the others") {
        assertZIO(counts(5).provideLayer(executor(ElasticConfig.nodes(Down, Second, First))))(
          equalTo(List(2L, 1L, 2L, 1L, 2L))
        )
      },
      test("keep the path prefix when the request is sent to another node") {
        assertZIO(counts(2).provideLayer(executor(ElasticConfig.nodes(Down, Prefixed).pathPrefix("es"))))(
          equalTo(List(3L, 3L))
        )
      },
      test("send the request to the next node if connecting to a node times out") {
        assertZIO(counts(3).provideLayer(executor(ElasticConfig.nodes(Unreachable, Second))))(
          equalTo(List(2L, 2L, 2L))
        )
      },
      test("try a node that could not be connected to only after the other nodes, until the timeout elapses") {
        for {
          attempts <- Ref.make(0)
          layer     = executor(ElasticConfig.nodes(Down, Second), downAttempts = Some(attempts))
          result   <- (for {
                      before       <- counts(4)
                      afterFirst   <- attempts.get
                      _            <- TestClock.adjust(HttpExecutor.NodeDownTimeout.plusSeconds(1))
                      after        <- counts(2)
                      afterTimeout <- attempts.get
                    } yield (before, afterFirst, after, afterTimeout)).provideLayer(layer)
        } yield assert(result)(equalTo((List(2L, 2L, 2L, 2L), 1, List(2L, 2L), 2)))
      },
      test("try the node with the earliest recovery deadline first when both nodes are down") {
        val config = ElasticConfig.nodes(Down, Unreachable)
        val layer  = executor(config, beforeDownFailure = TestClock.adjust(1.second))

        val result = for {
          _ <- counts(1).exit
          _ <- TestClock.adjust(HttpExecutor.NodeDownTimeout.plusSeconds(1))
          // Round robin now tries Unreachable before Down, whose failure advances the clock.
          _    <- counts(1).exit
          last <- counts(1).exit
        } yield last

        // Down refuses the connection and is tried last, so its ConnectException is the final failure.
        assertZIO(result.provideLayer(layer))(fails(isSubtype[ConnectException](anything)))
      },
      test("fail with every connection error if no node can be connected to") {
        assertZIO(counts(1).provideLayer(executor(ElasticConfig.nodes(Unreachable, Down))).exit)(
          fails(
            isSubtype[ConnectException](
              hasField[ConnectException, Int]("suppressed", _.getSuppressed.length, equalTo(1))
            )
          )
        )
      },
      test("not send the request to another node if it failed after the connection was made") {
        assertZIO(counts(1).provideLayer(executor(ElasticConfig.nodes(Broken, Second))).exit)(
          fails(isSubtype[ReadException](anything))
        )
      },
      test("not send the request to another node if the response was malformed") {
        assertZIO(counts(1).provideLayer(executor(ElasticConfig.nodes(Malformed, Second))).exit)(
          fails(isSubtype[ConnectException](hasField("cause", _.getCause, isSubtype[ProtocolException](anything))))
        )
      },
      test("not fail over if the URI is invalid") {
        assertZIO(counts(1).provideLayer(executor(ElasticConfig.nodes(Invalid, Second))).exit)(
          fails(isSubtype[ConnectException](hasField("cause", _.getCause, isSubtype[URISyntaxException](anything))))
        )
      },
      test("not send the request to another node if reading the response timed out") {
        assertZIO(counts(1).provideLayer(executor(ElasticConfig.nodes(Slow, Second))).exit)(
          fails(isSubtype[TimeoutException](anything))
        )
      }
    )

  private val First: ElasticNode = ElasticNode(host = "first", port = 9200)

  private val Second: ElasticNode = ElasticNode(host = "second", port = 9200)

  private val Down: ElasticNode = ElasticNode(host = "down", port = 9200)

  private val Unreachable: ElasticNode = ElasticNode(host = "unreachable", port = 9200)

  private val Broken: ElasticNode = ElasticNode(host = "broken", port = 9200)

  private val Prefixed: ElasticNode = ElasticNode(host = "prefixed", port = 9200)

  private val Malformed: ElasticNode = ElasticNode(host = "malformed", port = 9200)

  private val Invalid: ElasticNode = ElasticNode(host = "invalid", port = 9200)

  private val Slow: ElasticNode = ElasticNode(host = "slow", port = 9200)

  private def counts(n: Int): ZIO[Elasticsearch, Throwable, List[Long]] =
    ZIO.foreach(List.fill(n)(()))(_ => Elasticsearch.execute(ElasticRequest.count(IndexName("index"))))

  /**
   * A backend where node `first` counts 1 document, node `second` counts 2, node `prefixed` counts 3 under the `es`
   * path prefix, node `down` refuses the connection (attempts are counted in `downAttempts`), connecting to node
   * `unreachable` times out, node `broken` fails while reading the response, node `malformed` returns a malformed
   * response and reading the response of node `slow` times out.
   */
  private def executor(
    config: ElasticConfig,
    downAttempts: Option[Ref[Int]] = None,
    beforeDownFailure: UIO[Unit] = ZIO.unit
  ): TaskLayer[Elasticsearch] = {
    def host(name: String)(r: GenericRequest[_, _]): Boolean = r.uri.host.contains(name)

    def countResponse(count: Long): Response[sttp.client4.testing.StubBody] =
      ResponseStub.adjust(s"""{ "count": $count, "_shards": { "total": 1, "successful": 1, "failed": 0 } }""")

    val backend =
      HttpClientZioBackend.stub
        .whenRequestMatches(host("first"))
        .thenRespond(countResponse(1))
        .whenRequestMatches(host("second"))
        .thenRespond(countResponse(2))
        .whenRequestMatches(r => host("prefixed")(r) && r.uri.path == List("es", "index", "_count"))
        .thenRespond(countResponse(3))
        .whenRequestMatches(host("down"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          beforeDownFailure *> ZIO.foreachDiscard(downAttempts)(_.update(_ + 1)) *>
            ZIO.fail(new ConnectException(r, new java.net.ConnectException("Connection refused"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )
        .whenRequestMatches(host("unreachable"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          ZIO.fail(new TimeoutException(r, new HttpConnectTimeoutException("HTTP connect timed out"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )
        .whenRequestMatches(host("malformed"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          ZIO.fail(new ConnectException(r, new ProtocolException("Invalid status line"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )
        .whenRequestMatches(host("invalid"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          ZIO.fail(new ConnectException(r, new URISyntaxException("invalid", "Invalid request URI"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )
        .whenRequestMatches(host("slow"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          ZIO.fail(new TimeoutException(r, new HttpTimeoutException("request timed out"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )
        .whenRequestMatches(host("broken"))
        .thenRespondF((r: GenericRequest[_, _]) =>
          ZIO.fail(new ReadException(r, new java.io.IOException("Connection reset"))): Task[
            Response[sttp.client4.testing.StubBody]
          ]
        )

    (ZLayer.succeed(backend) ++ ZLayer.succeed(config)) >>> ElasticExecutor.live >>> Elasticsearch.layer
  }
}
