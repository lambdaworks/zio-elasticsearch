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

package zio.elasticsearch.mappings

/**
 * How Elasticsearch handles fields of a document that are not in the mapping.
 */
sealed abstract class DynamicMapping(private[elasticsearch] val value: String) {
  override def toString: String = value
}

object DynamicMapping {

  /**
   * New fields are added to the mapping. This is the default.
   */
  case object True extends DynamicMapping("true")

  /**
   * New fields are kept in `_source` but are not indexed, so they cannot be searched, and are not added to the mapping.
   */
  case object False extends DynamicMapping("false")

  /**
   * A document with a new field is rejected.
   */
  case object Strict extends DynamicMapping("strict")

  /**
   * New fields are added to the mapping as runtime fields, which are not indexed but can be searched. Requires
   * Elasticsearch 7.11 or newer.
   */
  case object Runtime extends DynamicMapping("runtime")
}
