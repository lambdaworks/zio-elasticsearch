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

import zio.elasticsearch.ElasticRequest.{Search, SearchAndAggregate, SearchParams, SearchRequest}
import zio.elasticsearch.aggregation.CompositeAggregation
import zio.elasticsearch.executor.Executor
import zio.elasticsearch.request.Executable
import zio.elasticsearch.result.{CompositeAggregationBucketResult, Item}
import zio.schema.Schema
import zio.stream.{Stream, ZStream}
import zio.{Chunk, RIO, Task, URLayer, ZIO, ZLayer}

trait Elasticsearch {

  /**
   * Executes the given [[ElasticRequest]].
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest]] to execute, this request must be of type
   *   [[zio.elasticsearch.request.Executable]]
   * @tparam A
   *   the type of the expected response
   * @return
   *   a [[Task]] representing the response of the executed request.
   */
  def execute[A](request: ElasticRequest[A, Executable]): Task[A]

  /**
   * Executes the given [[zio.elasticsearch.ElasticRequest.SearchRequest]] as a stream.
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest.SearchRequest]] to execute
   * @return
   *   a stream of [[zio.elasticsearch.result.Item]].
   */
  def stream(request: SearchRequest): Stream[Throwable, Item]

  /**
   * Executes a [[zio.elasticsearch.ElasticRequest.SearchRequest]] with a given [[StreamConfig]].
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest.SearchRequest]] to execute
   * @param config
   *   the [[zio.elasticsearch.StreamConfig]] object that represents configuration options for the stream (a collapsed
   *   request is always streamed with `search_after`, since Elasticsearch doesn't support collapsing with scroll)
   * @return
   *   a stream of [[zio.elasticsearch.result.Item]].
   */
  def stream(request: SearchRequest, config: StreamConfig): Stream[Throwable, Item]

  /**
   * Executes a [[zio.elasticsearch.ElasticRequest.SearchRequest]] and stream resulting documents as `A`, where `A` is a
   * case class that has an implicit `Schema` instance in scope.
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest.SearchRequest]] to execute
   * @tparam A
   *   the type of documents to be returned
   * @return
   *   a stream of the resulting documents as `A`, which fails with a [[zio.elasticsearch.result.DecodingException]] at
   *   the first document that cannot be decoded as `A`.
   */
  def streamAs[A: Schema](request: SearchRequest): Stream[Throwable, A]

  /**
   * Executes a [[zio.elasticsearch.ElasticRequest.SearchRequest]] and stream resulting documents as `A`, where `A` is a
   * case class that has an implicit `Schema` instance in scope.
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest.SearchRequest]] to execute
   * @param config
   *   the [[zio.elasticsearch.StreamConfig]] object that represents configuration options for the stream (a collapsed
   *   request is always streamed with `search_after`, since Elasticsearch doesn't support collapsing with scroll)
   * @tparam A
   *   the type of documents to be returned
   * @return
   *   a stream of the resulting documents as `A`, which fails with a [[zio.elasticsearch.result.DecodingException]] at
   *   the first document that cannot be decoded as `A`.
   */
  def streamAs[A: Schema](request: SearchRequest, config: StreamConfig): Stream[Throwable, A]

  /**
   * Streams all buckets of a [[zio.elasticsearch.aggregation.CompositeAggregation]], computed for the documents that
   * match the given [[zio.elasticsearch.ElasticRequest.SearchRequest]]. Each page is fetched with a separate request,
   * using the `afterKey` of the previous page, so changes made to the index in the meantime can be visible in the
   * following pages.
   *
   * A `bucketSort` sub-aggregation works on each page separately, not on all of the streamed buckets. For example, if
   * its `size` is `1`, the stream contains one bucket per page, not one overall.
   *
   * Elasticsearch returns partial results by default when some shards fail, so buckets can be incomplete. To fail the
   * stream instead, set `allowPartialSearchResults(false)` on the request.
   *
   * @param request
   *   the [[zio.elasticsearch.ElasticRequest.SearchRequest]] to aggregate the documents of. Only its query, `minScore`,
   *   `routing`, `preference`, `searchType` and `allowPartialSearchResults` are used. The options that affect the
   *   returned documents (e.g. `from`, `size` and `sort`) are ignored, since no documents are returned, and so are
   *   `terminateAfter` and `timeout`, which would apply to each page separately and could silently skip buckets, and
   *   `trackTotalHits`, since the total hits are not returned.
   * @param aggregation
   *   the [[zio.elasticsearch.aggregation.CompositeAggregation]] to execute. Its `size` is the number of buckets
   *   fetched with each page (`10` by default in Elasticsearch), and its `after` key, if set, is the starting point of
   *   the stream.
   * @return
   *   a stream of [[zio.elasticsearch.result.CompositeAggregationBucketResult]].
   */
  def streamAggregation(
    request: SearchRequest,
    aggregation: CompositeAggregation
  ): Stream[Throwable, CompositeAggregationBucketResult] = {
    val params = request match {
      case Search(params) =>
        SearchParams(
          selectors = params.selectors,
          query = params.query,
          allowPartialSearchResults = params.allowPartialSearchResults,
          minScore = params.minScore,
          preference = params.preference,
          routing = params.routing,
          searchType = params.searchType,
          size = Some(0)
        )
    }

    ZStream.paginateChunkZIO(aggregation) { current =>
      execute(SearchAndAggregate(current, params)).asCompositeAggregation(aggregation.name).map {
        case Some(page) => (page.buckets, page.afterKey.map(current.after))
        case None       => (Chunk.empty, None)
      }
    }
  }
}

object Elasticsearch {
  final def execute[A](request: ElasticRequest[A, Executable]): RIO[Elasticsearch, A] =
    ZIO.serviceWithZIO[Elasticsearch](_.execute(request))

  final def stream(request: SearchRequest): ZStream[Elasticsearch, Throwable, Item] =
    ZStream.serviceWithStream[Elasticsearch](_.stream(request))

  final def stream(request: SearchRequest, config: StreamConfig): ZStream[Elasticsearch, Throwable, Item] =
    ZStream.serviceWithStream[Elasticsearch](_.stream(request, config))

  /**
   * Accessor for [[Elasticsearch.streamAs]]. The stream fails with a [[zio.elasticsearch.result.DecodingException]] at
   * the first document that cannot be decoded as `A`.
   */
  final def streamAs[A: Schema](request: SearchRequest): ZStream[Elasticsearch, Throwable, A] =
    ZStream.serviceWithStream[Elasticsearch](_.streamAs[A](request))

  /**
   * Accessor for [[Elasticsearch.streamAs]] with a [[zio.elasticsearch.StreamConfig]]. The stream fails with a
   * [[zio.elasticsearch.result.DecodingException]] at the first document that cannot be decoded as `A`.
   */
  final def streamAs[A: Schema](request: SearchRequest, config: StreamConfig): ZStream[Elasticsearch, Throwable, A] =
    ZStream.serviceWithStream[Elasticsearch](_.streamAs[A](request, config))

  /**
   * Accessor for [[Elasticsearch.streamAggregation]].
   */
  final def streamAggregation(
    request: SearchRequest,
    aggregation: CompositeAggregation
  ): ZStream[Elasticsearch, Throwable, CompositeAggregationBucketResult] =
    ZStream.serviceWithStream[Elasticsearch](_.streamAggregation(request, aggregation))

  lazy val layer: URLayer[Executor, Elasticsearch] =
    ZLayer.fromFunction((executor: Executor) => executor.elasticsearch)
}
