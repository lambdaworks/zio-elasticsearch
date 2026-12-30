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
 * Defines how the range of a [[zio.elasticsearch.query.RangeQuery]] has to relate to the values of a range field.
 */
sealed trait RangeRelation

object RangeRelation {

  /** Matches documents whose range entirely contains the range of the query. */
  case object Contains extends RangeRelation {
    override def toString: String = "CONTAINS"
  }

  /** Matches documents whose range intersects the range of the query. This is the Elasticsearch default. */
  case object Intersects extends RangeRelation {
    override def toString: String = "INTERSECTS"
  }

  /** Matches documents whose range is entirely within the range of the query. */
  case object Within extends RangeRelation {
    override def toString: String = "WITHIN"
  }
}
