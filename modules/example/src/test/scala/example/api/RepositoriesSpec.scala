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

import example.{ByQueryOutcome, GitHubRepo, MultiGetResults, RepositoriesElasticsearch}
import sttp.client4.httpclient.zio.SttpClient
import zio._
import zio.elasticsearch.{ElasticConfig, ElasticExecutor, Elasticsearch, IndexName}
import zio.http._
import zio.json.EncoderOps
import zio.test._

object RepositoriesSpec extends RoutesSpec {

  val index: IndexName = IndexName("example-test-repositories")

  def spec: Spec[TestEnvironment & Scope, Any] =
    routesSuite("Repositories routes")(
      suite("GET /api/repositories")(
        test("returns the first 10 repositories by default") {
          for {
            response     <- get("/api/repositories")
            repositories <- bodyAs[Chunk[GitHubRepo]](response)
          } yield assertTrue(response.status == Status.Ok, repositories.size == 10)
        },
        test("pages the repositories with offset and limit") {
          for {
            all  <- get("/api/repositories?limit=100").flatMap(bodyAs[Chunk[GitHubRepo]])
            rest <- get("/api/repositories?offset=10&limit=10").flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(all.map(_.id).toSet == fixtures.map(_.id).toSet, rest.size == 5)
        },
        test("rejects invalid paging parameters") {
          for {
            notInt   <- get("/api/repositories?limit=abc")
            negative <- get("/api/repositories?offset=-1")
            tooFar   <- get("/api/repositories?offset=9995&limit=10")
            reason   <- bodyString(notInt)
          } yield assertTrue(
            notInt.status == Status.BadRequest,
            negative.status == Status.BadRequest,
            tooFar.status == Status.BadRequest,
            reason.contains("'limit' must be an integer")
          )
        }
      ),
      suite("GET and HEAD /api/repositories/{organization}/{id}")(
        test("return an existing repository") {
          for {
            response   <- get("/api/repositories/zio/7")
            repository <- bodyAs[GitHubRepo](response)
            exists     <- send(Request.head(url("/api/repositories/zio/7")))
          } yield assertTrue(response.status == Status.Ok, repository == fixtures(6), exists.status == Status.Ok)
        },
        test("return 404 for a non-existing repository") {
          for {
            response <- get("/api/repositories/zio/100")
            reason   <- bodyString(response)
            exists   <- send(Request.head(url("/api/repositories/zio/100")))
          } yield assertTrue(
            response.status == Status.NotFound,
            reason.contains("Repository 100 does not exist."),
            exists.status == Status.NotFound
          )
        }
      ),
      suite("POST /api/repositories/{organization}/multi-get")(
        test("returns the found repositories and the missing IDs") {
          for {
            response <- post("/api/repositories/zio/multi-get", """["3","100","1"]""")
            results  <- bodyAs[MultiGetResults](response)
          } yield assertTrue(results == MultiGetResults(Chunk(fixtures(2), fixtures(0)), Chunk("100")))
        },
        test("rejects an empty list of IDs") {
          for {
            response <- post("/api/repositories/zio/multi-get", "[]")
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("POST /api/repositories")(
        test("creates a repository, and returns 409 with an error body if it already exists") {
          for {
            created   <- post("/api/repositories", newRepository.toJson)
            duplicate <- post("/api/repositories", newRepository.toJson)
            reason    <- bodyString(duplicate)
            stored    <- get("/api/repositories/zio/20").flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(
            created.status == Status.Created,
            duplicate.status == Status.Conflict,
            duplicate.header(Header.ContentType).exists(_.mediaType == MediaType.application.json),
            reason == """{"errors":{"body":["Repository 20 already exists."]}}""",
            stored == newRepository
          )
        },
        test("creates a repository without a description, language and archived flag") {
          val body = newRepository.toJson
            .replace(""""description":"Repository number 20",""", "")
            .replace(""""language":"Scala",""", "")
            .replace(""""archived":false,""", "")
          for {
            created <- post("/api/repositories", body)
            stored  <- get("/api/repositories/zio/20").flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(
            created.status == Status.Created,
            stored == newRepository.copy(description = "", language = "")
          )
        },
        test("rejects an invalid body") {
          for {
            response <- post("/api/repositories", """{"id":"1"}""")
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("PUT /api/repositories/{organization}/{id}")(
        test("updates a repository") {
          val updated = fixtures(0).copy(stars = 1000)
          for {
            response <- put("/api/repositories/zio/1", updated.toJson)
            stored   <- get("/api/repositories/zio/1").flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(response.status == Status.Ok, stored == updated)
        },
        test("rejects a body whose ID or organization does not match the path") {
          for {
            wrongId           <- put("/api/repositories/zio/2", fixtures(0).toJson)
            wrongOrganization <- put("/api/repositories/lambdaworks/1", fixtures(0).toJson)
          } yield assertTrue(wrongId.status == Status.BadRequest, wrongOrganization.status == Status.BadRequest)
        }
      ),
      suite("Partial updates")(
        test("PUT .../archived only changes whether a repository is archived") {
          for {
            response <- put("/api/repositories/zio/2/archived", """{"archived":true}""")
            updated  <- bodyAs[GitHubRepo](response)
            missing  <- put("/api/repositories/zio/100/archived", """{"archived":true}""")
          } yield assertTrue(updated == fixtures(1).copy(archived = true), missing.status == Status.NotFound)
        },
        test("POST .../stars adds stars with a script") {
          for {
            once    <- post("/api/repositories/zio/2/stars", "")
            twice   <- post("/api/repositories/zio/2/stars?count=5", "").flatMap(bodyAs[GitHubRepo])
            missing <- post("/api/repositories/zio/100/stars", "")
          } yield assertTrue(once.status == Status.Ok, twice.stars == 26, missing.status == Status.NotFound)
        }
      ),
      suite("Updates and deletes by query")(
        test("archive the inactive repositories, then delete the archived ones") {
          for {
            archived <- post("/api/repositories/archive-inactive?before=2026-01-04T00:00:00", "")
                          .flatMap(bodyAs[ByQueryOutcome])
            again <- post("/api/repositories/archive-inactive?before=2026-01-04T00:00:00", "")
                       .flatMap(bodyAs[ByQueryOutcome])
            first     <- get("/api/repositories/zio/1").flatMap(bodyAs[GitHubRepo])
            deleted   <- delete("/api/repositories/archived").flatMap(bodyAs[ByQueryOutcome])
            remaining <- get("/api/repositories?limit=100").flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(
            archived == ByQueryOutcome(3, 3),
            again == ByQueryOutcome(0, 0),
            first.archived,
            deleted == ByQueryOutcome(3, 3),
            remaining.map(_.id).toSet == fixtures.drop(3).map(_.id).toSet
          )
        },
        test("rejects a missing or invalid date") {
          for {
            missing <- post("/api/repositories/archive-inactive", "")
            invalid <- post("/api/repositories/archive-inactive?before=yesterday", "")
          } yield assertTrue(missing.status == Status.BadRequest, invalid.status == Status.BadRequest)
        }
      ),
      suite("POST /api/repositories/{organization}/bulk-upsert")(
        test("creates and updates repositories") {
          val batch = Chunk(fixtures(0).copy(stars = 1000), newRepository)
          for {
            response <- post("/api/repositories/zio/bulk-upsert", batch.toJson)
            first    <- get("/api/repositories/zio/1").flatMap(bodyAs[GitHubRepo])
            created  <- get("/api/repositories/zio/20").flatMap(bodyAs[GitHubRepo])
          } yield assertTrue(response.status == Status.NoContent, first.stars == 1000, created == newRepository)
        },
        test("rejects repositories of another organization than the path") {
          val batch = Chunk(newRepository, repository(21).copy(organization = "lambdaworks"))
          for {
            response <- post("/api/repositories/zio/bulk-upsert", batch.toJson)
            reason   <- bodyString(response)
            stored   <- get("/api/repositories/zio/20")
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
            response <- post("/api/repositories/zio/bulk-upsert", batch.toJson)
            reason   <- bodyString(response)
          } yield assertTrue(
            response.status == Status.InternalServerError,
            reason == """{"errors":{"body":["Failed to store the repositories with IDs: 20, 21."]}}"""
          )
        }
      ),
      suite("DELETE /api/repositories/{organization}/{id}")(
        test("deletes a repository, and returns 404 if it does not exist") {
          for {
            deleted  <- delete("/api/repositories/zio/1")
            again    <- delete("/api/repositories/zio/1")
            afterGet <- get("/api/repositories/zio/1")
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
            response <- put("/api/repositories/zio/1", fixtures(0).toJson)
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
    )
}
