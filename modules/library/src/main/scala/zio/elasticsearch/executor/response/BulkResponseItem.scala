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

import zio.json.ast.Json
import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}

/**
 * The outcome of one operation of a bulk request.
 *
 * @param operation
 *   the operation the item belongs to
 * @param id
 *   the document id. It is empty when a create request without an id failed before Elasticsearch generated one
 * @param version
 *   the document version after the operation, if it succeeded
 * @param error
 *   the reason the operation failed, if it did
 */
final case class BulkResponseItem private[elasticsearch] (
  operation: BulkOperation,
  index: String,
  id: Option[String],
  version: Option[Long],
  result: Option[String],
  shards: Option[Shards],
  status: Option[Int],
  error: Option[Error]
)

private[elasticsearch] object BulkResponseItem {
  implicit val decoder: JsonDecoder[BulkResponseItem] =
    JsonDecoder[Json.Obj].mapOrFail { item =>
      item.fields.toList match {
        case (name, fields) :: Nil =>
          for {
            operation <- BulkOperation.fromString(name).toRight(s"Unknown bulk operation: $name")
            fields    <- fields.as[BulkResponseItemFields].left.map(error => s".$name$error")
          } yield fields.toItem(operation)
        case _ =>
          Left("Expected exactly one bulk operation per item")
      }
    }
}

private[response] final case class BulkResponseItemFields(
  @jsonField("_index")
  index: String,
  @jsonField("_id")
  id: Option[String],
  @jsonField("_version")
  version: Option[Long],
  result: Option[String],
  @jsonField("_shards")
  shards: Option[Shards],
  status: Option[Int],
  error: Option[Error]
) {
  def toItem(operation: BulkOperation): BulkResponseItem =
    BulkResponseItem(
      operation = operation,
      index = index,
      id = id,
      version = version,
      result = result,
      shards = shards,
      status = status,
      error = error
    )
}

private[response] object BulkResponseItemFields {
  implicit val decoder: JsonDecoder[BulkResponseItemFields] = DeriveJsonDecoder.gen[BulkResponseItemFields]
}
