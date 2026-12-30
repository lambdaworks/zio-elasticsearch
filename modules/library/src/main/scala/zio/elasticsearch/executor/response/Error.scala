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

package zio.elasticsearch.executor.response

import zio.elasticsearch.result.{ElasticHttpException, ErrorCause}
import zio.json.ast.Json
import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}

/**
 * An error of a single operation of a multi-operation request, such as an item of a bulk request.
 *
 * @param type
 *   the type of the error, for example `index_not_found_exception`
 * @param reason
 *   the human readable description of the error, if Elasticsearch provided one
 * @param indexUuid
 *   the UUID of the index the error relates to, if Elasticsearch provided one
 * @param shard
 *   the shard the error relates to, if Elasticsearch provided one
 * @param index
 *   the index the error relates to, if Elasticsearch provided one
 * @param causedBy
 *   the error that caused this error, if any. It often holds the actual reason of mapping errors
 */
final case class Error private[elasticsearch] (
  `type`: String,
  reason: Option[String],
  @jsonField("index_uuid")
  indexUuid: Option[String],
  shard: Option[String],
  index: Option[String],
  @jsonField("caused_by")
  causedBy: Option[ErrorCause]
) {
  private[elasticsearch] def description: String =
    reason.fold(`type`)(reason => s"${`type`}: $reason")
}

private[elasticsearch] object Error {
  // A cause that cannot be read is left out, so that it does not fail the decoding of the whole response.
  implicit val causedByDecoder: JsonDecoder[Option[ErrorCause]] =
    JsonDecoder.option[Json].map(_.flatMap(ElasticHttpException.errorCause))

  implicit val decoder: JsonDecoder[Error] = DeriveJsonDecoder.gen[Error]
}
