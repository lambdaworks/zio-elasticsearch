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
import zio.elasticsearch.result.{AggregationResult, Suggestion}
import zio.json.ast.Json
import zio.json.ast.Json.Obj
import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}
import zio.prelude.Validation

private[elasticsearch] final case class SearchWithAggregationsResponse(
  @jsonField("pit_id")
  pitId: Option[String],
  @jsonField("_scroll_id")
  scrollId: Option[String],
  took: Int,
  @jsonField("timed_out")
  timedOut: Boolean,
  @jsonField("terminated_early")
  terminatedEarly: Option[Boolean],
  @jsonField("_shards")
  shards: Shards,
  hits: Hits,
  aggregations: Option[Json],
  suggest: Option[Json]
) {
  lazy val innerHitsResults: Either[String, Chunk[Map[String, Chunk[Hit]]]] =
    Validation
      .validateAll(
        hits.hits
          .map(_.innerHits.fold[Validation[String, Map[String, Chunk[Hit]]]](Validation.succeed(Map.empty)) {
            innerHits =>
              Validation
                .validateAll(
                  innerHits.fields.map { case (name, response) =>
                    Validation.fromEither(
                      response
                        .as[InnerHitsResponse]
                        .map(innerHitsResponse => (name, innerHitsResponse.hits.hits))
                    )
                  }
                )
                .map(_.toMap)
          })
      )
      .toEitherWith(_.mkString(", "))

  lazy val lastSortField: Option[Json] = hits.hits.lastOption.flatMap(_.sort)

  lazy val aggs: Either[String, Map[String, AggregationResult]] =
    aggregations.fold[Either[String, Map[String, AggregationResult]]](Right(Map.empty)) {
      case Obj(fields) => AggregationResult.decodeAll(fields)
      case other       => Left(s"Expected an object, got: $other")
    }

  lazy val suggestions: Either[String, Map[String, Chunk[Suggestion]]] =
    suggest.fold[Either[String, Map[String, Chunk[Suggestion]]]](Right(Map.empty)) {
      case Obj(fields) => Suggestion.decodeAll(fields)
      case other       => Left(s"Expected an object, got: $other")
    }
}

private[elasticsearch] object SearchWithAggregationsResponse {
  implicit val decoder: JsonDecoder[SearchWithAggregationsResponse] =
    DeriveJsonDecoder.gen[SearchWithAggregationsResponse]
}
