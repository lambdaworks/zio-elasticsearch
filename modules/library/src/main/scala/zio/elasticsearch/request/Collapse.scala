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

package zio.elasticsearch.request

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.query.InnerHits
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}

/**
 * Field collapsing of search results: Elasticsearch returns only the top document of each group of documents that share
 * the value of the collapse field. The field has to be a single-valued `keyword` or numeric field with doc values.
 *
 * Collapsing can't be used with the scroll API, so a collapsed search is always streamed with `search_after` and a
 * point in time, whatever the [[zio.elasticsearch.StreamConfig]]. Collapsing together with `search_after` requires the
 * search to be sorted on the collapse field only.
 *
 * @see
 *   [[https://www.elastic.co/guide/en/elasticsearch/reference/current/collapse-search-results.html]]
 */
final case class Collapse private[elasticsearch] (
  private[elasticsearch] val field: String,
  private val innerHitsField: Chunk[InnerHits],
  private val maxConcurrentGroupSearchesField: Option[Int]
) { self =>

  /**
   * Expands each collapsed result with the documents of its group, returned as the inner hits of the result. Use a
   * different name for each [[zio.elasticsearch.query.InnerHits]] when more than one is set.
   *
   * @param innerHits
   *   the [[zio.elasticsearch.query.InnerHits]] that expands the groups
   * @param innerHitsN
   *   further [[zio.elasticsearch.query.InnerHits]] that expand the groups
   * @return
   *   an instance of [[zio.elasticsearch.request.Collapse]] enriched with the inner hits.
   */
  def innerHits(innerHits: InnerHits, innerHitsN: InnerHits*): Collapse =
    self.copy(innerHitsField = innerHitsField ++ (innerHits +: innerHitsN))

  /**
   * Sets the maximum number of concurrent searches Elasticsearch runs per request to expand the collapsed results with
   * their inner hits.
   *
   * @param value
   *   the maximum number of concurrent group searches
   * @return
   *   an instance of [[zio.elasticsearch.request.Collapse]] enriched with the `max_concurrent_group_searches`
   *   parameter.
   */
  def maxConcurrentGroupSearches(value: Int): Collapse =
    self.copy(maxConcurrentGroupSearchesField = Some(value))

  private[elasticsearch] def toJson: Json = {
    val innerHitsJson: Option[Json] =
      innerHitsField.map(_.toStringJsonPair(fieldPath = None)._2) match {
        case Chunk()          => None
        case Chunk(innerHits) => Some(innerHits)
        case innerHits        => Some(Arr(innerHits))
      }

    Obj(
      Chunk(
        Some("field" -> field.toJson),
        innerHitsJson.map("inner_hits" -> _),
        maxConcurrentGroupSearchesField.map("max_concurrent_group_searches" -> _.toJson)
      ).flatten
    )
  }
}

object Collapse {
  private[elasticsearch] def apply(field: String): Collapse =
    Collapse(field = field, innerHitsField = Chunk.empty, maxConcurrentGroupSearchesField = None)
}
