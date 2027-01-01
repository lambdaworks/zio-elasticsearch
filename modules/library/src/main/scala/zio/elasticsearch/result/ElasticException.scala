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

package zio.elasticsearch.result

import zio.Chunk
import zio.json.DecoderOps
import zio.json.ast.Json

class ElasticException(message: String) extends RuntimeException(message)

final case class DecodingException(message: String) extends ElasticException(message)

/**
 * Returned when a mapping cannot be derived from a `Schema`.
 *
 * @param message
 *   the description of every problem found, with the path of the field it relates to
 */
final case class MappingDerivationException(message: String) extends ElasticException(message)

/**
 * An error returned by Elasticsearch, as found in the `root_cause` and `caused_by` fields of an error response.
 *
 * @param type
 *   the type of the error, for example `index_not_found_exception`
 * @param reason
 *   the human readable description of the error, if Elasticsearch provided one
 * @param index
 *   the index the error relates to, if Elasticsearch provided one
 * @param causedBy
 *   the error that caused this error, if any
 */
final case class ErrorCause(
  `type`: String,
  reason: Option[String],
  index: Option[String],
  causedBy: Option[ErrorCause]
)

/**
 * Raised when Elasticsearch responds with an unexpected HTTP status code.
 *
 * The `type`, `reason`, `index`, `rootCause` and `causedBy` fields are read from the error object of the response body.
 * They are empty when the body does not contain one, for example when the request was answered by a proxy, in which
 * case `body` holds the response body as it was returned.
 *
 * @param status
 *   the HTTP status code of the response
 * @param type
 *   the type of the error, for example `index_not_found_exception`
 * @param reason
 *   the human readable description of the error
 * @param index
 *   the index the error relates to, for example the missing index of an `index_not_found_exception`
 * @param rootCause
 *   the errors that originally caused the request to fail
 * @param causedBy
 *   the error that caused this error, if any
 * @param body
 *   the response body
 */
final case class ElasticHttpException(
  status: Int,
  `type`: Option[String],
  reason: Option[String],
  index: Option[String],
  rootCause: Chunk[ErrorCause],
  causedBy: Option[ErrorCause],
  body: String
) extends ElasticException(ElasticHttpException.message(status, `type`, reason, body))

object ElasticHttpException {

  private[elasticsearch] def fromResponse(status: Int, body: String): ElasticHttpException =
    body.fromJson[Json].toOption.flatMap(_.asObject).flatMap(_.get("error")) match {
      case Some(error: Json.Obj) =>
        ElasticHttpException(
          status = status,
          `type` = stringField(error, "type"),
          reason = stringField(error, "reason"),
          index = stringField(error, "index"),
          rootCause = error.get("root_cause").flatMap(_.asArray).fold(Chunk.empty[ErrorCause])(_.flatMap(errorCause)),
          causedBy = error.get("caused_by").flatMap(errorCause),
          body = body
        )
      case Some(Json.Str(reason)) =>
        ElasticHttpException(status, `type` = None, Some(reason), index = None, Chunk.empty, causedBy = None, body)
      case _ =>
        ElasticHttpException(status, `type` = None, reason = None, index = None, Chunk.empty, causedBy = None, body)
    }

  private[elasticsearch] def errorCause(json: Json): Option[ErrorCause] =
    json.asObject.flatMap { error =>
      stringField(error, "type").map(errorType =>
        ErrorCause(
          `type` = errorType,
          reason = stringField(error, "reason"),
          index = stringField(error, "index"),
          causedBy = error.get("caused_by").flatMap(errorCause)
        )
      )
    }

  private def message(status: Int, errorType: Option[String], reason: Option[String], body: String): String = {
    val details = (errorType, reason) match {
      case (Some(errorType), Some(reason)) => s"$errorType: $reason"
      case (Some(errorType), None)         => errorType
      case (None, Some(reason))            => reason
      case (None, None)                    => if (body.isEmpty) "the response body is empty" else s"response body: $body"
    }

    s"Elasticsearch responded with status $status, $details"
  }

  private def stringField(json: Json.Obj, name: String): Option[String] =
    json.get(name).collect { case Json.Str(value) => value }
}

/**
 * Raised when Elasticsearch responds with `403 Forbidden`.
 *
 * @param error
 *   the error returned by Elasticsearch, for example the `security_exception` naming the missing privilege
 */
final case class ForbiddenException(error: ElasticHttpException)
    extends ElasticException(s"Insufficient privileges to perform the request. ${error.getMessage}")

/**
 * Raised when Elasticsearch responds with `401 Unauthorized`.
 *
 * @param error
 *   the error returned by Elasticsearch
 */
final case class UnauthorizedException(error: ElasticHttpException)
    extends ElasticException(s"Wrong credentials provided. ${error.getMessage}")

final case class VersionConflictException(succeeded: Long, failed: Long)
    extends ElasticException(
      s"There are $failed documents failed due to version conflict, but $succeeded documents are updated successfully."
    )
