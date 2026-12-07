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

import zio.Chunk

sealed abstract class RepositoryError(message: String, cause: Throwable = null) extends Exception(message, cause)

object RepositoryError {
  final case class InvalidRouting(message: String)      extends RepositoryError(message)
  final case class ElasticsearchError(cause: Throwable) extends RepositoryError(cause.getMessage, cause)

  /**
   * Some items of a bulk request failed. `failures` holds the ID and the failure reason of each of them.
   */
  final case class BulkItemsFailed(failures: Chunk[(String, String)])
      extends RepositoryError(
        failures.map { case (id, reason) => s"$id: $reason" }.mkString("Bulk items failed: ", "; ", "")
      )
}
