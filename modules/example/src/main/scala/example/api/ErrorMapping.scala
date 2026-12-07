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

import example.RepositoryError
import example.RepositoryError.{BulkItemsFailed, ElasticsearchError, InvalidRouting}
import sttp.client4.SttpClientException
import zio.elasticsearch.result.{
  ElasticHttpException,
  ForbiddenException,
  UnauthorizedException,
  VersionConflictException
}
import zio.http.{Response, Status}
import zio.{Cause, UIO, ZIO}

/**
 * Maps the failures of [[example.RepositoriesElasticsearch]] to responses. The details of a failed Elasticsearch
 * request are logged, but not returned, since they can describe the internals of the cluster.
 */
object ErrorMapping {

  def toResponse(error: RepositoryError): UIO[Response] =
    error match {
      case InvalidRouting(message) =>
        ZIO.succeed(badRequest(s"Invalid routing value: $message"))
      case BulkItemsFailed(failures) =>
        logged(error)(
          Status.InternalServerError,
          s"Failed to store the repositories with IDs: ${failures.map(_._1).mkString(", ")}."
        )
      case ElasticsearchError(cause) =>
        cause match {
          case _: VersionConflictException =>
            logged(cause)(Status.Conflict, "Some repositories were changed by another request, try again.")
          case e: ElasticHttpException if e.status == Status.TooManyRequests.code =>
            logged(cause)(Status.ServiceUnavailable, "Elasticsearch is overloaded, try again later.")
          case _: UnauthorizedException =>
            logged(cause)(Status.BadGateway, "Elasticsearch rejected the credentials of the application.")
          case _: ForbiddenException =>
            logged(cause)(Status.BadGateway, "Elasticsearch refused the request.")
          case _: ElasticHttpException =>
            logged(cause)(Status.BadGateway, "Elasticsearch responded with an error.")
          case _: SttpClientException.ConnectException =>
            logged(cause)(Status.ServiceUnavailable, "Elasticsearch is not reachable.")
          case _: SttpClientException.TimeoutException =>
            logged(cause)(Status.GatewayTimeout, "Elasticsearch did not respond in time.")
          case _ =>
            logged(cause)(Status.InternalServerError, "Elasticsearch operation failed.")
        }
    }

  private def logged(cause: Throwable)(status: Status, reason: String): UIO[Response] =
    ZIO.logErrorCause(reason, Cause.fail(cause)).as(errorResponse(status, reason))
}
