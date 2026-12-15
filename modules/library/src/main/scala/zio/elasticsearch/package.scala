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

package zio

import zio.elasticsearch.result._
import zio.prelude.Newtype
import zio.schema.Schema

import scala.reflect.ClassTag

package object elasticsearch extends IndexNameNewtype with IndexPatternNewtype with RoutingNewtype {
  object DocumentId extends Newtype[String]
  type DocumentId = DocumentId.Type

  /**
   * The ID of a task that Elasticsearch runs in the background, in the form `nodeId:taskNumber`.
   */
  object TaskId extends Newtype[String]
  type TaskId = TaskId.Type

  final implicit class ZIOAggregationsOps[R](zio: RIO[R, ResultWithAggregation])
      extends AggregationAccessors[R, Throwable] {

    /**
     * Executes the [[ElasticRequest.SearchRequest]] or the [[ElasticRequest.SearchAndAggregateRequest]].
     *
     * @param name
     *   the name of the aggregation to retrieve
     * @return
     *   a [[RIO]] effect that, when executed, will produce an optional [[result.AggregationResult]].
     */
    def aggregation(name: String): RIO[R, Option[AggregationResult]] =
      zio.flatMap(_.aggregation(name))

    /**
     * Executes the [[ElasticRequest.SearchRequest]] or the [[ElasticRequest.SearchAndAggregateRequest]].
     *
     * @param name
     *   the name of the aggregation to retrieve
     * @tparam A
     *   type of the aggregation to retrieve, must be subtype of [[result.AggregationResult]]
     * @return
     *   a [[RIO]] effect that, when executed, will produce the aggregation as instance of parameter A.
     */
    def aggregationAs[A <: AggregationResult: ClassTag](name: String): RIO[R, Option[A]] =
      zio.flatMap(_.aggregationAs[A](name))

    /**
     * Executes the [[ElasticRequest.SearchRequest]] or the [[ElasticRequest.SearchAndAggregateRequest]].
     *
     * @return
     *   a [[RIO]] effect that, when executed, will produce a Map of the aggregations name and
     *   [[result.AggregationResult]].
     */
    def aggregations: RIO[R, Map[String, AggregationResult]] =
      zio.flatMap(_.aggregations)
  }

  final implicit class ZIOSuggestionsOps[R](zio: RIO[R, ResultWithSuggestions]) {

    /**
     * Executes the [[zio.elasticsearch.ElasticRequest.SearchRequest]] or the
     * [[zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest]] and returns the suggestions of the suggester with
     * the given name.
     *
     * @param name
     *   the name of the suggester
     * @return
     *   an effect that produces the entries of the suggester result, or `None` if there is no suggester with the given
     *   name.
     */
    def suggestion(name: String): RIO[R, Option[Chunk[Suggestion]]] =
      zio.flatMap(_.suggestion(name))

    /**
     * Executes the [[zio.elasticsearch.ElasticRequest.SearchRequest]] or the
     * [[zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest]] and returns the suggestions of every suggester, by
     * suggester name.
     *
     * @return
     *   an effect that produces the suggestions of every suggester of the request.
     */
    def suggestions: RIO[R, Map[String, Chunk[Suggestion]]] =
      zio.flatMap(_.suggestions)
  }

  final implicit class ZIODocumentOps[R, F[_]](zio: RIO[R, DocumentResult[F]]) {

    /**
     * Fetches and deserializes a document as a specific type.
     *
     * @tparam A
     *   the type to deserialize the document to
     * @return
     *   a `RIO` effect that, when executed, is going to fetch and deserialize the document as type `A`
     */
    def documentAs[A: Schema]: RIO[R, F[A]] =
      zio.flatMap(_.documentAs[A])
  }
}
