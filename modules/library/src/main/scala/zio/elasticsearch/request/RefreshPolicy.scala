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
 * When the changes made by a write request become visible to search.
 */
sealed abstract class RefreshPolicy(private[elasticsearch] val value: String) {
  override def toString: String = value
}

object RefreshPolicy {

  /**
   * Refreshes the affected shards right after the operation, so the changes are visible to search immediately.
   */
  case object True extends RefreshPolicy("true")

  /**
   * Does not refresh, so the changes become visible to search after the next periodic refresh. This is the default.
   */
  case object False extends RefreshPolicy("false")

  /**
   * Waits until the changes are made visible to search by a refresh before responding, without forcing one.
   */
  case object WaitFor extends RefreshPolicy("wait_for")
}
