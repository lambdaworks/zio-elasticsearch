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

package zio.elasticsearch.request.options

import zio.Duration
import zio.elasticsearch.request.SearchType

private[elasticsearch] trait HasSearchExecution[R <: HasSearchExecution[R]] {

  /**
   * Sets whether the search returns partial results when some shards fail or time out. When `false`, such a search
   * fails instead. Elasticsearch defaults to the `search.default_allow_partial_results` cluster setting, which is
   * `true` unless changed.
   *
   * @param value
   *   should be `true` if partial results should be returned, `false` if the search should fail instead
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `allow_partial_search_results`
   *   parameter.
   */
  def allowPartialSearchResults(value: Boolean): R

  /**
   * Sets whether each hit contains an explanation of how its score was computed. The explanation is then available as
   * `explanation` of each [[zio.elasticsearch.result.Item]].
   *
   * @param value
   *   should be `true` if the score explanation should be returned, `false` otherwise
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `explain` parameter.
   */
  def explain(value: Boolean): R

  /**
   * Sets the minimum score that a document needs to have to be returned.
   *
   * @param value
   *   the minimum score of the returned documents
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `min_score` parameter.
   */
  def minScore(value: Double): R

  /**
   * Sets the nodes and shards the search is executed on, e.g. `_local` to prefer the shards on the coordinating node,
   * or a custom string (such as a user session ID) to route searches with the same value to the same shards.
   *
   * @param value
   *   the preference value, see the Elasticsearch documentation of the search API for the supported values
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `preference` parameter.
   */
  def preference(value: String): R

  /**
   * Sets how Elasticsearch computes the term and document frequencies used for scoring.
   *
   * @param value
   *   the [[zio.elasticsearch.request.SearchType]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `search_type` parameter.
   */
  def searchType(value: SearchType): R

  /**
   * Sets the maximum number of documents to collect on each shard. A shard stops collecting documents once it reaches
   * this number, and the response then reports that the search terminated early. It is ignored when the request is
   * streamed, because it would apply to each page separately.
   *
   * @param value
   *   the number of documents to collect on each shard, `0` for no limit
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `terminate_after` parameter.
   */
  def terminateAfter(value: Int): R

  /**
   * Sets how long each shard can take to execute the search. When a shard times out, it returns the hits it collected
   * so far and the response reports that the search timed out. [[zio.Duration.Infinity]] removes the timeout, while
   * [[zio.Duration.Zero]] makes each shard time out immediately. It is ignored when the request is streamed, because a
   * page with partial results would make the stream skip documents.
   *
   * @param value
   *   the maximum time each shard can take
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `timeout` parameter.
   */
  def timeout(value: Duration): R

  /**
   * Sets whether the documents that match the search are counted accurately, no matter how many there are. By default,
   * Elasticsearch counts them accurately only up to 10,000. Counting all of them can make the search slower. It is
   * ignored when the request is streamed, because a stream does not return the total hits.
   *
   * @param value
   *   should be `true` if all matching documents should be counted, `false` if they should not be counted at all, in
   *   which case `totalHits` of the result is `None` and `total` fails
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `track_total_hits` parameter.
   */
  def trackTotalHits(value: Boolean): R

  /**
   * Sets the number up to which the documents that match the search are counted accurately, instead of the default of
   * 10,000. If more documents match, `totalHits` of the result contains the limit as a lower bound. It is ignored when
   * the request is streamed, because a stream does not return the total hits.
   *
   * @param limit
   *   the number up to which the matching documents are counted accurately
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `track_total_hits` parameter.
   */
  def trackTotalHits(limit: Int): R
}
