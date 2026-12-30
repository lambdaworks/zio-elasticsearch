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
 * An operator that can be enabled in a [[zio.elasticsearch.query.SimpleQueryStringQuery]].
 */
sealed trait SimpleQueryStringFlag

object SimpleQueryStringFlag {

  /** Enables all operators. This is the Elasticsearch default. */
  case object All extends SimpleQueryStringFlag {
    override def toString: String = "ALL"
  }

  /** Enables the `+` operator, which requires both terms to match. */
  case object And extends SimpleQueryStringFlag {
    override def toString: String = "AND"
  }

  /** Enables `\` as the escape character. */
  case object Escape extends SimpleQueryStringFlag {
    override def toString: String = "ESCAPE"
  }

  /** Enables the `~N` operator after a word, which sets the allowed edit distance. */
  case object Fuzzy extends SimpleQueryStringFlag {
    override def toString: String = "FUZZY"
  }

  /** Enables the `~N` operator after a phrase, which sets the allowed distance between its terms. Same as `Slop`. */
  case object Near extends SimpleQueryStringFlag {
    override def toString: String = "NEAR"
  }

  /** Disables all operators. */
  case object None extends SimpleQueryStringFlag {
    override def toString: String = "NONE"
  }

  /** Enables the `-` operator, which excludes documents that match the term. */
  case object Not extends SimpleQueryStringFlag {
    override def toString: String = "NOT"
  }

  /** Enables the `|` operator, which requires any of the terms to match. */
  case object Or extends SimpleQueryStringFlag {
    override def toString: String = "OR"
  }

  /** Enables the `"` operator, which is used to search for phrases. */
  case object Phrase extends SimpleQueryStringFlag {
    override def toString: String = "PHRASE"
  }

  /** Enables the `(` and `)` operators, which control the precedence. */
  case object Precedence extends SimpleQueryStringFlag {
    override def toString: String = "PRECEDENCE"
  }

  /** Enables the `*` operator, which is used to search for prefixes. */
  case object Prefix extends SimpleQueryStringFlag {
    override def toString: String = "PREFIX"
  }

  /** Enables the `~N` operator after a phrase, which sets the allowed distance between its terms. Same as `Near`. */
  case object Slop extends SimpleQueryStringFlag {
    override def toString: String = "SLOP"
  }

  /** Enables whitespace characters as separators of terms. */
  case object Whitespace extends SimpleQueryStringFlag {
    override def toString: String = "WHITESPACE"
  }
}
