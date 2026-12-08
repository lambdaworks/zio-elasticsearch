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

package zio.elasticsearch.executor.response

import zio.Chunk
import zio.json.ast.Json
import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}

private[elasticsearch] final case class SuggestionResponse(
  text: String,
  offset: Int,
  length: Int,
  options: Chunk[Json]
)

private[elasticsearch] object SuggestionResponse {
  implicit val decoder: JsonDecoder[SuggestionResponse] = DeriveJsonDecoder.gen[SuggestionResponse]
}

private[elasticsearch] final case class CompletionSuggestOptionResponse(
  text: String,
  @jsonField("_index")
  index: String,
  @jsonField("_id")
  id: String,
  @jsonField("_score")
  score: Double,
  @jsonField("_source")
  source: Option[Json]
)

private[elasticsearch] object CompletionSuggestOptionResponse {
  implicit val decoder: JsonDecoder[CompletionSuggestOptionResponse] =
    DeriveJsonDecoder.gen[CompletionSuggestOptionResponse]
}

private[elasticsearch] final case class PhraseSuggestOptionResponse(
  text: String,
  score: Double,
  highlighted: Option[String]
)

private[elasticsearch] object PhraseSuggestOptionResponse {
  implicit val decoder: JsonDecoder[PhraseSuggestOptionResponse] = DeriveJsonDecoder.gen[PhraseSuggestOptionResponse]
}

private[elasticsearch] final case class TermSuggestOptionResponse(text: String, score: Double, freq: Long)

private[elasticsearch] object TermSuggestOptionResponse {
  implicit val decoder: JsonDecoder[TermSuggestOptionResponse] = DeriveJsonDecoder.gen[TermSuggestOptionResponse]
}
