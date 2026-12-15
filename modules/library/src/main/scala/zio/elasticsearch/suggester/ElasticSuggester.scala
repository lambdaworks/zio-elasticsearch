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

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.query.Fuzziness
import zio.elasticsearch.suggester.options._
import zio.json.ast.Json
import zio.json.ast.Json.Obj

/**
 * A suggester added to a search request. Its result is returned under its name.
 */
sealed trait ElasticSuggester {
  private[elasticsearch] def name: String

  private[elasticsearch] def toJson: Json
}

sealed trait CompletionSuggester extends ElasticSuggester with HasSize[CompletionSuggester] {

  /**
   * Makes the [[zio.elasticsearch.suggester.CompletionSuggester]] also suggest completions of prefixes that are within
   * the given edit distance of the prefix.
   *
   * @param value
   *   the [[zio.elasticsearch.query.Fuzziness]] allowed for the prefix
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.CompletionSuggester]] enriched with the `fuzzy` parameter.
   */
  def fuzziness(value: Fuzziness): CompletionSuggester

  /**
   * Sets whether the [[zio.elasticsearch.suggester.CompletionSuggester]] skips options that have the same text as an
   * option already suggested.
   *
   * @param value
   *   `true` to skip duplicate options, `false` otherwise
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.CompletionSuggester]] enriched with the `skip_duplicates`
   *   parameter.
   */
  def skipDuplicates(value: Boolean): CompletionSuggester
}

private[elasticsearch] final case class CompletionSuggesterOptions(
  name: String,
  field: String,
  prefix: String,
  fuzziness: Option[Fuzziness],
  size: Option[Int],
  skipDuplicates: Option[Boolean]
) extends CompletionSuggester { self =>

  def fuzziness(value: Fuzziness): CompletionSuggester =
    self.copy(fuzziness = Some(value))

  def size(value: Int): CompletionSuggester =
    self.copy(size = Some(value))

  def skipDuplicates(value: Boolean): CompletionSuggester =
    self.copy(skipDuplicates = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(
      "prefix"     -> prefix.toJson,
      "completion" -> Obj(
        Chunk(
          Some("field" -> field.toJson),
          size.map("size" -> _.toJson),
          skipDuplicates.map("skip_duplicates" -> _.toJson),
          fuzziness.map(value => "fuzzy" -> Obj("fuzziness" -> value.toString.toJson))
        ).flatten
      )
    )
}

sealed trait PhraseSuggester extends ElasticSuggester with HasAnalyzer[PhraseSuggester] with HasSize[PhraseSuggester] {

  /**
   * Sets the confidence level of the [[zio.elasticsearch.suggester.PhraseSuggester]]. The score of the suggest text is
   * multiplied by it, and only options that score higher than the result are suggested.
   *
   * @param value
   *   a non-negative number, `1.0` by default. `0.0` suggests the best options regardless of the score of the suggest
   *   text
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `confidence` parameter.
   */
  def confidence(value: Double): PhraseSuggester

  /**
   * Sets the maximum size of the n-grams (shingles) in the suggest field.
   *
   * @param value
   *   the maximum shingle size of the suggest field
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `gram_size` parameter.
   */
  def gramSize(value: Int): PhraseSuggester

  /**
   * Highlights the terms of each option that differ from the suggest text, by wrapping them in the given tags.
   *
   * @param preTag
   *   the tag inserted before each highlighted term
   * @param postTag
   *   the tag inserted after each highlighted term
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `highlight` parameter.
   */
  def highlight(preTag: String, postTag: String): PhraseSuggester

  /**
   * Sets the maximum number (or, if lower than `1.0`, the maximum proportion) of terms of the suggest text that are
   * considered misspelled when forming an option.
   *
   * @param value
   *   a positive number, `1.0` by default
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `max_errors` parameter.
   */
  def maxErrors(value: Double): PhraseSuggester

  /**
   * Sets the likelihood that a term of the suggest text is misspelled even if it exists in the index.
   *
   * @param value
   *   a number between `0.0` and `1.0`, `0.95` by default
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `real_word_error_likelihood`
   *   parameter.
   */
  def realWordErrorLikelihood(value: Double): PhraseSuggester

  /**
   * Sets the separator of the terms in the bigram field.
   *
   * @param value
   *   the separator, a space by default
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.PhraseSuggester]] enriched with the `separator` parameter.
   */
  def separator(value: String): PhraseSuggester
}

private[elasticsearch] final case class PhraseSuggesterOptions(
  name: String,
  field: String,
  text: String,
  analyzer: Option[String],
  confidence: Option[Double],
  gramSize: Option[Int],
  highlight: Option[(String, String)],
  maxErrors: Option[Double],
  realWordErrorLikelihood: Option[Double],
  separator: Option[String],
  size: Option[Int]
) extends PhraseSuggester { self =>

  def analyzer(value: String): PhraseSuggester =
    self.copy(analyzer = Some(value))

  def confidence(value: Double): PhraseSuggester =
    self.copy(confidence = Some(value))

  def gramSize(value: Int): PhraseSuggester =
    self.copy(gramSize = Some(value))

  def highlight(preTag: String, postTag: String): PhraseSuggester =
    self.copy(highlight = Some((preTag, postTag)))

  def maxErrors(value: Double): PhraseSuggester =
    self.copy(maxErrors = Some(value))

  def realWordErrorLikelihood(value: Double): PhraseSuggester =
    self.copy(realWordErrorLikelihood = Some(value))

  def separator(value: String): PhraseSuggester =
    self.copy(separator = Some(value))

  def size(value: Int): PhraseSuggester =
    self.copy(size = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(
      "text"   -> text.toJson,
      "phrase" -> Obj(
        Chunk(
          Some("field" -> field.toJson),
          analyzer.map("analyzer" -> _.toJson),
          confidence.map("confidence" -> _.toJson),
          gramSize.map("gram_size" -> _.toJson),
          highlight.map { case (preTag, postTag) =>
            "highlight" -> Obj("pre_tag" -> preTag.toJson, "post_tag" -> postTag.toJson)
          },
          maxErrors.map("max_errors" -> _.toJson),
          realWordErrorLikelihood.map("real_word_error_likelihood" -> _.toJson),
          separator.map("separator" -> _.toJson),
          size.map("size" -> _.toJson)
        ).flatten
      )
    )
}

sealed trait TermSuggester extends ElasticSuggester with HasAnalyzer[TermSuggester] with HasSize[TermSuggester] {

  /**
   * Sets the maximum edit distance between a term of the suggest text and an option suggested for it.
   *
   * @param value
   *   `1` or `2` (the default)
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.TermSuggester]] enriched with the `max_edits` parameter.
   */
  def maxEdits(value: Int): TermSuggester

  /**
   * Sets the minimum length a term of the suggest text must have to get suggestions.
   *
   * @param value
   *   the minimum term length, `4` by default
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.TermSuggester]] enriched with the `min_word_length` parameter.
   */
  def minWordLength(value: Int): TermSuggester

  /**
   * Sets the number of leading characters that a term of the suggest text and the options suggested for it must have in
   * common.
   *
   * @param value
   *   the number of leading characters, `1` by default
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.TermSuggester]] enriched with the `prefix_length` parameter.
   */
  def prefixLength(value: Int): TermSuggester

  /**
   * Sets how the options suggested for each term of the suggest text are sorted.
   *
   * @param value
   *   the [[zio.elasticsearch.suggester.SuggestSort]] to use
   *   - [[zio.elasticsearch.suggester.SuggestSort.Frequency]]: sorts by document frequency first
   *   - [[zio.elasticsearch.suggester.SuggestSort.Score]]: sorts by similarity score first
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.TermSuggester]] enriched with the `sort` parameter.
   */
  def sort(value: SuggestSort): TermSuggester

  /**
   * Sets which terms of the suggest text get suggestions.
   *
   * @param value
   *   the [[zio.elasticsearch.suggester.SuggestMode]] to use
   *   - [[zio.elasticsearch.suggester.SuggestMode.Always]]: suggests for any term
   *   - [[zio.elasticsearch.suggester.SuggestMode.Missing]]: suggests only for terms that are not in the index
   *   - [[zio.elasticsearch.suggester.SuggestMode.Popular]]: suggests only terms that occur in more documents
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.TermSuggester]] enriched with the `suggest_mode` parameter.
   */
  def suggestMode(value: SuggestMode): TermSuggester
}

private[elasticsearch] final case class TermSuggesterOptions(
  name: String,
  field: String,
  text: String,
  analyzer: Option[String],
  maxEdits: Option[Int],
  minWordLength: Option[Int],
  prefixLength: Option[Int],
  size: Option[Int],
  sort: Option[SuggestSort],
  suggestMode: Option[SuggestMode]
) extends TermSuggester { self =>

  def analyzer(value: String): TermSuggester =
    self.copy(analyzer = Some(value))

  def maxEdits(value: Int): TermSuggester =
    self.copy(maxEdits = Some(value))

  def minWordLength(value: Int): TermSuggester =
    self.copy(minWordLength = Some(value))

  def prefixLength(value: Int): TermSuggester =
    self.copy(prefixLength = Some(value))

  def size(value: Int): TermSuggester =
    self.copy(size = Some(value))

  def sort(value: SuggestSort): TermSuggester =
    self.copy(sort = Some(value))

  def suggestMode(value: SuggestMode): TermSuggester =
    self.copy(suggestMode = Some(value))

  private[elasticsearch] def toJson: Json =
    Obj(
      "text" -> text.toJson,
      "term" -> Obj(
        Chunk(
          Some("field" -> field.toJson),
          analyzer.map("analyzer" -> _.toJson),
          maxEdits.map("max_edits" -> _.toJson),
          minWordLength.map("min_word_length" -> _.toJson),
          prefixLength.map("prefix_length" -> _.toJson),
          size.map("size" -> _.toJson),
          sort.map(value => "sort" -> value.toString.toJson),
          suggestMode.map(value => "suggest_mode" -> value.toString.toJson)
        ).flatten
      )
    )
}
