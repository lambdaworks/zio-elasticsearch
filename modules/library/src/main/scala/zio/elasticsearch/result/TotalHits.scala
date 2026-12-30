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

import zio.json.{DeriveJsonDecoder, JsonDecoder}

/**
 * The number of documents that match a search, as counted by Elasticsearch.
 *
 * @param value
 *   the number of counted documents
 * @param relation
 *   whether counting stopped at the `trackTotalHits` limit of the request, which makes the `value` a lower bound. It
 *   does not tell whether the search itself was incomplete, i.e. terminated early, timed out or failed on some shards.
 */
final case class TotalHits(value: Long, relation: TotalHitsRelation)

object TotalHits {
  private[elasticsearch] implicit val decoder: JsonDecoder[TotalHits] = DeriveJsonDecoder.gen[TotalHits]
}

/**
 * How the `value` of [[TotalHits]] relates to the actual number of matching documents.
 */
sealed trait TotalHitsRelation

object TotalHitsRelation {

  /**
   * The value is the number of all documents matched by the search. If the search terminated early, timed out or failed
   * on some shards, the documents it did not reach are not counted.
   */
  case object EqualTo extends TotalHitsRelation

  /**
   * The value is a lower bound, the actual number of matching documents is the same or greater.
   */
  case object GreaterThanOrEqualTo extends TotalHitsRelation

  private[elasticsearch] implicit val decoder: JsonDecoder[TotalHitsRelation] =
    JsonDecoder[String].mapOrFail {
      case "eq"  => Right(EqualTo)
      case "gte" => Right(GreaterThanOrEqualTo)
      case other => Left(s"Unknown relation of total hits: $other")
    }
}
