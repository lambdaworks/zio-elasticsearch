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

/**
 * How Elasticsearch computes the term and document frequencies used for scoring a search.
 */
sealed abstract class SearchType(private[elasticsearch] val value: String) {
  override def toString: String = value
}

object SearchType {

  /**
   * Scores the documents with the term and document frequencies of the shard they are on. This is the default, and it
   * is faster but less accurate when the documents are unevenly distributed across shards.
   */
  case object QueryThenFetch extends SearchType("query_then_fetch")

  /**
   * Collects the term and document frequencies of all shards before scoring the documents. This is more accurate but
   * slower, because it needs an extra round trip to the shards.
   */
  case object DfsQueryThenFetch extends SearchType("dfs_query_then_fetch")
}
