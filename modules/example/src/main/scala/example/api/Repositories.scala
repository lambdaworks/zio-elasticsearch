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

import example.{ArchivedUpdate, GitHubRepo, MultiGetResults, RepositoriesElasticsearch}
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome}
import zio.http._
import zio.json.EncoderOps
import zio.schema.Schema
import zio.{Chunk, IO, ZIO}

import java.time.LocalDateTime

/**
 * The routes that read and write repositories by ID, or change many of them with one request.
 */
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
          found(repositories, organization, id).map(repository => Response.json(repository.toJson))
      },
      Method.HEAD / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          repositories
            .exists(organization, id)
            .orErrorResponse
            .map(exists => Response.status(if (exists) Status.Ok else Status.NotFound))
      },
      Method.POST / BasePath / string("organization") / "multi-get" -> handler { (organization: String, req: Request) =>
        for {
          ids     <- req.bodyAs(Schema.chunk(Schema[String]))
          id      <- ZIO.fromOption(ids.headOption).orElseFail(badRequest("At least one ID is required."))
          results <- repositories.findAllById(organization, id, ids.tail).orErrorResponse
          found    = MultiGetResults(results.flatten, ids.zip(results).collect { case (id, None) => id })
        } yield Response.json(found.toJson)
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
      Method.PUT / BasePath / string("organization") / string("id") / "archived" -> handler {
        (organization: String, id: String, req: Request) =>
          for {
            update     <- req.bodyAs[ArchivedUpdate]
            updated    <- repositories.setArchived(organization, id, update.archived).orErrorResponse
            _          <- ZIO.fail(notFound(id)).unless(updated)
            repository <- found(repositories, organization, id)
          } yield Response.json(repository.toJson)
      },
      Method.POST / BasePath / string("organization") / string("id") / "stars" -> handler {
        (organization: String, id: String, req: Request) =>
          for {
            count      <- req.intParam("count", default = 1, max = 1000)
            updated    <- repositories.addStars(organization, id, count).orErrorResponse
            _          <- ZIO.fail(notFound(id)).unless(updated)
            repository <- found(repositories, organization, id)
          } yield Response.json(repository.toJson)
      },
      Method.POST / BasePath / "archive-inactive" -> handler { (req: Request) =>
        for {
          before <- req.requiredParam("before")
          since  <- ZIO
                     .attempt(LocalDateTime.parse(before))
                     .orElseFail(badRequest(s"'before' must be a date and time, e.g. 2024-01-01T00:00:00."))
          outcome <- repositories.archiveInactive(since).orErrorResponse
        } yield Response.json(outcome.toJson)
      },
      Method.DELETE / BasePath / "archived" -> handler { (_: Request) =>
        repositories.deleteArchived.orErrorResponse.map(outcome => Response.json(outcome.toJson))
      },
      Method.DELETE / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          repositories.remove(organization, id).orErrorResponse.flatMap {
            case DeletionOutcome.Deleted  => ZIO.succeed(Response.status(Status.NoContent))
            case DeletionOutcome.NotFound => ZIO.fail(notFound(id))
          }
      },
      Method.POST / BasePath / "refresh" -> handler { (_: Request) =>
        repositories.refresh.orErrorResponse.as(Response.status(Status.NoContent))
      }
    )

  private def found(
    repositories: RepositoriesElasticsearch,
    organization: String,
    id: String
  ): IO[Response, GitHubRepo] =
    repositories.findById(organization, id).orErrorResponse.someOrFail(notFound(id))

  private def notFound(id: String): Response =
    errorResponse(Status.NotFound, s"Repository $id does not exist.")

  private def organizationMismatch(ids: Chunk[String]): Response =
    badRequest(
      s"The organization provided in the path does not match the one of the repositories with IDs: ${ids.mkString(", ")}."
    )

}
