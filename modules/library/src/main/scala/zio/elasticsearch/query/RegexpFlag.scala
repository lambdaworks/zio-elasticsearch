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
 * An optional operator that can be enabled in a [[zio.elasticsearch.query.RegexpQuery]].
 */
sealed trait RegexpFlag

object RegexpFlag {

  /** Enables all optional operators. This is the Elasticsearch default. */
  case object All extends RegexpFlag {
    override def toString: String = "ALL"
  }

  /** Enables the `@` operator, which matches any string. */
  case object AnyString extends RegexpFlag {
    override def toString: String = "ANYSTRING"
  }

  /** Enables the `~` operator, which negates the shortest pattern that follows it. */
  case object Complement extends RegexpFlag {
    override def toString: String = "COMPLEMENT"
  }

  /** Enables the `#` operator, which matches no string, not even an empty one. */
  case object Empty extends RegexpFlag {
    override def toString: String = "EMPTY"
  }

  /** Enables the `&` operator, which requires the patterns on both of its sides to match. */
  case object Intersection extends RegexpFlag {
    override def toString: String = "INTERSECTION"
  }

  /** Enables the `<>` operators, which match a numeric range (e.g. `<1-10>`). */
  case object Interval extends RegexpFlag {
    override def toString: String = "INTERVAL"
  }

  /** Disables all optional operators. */
  case object None extends RegexpFlag {
    override def toString: String = "NONE"
  }
}
