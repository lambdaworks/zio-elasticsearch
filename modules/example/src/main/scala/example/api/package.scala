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

package example

import zio.http.{Request, Response, Status}
import zio.json.EncoderOps
import zio.schema.Schema
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}
import zio.{IO, ZIO}

/**
 * The HTTP API. Handlers fail with the error [[zio.http.Response]] to return, so each of them reads as a single
 * for-comprehension: [[RequestOps]] reads the request, and [[RepositoryIOOps]] turns failures of
 * [[example.RepositoriesElasticsearch]] into responses.
 */
package object api {

  /**
   * Elasticsearch's default `index.max_result_window`: `from + size` cannot be greater than it.
   */
  private[api] final val MaxResultWindow = 10000

  private[api] def errorResponse(status: Status, reason: String): Response =
    Response.json(ErrorResponse.fromReasons(reason).toJson).status(status)

  private[api] def badRequest(reason: String): Response =
    errorResponse(Status.BadRequest, reason)

  implicit final class RequestOps(private val req: Request) extends AnyVal {

    /**
     * Decodes the JSON body, or fails with `400 Bad Request`.
     */
    def bodyAs[A](implicit schema: Schema[A]): IO[Response, A] =
      req.body.asString
        .orElseFail(badRequest("Could not read the request body."))
        .flatMap(body =>
          ZIO.fromEither(JsonDecoder.decode(schema, body, JsonCodecConfig.default)).mapError(e => badRequest(e.message))
        )

    /**
     * Reads the `offset` (default 0) and `limit` (default 10) query parameters, or fails with `400 Bad Request`.
     */
    def page: IO[Response, Page] =
      for {
        offset <- intParam("offset", default = 0, max = MaxResultWindow)
        limit  <- intParam("limit", default = 10, max = MaxResultWindow)
        _      <- ZIO
               .fail(badRequest(s"'offset' + 'limit' must not be greater than $MaxResultWindow."))
               .when(offset + limit > MaxResultWindow)
      } yield Page(offset, limit)

    /**
     * Reads an integer query parameter between 0 and `max`, or fails with `400 Bad Request`.
     */
    def intParam(name: String, default: Int, max: Int): IO[Response, Int] =
      ZIO.fromEither {
        param(name) match {
          case None        => Right(default)
          case Some(value) =>
            value.toIntOption
              .toRight(s"'$name' must be an integer, but was '$value'.")
              .filterOrElse(_ >= 0, s"'$name' must not be negative.")
              .filterOrElse(_ <= max, s"'$name' must not be greater than $max.")
        }
      }.mapError(badRequest)

    /**
     * Reads a required query parameter, or fails with `400 Bad Request`.
     */
    def requiredParam(name: String): IO[Response, String] =
      ZIO.fromOption(param(name).filter(_.nonEmpty)).orElseFail(badRequest(s"The '$name' query parameter is required."))

    def param(name: String): Option[String] =
      req.url.queryParams.map.get(name).flatMap(_.headOption)
  }

  implicit final class RepositoryIOOps[A](private val io: IO[RepositoryError, A]) extends AnyVal {

    /**
     * Fails with the response for a [[RepositoryError]], see [[ErrorMapping]].
     */
    def orErrorResponse: IO[Response, A] =
      io.catchAll(error => ErrorMapping.toResponse(error).flip)
  }
}
