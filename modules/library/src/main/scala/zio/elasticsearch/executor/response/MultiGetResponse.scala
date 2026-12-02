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

private[elasticsearch] final case class MultiGetResponse(docs: Chunk[MultiGetResponseDoc])

private[elasticsearch] object MultiGetResponse {
  implicit val decoder: JsonDecoder[MultiGetResponse] = DeriveJsonDecoder.gen[MultiGetResponse]
}

private[elasticsearch] final case class MultiGetResponseDoc(
  @jsonField("_index")
  index: String,
  @jsonField("_id")
  id: String,
  found: Option[Boolean],
  @jsonField("_source")
  source: Option[Json],
  error: Option[Error],
  @jsonField("_version")
  version: Option[Long] = None,
  @jsonField("_seq_no")
  seqNo: Option[Long] = None,
  @jsonField("_primary_term")
  primaryTerm: Option[Long] = None,
  @jsonField("_routing")
  routing: Option[String] = None
)

private[elasticsearch] object MultiGetResponseDoc {
  implicit val decoder: JsonDecoder[MultiGetResponseDoc] = DeriveJsonDecoder.gen[MultiGetResponseDoc]
}
