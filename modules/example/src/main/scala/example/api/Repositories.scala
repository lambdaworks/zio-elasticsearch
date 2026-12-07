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
import zio.elasticsearch.ElasticQuery
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome}
import zio.http._
import zio.json.EncoderOps
import zio.schema.Schema
import zio.{Chunk, ZIO}

import CompoundOperator._
import FilterOperator._
import StringFilterOperator._

object Repositories {

  private final val BasePath = Root / "api" / "repositories"

  def routes(repositories: RepositoriesElasticsearch): Routes[Any, Response] =
    Routes(
      Method.GET / BasePath -> handler { (req: Request) =>
        for {
          page  <- req.page
          found <- repositories.findAll(page.offset, page.limit).orErrorResponse
        } yield Response.json(found.toJson)
      },
      Method.GET / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          repositories
            .findById(organization, id)
            .orErrorResponse
            .someOrFail(notFound(id))
            .map(repository => Response.json(repository.toJson))
      },
      Method.POST / BasePath -> handler { (req: Request) =>
        for {
          repository <- req.bodyAs[GitHubRepo]
          outcome    <- repositories.create(repository).orErrorResponse
          response   <- outcome match {
                        case CreationOutcome.Created =>
                          ZIO.succeed(Response.json(repository.toJson).status(Status.Created))
                        case CreationOutcome.AlreadyExists =>
                          ZIO.fail(errorResponse(Status.Conflict, s"Repository ${repository.id} already exists."))
                      }
        } yield response
      },
      Method.POST / BasePath / string("organization") / "bulk-upsert" -> handler {
        (organization: String, req: Request) =>
          for {
            batch <- req.bodyAs(Schema.chunk(GitHubRepo.schema))
            others = batch.filter(_.organization != organization).map(_.id)
            _     <- ZIO.fail(organizationMismatch(others)).when(others.nonEmpty)
            _     <- repositories.upsertAll(organization, batch).orErrorResponse
          } yield Response.status(Status.NoContent)
      },
      Method.POST / BasePath / "search" -> handler { (req: Request) =>
        for {
          criteria <- req.bodyAs[Criteria]
          page     <- req.page
          found    <- repositories.search(query(criteria), page.offset, page.limit).orErrorResponse
        } yield Response.json(found.toJson)
      },
      Method.PUT / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, req: Request) =>
          for {
            repository <- req.bodyAs[GitHubRepo]
            _          <- ZIO
                   .fail(badRequest("The ID provided in the path does not match the ID from the body."))
                   .when(repository.id != id)
            _ <- ZIO
                   .fail(badRequest("The organization provided in the path does not match the one from the body."))
                   .when(repository.organization != organization)
            _ <- repositories.upsert(repository).orErrorResponse
          } yield Response.json(repository.toJson)
      },
      Method.DELETE / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          repositories.remove(organization, id).orErrorResponse.flatMap {
            case DeletionOutcome.Deleted  => ZIO.succeed(Response.status(Status.NoContent))
            case DeletionOutcome.NotFound => ZIO.fail(notFound(id))
          }
      }
    )

  private def notFound(id: String): Response =
    errorResponse(Status.NotFound, s"Repository $id does not exist.")

  private def organizationMismatch(ids: Chunk[String]): Response =
    badRequest(
      s"The organization provided in the path does not match the one of the repositories with IDs: ${ids.mkString(", ")}."
    )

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
        }
        operator match {
          case Contains   => ElasticQuery.contains(field, value)
          case StartsWith => ElasticQuery.startsWith(field, value)
          case Pattern    => ElasticQuery.wildcard(field, value)
        }
    }
}
