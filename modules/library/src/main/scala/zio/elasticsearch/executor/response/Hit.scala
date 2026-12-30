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
import zio.json.ast.Json.Obj
import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}

private[elasticsearch] final case class Hit(
  @jsonField("_index")
  index: String,
  @jsonField("_id")
  id: String,
  @jsonField("_score")
  score: Option[Double] = None,
  @jsonField("_source")
  source: Json = Json.Null,
  @jsonField("inner_hits")
  innerHits: Option[Obj],
  sort: Option[Json],
  highlight: Option[Json],
  @jsonField("_version")
  version: Option[Long] = None,
  @jsonField("_seq_no")
  seqNo: Option[Long] = None,
  @jsonField("_primary_term")
  primaryTerm: Option[Long] = None,
  @jsonField("_routing")
  routing: Option[String] = None,
  @jsonField("_explanation")
  explanation: Option[Json] = None,
  @jsonField("matched_queries")
  matchedQueries: Option[Chunk[String]] = None
)

private[elasticsearch] object Hit {
  implicit val decoder: JsonDecoder[Hit] = DeriveJsonDecoder.gen[Hit]
}
