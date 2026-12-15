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

package zio.elasticsearch.suggester

/**
 * Controls which terms of the suggest text the `term` suggester gives suggestions for.
 */
sealed trait SuggestMode

object SuggestMode {

  /**
   * Suggests for any term of the suggest text.
   */
  case object Always extends SuggestMode {
    override def toString: String = "always"
  }

  /**
   * Suggests only for the terms of the suggest text that are not in the index. This is the default.
   */
  case object Missing extends SuggestMode {
    override def toString: String = "missing"
  }

  /**
   * Suggests only terms that occur in more documents than the term of the suggest text.
   */
  case object Popular extends SuggestMode {
    override def toString: String = "popular"
  }
}
