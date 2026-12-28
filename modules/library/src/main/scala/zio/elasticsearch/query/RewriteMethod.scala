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
 * Defines how Elasticsearch rewrites a query that expands to multiple terms (e.g. a fuzzy query), and how it scores the
 * documents that match those terms.
 */
sealed trait RewriteMethod

object RewriteMethod {

  /** Gives every matching document the same score, which is equal to the `boost` of the query. */
  case object ConstantScore extends RewriteMethod {
    override def toString: String = "constant_score"
  }

  /**
   * Gives every matching document the same score, like `ConstantScore`, but handles the terms that match the most
   * documents like a `bool` query, and the rest of them as a filter. Elasticsearch supports it from version 8.8 on, and
   * rejects it in earlier versions, including 7.x.
   */
  case object ConstantScoreBlended extends RewriteMethod {
    override def toString: String = "constant_score_blended"
  }

  /**
   * Gives every matching document the same score, like `ConstantScore`, but uses a `bool` query with a `should` clause
   * for each term. The query fails if there are more terms than the maximum number of clauses that Elasticsearch
   * allows.
   */
  case object ConstantScoreBoolean extends RewriteMethod {
    override def toString: String = "constant_score_boolean"
  }

  /**
   * Calculates a score for each matching document, using a `bool` query with a `should` clause for each term. The query
   * fails if there are more terms than the maximum number of clauses that Elasticsearch allows.
   */
  case object ScoringBoolean extends RewriteMethod {
    override def toString: String = "scoring_boolean"
  }

  /**
   * Calculates a score for each matching document, using only the given number of top scoring terms.
   *
   * @param size
   *   a positive number representing the maximum number of terms to use
   */
  final case class TopTerms(size: Int) extends RewriteMethod {
    override def toString: String = s"top_terms_$size"
  }

  /**
   * Calculates a score for each matching document as if all terms had the same frequency, using only the given number
   * of top scoring terms.
   *
   * @param size
   *   a positive number representing the maximum number of terms to use
   */
  final case class TopTermsBlendedFreqs(size: Int) extends RewriteMethod {
    override def toString: String = s"top_terms_blended_freqs_$size"
  }

  /**
   * Gives every document that matches a term a score equal to the `boost` of that term, using only the given number of
   * top terms.
   *
   * @param size
   *   a positive number representing the maximum number of terms to use
   */
  final case class TopTermsBoost(size: Int) extends RewriteMethod {
    override def toString: String = s"top_terms_boost_$size"
  }
}
