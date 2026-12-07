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

import example.RepositoryError.{BulkItemsFailed, ElasticsearchError, InvalidRouting}
import example.{GitHubRepo, RepositoriesElasticsearch, RepositoryError}
import zio.elasticsearch._
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome}
import zio.http.Status.{
  BadRequest => HttpBadRequest,
  Conflict => HttpConflict,
  Created => HttpCreated,
  InternalServerError => HttpInternalServerError,
  NoContent => HttpNoContent,
  NotFound => HttpNotFound
}
import zio.http.{Method, _}
import zio.json.EncoderOps
import zio.schema.Schema
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}
import zio.{Cause, Chunk, UIO, ZIO}

import CompoundOperator._
import FilterOperator._

object Repositories {

  private final val BasePath = Root / "api" / "repositories"

  private def badRequest(reason: String): Response =
    Response.json(ErrorResponse.fromReasons(reason).toJson).status(HttpBadRequest)

  private def internalServerError(reason: String): Response =
    Response.json(ErrorResponse.fromReasons(reason).toJson).status(HttpInternalServerError)

  private def handleRepositoryError(error: RepositoryError): UIO[Response] =
    error match {
      case InvalidRouting(message) =>
        ZIO.succeed(badRequest(s"Invalid routing value: $message"))
      case BulkItemsFailed(failures) =>
        ZIO
          .logError(error.getMessage)
          .as(internalServerError(s"Failed to store the repositories with IDs: ${failures.map(_._1).mkString(", ")}."))
      case ElasticsearchError(cause) =>
        ZIO
          .logErrorCause("Elasticsearch operation failed.", Cause.fail(cause))
          .as(internalServerError("Elasticsearch operation failed."))
    }

  final val routes: Routes[RepositoriesElasticsearch, Nothing] =
    Routes(
      Method.GET / BasePath -> handler { (req: Request) =>
        req.page match {
          case Left(reason) =>
            ZIO.succeed(badRequest(reason))
          case Right((offset, limit)) =>
            RepositoriesElasticsearch
              .findAll(offset, limit)
              .map(repositories => Response.json(repositories.toJson))
              .catchAll(handleRepositoryError)
        }
      },
      Method.GET / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          RepositoriesElasticsearch
            .findById(organization, id)
            .map {
              case Some(r) =>
                Response.json(r.toJson)
              case None =>
                Response.json(ErrorResponse.fromReasons(s"Repository $id does not exist.").toJson).status(HttpNotFound)
            }
            .catchAll(handleRepositoryError)
      },
      Method.POST / BasePath -> handler { (req: Request) =>
        req.body.asString
          .map(JsonDecoder.decode[GitHubRepo](GitHubRepo.schema, _, JsonCodecConfig.default))
          .flatMap {
            case Left(e) =>
              ZIO.succeed(badRequest(e.message))
            case Right(repo) =>
              RepositoriesElasticsearch
                .create(repo)
                .map {
                  case CreationOutcome.Created =>
                    Response.json(repo.toJson).status(HttpCreated)
                  case CreationOutcome.AlreadyExists =>
                    Response
                      .json(ErrorResponse.fromReasons(s"Repository ${repo.id} already exists.").toJson)
                      .status(HttpConflict)
                }
                .catchAll(handleRepositoryError)
          }
      }.orDie,
      Method.POST / BasePath / string("organization") / "bulk-upsert" -> handler {
        (organization: String, req: Request) =>
          req.body.asString
            .map(JsonDecoder.decode[Chunk[GitHubRepo]](Schema.chunk(GitHubRepo.schema), _, JsonCodecConfig.default))
            .flatMap {
              case Left(jsonError) =>
                ZIO.succeed(badRequest(jsonError.message))
              case Right(repositories) if repositories.exists(_.organization != organization) =>
                val ids = repositories.filter(_.organization != organization).map(_.id).mkString(", ")
                ZIO.succeed(
                  badRequest(
                    s"The organization provided in the path does not match the organization of the repositories with IDs: $ids."
                  )
                )
              case Right(repositories) =>
                RepositoriesElasticsearch
                  .upsertBulk(organization, repositories)
                  .as(Response.status(HttpNoContent))
                  .catchAll(handleRepositoryError)
            }
      }.orDie,
      Method.POST / BasePath / "search" -> handler { (req: Request) =>
        req.body.asString
          .map(JsonDecoder.decode[Criteria](Criteria.schema, _, JsonCodecConfig.default))
          .flatMap { criteria =>
            (criteria, req.page) match {
              case (Left(e), _) =>
                ZIO.succeed(badRequest(e.message))
              case (_, Left(reason)) =>
                ZIO.succeed(badRequest(reason))
              case (Right(queryBody), Right((offset, limit))) =>
                RepositoriesElasticsearch
                  .search(createElasticQuery(queryBody), offset, limit)
                  .map(repositories => Response.json(repositories.toJson))
                  .catchAll(handleRepositoryError)
            }
          }
      }.orDie,
      Method.PUT / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, req: Request) =>
          req.body.asString
            .map(JsonDecoder.decode[GitHubRepo](GitHubRepo.schema, _, JsonCodecConfig.default))
            .flatMap {
              case Left(e) =>
                ZIO.succeed(badRequest(e.message))
              case Right(repo) if repo.id != id =>
                ZIO.succeed(badRequest("The ID provided in the path does not match the ID from the body."))
              case Right(repo) if repo.organization != organization =>
                ZIO.succeed(
                  badRequest("The organization provided in the path does not match the organization from the body.")
                )
              case Right(repo) =>
                (RepositoriesElasticsearch.upsert(id, repo) *> RepositoriesElasticsearch
                  .findById(organization, id)).flatMap {
                  case Some(updated) =>
                    ZIO.succeed(Response.json(updated.toJson))
                  case None =>
                    ZIO
                      .logError(s"Repository $id was not found after it was upserted.")
                      .as(internalServerError("Operation failed."))
                }
                  .catchAll(handleRepositoryError)
            }
            .orDie
      },
      Method.DELETE / BasePath / string("organization") / string("id") -> handler {
        (organization: String, id: String, _: Request) =>
          RepositoriesElasticsearch
            .remove(organization, id)
            .map {
              case DeletionOutcome.Deleted =>
                Response.status(HttpNoContent)
              case DeletionOutcome.NotFound =>
                Response.json(ErrorResponse.fromReasons(s"Repository $id does not exist.").toJson).status(HttpNotFound)
            }
            .catchAll(handleRepositoryError)
      }
    )

  private def createElasticQuery(query: Criteria): ElasticQuery[Any] =
    query match {
      case CompoundCriteria(operator, filters) =>
        operator match {
          case And => ElasticQuery.must(filters.map(createElasticQuery): _*)
          case Not => ElasticQuery.mustNot(filters.map(createElasticQuery): _*)
          case Or  => ElasticQuery.should(filters.map(createElasticQuery): _*)
        }
      case DateCriteria(field, operator, value) =>
        operator match {
          case GreaterThan => ElasticQuery.range(field.toString).gt(value.toString)
          case LessThan    => ElasticQuery.range(field.toString).lt(value.toString)
          case EqualTo     => ElasticQuery.matches(field.toString, value.toString)
        }
      case IntCriteria(field, operator, value) =>
        operator match {
          case GreaterThan => ElasticQuery.range(field.toString).gt(value)
          case LessThan    => ElasticQuery.range(field.toString).lt(value)
          case EqualTo     => ElasticQuery.matches(field.toString, value)
        }
      case StringCriteria(field, operator, value) =>
        operator match {
          case StringFilterOperator.Contains   => ElasticQuery.contains(field.toString, value)
          case StringFilterOperator.StartsWith => ElasticQuery.startsWith(field.toString, value)
          case StringFilterOperator.Pattern    => ElasticQuery.wildcard(field.toString, value)
        }
    }
}
