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

package zio.elasticsearch.query

/**
 * Controls the result of a full-text query when analysis removes every token.
 */
sealed trait ZeroTermsQuery

object ZeroTermsQuery {

  /** Returns no documents when analysis removes every token. This is the Elasticsearch default. */
  case object None extends ZeroTermsQuery {
    override def toString: String = "none"
  }

  /** Returns all documents when analysis removes every token. */
  case object All extends ZeroTermsQuery {
    override def toString: String = "all"
  }
}
