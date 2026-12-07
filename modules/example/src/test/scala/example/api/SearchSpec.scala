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

import example._
import zio._
import zio.elasticsearch.IndexName
import zio.http._
import zio.json.EncoderOps
import zio.test._

object SearchSpec extends RoutesSpec {

  val index: IndexName = IndexName("example-test-search")

  def spec: Spec[TestEnvironment & Scope, Any] =
    routesSuite("Search routes")(
      suite("POST /api/repositories/search")(
        test("finds repositories by an integer field, and counts them per language") {
          val criteria = """{"IntCriteria":{"field":"Stars","operator":"GreaterThan","value":100}}"""
          for {
            results <- post("/api/repositories/search", criteria).flatMap(bodyAs[SearchResults])
          } yield assertTrue(
            results.total == 5L,
            results.repositories.map(_.id).toSet == Set("11", "12", "13", "14", "15"),
            results.languages == Chunk(BucketCount("Scala", 3), BucketCount("Java", 1))
          )
        },
        test("finds repositories by a date field") {
          val criteria =
            """{"DateCriteria":{"field":"LastCommitAt","operator":"LessThan","value":"2026-01-03T00:00:00"}}"""
          for {
            results <- post("/api/repositories/search", criteria).flatMap(bodyAs[SearchResults])
          } yield assertTrue(results.repositories.map(_.id).toSet == Set("1", "2"))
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
            results <- post("/api/repositories/search?limit=100", criteria).flatMap(bodyAs[SearchResults])
          } yield assertTrue(results.repositories.map(_.id) == Chunk("1"))
        },
        test("finds repositories by a word of their description, and pages them") {
          val criteria = """{"StringCriteria":{"field":"Description","operator":"Contains","value":"numb"}}"""
          for {
            results <- post("/api/repositories/search?offset=10", criteria).flatMap(bodyAs[SearchResults])
          } yield assertTrue(results.total == 15L, results.repositories.size == 5)
        },
        test("rejects invalid criteria") {
          for {
            response <- post("/api/repositories/search", """{"Unknown":{}}""")
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("GET /api/repositories/full-text")(
        test("ranks the repositories by relevance and stars, with the highlighted description") {
          val repositories = Chunk(
            newRepository.copy(id = "20", name = "zio-json", description = "A fast JSON library", stars = 10),
            newRepository.copy(id = "21", name = "zio-schema", description = "Schemas, also for JSON", stars = 1000)
          )
          for {
            _     <- post("/api/repositories/zio/bulk-upsert", repositories.toJson)
            found <- get("/api/repositories/full-text?q=json").flatMap(bodyAs[Chunk[FoundRepository]])
          } yield assertTrue(
            found.map(_.id).toSet == Set("20", "21"),
            found.forall(_.score.exists(_ > 0)),
            found.find(_.id == "21").exists(_.highlights == Chunk("Schemas, also for <em>JSON</em>"))
          )
        },
        test("matches a word of the name with a typo") {
          for {
            found <- get("/api/repositories/full-text?q=rpeo").flatMap(bodyAs[Chunk[FoundRepository]])
          } yield assertTrue(found.size == 10, found.forall(_.highlights.isEmpty))
        },
        test("requires the text") {
          for {
            response <- get("/api/repositories/full-text")
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("GET /api/repositories/query-string")(
        test("supports the simple query string syntax") {
          for {
            found <- get("/api/repositories/query-string?q=number%20%2B(7%20%7C%208)")
                       .flatMap(bodyAs[Chunk[GitHubRepo]])
          } yield assertTrue(found.map(_.id).toSet == Set("7", "8"))
        }
      ),
      suite("GET /api/repositories/sorted")(
        test("reads all repositories a page at a time with search_after") {
          def readFrom(
            cursor: Option[String],
            acc: Chunk[GitHubRepo]
          ): RIO[RepositoriesElasticsearch, Chunk[GitHubRepo]] =
            get(s"/api/repositories/sorted?by=forks&size=4${cursor.fold("")(c => s"&after=$c")}")
              .flatMap(bodyAs[SortedPage])
              .flatMap { page =>
                val read = acc ++ page.repositories
                page.next.fold[RIO[RepositoriesElasticsearch, Chunk[GitHubRepo]]](ZIO.succeed(read))(next =>
                  readFrom(Some(next), read)
                )
              }
          for {
            all <- readFrom(None, Chunk.empty)
          } yield assertTrue(all == fixtures.reverse)
        },
        test("rejects an unknown field or cursor") {
          for {
            field  <- get("/api/repositories/sorted?by=name")
            cursor <- get("/api/repositories/sorted?after=abc")
          } yield assertTrue(field.status == Status.BadRequest, cursor.status == Status.BadRequest)
        }
      ),
      suite("GET /api/repositories/export")(
        test("streams all repositories as NDJSON, with scroll or search_after") {
          for {
            scroll      <- get("/api/repositories/export?pageSize=4")
            searchAfter <- get("/api/repositories/export?mode=search-after&pageSize=4")
            lines       <- ZIO.foreach(Chunk(scroll, searchAfter))(bodyString(_).map(_.linesIterator.toList))
            ids         <-
              ZIO.foreach(Chunk.fromIterable(lines.flatten))(line => bodyAs[GitHubRepo](Response.json(line)).map(_.id))
          } yield assertTrue(
            scroll.header(Header.ContentType).exists(_.mediaType.subType == "x-ndjson"),
            lines.map(_.size) == Chunk(15, 15),
            ids.toSet == fixtures.map(_.id).toSet
          )
        },
        test("rejects an unknown mode") {
          for {
            response <- get("/api/repositories/export?mode=all")
          } yield assertTrue(response.status == Status.BadRequest)
        }
      ),
      suite("Aggregations and counts")(
        test("GET /api/repositories/statistics aggregates the repositories") {
          for {
            statistics <- get("/api/repositories/statistics").flatMap(bodyAs[Statistics])
          } yield assertTrue(
            statistics.organizations == Chunk(
              OrganizationStatistics(
                organization = "zio",
                repositories = 15,
                totalStars = 1200.0,
                maxStars = Some(150.0),
                averageStars = Some(80.0),
                averageForks = Some(8.0)
              )
            ),
            statistics.languages == Chunk(BucketCount("Scala", 10), BucketCount("Java", 4)),
            statistics.activity == Chunk(BucketCount("2026", 15)),
            statistics.stars.map(_.count) == Chunk(0L, 9L, 6L, 0L)
          )
        },
        test("GET /api/repositories/statistics orders the organizations by their stars") {
          val starred = newRepository.copy(organization = "lambdaworks", stars = 5000)
          for {
            _          <- post("/api/repositories", starred.toJson)
            statistics <- get("/api/repositories/statistics").flatMap(bodyAs[Statistics])
          } yield assertTrue(
            statistics.organizations.map(org => (org.organization, org.repositories)) ==
              Chunk(("lambdaworks", 1L), ("zio", 15L))
          )
        },
        test("GET /api/repositories/count counts all repositories, or those of a language") {
          for {
            all  <- get("/api/repositories/count").flatMap(bodyString)
            java <- get("/api/repositories/count?language=Java").flatMap(bodyString)
          } yield assertTrue(all == """{"count":15}""", java == """{"count":4}""")
        },
        test("GET /api/repositories/overview runs two searches in one multi search request") {
          for {
            overview <- get("/api/repositories/overview?size=2").flatMap(bodyAs[Overview])
          } yield assertTrue(
            overview.mostStarred.map(_.id) == Chunk("15", "14"),
            overview.recentlyPushed.map(_.id) == Chunk("15", "14")
          )
        },
        test("POST /api/repositories/refresh refreshes the index") {
          for {
            response <- post("/api/repositories/refresh", "")
          } yield assertTrue(response.status == Status.NoContent)
        }
      )
    )
}
