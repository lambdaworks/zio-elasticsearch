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

package zio.elasticsearch.result

import zio.Chunk
import zio.elasticsearch.DocumentId
import zio.elasticsearch.executor.response.{
  CompletionSuggestOptionResponse,
  PhraseSuggestOptionResponse,
  SuggestionResponse,
  TermSuggestOptionResponse
}
import zio.json.ast.Json
import zio.prelude.Validation
import zio.schema.Schema
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}

/**
 * An entry of the result of a suggester. The `term` suggester returns an entry for each term of the suggest text, while
 * the `phrase` and `completion` suggesters return a single entry for the whole text.
 *
 * @param text
 *   the part of the suggest text the entry is for
 * @param offset
 *   the position of `text` in the suggest text
 * @param length
 *   the length of `text`
 * @param options
 *   the options suggested for `text`, best first
 */
final case class Suggestion(text: String, offset: Int, length: Int, options: Chunk[SuggestOption])

object Suggestion {

  /**
   * Decodes the `suggest` object of a search response, whose keys are typed (e.g. `term#name`), into the suggestions of
   * each suggester by its name.
   */
  private[elasticsearch] def decodeAll(fields: Chunk[(String, Json)]): Either[String, Map[String, Chunk[Suggestion]]] =
    Validation
      .validateAll(fields.map { case (field, data) => Validation.fromEither(decode(field, data)) })
      .map(_.toMap)
      .toEitherWith(_.mkString(", "))

  private def decode(field: String, data: Json): Either[String, (String, Chunk[Suggestion])] = {
    val (typedKey, name) = field.span(_ != '#') match { case (typedKey, rest) => (typedKey, rest.drop(1)) }

    optionDecoders.get(typedKey) match {
      case Some(decodeOption) =>
        data
          .as[Chunk[SuggestionResponse]]
          .flatMap(entries =>
            Validation
              .validateAll(entries.map { entry =>
                Validation
                  .validateAll(entry.options.map(option => Validation.fromEither(decodeOption(option))))
                  .map(options => Suggestion(entry.text, entry.offset, entry.length, options))
              })
              .toEitherWith(_.mkString(", "))
          )
          .map(name -> _)
          .left
          .map(error => s"$field: $error")
      case None if !field.contains('#') =>
        Left(s"Missing the type of the suggester: $field (the search must be sent with typed_keys)")
      case None =>
        Left(s"Unsupported suggester: $field")
    }
  }

  private val optionDecoders: Map[String, Json => Either[String, SuggestOption]] =
    Map(
      "completion" -> (_.as[CompletionSuggestOptionResponse].map(option =>
        CompletionSuggestOption(
          text = option.text,
          score = option.score,
          index = option.index,
          id = DocumentId(option.id),
          source = option.source
        )
      )),
      "phrase" -> (_.as[PhraseSuggestOptionResponse].map(option =>
        PhraseSuggestOption(
          text = option.text,
          score = option.score,
          highlighted = option.highlighted
        )
      )),
      "term" -> (_.as[TermSuggestOptionResponse].map(option =>
        TermSuggestOption(text = option.text, score = option.score, freq = option.freq)
      ))
    )
}

/**
 * An option suggested by a suggester.
 */
sealed trait SuggestOption {

  /**
   * The suggested text.
   */
  def text: String

  /**
   * The score of the option.
   */
  def score: Double
}

/**
 * An option suggested by the `completion` suggester, together with the document it was suggested from.
 *
 * @param text
 *   the suggested text
 * @param score
 *   the score of the option
 * @param index
 *   the name of the index that contains the document
 * @param id
 *   the ID of the document
 * @param source
 *   the source of the document, unless it is not available (e.g. when `_source` is disabled)
 */
final case class CompletionSuggestOption(
  text: String,
  score: Double,
  index: String,
  id: DocumentId,
  source: Option[Json]
) extends SuggestOption {

  /**
   * Decodes the document the option was suggested from as type `A`.
   *
   * @tparam A
   *   the type to decode the document to. An implicit `Schema` instance must be in scope for this type
   * @return
   *   the decoded document, or a [[DecodingException]] if the document could not be decoded or its source is not
   *   available.
   */
  def documentAs[A](implicit schema: Schema[A]): Either[DecodingException, A] =
    source match {
      case Some(raw) =>
        JsonDecoder
          .decode(schema, raw.toString, JsonCodecConfig.default)
          .left
          .map(error => DecodingException(s"Could not parse the document: ${error.message}"))
      case None =>
        Left(DecodingException(s"The source of the document [$index/$id] is not available."))
    }
}

/**
 * An option suggested by the `phrase` suggester.
 *
 * @param text
 *   the suggested text
 * @param score
 *   the score of the option
 * @param highlighted
 *   the suggested text with the corrected terms highlighted, if highlighting was requested
 */
final case class PhraseSuggestOption(text: String, score: Double, highlighted: Option[String]) extends SuggestOption

/**
 * An option suggested by the `term` suggester.
 *
 * @param text
 *   the suggested text
 * @param score
 *   the score of the option, based on its similarity to the term of the suggest text
 * @param freq
 *   the number of documents that contain the suggested term
 */
final case class TermSuggestOption(text: String, score: Double, freq: Long) extends SuggestOption
