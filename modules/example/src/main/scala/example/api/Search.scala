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

import example.{GitHubRepo, RepositoriesElasticsearch, SortField, SortedPage}
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.{ElasticQuery, StreamConfig}
import zio.http._
import zio.json.ast.Json
import zio.json.{DecoderOps, EncoderOps}
import zio.stream.ZStream
import zio.{IO, ZIO}

import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64

import CompoundOperator._
import FilterOperator._
import StringFilterOperator._

/**
 * The routes that search and aggregate repositories.
 */
object Search {

  private final val BasePath = Root / "api" / "repositories"

  private final val MaxSize = 100

  private final val NdJson = MediaType("application", "x-ndjson")

  def routes(repositories: RepositoriesElasticsearch): Routes[Any, Response] =
    Routes(
      Method.POST / BasePath / "search" -> handler { (req: Request) =>
        for {
          criteria <- req.bodyAs[Criteria]
          page     <- req.page
          results  <- repositories.search(query(criteria), page.offset, page.limit).orErrorResponse
        } yield Response.json(results.toJson)
      },
      Method.GET / BasePath / "full-text" -> handler { (req: Request) =>
        for {
          text  <- req.requiredParam("q")
          size  <- req.intParam("size", default = 10, max = MaxSize)
          found <- repositories.searchText(text, size).orErrorResponse
        } yield Response.json(found.toJson)
      },
      Method.GET / BasePath / "query-string" -> handler { (req: Request) =>
        for {
          text  <- req.requiredParam("q")
          size  <- req.intParam("size", default = 10, max = MaxSize)
          found <- repositories.searchSimpleQueryString(text, size).orErrorResponse
        } yield Response.json(found.toJson)
      },
      Method.GET / BasePath / "sorted" -> handler { (req: Request) =>
        for {
          by <- ZIO
                  .fromOption(SortField.fromString(req.param("by").getOrElse("stars")))
                  .orElseFail(badRequest("'by' must be one of: stars, forks, lastCommitAt."))
          size  <- req.intParam("size", default = 10, max = MaxSize)
          after <- ZIO.foreach(req.param("after"))(decodeCursor)
          page  <- repositories.sorted(by, after, size).orErrorResponse
        } yield Response.json(SortedPage(page._1, page._2.map(encodeCursor)).toJson)
      },
      Method.GET / BasePath / "export" -> handler { (req: Request) =>
        for {
          pageSize <- req.intParam("pageSize", default = 100, max = 1000)
          config   <- req.param("mode").getOrElse("scroll") match {
                      case "scroll"       => ZIO.succeed(StreamConfig.Scroll.withPageSize(pageSize))
                      case "search-after" => ZIO.succeed(StreamConfig.SearchAfter.withPageSize(pageSize))
                      case _              => ZIO.fail(badRequest("'mode' must be one of: scroll, search-after."))
                    }
          lines = repositories.streamAll(config).map(_.toJson + "\n").tapErrorCause(ZIO.logErrorCause(_))
        } yield Response(
          headers = Headers(Header.ContentType(NdJson)),
          body = Body.fromCharSequenceStreamChunked(lines: ZStream[Any, Throwable, CharSequence])
        )
      },
      Method.GET / BasePath / "count" -> handler { (req: Request) =>
        repositories
          .count(req.param("language"))
          .orErrorResponse
          .map(count => Response.json(Json.Obj("count" -> Json.Num(count)).toJson))
      },
      Method.GET / BasePath / "statistics" -> handler { (_: Request) =>
        repositories.statistics.orErrorResponse.map(statistics => Response.json(statistics.toJson))
      },
      Method.GET / BasePath / "overview" -> handler { (req: Request) =>
        for {
          size     <- req.intParam("size", default = 5, max = MaxSize)
          overview <- repositories.overview(size).orErrorResponse
        } yield Response.json(overview.toJson)
      }
    )

  /**
   * The cursor is the `search_after` value (a JSON array of sort values), Base64-encoded so it fits a query parameter.
   */
  private def encodeCursor(sortValues: Json): String =
    Base64.getUrlEncoder.withoutPadding.encodeToString(sortValues.toJson.getBytes(UTF_8))

  private def decodeCursor(cursor: String): IO[Response, Json] =
    ZIO
      .attempt(new String(Base64.getUrlDecoder.decode(cursor), UTF_8))
      .flatMap(json => ZIO.fromEither(json.fromJson[Json.Arr]))
      .orElseFail(badRequest("'after' must be the 'next' value of a previous page."))

  /**
   * Builds the query for the criteria with the type-safe accessors of [[GitHubRepo]], so a query on a field of the
   * wrong type, e.g. a range of dates on `stars`, does not compile.
   */
  private def query(criteria: Criteria): ElasticQuery[GitHubRepo] =
    criteria match {
      case CompoundCriteria(operator, filters) =>
        val queries = filters.map(query)
        operator match {
          case And => ElasticQuery.must(queries: _*)
          case Not => ElasticQuery.mustNot(queries: _*)
          case Or  => ElasticQuery.should(queries: _*)
        }
      case DateCriteria(LastCommitAt, operator, value) =>
        operator match {
          case GreaterThan => ElasticQuery.range(GitHubRepo.lastCommitAt).gt(value)
          case LessThan    => ElasticQuery.range(GitHubRepo.lastCommitAt).lt(value)
          case EqualTo     => ElasticQuery.term(GitHubRepo.lastCommitAt, value)
        }
      case IntCriteria(filter, operator, value) =>
        val field = filter match {
          case IntFilter.Stars => GitHubRepo.stars
          case IntFilter.Forks => GitHubRepo.forks
        }
        operator match {
          case GreaterThan => ElasticQuery.range(field).gt(value)
          case LessThan    => ElasticQuery.range(field).lt(value)
          case EqualTo     => ElasticQuery.term(field, value)
        }
      case StringCriteria(filter, operator, value) =>
        val field = filter match {
          case StringFilter.Id           => GitHubRepo.id
          case StringFilter.Organization => GitHubRepo.organization
          case StringFilter.Name         => GitHubRepo.name
          case StringFilter.Url          => GitHubRepo.url
          case StringFilter.Description  => GitHubRepo.description
          case StringFilter.Language     => GitHubRepo.language
        }
        operator match {
          case Contains   => ElasticQuery.contains(field, value)
          case StartsWith => ElasticQuery.startsWith(field, value)
          case Pattern    => ElasticQuery.wildcard(field, value)
        }
    }
}
