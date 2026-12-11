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

package zio.elasticsearch.request

/**
 * The operation used to write a document to the destination index of a reindex request.
 */
sealed abstract class OpType

object OpType {

  /**
   * Creates the document only if it does not exist in the destination index yet. A document that already exists is a
   * version conflict.
   */
  case object Create extends OpType {
    override def toString: String = "create"
  }

  /**
   * Creates the document, or overwrites it if it already exists in the destination index.
   */
  case object Index extends OpType {
    override def toString: String = "index"
  }
}
