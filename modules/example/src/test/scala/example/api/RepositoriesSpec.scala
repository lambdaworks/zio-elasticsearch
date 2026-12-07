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
package example.api

import example.{GitHubRepo, RepositoriesElasticsearch}
import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import sttp.client4.{UriContext, basicRequest}
import zio._
import zio.elasticsearch.{ElasticConfig, ElasticExecutor, Elasticsearch, IndexName}
import zio.http._
import zio.json.EncoderOps
import zio.schema.Schema
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}
import zio.test.TestAspect._
import zio.test._

import java.time.LocalDateTime

/**
 * Tests the routes against the Elasticsearch started with `docker/elasticsearch-{7,8,9}.x.yml`, on `localhost:9200`.
 */
object RepositoriesSpec extends ZIOSpecDefault {

  private val index: IndexName = IndexName("example-test-repositories")

  private val organization = "zio"

  private def repository(n: Int): GitHubRepo =
    GitHubRepo(
      id = n.toString,
      organization = organization,
      name = s"zio-repo-$n",
      url = s"https://github.com/zio/zio-repo-$n",
      description = s"Repository number $n",
      lastCommitAt = LocalDateTime.of(2026, 1, n, 12, 0),
      stars = n * 10,
      forks = n
    )

  private val fixtures: Chunk[GitHubRepo] = Chunk.fromIterable(1 to 15).map(repository)

  private val newRepository: GitHubRepo = repository(20)

  def spec: Spec[TestEnvironment & Scope, Any] =
    (suite("Repositories routes")(
      suite("GET /api/repositories")(
        test("returns the first 10 repositories by default") {
          for {
            response     <- send(Request.get(url("/api/repositories")))
            repositories <- bodyAs[Chunk[GitHubRepo]](response)
          } yield assertTrue(response.status == Status.Ok, repositories.size == 10)
        },
        test("pages the repositories with offset and limit") {
          for {
            all  <- send(Request.get(url("/api/repositories?limit=100"))).flatMap(bodyAs[Chunk[GitHubRepo]])
            rest <- send(Request.get(url("/api/repositories?offset=10&limit=10"))).flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(all.map(_.id).toSet == fixtures.map(_.id).toSet, rest.size == 5)
        },
        test("rejects invalid paging parameters") {
          for {
            notInt   <- send(Request.get(url("/api/repositories?limit=abc")))
            negative <- send(Request.get(url("/api/repositories?offset=-1")))
            tooFar   <- send(Request.get(url("/api/repositories?offset=9995&limit=10")))
            reason   <- bodyString(notInt)
          } yield assertTrue(
            notInt.status == Status.BadRequest,
            negative.status == Status.BadRequest,
            tooFar.status == Status.BadRequest,
            reason.contains("'limit' must be an integer")
          )
        }
      ),
      suite("GET /api/repositories/{organization}/{id}")(
        test("returns an existing repository") {
          for {
            response   <- send(Request.get(url("/api/repositories/zio/7")))
            repository <- bodyAs[GitHubRepo](response)
          } yield assertTrue(response.status == Status.Ok, repository == fixtures(6))
        },
        test("returns 404 for a non-existing repository") {
          for {
            response <- send(Request.get(url("/api/repositories/zio/100")))
            reason   <- bodyString(response)
          } yield assertTrue(response.status == Status.NotFound, reason.contains("Repository 100 does not exist."))
        }
      ),
      suite("POST /api/repositories")(
        test("creates a repository, and returns 409 with an error body if it already exists") {
          for {
            created   <- send(Request.post(url("/api/repositories"), Body.fromString(newRepository.toJson)))
            duplicate <- send(Request.post(url("/api/repositories"), Body.fromString(newRepository.toJson)))
            reason    <- bodyString(duplicate)
            stored    <- send(Request.get(url("/api/repositories/zio/20"))).flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(
            created.status == Status.Created,
            duplicate.status == Status.Conflict,
            duplicate.header(Header.ContentType).exists(_.mediaType == MediaType.application.json),
            reason == """{"errors":{"body":["Repository 20 already exists."]}}""",
            stored == newRepository
          )
        },
        test("creates a repository without a description") {
          val body = newRepository.toJson.replace(""""description":"Repository number 20",""", "")
          for {
            created <- send(Request.post(url("/api/repositories"), Body.fromString(body)))
            stored  <- send(Request.get(url("/api/repositories/zio/20"))).flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(created.status == Status.Created, stored == newRepository.copy(description = ""))
        },
        test("rejects an invalid body") {
          for {
            response <- send(Request.post(url("/api/repositories"), Body.fromString("""{"id":"1"}""")))
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("PUT /api/repositories/{organization}/{id}")(
        test("updates a repository") {
          val updated = fixtures(0).copy(stars = 1000)
          for {
            response <- send(Request.put(url("/api/repositories/zio/1"), Body.fromString(updated.toJson)))
            stored   <- send(Request.get(url("/api/repositories/zio/1"))).flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(response.status == Status.Ok, stored == updated)
        },
        test("rejects a body whose ID or organization does not match the path") {
          val body = Body.fromString(fixtures(0).toJson)
          for {
            wrongId           <- send(Request.put(url("/api/repositories/zio/2"), body))
            wrongOrganization <- send(Request.put(url("/api/repositories/lambdaworks/1"), body))
          } yield assertTrue(wrongId.status == Status.BadRequest, wrongOrganization.status == Status.BadRequest)
        }
      ),
      suite("POST /api/repositories/{organization}/bulk-upsert")(
        test("creates and updates repositories") {
          val batch = Chunk(fixtures(0).copy(stars = 1000), newRepository)
          for {
            response <- send(Request.post(url("/api/repositories/zio/bulk-upsert"), Body.fromString(batch.toJson)))
            first    <- send(Request.get(url("/api/repositories/zio/1"))).flatMap(bodyAs[GitHubRepo])
            created  <- send(Request.get(url("/api/repositories/zio/20"))).flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(response.status == Status.NoContent, first.stars == 1000, created == newRepository)
        },
        test("rejects repositories of another organization than the path") {
          val batch = Chunk(newRepository, repository(21).copy(organization = "lambdaworks"))
          for {
            response <- send(Request.post(url("/api/repositories/zio/bulk-upsert"), Body.fromString(batch.toJson)))
            reason   <- bodyString(response)
            stored   <- send(Request.get(url("/api/repositories/zio/20")))
          } yield assertTrue(
            response.status == Status.BadRequest,
            reason.contains("IDs: 21."),
            stored.status == Status.NotFound
          )
        },
        test("reports the repositories that could not be stored") {
          val batch = Chunk(newRepository, repository(21))
          for {
            _        <- blockWrites
            response <- send(Request.post(url("/api/repositories/zio/bulk-upsert"), Body.fromString(batch.toJson)))
            reason   <- bodyString(response)
          } yield assertTrue(
            response.status == Status.InternalServerError,
            reason == """{"errors":{"body":["Failed to store the repositories with IDs: 20, 21."]}}"""
          )
        }
      ),
      suite("POST /api/repositories/search")(
        test("finds repositories by an integer field") {
          val criteria = """{"IntCriteria":{"field":"Stars","operator":"GreaterThan","value":100}}"""
          for {
            found <- send(Request.post(url("/api/repositories/search"), Body.fromString(criteria)))
                       .flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(found.map(_.id).toSet == Set("11", "12", "13", "14", "15"))
        },
        test("finds repositories by a date field") {
          val criteria =
            """{"DateCriteria":{"field":"LastCommitAt","operator":"LessThan","value":"2026-01-03T00:00:00"}}"""
          for {
            found <- send(Request.post(url("/api/repositories/search"), Body.fromString(criteria)))
                       .flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(found.map(_.id).toSet == Set("1", "2"))
        },
        test("combines criteria on string fields") {
          val criteria =
            """{"CompoundCriteria":{"operator":"And","filters":[
              |  {"StringCriteria":{"field":"Name","operator":"StartsWith","value":"zio-repo-1"}},
              |  {"CompoundCriteria":{"operator":"Not","filters":[
              |    {"StringCriteria":{"field":"Id","operator":"Pattern","value":"1?"}}
              |  ]}}
              |]}}""".stripMargin
          for {
            found <- send(Request.post(url("/api/repositories/search?limit=100"), Body.fromString(criteria)))
                       .flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(found.map(_.id) == Chunk("1"))
        },
        test("finds repositories by a word of their description") {
          val criteria = """{"StringCriteria":{"field":"Description","operator":"Contains","value":"numb"}}"""
          for {
            found <- send(Request.post(url("/api/repositories/search?limit=100"), Body.fromString(criteria)))
                       .flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(found.size == 15)
        },
        test("rejects invalid criteria") {
          for {
            response <- send(Request.post(url("/api/repositories/search"), Body.fromString("""{"Unknown":{}}""")))
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("DELETE /api/repositories/{organization}/{id}")(
        test("deletes a repository, and returns 404 if it does not exist") {
          for {
            deleted  <- send(Request.delete(url("/api/repositories/zio/1")))
            again    <- send(Request.delete(url("/api/repositories/zio/1")))
            afterGet <- send(Request.get(url("/api/repositories/zio/1")))
          } yield assertTrue(
            deleted.status == Status.NoContent,
            again.status == Status.NotFound,
            afterGet.status == Status.NotFound
          )
        }
      ),
      suite("Elasticsearch failures")(
        test("are logged and returned without their details") {
          for {
            _        <- blockWrites
            response <- send(Request.put(url("/api/repositories/zio/1"), Body.fromString(fixtures(0).toJson)))
            reason   <- bodyString(response)
            logs     <- ZTestLogger.logOutput
          } yield assertTrue(
            response.status == Status.BadGateway,
            reason == """{"errors":{"body":["Elasticsearch refused the request."]}}""",
            logs.exists(_.cause.prettyPrint.contains("cluster_block_exception"))
          )
        },
        test("return 503 if Elasticsearch is not reachable") {
          val unreachable =
            ZLayer.succeed(ElasticConfig("localhost", 1)) >>> ElasticExecutor.live >>> Elasticsearch.layer
          (for {
            elasticsearch <- ZIO.service[Elasticsearch]
            routes         = Repositories.routes(RepositoriesElasticsearch(elasticsearch, index))
            response      <- ZIO.scoped[Any](routes.runZIO(Request.get(url("/api/repositories"))))
            reason        <- bodyString(response)
          } yield assertTrue(
            response.status == Status.ServiceUnavailable,
            reason.contains("Elasticsearch is not reachable.")
          )).provideSome[SttpClient](unreachable)
        }
      )
    ) @@ before(reset) @@ sequential @@ withLiveClock @@ timeout(2.minutes)).provideShared(testLayer)

  private val testLayer: TaskLayer[SttpClient & RepositoriesElasticsearch] =
    HttpClientZioBackend.layer() >+>
      (ElasticExecutor.local >>> Elasticsearch.layer >>> ZLayer.fromFunction(RepositoriesElasticsearch(_, index)))

  /**
   * Creates the index again with the fixtures. The bulk request waits for a refresh, so they can be searched at once.
   */
  private def reset: RIO[RepositoriesElasticsearch, Unit] =
    ZIO.serviceWithZIO[RepositoriesElasticsearch](repositories =>
      repositories.recreateIndex *> repositories.createAll(organization, fixtures)
    )

  /**
   * Makes Elasticsearch reject writes to the index. Deleting it in [[reset]] removes the block.
   */
  private def blockWrites: RIO[SttpClient, Unit] =
    ZIO.serviceWithZIO[SttpClient](
      basicRequest
        .put(uri"http://localhost:9200/${index.toString}/_settings")
        .contentType("application/json")
        .body("""{"index.blocks.write":true}""")
        .send(_)
        .unit
    )

  private def send(request: Request): URIO[RepositoriesElasticsearch, Response] =
    ZIO.serviceWithZIO[RepositoriesElasticsearch](repositories =>
      ZIO.scoped[Any](Repositories.routes(repositories).runZIO(request))
    )

  private def url(path: String): URL =
    URL.decode(path).toOption.get

  private def bodyString(response: Response): Task[String] =
    response.body.asString

  private def bodyAs[A](response: Response)(implicit schema: Schema[A]): Task[A] =
    bodyString(response).flatMap(body =>
      ZIO.fromEither(JsonDecoder.decode(schema, body, JsonCodecConfig.default)).mapError(e => new Exception(e.message))
    )

  private implicit val chunkSchema: Schema[Chunk[GitHubRepo]] = Schema.chunk(GitHubRepo.schema)
}
