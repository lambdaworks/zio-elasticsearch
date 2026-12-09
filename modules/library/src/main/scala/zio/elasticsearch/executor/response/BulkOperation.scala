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

/**
 * The operation of a [[zio.elasticsearch.executor.response.BulkResponseItem]], as named in the Elasticsearch bulk
 * response.
 */
sealed trait BulkOperation

object BulkOperation {

  /** The item of a create request, with or without a document id. */
  case object Create extends BulkOperation {
    override def toString: String = "create"
  }

  /** The item of a delete by id request. */
  case object Delete extends BulkOperation {
    override def toString: String = "delete"
  }

  /** The item of an upsert request, which creates the document or replaces it. */
  case object Index extends BulkOperation {
    override def toString: String = "index"
  }

  /** The item of an update request. */
  case object Update extends BulkOperation {
    override def toString: String = "update"
  }

  private[elasticsearch] def fromString(value: String): Option[BulkOperation] =
    value match {
      case "create" => Some(Create)
      case "delete" => Some(Delete)
      case "index"  => Some(Index)
      case "update" => Some(Update)
      case _        => None
    }
}
