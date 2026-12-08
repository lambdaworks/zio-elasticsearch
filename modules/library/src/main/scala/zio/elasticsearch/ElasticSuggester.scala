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

package zio.elasticsearch

import zio.elasticsearch.suggester._

object ElasticSuggester {

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.suggester.CompletionSuggester]] using the specified
   * parameters. The completion suggester suggests values of a `completion` field that start with the given prefix.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the type-safe `completion` field to suggest from
   * @param prefix
   *   the prefix to complete
   * @tparam S
   *   the type of the document the field belongs to
   * @return
   *   an instance of [[zio.elasticsearch.suggester.CompletionSuggester]] that represents the completion suggester to be
   *   performed.
   */
  final def completionSuggester[S](name: String, field: Field[S, _], prefix: String): CompletionSuggester =
    completionSuggester(name = name, field = field.toString, prefix = prefix)

  /**
   * Constructs an instance of [[zio.elasticsearch.suggester.CompletionSuggester]] using the specified parameters. The
   * completion suggester suggests values of a `completion` field that start with the given prefix.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the `completion` field to suggest from
   * @param prefix
   *   the prefix to complete
   * @return
   *   an instance of [[zio.elasticsearch.suggester.CompletionSuggester]] that represents the completion suggester to be
   *   performed.
   */
  final def completionSuggester(name: String, field: String, prefix: String): CompletionSuggester =
    CompletionSuggesterOptions(
      name = name,
      field = field,
      prefix = prefix,
      fuzziness = None,
      size = None,
      skipDuplicates = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.suggester.PhraseSuggester]] using the specified parameters.
   * The phrase suggester suggests corrections of the whole text, based on n-gram language models.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the type-safe field to suggest from
   * @param text
   *   the text to suggest corrections for
   * @tparam S
   *   the type of the document the field belongs to
   * @return
   *   an instance of [[zio.elasticsearch.suggester.PhraseSuggester]] that represents the phrase suggester to be
   *   performed.
   */
  final def phraseSuggester[S](name: String, field: Field[S, _], text: String): PhraseSuggester =
    phraseSuggester(name = name, field = field.toString, text = text)

  /**
   * Constructs an instance of [[zio.elasticsearch.suggester.PhraseSuggester]] using the specified parameters. The
   * phrase suggester suggests corrections of the whole text, based on n-gram language models.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the field to suggest from
   * @param text
   *   the text to suggest corrections for
   * @return
   *   an instance of [[zio.elasticsearch.suggester.PhraseSuggester]] that represents the phrase suggester to be
   *   performed.
   */
  final def phraseSuggester(name: String, field: String, text: String): PhraseSuggester =
    PhraseSuggesterOptions(
      name = name,
      field = field,
      text = text,
      analyzer = None,
      confidence = None,
      gramSize = None,
      highlight = None,
      maxErrors = None,
      realWordErrorLikelihood = None,
      separator = None,
      size = None
    )

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.suggester.TermSuggester]] using the specified parameters.
   * The term suggester suggests corrections for each term of the text, based on edit distance.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the type-safe field to suggest from
   * @param text
   *   the text to suggest corrections for
   * @tparam S
   *   the type of the document the field belongs to
   * @return
   *   an instance of [[zio.elasticsearch.suggester.TermSuggester]] that represents the term suggester to be performed.
   */
  final def termSuggester[S](name: String, field: Field[S, _], text: String): TermSuggester =
    termSuggester(name = name, field = field.toString, text = text)

  /**
   * Constructs an instance of [[zio.elasticsearch.suggester.TermSuggester]] using the specified parameters. The term
   * suggester suggests corrections for each term of the text, based on edit distance.
   *
   * @param name
   *   the name of the suggester, under which its result is returned
   * @param field
   *   the field to suggest from
   * @param text
   *   the text to suggest corrections for
   * @return
   *   an instance of [[zio.elasticsearch.suggester.TermSuggester]] that represents the term suggester to be performed.
   */
  final def termSuggester(name: String, field: String, text: String): TermSuggester =
    TermSuggesterOptions(
      name = name,
      field = field,
      text = text,
      analyzer = None,
      maxEdits = None,
      minWordLength = None,
      prefixLength = None,
      size = None,
      sort = None,
      suggestMode = None
    )
}
