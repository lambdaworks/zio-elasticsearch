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

import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.IndexSelector.IndexNameSyntax
import zio.elasticsearch.aggregation.ElasticAggregation
import zio.elasticsearch.executor.response.BulkResponse
import zio.elasticsearch.highlights.Highlights
import zio.elasticsearch.mappings.Mapping
import zio.elasticsearch.query.sort.Sort
import zio.elasticsearch.query.{ElasticQuery, KNNQuery}
import zio.elasticsearch.request._
import zio.elasticsearch.request.options._
import zio.elasticsearch.result.{
  AggregateResult,
  DeleteByQueryResult,
  GetMappingResult,
  GetResult,
  GetSettingsResult,
  IndexAlias,
  KNNSearchResult,
  MultiGetResult,
  MultiSearchResult,
  ReindexResult,
  SearchAndAggregateResult,
  SearchResult,
  UpdateByQueryResult
}
import zio.elasticsearch.script.Script
import zio.elasticsearch.suggester.ElasticSuggester
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}
import zio.schema.Schema
import zio.{Chunk, Duration}

sealed trait ElasticRequest[A, X <: IsExecutable]

sealed trait BulkableRequest[A, X <: IsExecutable] extends ElasticRequest[A, X] {
  def index(index: IndexName)(implicit ev: X =:= NotExecutable): BulkableRequest[A, Executable]
}

sealed trait MultiSearchableRequest[A] extends ElasticRequest[A, Executable] {

  /**
   * The header line that precedes the body of this request in a
   * [[zio.elasticsearch.ElasticRequest.MultiSearchRequest]].
   */
  private[elasticsearch] def multiSearchHeader: Json

  private[elasticsearch] def selectors: String

  private[elasticsearch] def toJson: Json
}

object ElasticRequest {

  /**
   * Constructs an instance of [[AggregateRequest]] using the specified parameters.
   *
   * @param index
   *   the name of the index or more indices to aggregate on
   * @param aggregation
   *   the desired [[ElasticAggregation]] to perform
   * @return
   *   an instance of [[AggregateRequest]] that represents the aggregation to be performed.
   */
  final def aggregate[I: IndexSelector](index: I, aggregation: ElasticAggregation): AggregateRequest =
    Aggregate(selectors = index.toSelector, aggregation = aggregation)

  /**
   * Constructs an instance of [[AliasExistsRequest]] used for checking whether an alias exists.
   *
   * @param alias
   *   the name of the alias to check for existence
   * @return
   *   an instance of [[AliasExistsRequest]] that represents the alias exists operation to be performed.
   */
  final def aliasExists(alias: IndexName): AliasExistsRequest =
    AliasExists(selectors = None, alias = alias)

  /**
   * Constructs an instance of [[AliasExistsRequest]] used for checking whether an alias points to any of the specified
   * indices. If an index does not exist, the alias is reported as missing.
   *
   * @param index
   *   the index, indices or index pattern the alias should point to
   * @param alias
   *   the name of the alias to check for existence
   * @return
   *   an instance of [[AliasExistsRequest]] that represents the alias exists operation to be performed.
   */
  final def aliasExists[I: IndexSelector](index: I, alias: IndexName): AliasExistsRequest =
    AliasExists(selectors = Some(index.toSelector), alias = alias)

  /**
   * Constructs an instance of [[BulkRequest]] using the specified requests. The `refresh` parameter of the individual
   * requests is ignored, since Elasticsearch supports it only for the whole bulk operation. An empty bulk succeeds
   * without being sent.
   *
   * @param requests
   *   a list of requests that will be executed as a bulk
   * @return
   *   an instance of [[BulkRequest]] that represents the bulk operation to be performed.
   */
  final def bulk(requests: BulkableRequest[_, Executable]*): BulkRequest =
    Bulk(requests = Chunk.fromIterable(requests), index = None, refresh = None, routing = None)

  /**
   * Constructs an instance of [[BulkRequest]] using the specified index and requests. All requests within this bulk
   * operation will be executed against the provided index, unless a specific request overrides it with its own index.
   * The `refresh` parameter of the individual requests is ignored, since Elasticsearch supports it only for the whole
   * bulk operation. An empty bulk succeeds without being sent.
   *
   * @param index
   *   the default index name to be used for all requests within this bulk operation
   * @param requests
   *   a list of requests that will be executed as a bulk
   * @return
   *   an instance of [[BulkRequest]] that represents the bulk operation to be performed.
   */
  final def bulk(index: IndexName, requests: BulkableRequest[_, _]*): BulkRequest =
    Bulk(requests = Chunk.fromIterable(requests), index = Some(index), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CloseIndexRequest]] used for closing the specified indices. A closed index blocks read
   * and write operations, and allows static settings to be updated. Since Elasticsearch 8, closing indices by an index
   * pattern is rejected unless the cluster setting `action.destructive_requires_name` is set to `false`.
   *
   * @param index
   *   the index, indices or index pattern to close
   * @return
   *   an instance of [[CloseIndexRequest]] that represents the close index operation to be performed.
   */
  final def closeIndex[I: IndexSelector](index: I): CloseIndexRequest =
    CloseIndex(selectors = index.toSelector)

  /**
   * Constructs an instance of [[CountRequest]] for counting all documents in the specified indices. If an index named
   * in a `MultiIndex` does not exist, the request fails with an `index_not_found_exception`, while a pattern that
   * matches no index returns 0.
   *
   * @param index
   *   the index, indices or index pattern to count documents from
   * @return
   *   an instance of [[CountRequest]] that represents the count operation to be performed.
   */
  final def count[I: IndexSelector](index: I): CountRequest =
    Count(selectors = index.toSelector, query = None, routing = None)

  /**
   * Constructs an instance of [[CountRequest]] for counting documents in the specified indices that satisfy the query.
   * If an index named in a `MultiIndex` does not exist, the request fails with an `index_not_found_exception`, while a
   * pattern that matches no index returns 0.
   *
   * @param index
   *   the index, indices or index pattern to count documents from
   * @param query
   *   the [[ElasticQuery]] object to query documents that will be counted
   * @return
   *   an instance of [[CountRequest]] that represents the count operation to be performed.
   */
  final def count[I: IndexSelector](index: I, query: ElasticQuery[_]): CountRequest =
    Count(selectors = index.toSelector, query = Some(query), routing = None)

  /**
   * Constructs an instance of [[CreateRequest]] used for creating a document in the specified index.
   *
   * @param index
   *   the name of the index to create the document in
   * @param doc
   *   the document to be created, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateRequest]] that represents the create operation to be performed.
   */
  final def create[A: Schema](index: IndexName, doc: A): CreateRequest[Executable] =
    Create(index = Some(index), document = Document.from(doc), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CreateRequest]] used for creating a document. This method is intended to be used within
   * a bulk operation where the index is specified at the bulk level.
   *
   * @param doc
   *   the document to be created, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateRequest]] that represents the create operation to be performed.
   */
  final def create[A: Schema](doc: A): CreateRequest[NotExecutable] =
    Create(index = None, document = Document.from(doc), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CreateWithIdRequest]] used for creating a document with specified ID in the specified
   * index.
   *
   * @param index
   *   the name of the index to create the document in
   * @param id
   *   the ID of the new document
   * @param doc
   *   the document to be created, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateWithIdRequest]] that represents the create with id operation to be performed.
   */
  final def create[A: Schema](index: IndexName, id: DocumentId, doc: A): CreateWithIdRequest[Executable] =
    CreateWithId(index = Some(index), id = id, document = Document.from(doc), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CreateWithIdRequest]] used for creating a document with a specified ID. This method is
   * intended to be used within a bulk operation where the index is specified at the bulk level.
   *
   * @param id
   *   the ID of the new document
   * @param doc
   *   the document to be created, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateWithIdRequest]] that represents the create with id operation to be performed.
   */
  final def create[A: Schema](id: DocumentId, doc: A): CreateWithIdRequest[NotExecutable] =
    CreateWithId(index = None, id = id, document = Document.from(doc), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CreateIndexRequest]] used for creating an empty index.
   *
   * @param index
   *   the name of the index to be created
   * @return
   *   an instance of [[CreateIndexRequest]] that represents the create index operation to be performed.
   */
  final def createIndex(index: IndexName): CreateIndexRequest =
    CreateIndex(index = index, definition = None)

  /**
   * Constructs an instance of [[CreateIndexRequest]] used for creating an index with a specified definition.
   *
   * @param index
   *   the name of the index to be created
   * @param definition
   *   the definition of the index as JSON, e.g. its settings and mappings
   * @return
   *   an instance of [[CreateIndexRequest]] that represents the create index operation to be performed.
   */
  final def createIndex(index: IndexName, definition: String): CreateIndexRequest =
    CreateIndex(index = index, definition = Some(definition))

  /**
   * Constructs an instance of [[CreateIndexRequest]] used for creating an index with the specified mapping.
   *
   * @param index
   *   the name of the index to be created
   * @param mapping
   *   the [[zio.elasticsearch.mappings.Mapping]] of the index
   * @return
   *   an instance of [[CreateIndexRequest]] that represents the create index operation to be performed.
   */
  final def createIndex(index: IndexName, mapping: Mapping): CreateIndexRequest =
    CreateIndex(index = index, definition = Some(Obj("mappings" -> mapping.toJson).toString))

  /**
   * Constructs an instance of [[CreateIndexRequest]] used for creating an index with the specified settings.
   *
   * @param index
   *   the name of the index to be created
   * @param settings
   *   the [[zio.elasticsearch.request.IndexSettings]] of the index
   * @return
   *   an instance of [[CreateIndexRequest]] that represents the create index operation to be performed.
   */
  final def createIndex(index: IndexName, settings: IndexSettings): CreateIndexRequest =
    CreateIndex(index = index, definition = Some(Obj("settings" -> settings.toJson).toString))

  /**
   * Constructs an instance of [[CreateIndexRequest]] used for creating an index with the specified settings and
   * mapping.
   *
   * @param index
   *   the name of the index to be created
   * @param settings
   *   the [[zio.elasticsearch.request.IndexSettings]] of the index
   * @param mapping
   *   the [[zio.elasticsearch.mappings.Mapping]] of the index
   * @return
   *   an instance of [[CreateIndexRequest]] that represents the create index operation to be performed.
   */
  final def createIndex(index: IndexName, settings: IndexSettings, mapping: Mapping): CreateIndexRequest =
    CreateIndex(
      index = index,
      definition = Some(Obj("settings" -> settings.toJson, "mappings" -> mapping.toJson).toString)
    )

  /**
   * Constructs an instance of [[DeleteAliasRequest]] used for removing an alias from the specified indices. The result
   * is `NotFound` if the alias or an index does not exist.
   *
   * @param index
   *   the index, indices or index pattern to remove the alias from
   * @param alias
   *   the name of the alias to remove
   * @return
   *   an instance of [[DeleteAliasRequest]] that represents the delete alias operation to be performed.
   */
  final def deleteAlias[I: IndexSelector](index: I, alias: IndexName): DeleteAliasRequest =
    DeleteAlias(selectors = index.toSelector, alias = alias)

  /**
   * Constructs an instance of [[DeleteByIdRequest]] used for deleting a document from the specified index by specified
   * ID.
   *
   * @param index
   *   the name of the index to delete the document from
   * @param id
   *   the ID of the document to be deleted
   * @return
   *   an instance of [[DeleteByIdRequest]] that represents delete by id operation to be performed.
   */
  final def deleteById(index: IndexName, id: DocumentId): DeleteByIdRequest[Executable] =
    DeleteById(index = Some(index), id = id, refresh = None, routing = None)

  /**
   * Constructs an instance of [[DeleteByIdRequest]] used for deleting a document by specified ID. This method is
   * intended to be used within a bulk operation where the index is specified at the bulk level.
   *
   * @param id
   *   the ID of the document to be deleted
   * @return
   *   an instance of [[DeleteByIdRequest]] that represents delete by id operation to be performed.
   */
  final def deleteById(id: DocumentId): DeleteByIdRequest[NotExecutable] =
    DeleteById(index = None, id = id, refresh = None, routing = None)

  /**
   * Constructs an instance of [[DeleteByQueryRequest]] used for deleting documents from the specified indices that
   * satisfy specified query. Note that a pattern or `MultiIndex` targets every matching index, and that a pattern that
   * matches no index succeeds without changing anything. If an index named in a `MultiIndex` does not exist, nothing is
   * deleted from any of the indices and the request fails with an [[zio.elasticsearch.result.ElasticHttpException]] of
   * type `index_not_found_exception`.
   *
   * @param index
   *   the index, indices or index pattern to delete documents from
   * @param query
   *   the [[ElasticQuery]] object to query documents which will be deleted
   * @return
   *   an instance of [[DeleteByQueryRequest]] that represents delete by query operation to be performed.
   */
  final def deleteByQuery[I: IndexSelector](index: I, query: ElasticQuery[_]): DeleteByQueryRequest =
    DeleteByQuery(selectors = index.toSelector, query = query, conflicts = None, refresh = None, routing = None)

  /**
   * Constructs an instance of [[DeleteIndexRequest]] used for deleting an index by specified name.
   *
   * @param index
   *   the name of the index to be deleted
   * @return
   *   an instance of [[DeleteIndexRequest]] that represents delete index operation to be performed.
   */
  final def deleteIndex(index: IndexName): DeleteIndexRequest =
    DeleteIndex(index = index)

  /**
   * Constructs an instance of [[ExistsRequest]] used for checking whether document exists.
   *
   * @param index
   *   the name of the index where the document may be located
   * @param id
   *   the ID of the document to check for existence
   * @return
   *   an instance of [[ExistsRequest]] that represents exists operation to be performed.
   */
  final def exists(index: IndexName, id: DocumentId): ExistsRequest =
    Exists(index = index, id = id, routing = None)

  /**
   * Constructs an instance of [[GetAliasesRequest]] used for retrieving the indices an alias points to, together with
   * the options of the alias for each index. The result is empty if the alias does not exist.
   *
   * @param alias
   *   the name of the alias to retrieve
   * @return
   *   an instance of [[GetAliasesRequest]] that represents the get aliases operation to be performed.
   */
  final def getAlias(alias: IndexName): GetAliasesRequest =
    GetAliases(selectors = None, alias = Some(alias))

  /**
   * Constructs an instance of [[GetAliasesRequest]] used for retrieving an alias of the specified indices. The result
   * is empty if the alias does not point to any of the indices, and the request fails with an
   * `index_not_found_exception` if an index does not exist.
   *
   * @param index
   *   the index, indices or index pattern to retrieve the alias of
   * @param alias
   *   the name of the alias to retrieve
   * @return
   *   an instance of [[GetAliasesRequest]] that represents the get aliases operation to be performed.
   */
  final def getAlias[I: IndexSelector](index: I, alias: IndexName): GetAliasesRequest =
    GetAliases(selectors = Some(index.toSelector), alias = Some(alias))

  /**
   * Constructs an instance of [[GetAliasesRequest]] used for retrieving all aliases of the specified indices. The
   * request fails with an `index_not_found_exception` if an index does not exist.
   *
   * @param index
   *   the index, indices or index pattern to retrieve the aliases of
   * @return
   *   an instance of [[GetAliasesRequest]] that represents the get aliases operation to be performed.
   */
  final def getAliases[I: IndexSelector](index: I): GetAliasesRequest =
    GetAliases(selectors = Some(index.toSelector), alias = None)

  /**
   * Constructs an instance of [[GetByIdRequest]] used for retrieving the document from specified index, by specified
   * ID.
   *
   * @param index
   *   the name of the index where the document is located
   * @param id
   *   the ID of the document to retrieve
   * @return
   *   an instance of [[GetByIdRequest]] that represents get by id operation to be performed.
   */
  final def getById(index: IndexName, id: DocumentId): GetByIdRequest =
    GetById(index = index, id = id, refresh = None, routing = None)

  /**
   * Constructs an instance of [[GetMappingRequest]] used for retrieving the mappings of the specified indices.
   *
   * @param index
   *   the index, indices or index pattern to retrieve the mappings of
   * @return
   *   an instance of [[GetMappingRequest]] that represents the get mapping operation to be performed.
   */
  final def getMapping[I: IndexSelector](index: I): GetMappingRequest =
    GetMapping(selectors = index.toSelector)

  /**
   * Constructs an instance of [[GetSettingsRequest]] used for retrieving the settings of the specified indices.
   *
   * @param index
   *   the index, indices or index pattern to retrieve the settings of
   * @return
   *   an instance of [[GetSettingsRequest]] that represents the get settings operation to be performed.
   */
  final def getSettings[I: IndexSelector](index: I): GetSettingsRequest =
    GetSettings(selectors = index.toSelector)

  /**
   * Constructs an instance of [[KNNRequest]] used for performing a k-nearest neighbour (kNN) search. Given a query
   * vector, it finds the k closest vectors and returns those documents as search hits. Requires Elasticsearch 8.4 or
   * newer.
   *
   * @param index
   *   the name of the index or more indices to search in
   * @param query
   *   an instance of [[zio.elasticsearch.query.KNNQuery]] to run
   * @return
   *   an instance of [[KNNRequest]] that represents k-nearest neighbour (kNN) operation to be performed.
   */
  final def knnSearch[I: IndexSelector](index: I, query: KNNQuery[_]): KNNRequest =
    KNN(knn = query, selectors = index.toSelector, filter = None, routing = None)

  /**
   * Constructs an instance of [[MultiGetRequest]] used for retrieving multiple documents from the specified index, by
   * specified IDs, in a single request.
   *
   * @param index
   *   the name of the index where the documents are located
   * @param id
   *   the ID of the first document to retrieve
   * @param ids
   *   the IDs of the rest of the documents to retrieve
   * @return
   *   an instance of [[MultiGetRequest]] that represents multi get operation to be performed.
   */
  final def multiGet(index: IndexName, id: DocumentId, ids: DocumentId*): MultiGetRequest =
    MultiGet(
      target = MultiGetTarget.Ids(index = index, ids = Chunk.fromIterable(id +: ids)),
      excluded = Chunk.empty,
      included = Chunk.empty,
      realtime = None,
      refresh = None,
      routing = None
    )

  /**
   * Constructs an instance of [[MultiGetRequest]] used for retrieving multiple documents, possibly from different
   * indices, by specified pairs of index name and document ID, in a single request.
   *
   * @param doc
   *   the index name and the ID of the first document to retrieve
   * @param docs
   *   the index names and the IDs of the rest of the documents to retrieve
   * @return
   *   an instance of [[MultiGetRequest]] that represents multi get operation to be performed.
   */
  final def multiGet(doc: (IndexName, DocumentId), docs: (IndexName, DocumentId)*): MultiGetRequest =
    MultiGet(
      target = MultiGetTarget.Docs(docs = Chunk.fromIterable(doc +: docs)),
      excluded = Chunk.empty,
      included = Chunk.empty,
      realtime = None,
      refresh = None,
      routing = None
    )

  /**
   * Constructs an instance of [[MultiSearchRequest]] used for executing multiple search and aggregation requests in a
   * single request.
   *
   * @param request
   *   the first [[SearchRequest]], [[SearchAndAggregateRequest]] or [[AggregateRequest]] to execute
   * @param requests
   *   the rest of the [[SearchRequest]]s, [[SearchAndAggregateRequest]]s or [[AggregateRequest]]s to execute
   * @return
   *   an instance of [[MultiSearchRequest]] that represents multi search operation to be performed.
   */
  final def multiSearch(request: MultiSearchableRequest[_], requests: MultiSearchableRequest[_]*): MultiSearchRequest =
    MultiSearch(requests = Chunk.fromIterable(request +: requests), maxConcurrentSearches = None)

  /**
   * Constructs an instance of [[OpenIndexRequest]] used for opening the specified closed indices.
   *
   * @param index
   *   the index, indices or index pattern to open
   * @return
   *   an instance of [[OpenIndexRequest]] that represents the open index operation to be performed.
   */
  final def openIndex[I: IndexSelector](index: I): OpenIndexRequest =
    OpenIndex(selectors = index.toSelector)

  /**
   * Constructs an instance of [[PutMappingRequest]] used for adding properties to the mappings of the specified
   * indices, or for changing the parameters of existing properties that can be updated. Elasticsearch rejects changes
   * to the type of an existing property.
   *
   * @param index
   *   the index, indices or index pattern whose mappings are updated
   * @param mapping
   *   the [[zio.elasticsearch.mappings.Mapping]] to apply
   * @return
   *   an instance of [[PutMappingRequest]] that represents the put mapping operation to be performed.
   */
  final def putMapping[I: IndexSelector](index: I, mapping: Mapping): PutMappingRequest =
    PutMapping(selectors = index.toSelector, body = mapping.toJson.toString)

  /**
   * Constructs an instance of [[PutMappingRequest]] used for updating the mappings of the specified indices with a
   * mapping given as JSON.
   *
   * @param index
   *   the index, indices or index pattern whose mappings are updated
   * @param mapping
   *   the mapping to apply, as JSON (e.g. `{"properties":{"name":{"type":"keyword"}}}`)
   * @return
   *   an instance of [[PutMappingRequest]] that represents the put mapping operation to be performed.
   */
  final def putMapping[I: IndexSelector](index: I, mapping: String): PutMappingRequest =
    PutMapping(selectors = index.toSelector, body = mapping)

  /**
   * Constructs an instance of [[RefreshRequest]] used for refreshing an index with the specified name.
   *
   * @param index
   *   the name of the index or more indices to be refreshed
   * @return
   *   an instance of [[RefreshRequest]] that represents refresh operation to be performed.
   */
  final def refresh[I: IndexSelector](index: I): RefreshRequest =
    Refresh(selectors = index.toSelector)

  /**
   * Constructs an instance of [[ReindexRequest]] used for copying documents from the specified source indices to the
   * destination index. The destination index is not configured from the source indices: create it with the desired
   * mappings and settings before reindexing, otherwise Elasticsearch creates it with dynamic mappings. If an index
   * named in a `MultiIndex` does not exist, the request fails with an `index_not_found_exception` and nothing is
   * copied.
   *
   * @param source
   *   the index, indices or index pattern to copy documents from
   * @param dest
   *   the name of the index to copy documents to
   * @return
   *   an instance of [[ReindexRequest]] that represents the reindex operation to be performed.
   */
  final def reindex[I: IndexSelector](source: I, dest: IndexName): ReindexRequest =
    Reindex(
      source = source.toSelector,
      dest = dest,
      batchSize = None,
      conflicts = None,
      maxDocs = None,
      opType = None,
      pipeline = None,
      query = None,
      refresh = None,
      requestsPerSecond = None,
      script = None,
      slices = None
    )

  /**
   * Constructs an instance of [[SearchRequest]] using the specified parameters.
   *
   * @param index
   *   the name of the index or more indices to search in
   * @param query
   *   the [[ElasticQuery]] object representing the search query to execute
   * @return
   *   an instance of [[SearchRequest]] that represents search operation to be performed.
   */
  final def search[I: IndexSelector](index: I, query: ElasticQuery[_]): SearchRequest =
    Search(params = SearchParams(selectors = index.toSelector, query = query))

  /**
   * Constructs an instance of [[SearchAndAggregateRequest]] using the specified parameters.
   *
   * @param index
   *   the name of the index or more indices to search and aggregate in
   * @param query
   *   an [[ElasticQuery]] object for querying documents
   * @param aggregation
   *   an [[ElasticAggregation]] object for aggregating queried documents
   * @return
   *   an instance of [[SearchAndAggregateRequest]] that represents search and aggregate operations to be performed.
   */
  final def search[I: IndexSelector](
    index: I,
    query: ElasticQuery[_],
    aggregation: ElasticAggregation
  ): SearchAndAggregateRequest =
    SearchAndAggregate(
      aggregation = aggregation,
      params = SearchParams(selectors = index.toSelector, query = query)
    )

  /**
   * Constructs an instance of [[UpdateRequest]] used for updating the document in the specified index, by specified ID.
   *
   * @param index
   *   the name of the index containing the document to update
   * @param id
   *   the ID of the document to update
   * @param doc
   *   the document to be updated, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be updated. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[UpdateRequest]] that represents update operation to be performed.
   */
  final def update[A: Schema](index: IndexName, id: DocumentId, doc: A): UpdateRequest[Executable] =
    Update(
      index = Some(index),
      id = id,
      doc = Some(Document.from(doc)),
      refresh = None,
      routing = None,
      script = None,
      upsert = None
    )

  /**
   * Constructs an instance of [[UpdateRequest]] used for updating a document by specified ID. This method is intended
   * to be used within a bulk operation where the index is specified at the bulk level.
   *
   * @param id
   *   the ID of the document to update
   * @param doc
   *   the document to be updated, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be updated. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[UpdateRequest]] that represents update operation to be performed.
   */
  final def update[A: Schema](id: DocumentId, doc: A): UpdateRequest[NotExecutable] =
    Update(
      index = None,
      id = id,
      doc = Some(Document.from(doc)),
      refresh = None,
      routing = None,
      script = None,
      upsert = None
    )

  /**
   * Constructs an instance of [[UpdateAliasesRequest]] used for adding and removing aliases and deleting indices in a
   * single atomic request, built with the [[zio.elasticsearch.request.AliasAction]] constructors. If an action fails,
   * the request fails with an [[zio.elasticsearch.result.ElasticHttpException]] describing the error of the first
   * failed action, and the whole response is available in its `body`. Note that Elasticsearch 8.14 and later still
   * apply the other actions of a request with several actions, and that older versions ignore the removal of a missing
   * alias if another action of the request succeeds. To swap an alias atomically, set
   * [[zio.elasticsearch.request.RemoveAliasAction.mustExist]] to `true` on its `remove` action.
   *
   * @param action
   *   the first [[zio.elasticsearch.request.AliasAction]] to perform
   * @param actions
   *   the rest of the [[zio.elasticsearch.request.AliasAction]]s to perform
   * @return
   *   an instance of [[UpdateAliasesRequest]] that represents the update aliases operation to be performed.
   */
  final def updateAliases(action: AliasAction, actions: AliasAction*): UpdateAliasesRequest =
    UpdateAliases(actions = Chunk.fromIterable(action +: actions))

  /**
   * Constructs an instance of [[UpdateByQueryRequest]] used for updating all documents in the specified indices. Note
   * that a pattern or `MultiIndex` targets every matching index, and that a pattern that matches no index succeeds
   * without changing anything. If an index named in a `MultiIndex` does not exist, the request fails with an
   * `index_not_found_exception` and nothing is updated in any of the indices.
   *
   * @param index
   *   the index, indices or index pattern to update documents in
   * @param script
   *   a script containing the update logic to apply
   * @return
   *   an instance of [[UpdateByQueryRequest]] that represents update all operation to be performed.
   */
  final def updateAllByQuery[I: IndexSelector](index: I, script: Script): UpdateByQueryRequest =
    UpdateByQuery(
      selectors = index.toSelector,
      script = script,
      conflicts = None,
      query = None,
      refresh = None,
      routing = None
    )

  /**
   * Constructs an instance of [[UpdateByQueryRequest]] used for updating documents matching specified query in the
   * specified indices. Note that a pattern or `MultiIndex` targets every matching index, and that a pattern that
   * matches no index succeeds without changing anything. If an index named in a `MultiIndex` does not exist, the
   * request fails with an `index_not_found_exception` and nothing is updated in any of the indices.
   *
   * @param index
   *   the index, indices or index pattern to update documents in
   * @param query
   *   an [[ElasticQuery]] object representing a search query used to find documents to update
   * @param script
   *   a script containing the update logic to apply
   * @return
   *   an instance of [[UpdateByQueryRequest]] that represents update by query operation to be performed.
   */
  final def updateByQuery[I: IndexSelector](index: I, query: ElasticQuery[_], script: Script): UpdateByQueryRequest =
    UpdateByQuery(
      selectors = index.toSelector,
      script = script,
      conflicts = None,
      query = Some(query),
      refresh = None,
      routing = None
    )

  /**
   * Constructs an instance of [[UpdateRequest]] used for updating the document with specified ID in the specified
   * index.
   *
   * @param index
   *   the name of the index containing the document to update
   * @param id
   *   the ID of the document to update
   * @param script
   *   a script containing the update logic to apply to the document
   * @return
   *   an instance of [[UpdateRequest]] that represents update by script operation to be performed.
   */
  final def updateByScript(index: IndexName, id: DocumentId, script: Script): UpdateRequest[Executable] =
    Update(
      index = Some(index),
      id = id,
      doc = None,
      refresh = None,
      routing = None,
      script = Some(script),
      upsert = None
    )

  /**
   * Constructs an instance of [[UpdateRequest]] used for updating the document with specified ID. This method is
   * intended to be used within a bulk operation where the index is specified at the bulk level.
   *
   * @param id
   *   the ID of the document to update
   * @param script
   *   a script containing the update logic to apply to the document
   * @return
   *   an instance of [[UpdateRequest]] that represents update by script operation to be performed.
   */
  final def updateByScript(id: DocumentId, script: Script): UpdateRequest[NotExecutable] =
    Update(
      index = None,
      id = id,
      doc = None,
      refresh = None,
      routing = None,
      script = Some(script),
      upsert = None
    )

  /**
   * Constructs an instance of [[UpdateSettingsRequest]] used for updating the settings of the specified indices. Static
   * settings can only be updated on closed indices.
   *
   * @param index
   *   the index, indices or index pattern whose settings are updated
   * @param settings
   *   the [[zio.elasticsearch.request.IndexSettings]] to apply
   * @return
   *   an instance of [[UpdateSettingsRequest]] that represents the update settings operation to be performed.
   */
  final def updateSettings[I: IndexSelector](index: I, settings: IndexSettings): UpdateSettingsRequest =
    UpdateSettings(selectors = index.toSelector, body = settings.toJson.toString)

  /**
   * Constructs an instance of [[UpdateSettingsRequest]] used for updating the settings of the specified indices with
   * settings given as JSON.
   *
   * @param index
   *   the index, indices or index pattern whose settings are updated
   * @param settings
   *   the settings to apply, as JSON (e.g. `{"index":{"number_of_replicas":2}}`)
   * @return
   *   an instance of [[UpdateSettingsRequest]] that represents the update settings operation to be performed.
   */
  final def updateSettings[I: IndexSelector](index: I, settings: String): UpdateSettingsRequest =
    UpdateSettings(selectors = index.toSelector, body = settings)

  /**
   * Constructs an instance of [[CreateOrUpdateRequest]] used for creating or updating the document in the specified
   * index with specified ID.
   *
   * @param index
   *   the name of the index to create or update the document in
   * @param id
   *   the ID of the document to be created or updated
   * @param doc
   *   the document to be created or updated, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created or updated. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateOrUpdateRequest]] that represents upsert operation to be performed.
   */
  final def upsert[A: Schema](index: IndexName, id: DocumentId, doc: A): CreateOrUpdateRequest[Executable] =
    CreateOrUpdate(index = Some(index), id = id, document = Document.from(doc), refresh = None, routing = None)

  /**
   * Constructs an instance of [[CreateOrUpdateRequest]] used for creating or updating a document with a specified ID.
   * This method is intended to be used within a bulk operation where the index is specified at the bulk level.
   *
   * @param id
   *   the ID of the document to be created or updated
   * @param doc
   *   the document to be created or updated, represented by an instance of type `A`
   * @tparam A
   *   the type of the document to be created or updated. An implicit `Schema` instance must be in scope for this type
   * @return
   *   an instance of [[CreateOrUpdateRequest]] that represents upsert operation to be performed.
   */
  final def upsert[A: Schema](id: DocumentId, doc: A): CreateOrUpdateRequest[NotExecutable] =
    CreateOrUpdate(index = None, id = id, document = Document.from(doc), refresh = None, routing = None)

  sealed trait AggregateRequest extends MultiSearchableRequest[AggregateResult]

  private[elasticsearch] final case class Aggregate(
    selectors: String,
    aggregation: ElasticAggregation
  ) extends AggregateRequest {
    private[elasticsearch] def multiSearchHeader: Json = Obj("index" -> selectors.toJson)

    private[elasticsearch] def toJson: Json = Obj("size" -> 0.toJson, "aggs" -> aggregation.toJson)
  }

  sealed trait AliasExistsRequest extends ElasticRequest[Boolean, Executable]

  private[elasticsearch] final case class AliasExists(selectors: Option[String], alias: IndexName)
      extends AliasExistsRequest

  sealed trait BulkRequest
      extends ElasticRequest[BulkResponse, Executable]
      with HasRefreshPolicy[BulkRequest]
      with HasRouting[BulkRequest]

  private[elasticsearch] final case class Bulk(
    requests: Chunk[BulkableRequest[_, _]],
    index: Option[IndexName],
    refresh: Option[RefreshPolicy],
    routing: Option[Routing]
  ) extends BulkRequest { self =>

    def refresh(value: RefreshPolicy): BulkRequest =
      self.copy(refresh = Some(value))

    def routing(value: Routing): BulkRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] lazy val body: String = requests.flatMap {
      case Create(index, document, _, routing) =>
        Chunk(
          getActionAndMeta(
            requestType = "create",
            index = index.orElse(this.index),
            id = None,
            routing = routing
          ),
          document.raw
        )
      case CreateWithId(index, id, document, _, routing) =>
        Chunk(
          getActionAndMeta(
            requestType = "create",
            index = index.orElse(this.index),
            id = Some(id),
            routing = routing
          ),
          document.raw
        )
      case CreateOrUpdate(index, id, document, _, routing) =>
        Chunk(
          getActionAndMeta(
            requestType = "index",
            index = index.orElse(this.index),
            id = Some(id),
            routing = routing
          ),
          document.raw
        )
      case DeleteById(index, id, _, routing) =>
        Chunk(
          getActionAndMeta(
            requestType = "delete",
            index = index.orElse(this.index),
            id = Some(id),
            routing = routing
          )
        )
      case update @ Update(index, id, _, _, routing, _, _) =>
        Chunk(
          getActionAndMeta(
            requestType = "update",
            index = index.orElse(this.index),
            id = Some(id),
            routing = routing
          ),
          update.body
        )
    }.mkString(start = "", sep = "\n", end = "\n")
  }

  sealed trait CloseIndexRequest extends ElasticRequest[Unit, Executable]

  private[elasticsearch] final case class CloseIndex(selectors: String) extends CloseIndexRequest

  sealed trait CountRequest extends ElasticRequest[Long, Executable] with HasRouting[CountRequest]

  private[elasticsearch] final case class Count(
    selectors: String,
    query: Option[ElasticQuery[_]],
    routing: Option[Routing]
  ) extends CountRequest { self =>

    def routing(value: Routing): CountRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json = query.fold(Obj())(q => Obj("query" -> q.toJson(fieldPath = None)))
  }

  sealed trait CreateRequest[X <: IsExecutable]
      extends BulkableRequest[DocumentId, X]
      with HasRefreshPolicy[CreateRequest[X]]
      with HasRouting[CreateRequest[X]]

  private[elasticsearch] final case class Create[X <: IsExecutable](
    index: Option[IndexName],
    document: Document,
    refresh: Option[RefreshPolicy],
    routing: Option[Routing]
  ) extends CreateRequest[X] { self =>
    def index(newIndex: IndexName)(implicit ev: X =:= NotExecutable): CreateRequest[Executable] =
      Create(Some(newIndex), document, refresh, routing)

    def refresh(value: RefreshPolicy): CreateRequest[X] =
      self.copy(refresh = Some(value))

    def routing(value: Routing): CreateRequest[X] =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      document.json
  }

  sealed trait CreateIndexRequest extends ElasticRequest[CreationOutcome, Executable]

  private[elasticsearch] final case class CreateIndex(
    index: IndexName,
    definition: Option[String]
  ) extends CreateIndexRequest {

    private[elasticsearch] def toJson: String = definition.getOrElse("")
  }

  sealed trait CreateOrUpdateRequest[X <: IsExecutable]
      extends BulkableRequest[Unit, X]
      with HasRefreshPolicy[CreateOrUpdateRequest[X]]
      with HasRouting[CreateOrUpdateRequest[X]]

  private[elasticsearch] final case class CreateOrUpdate[X <: IsExecutable](
    index: Option[IndexName],
    id: DocumentId,
    document: Document,
    refresh: Option[RefreshPolicy],
    routing: Option[Routing]
  ) extends CreateOrUpdateRequest[X] { self =>
    def index(newIndex: IndexName)(implicit
      ev: X =:= NotExecutable
    ): CreateOrUpdateRequest[Executable] =
      CreateOrUpdate(Some(newIndex), id, document, refresh, routing)

    def refresh(value: RefreshPolicy): CreateOrUpdateRequest[X] =
      self.copy(refresh = Some(value))

    def routing(value: Routing): CreateOrUpdateRequest[X] =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      document.json
  }

  sealed trait CreateWithIdRequest[X <: IsExecutable]
      extends BulkableRequest[CreationOutcome, X]
      with HasRefreshPolicy[CreateWithIdRequest[X]]
      with HasRouting[CreateWithIdRequest[X]]

  private[elasticsearch] final case class CreateWithId[X <: IsExecutable](
    index: Option[IndexName],
    id: DocumentId,
    document: Document,
    refresh: Option[RefreshPolicy],
    routing: Option[Routing]
  ) extends CreateWithIdRequest[X] { self =>
    def index(newIndex: IndexName)(implicit ev: X =:= NotExecutable): CreateWithIdRequest[Executable] =
      CreateWithId(Some(newIndex), id, document, refresh, routing)

    def refresh(value: RefreshPolicy): CreateWithIdRequest[X] =
      self.copy(refresh = Some(value))

    def routing(value: Routing): CreateWithIdRequest[X] =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      document.json
  }

  sealed trait DeleteAliasRequest extends ElasticRequest[DeletionOutcome, Executable]

  private[elasticsearch] final case class DeleteAlias(selectors: String, alias: IndexName) extends DeleteAliasRequest

  sealed trait DeleteByIdRequest[X <: IsExecutable]
      extends BulkableRequest[DeletionOutcome, X]
      with HasRefreshPolicy[DeleteByIdRequest[X]]
      with HasRouting[DeleteByIdRequest[X]]

  private[elasticsearch] final case class DeleteById[X <: IsExecutable](
    index: Option[IndexName],
    id: DocumentId,
    refresh: Option[RefreshPolicy],
    routing: Option[Routing]
  ) extends DeleteByIdRequest[X] { self =>
    def index(newIndex: IndexName)(implicit
      ev: X =:= NotExecutable
    ): DeleteByIdRequest[Executable] =
      DeleteById(Some(newIndex), id, refresh, routing)

    def refresh(value: RefreshPolicy): DeleteByIdRequest[X] =
      self.copy(refresh = Some(value))

    def routing(value: Routing): DeleteByIdRequest[X] =
      self.copy(routing = Some(value))
  }

  sealed trait DeleteByQueryRequest
      extends ElasticRequest[DeleteByQueryResult, Executable]
      with HasRefresh[DeleteByQueryRequest]
      with HasRouting[DeleteByQueryRequest] {

    /**
     * Sets the conflict detection mode for the [[zio.elasticsearch.ElasticRequest.DeleteByQueryRequest]].
     *
     * @param value
     *   the [[zio.elasticsearch.request.UpdateConflicts]] value to be set, `Proceed` to count version conflicts in the
     *   result instead of failing the request
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.DeleteByQueryRequest]] with the conflict detection mode
     *   configured.
     */
    def conflicts(value: UpdateConflicts): DeleteByQueryRequest
  }

  private[elasticsearch] final case class DeleteByQuery(
    selectors: String,
    query: ElasticQuery[_],
    conflicts: Option[UpdateConflicts],
    refresh: Option[Boolean],
    routing: Option[Routing]
  ) extends DeleteByQueryRequest { self =>

    def conflicts(value: UpdateConflicts): DeleteByQueryRequest =
      self.copy(conflicts = Some(value))

    def refresh(value: Boolean): DeleteByQueryRequest =
      self.copy(refresh = Some(value))

    def routing(value: Routing): DeleteByQueryRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      Obj("query" -> query.toJson(fieldPath = None))
  }

  sealed trait DeleteIndexRequest extends ElasticRequest[DeletionOutcome, Executable]

  private[elasticsearch] final case class DeleteIndex(index: IndexName) extends DeleteIndexRequest

  sealed trait ExistsRequest extends ElasticRequest[Boolean, Executable] with HasRouting[ExistsRequest]

  private[elasticsearch] final case class Exists(
    index: IndexName,
    id: DocumentId,
    routing: Option[Routing]
  ) extends ExistsRequest { self =>

    def routing(value: Routing): ExistsRequest =
      self.copy(routing = Some(value))
  }

  sealed trait GetAliasesRequest extends ElasticRequest[Chunk[IndexAlias], Executable]

  private[elasticsearch] final case class GetAliases(selectors: Option[String], alias: Option[IndexName])
      extends GetAliasesRequest

  sealed trait GetMappingRequest extends ElasticRequest[GetMappingResult, Executable]

  private[elasticsearch] final case class GetMapping(selectors: String) extends GetMappingRequest

  sealed trait GetSettingsRequest extends ElasticRequest[GetSettingsResult, Executable]

  private[elasticsearch] final case class GetSettings(selectors: String) extends GetSettingsRequest

  sealed trait GetByIdRequest
      extends ElasticRequest[GetResult, Executable]
      with HasRefresh[GetByIdRequest]
      with HasRouting[GetByIdRequest]

  private[elasticsearch] final case class GetById(
    index: IndexName,
    id: DocumentId,
    refresh: Option[Boolean],
    routing: Option[Routing]
  ) extends GetByIdRequest { self =>

    def refresh(value: Boolean): GetByIdRequest =
      self.copy(refresh = Some(value))

    def routing(value: Routing): GetByIdRequest =
      self.copy(routing = Some(value))
  }

  sealed trait KNNRequest extends ElasticRequest[KNNSearchResult, Executable] with HasRouting[KNNRequest] {

    /**
     * Adds an [[zio.elasticsearch.ElasticQuery]] to the [[zio.elasticsearch.ElasticRequest.KNNRequest]] to filter the
     * documents that can match. If not provided, all documents are allowed to match.
     *
     * @param query
     *   [[zio.elasticsearch.ElasticQuery]] object for filtering the matching documents
     * @return
     *   an instance of a [[zio.elasticsearch.ElasticRequest.KNNRequest]] that represents the kNN search operation
     *   enriched with filter query.
     */
    def filter(query: ElasticQuery[_]): KNNRequest
  }

  private[elasticsearch] final case class KNN(
    knn: KNNQuery[_],
    selectors: String,
    filter: Option[ElasticQuery[_]],
    routing: Option[Routing]
  ) extends KNNRequest { self =>

    def filter(query: ElasticQuery[_]): KNNRequest =
      self.copy(filter = Some(query))

    def routing(value: Routing): KNNRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json = {
      val filterJson: Json = filter.fold(Obj())(f => Obj("filter" -> f.toJson(None)))
      Obj("knn" -> (knn.toJson merge filterJson), "size" -> knn.k.toJson)
    }
  }

  sealed trait MultiGetRequest
      extends ElasticRequest[MultiGetResult, Executable]
      with HasRefresh[MultiGetRequest]
      with HasRouting[MultiGetRequest]
      with HasSourceFiltering[MultiGetRequest] {

    /**
     * Configures whether the [[zio.elasticsearch.ElasticRequest.MultiGetRequest]] is performed in real time or on
     * searchable documents only.
     *
     * @param value
     *   should be `true` if documents should be retrieved in real time, `false` otherwise
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.MultiGetRequest]] enriched with the `realtime` parameter.
     */
    def realtime(value: Boolean): MultiGetRequest
  }

  private[elasticsearch] sealed trait MultiGetTarget

  private[elasticsearch] object MultiGetTarget {
    final case class Ids(index: IndexName, ids: Chunk[DocumentId]) extends MultiGetTarget

    final case class Docs(docs: Chunk[(IndexName, DocumentId)]) extends MultiGetTarget
  }

  private[elasticsearch] final case class MultiGet(
    target: MultiGetTarget,
    excluded: Chunk[String],
    included: Chunk[String],
    realtime: Option[Boolean],
    refresh: Option[Boolean],
    routing: Option[Routing]
  ) extends MultiGetRequest { self =>

    def realtime(value: Boolean): MultiGetRequest =
      self.copy(realtime = Some(value))

    def refresh(value: Boolean): MultiGetRequest =
      self.copy(refresh = Some(value))

    def routing(value: Routing): MultiGetRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] lazy val index: Option[IndexName] =
      target match {
        case MultiGetTarget.Ids(index, _) => Some(index)
        case MultiGetTarget.Docs(_)       => None
      }

    private[elasticsearch] def toJson: Json =
      target match {
        case MultiGetTarget.Ids(_, ids) =>
          Obj("ids" -> Arr(ids.map(id => DocumentId.unwrap(id).toJson)))
        case MultiGetTarget.Docs(docs) =>
          Obj("docs" -> Arr(docs.map { case (index, id) =>
            Obj("_index" -> IndexName.unwrap(index).toJson, "_id" -> DocumentId.unwrap(id).toJson)
          }))
      }

    private[elasticsearch] def withExcluded(fields: Chunk[String]): MultiGetRequest =
      self.copy(excluded = excluded ++ fields)

    private[elasticsearch] def withIncluded(fields: Chunk[String]): MultiGetRequest =
      self.copy(included = included ++ fields)
  }

  sealed trait MultiSearchRequest extends ElasticRequest[MultiSearchResult, Executable] {

    /**
     * Sets the maximum number of concurrent searches the [[zio.elasticsearch.ElasticRequest.MultiSearchRequest]] can
     * execute.
     *
     * @param value
     *   a positive number representing the maximum number of searches executed concurrently
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.MultiSearchRequest]] enriched with the
     *   `max_concurrent_searches` parameter.
     */
    def maxConcurrentSearches(value: Int): MultiSearchRequest
  }

  private[elasticsearch] final case class MultiSearch(
    requests: Chunk[MultiSearchableRequest[_]],
    maxConcurrentSearches: Option[Int]
  ) extends MultiSearchRequest { self =>

    def maxConcurrentSearches(value: Int): MultiSearchRequest =
      self.copy(maxConcurrentSearches = Some(value))

    private[elasticsearch] lazy val body: String =
      requests
        .flatMap(r => Chunk(r.multiSearchHeader, r.toJson))
        .mkString(start = "", sep = "\n", end = "\n")
  }

  sealed trait OpenIndexRequest extends ElasticRequest[Unit, Executable]

  private[elasticsearch] final case class OpenIndex(selectors: String) extends OpenIndexRequest

  sealed trait PutMappingRequest extends ElasticRequest[Unit, Executable]

  private[elasticsearch] final case class PutMapping(selectors: String, body: String) extends PutMappingRequest

  sealed trait RefreshRequest extends ElasticRequest[Boolean, Executable]

  private[elasticsearch] final case class Refresh(selectors: String) extends RefreshRequest

  sealed trait ReindexRequest extends ElasticRequest[ReindexResult, Executable] with HasRefresh[ReindexRequest] {

    /**
     * Sets the number of documents the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] reads from the source
     * indices in each batch (`source.size`). Defaults to 1000 in Elasticsearch.
     *
     * @param value
     *   a positive number of documents read in each batch
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `source.size`
     *   parameter.
     */
    def batchSize(value: Int): ReindexRequest

    /**
     * Sets the conflict detection mode for the [[zio.elasticsearch.ElasticRequest.ReindexRequest]].
     *
     * @param value
     *   the [[zio.elasticsearch.request.UpdateConflicts]] value to be set, `Proceed` to count version conflicts in the
     *   result instead of failing the request
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] with the conflict detection mode
     *   configured.
     */
    def conflicts(value: UpdateConflicts): ReindexRequest

    /**
     * Runs the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] in the background (`wait_for_completion=false`).
     * Elasticsearch validates the request, starts a task that copies the documents and responds right away with the ID
     * of that task. Set all other options of the request before calling this method. The progress and the result of the
     * task are available from the Elasticsearch task management API (`GET _tasks/<taskId>`).
     *
     * @return
     *   an instance of [[zio.elasticsearch.ElasticRequest.ReindexInBackgroundRequest]] that represents the reindex
     *   operation to be started.
     */
    def inBackground: ReindexInBackgroundRequest

    /**
     * Sets the maximum number of documents the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] copies.
     *
     * @param value
     *   a positive number of documents to copy
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `max_docs` parameter.
     */
    def maxDocs(value: Int): ReindexRequest

    /**
     * Sets the operation used to write documents to the destination index of the
     * [[zio.elasticsearch.ElasticRequest.ReindexRequest]]. With `Create`, documents that already exist in the
     * destination index are version conflicts.
     *
     * @param value
     *   the [[zio.elasticsearch.request.OpType]] value to be set
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `dest.op_type`
     *   parameter.
     */
    def opType(value: OpType): ReindexRequest

    /**
     * Sets the ingest pipeline the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] runs documents through before
     * writing them to the destination index.
     *
     * @param value
     *   the name of the ingest pipeline
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `dest.pipeline`
     *   parameter.
     */
    def pipeline(value: String): ReindexRequest

    /**
     * Sets the query that selects the documents the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] copies. If not
     * provided, all documents are copied.
     *
     * @param value
     *   the [[zio.elasticsearch.ElasticQuery]] object to select documents with
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `source.query`
     *   parameter.
     */
    def query(value: ElasticQuery[_]): ReindexRequest

    /**
     * Throttles the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] to the given number of documents per second.
     *
     * @param value
     *   a positive number of documents per second, or `-1` to disable throttling
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `requests_per_second`
     *   parameter.
     */
    def requestsPerSecond(value: Double): ReindexRequest

    /**
     * Sets the script the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] runs on each document before writing it
     * to the destination index.
     *
     * @param value
     *   the [[zio.elasticsearch.script.Script]] to run on each document
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `script` parameter.
     */
    def script(value: Script): ReindexRequest

    /**
     * Sets the number of slices the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] is divided into, to copy
     * documents in parallel.
     *
     * @param value
     *   a positive number of slices
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] enriched with the `slices` parameter.
     */
    def slices(value: Int): ReindexRequest

    /**
     * Lets Elasticsearch choose the number of slices the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] is divided
     * into, usually one slice per shard. Same as setting `slices` to `auto`.
     *
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.ReindexRequest]] with the `slices` parameter set to
     *   `auto`.
     */
    def slicesAuto: ReindexRequest
  }

  private[elasticsearch] final case class Reindex(
    source: String,
    dest: IndexName,
    batchSize: Option[Int],
    conflicts: Option[UpdateConflicts],
    maxDocs: Option[Int],
    opType: Option[OpType],
    pipeline: Option[String],
    query: Option[ElasticQuery[_]],
    refresh: Option[Boolean],
    requestsPerSecond: Option[Double],
    script: Option[Script],
    slices: Option[String]
  ) extends ReindexRequest { self =>

    def batchSize(value: Int): ReindexRequest =
      self.copy(batchSize = Some(value))

    def conflicts(value: UpdateConflicts): ReindexRequest =
      self.copy(conflicts = Some(value))

    def inBackground: ReindexInBackgroundRequest =
      ReindexInBackground(request = self)

    def maxDocs(value: Int): ReindexRequest =
      self.copy(maxDocs = Some(value))

    def opType(value: OpType): ReindexRequest =
      self.copy(opType = Some(value))

    def pipeline(value: String): ReindexRequest =
      self.copy(pipeline = Some(value))

    def query(value: ElasticQuery[_]): ReindexRequest =
      self.copy(query = Some(value))

    def refresh(value: Boolean): ReindexRequest =
      self.copy(refresh = Some(value))

    def requestsPerSecond(value: Double): ReindexRequest =
      self.copy(requestsPerSecond = Some(value))

    def script(value: Script): ReindexRequest =
      self.copy(script = Some(value))

    def slices(value: Int): ReindexRequest =
      self.copy(slices = Some(value.toString))

    def slicesAuto: ReindexRequest =
      self.copy(slices = Some("auto"))

    private[elasticsearch] def toJson: Json =
      Obj(
        Chunk(
          conflicts.map(c => "conflicts" -> c.toString.toJson),
          maxDocs.map(m => "max_docs" -> m.toJson),
          Some(
            "source" -> Obj(
              Chunk(
                Some("index" -> source.toJson),
                query.map(q => "query" -> q.toJson(fieldPath = None)),
                batchSize.map(s => "size" -> s.toJson)
              ).flatten
            )
          ),
          Some(
            "dest" -> Obj(
              Chunk(
                Some("index" -> IndexName.unwrap(dest).toJson),
                opType.map(o => "op_type" -> o.toString.toJson),
                pipeline.map(p => "pipeline" -> p.toJson)
              ).flatten
            )
          ),
          script.map(s => "script" -> s.toJson)
        ).flatten
      )
  }

  sealed trait ReindexInBackgroundRequest extends ElasticRequest[TaskId, Executable]

  private[elasticsearch] final case class ReindexInBackground(request: Reindex) extends ReindexInBackgroundRequest

  sealed trait SearchRequest
      extends MultiSearchableRequest[SearchResult]
      with HasCollapse[SearchRequest]
      with HasFrom[SearchRequest]
      with HasHighlights[SearchRequest]
      with HasRouting[SearchRequest]
      with HasSearchAfter[SearchRequest]
      with HasSearchExecution[SearchRequest]
      with HasSize[SearchRequest]
      with HasSort[SearchRequest]
      with HasSourceFiltering[SearchRequest]
      with HasSuggesters[SearchRequest]
      with HasVersioning[SearchRequest] {

    /**
     * Adds an [[zio.elasticsearch.aggregation.ElasticAggregation]] to the
     * [[zio.elasticsearch.ElasticRequest.SearchRequest]].
     *
     * @param aggregation
     *   [[zio.elasticsearch.ElasticAggregation]] object for aggregating documents
     * @return
     *   an instance of a [[zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest]] that represents search and
     *   aggregate operations to be performed.
     */
    def aggregate(aggregation: ElasticAggregation): SearchAndAggregateRequest
  }

  private[elasticsearch] final case class Search(params: SearchParams)
      extends SearchRequest
      with SearchBuilder[SearchRequest] { self =>

    def aggregate(aggregation: ElasticAggregation): SearchAndAggregateRequest =
      SearchAndAggregate(aggregation = aggregation, params = params)

    private[elasticsearch] def toJson: Json =
      params.toJson

    private[elasticsearch] def withParams(f: SearchParams => SearchParams): SearchRequest =
      self.copy(params = f(params))
  }

  sealed trait SearchAndAggregateRequest
      extends MultiSearchableRequest[SearchAndAggregateResult]
      with HasCollapse[SearchAndAggregateRequest]
      with HasFrom[SearchAndAggregateRequest]
      with HasHighlights[SearchAndAggregateRequest]
      with HasRouting[SearchAndAggregateRequest]
      with HasSearchAfter[SearchAndAggregateRequest]
      with HasSearchExecution[SearchAndAggregateRequest]
      with HasSize[SearchAndAggregateRequest]
      with HasSort[SearchAndAggregateRequest]
      with HasSourceFiltering[SearchAndAggregateRequest]
      with HasSuggesters[SearchAndAggregateRequest]
      with HasVersioning[SearchAndAggregateRequest]

  private[elasticsearch] final case class SearchAndAggregate(aggregation: ElasticAggregation, params: SearchParams)
      extends SearchAndAggregateRequest
      with SearchBuilder[SearchAndAggregateRequest] { self =>

    private[elasticsearch] def toJson: Json =
      params.toJson.merge(Obj("aggs" -> aggregation.toJson))

    private[elasticsearch] def withParams(f: SearchParams => SearchParams): SearchAndAggregateRequest =
      self.copy(params = f(params))
  }

  /**
   * The parameters shared by [[SearchRequest]] and [[SearchAndAggregateRequest]]. A new search parameter is added here
   * and in [[SearchBuilder]], so that both requests support it.
   */
  private[elasticsearch] final case class SearchParams(
    selectors: String,
    query: ElasticQuery[_],
    excluded: Chunk[String] = Chunk.empty,
    included: Chunk[String] = Chunk.empty,
    sortBy: Chunk[Sort] = Chunk.empty,
    allowPartialSearchResults: Option[Boolean] = None,
    collapse: Option[Collapse] = None,
    explain: Option[Boolean] = None,
    from: Option[Int] = None,
    highlights: Option[Highlights] = None,
    minScore: Option[Double] = None,
    preference: Option[String] = None,
    routing: Option[Routing] = None,
    searchAfter: Option[Json] = None,
    searchType: Option[SearchType] = None,
    seqNoPrimaryTerm: Option[Boolean] = None,
    size: Option[Int] = None,
    suggesters: Chunk[ElasticSuggester] = Chunk.empty,
    terminateAfter: Option[Int] = None,
    timeout: Option[Duration] = None,
    trackTotalHits: Option[Json] = None,
    version: Option[Boolean] = None
  ) {

    /**
     * The header of the request in a multi search, which contains the parameters that are sent in the URL of a single
     * search.
     */
    private[elasticsearch] def multiSearchHeader: Json =
      Obj(
        Chunk(
          Some("index" -> selectors.toJson),
          allowPartialSearchResults.map(value => "allow_partial_search_results" -> value.toJson),
          preference.map(value => "preference" -> value.toJson),
          routing.map(value => "routing" -> Routing.unwrap(value).toJson),
          searchType.map(value => "search_type" -> value.value.toJson)
        ).flatten
      )

    private[elasticsearch] def toJson: Json = {
      val sourceJson: Option[(String, Json)] =
        (included, excluded) match {
          case (Chunk(), Chunk()) =>
            None
          case (is, Chunk()) =>
            Some("_source" -> Obj("includes" -> Arr(is.map(_.toJson))))
          case (Chunk(), es) =>
            Some("_source" -> Obj("excludes" -> Arr(es.map(_.toJson))))
          case (is, es) =>
            Some("_source" -> Obj("includes" -> Arr(is.map(_.toJson)), "excludes" -> Arr(es.map(_.toJson))))
        }

      Obj(
        Chunk(
          Some("query" -> query.toJson(fieldPath = None)),
          from.map(f => "from" -> f.toJson),
          size.map(s => "size" -> s.toJson),
          highlights.map(h => "highlight" -> h.toJson(None)),
          if (sortBy.nonEmpty) Some("sort" -> Arr(sortBy.map(_.toJson))) else None,
          searchAfter.map(sa => "search_after" -> sa),
          collapse.map(c => "collapse" -> c.toJson),
          seqNoPrimaryTerm.map(value => "seq_no_primary_term" -> value.toJson),
          version.map(value => "version" -> value.toJson),
          explain.map(value => "explain" -> value.toJson),
          minScore.map(value => "min_score" -> value.toJson),
          terminateAfter.map(value => "terminate_after" -> value.toJson),
          timeout.map(value => "timeout" -> SearchParams.timeValue(value).toJson),
          trackTotalHits.map(value => "track_total_hits" -> value),
          sourceJson,
          if (suggesters.nonEmpty) Some("suggest" -> Obj(suggesters.map(s => s.name -> s.toJson))) else None
        ).flatten
      )
    }
  }

  private[elasticsearch] object SearchParams {

    /**
     * Formats the duration as an Elasticsearch time value, in the largest unit that represents it exactly. A duration
     * of at least [[zio.Duration.Infinity]] is formatted as `-1`, which Elasticsearch reads as no timeout, and a
     * negative duration as `0s`.
     */
    private[elasticsearch] def timeValue(duration: Duration): String =
      if (duration.compareTo(Duration.Infinity) >= 0) "-1"
      else if (duration.isNegative) TimeValue(Duration.Zero)
      else TimeValue(duration)
  }

  /**
   * The builder methods shared by [[SearchRequest]] and [[SearchAndAggregateRequest]], implemented once on top of
   * [[SearchParams]].
   *
   * @tparam R
   *   the type of the request returned by the builder methods
   */
  private[elasticsearch] sealed trait SearchBuilder[R] {

    private[elasticsearch] final def multiSearchHeader: Json = params.multiSearchHeader

    private[elasticsearch] def params: SearchParams

    private[elasticsearch] final def routing: Option[Routing] = params.routing

    private[elasticsearch] final def selectors: String = params.selectors

    private[elasticsearch] def withParams(f: SearchParams => SearchParams): R

    final def allowPartialSearchResults(value: Boolean): R =
      withParams(_.copy(allowPartialSearchResults = Some(value)))

    final def collapse(value: Collapse): R =
      withParams(_.copy(collapse = Some(value)))

    final def explain(value: Boolean): R =
      withParams(_.copy(explain = Some(value)))

    final def from(value: Int): R =
      withParams(_.copy(from = Some(value)))

    final def highlights(value: Highlights): R =
      withParams(_.copy(highlights = Some(value)))

    final def minScore(value: Double): R =
      withParams(_.copy(minScore = Some(value)))

    final def preference(value: String): R =
      withParams(_.copy(preference = Some(value)))

    final def routing(value: Routing): R =
      withParams(_.copy(routing = Some(value)))

    final def searchAfter(value: Json): R =
      withParams(_.copy(searchAfter = Some(value)))

    final def searchType(value: SearchType): R =
      withParams(_.copy(searchType = Some(value)))

    final def seqNoPrimaryTerm(value: Boolean): R =
      withParams(_.copy(seqNoPrimaryTerm = Some(value)))

    final def size(value: Int): R =
      withParams(_.copy(size = Some(value)))

    final def sort(sort: Sort, sorts: Sort*): R =
      withParams(p => p.copy(sortBy = p.sortBy ++ (sort +: sorts)))

    final def suggest(suggester: ElasticSuggester, suggesters: ElasticSuggester*): R =
      withParams(p =>
        p.copy(suggesters = (suggester +: suggesters).foldLeft(p.suggesters) { (added, suggester) =>
          added.filterNot(_.name == suggester.name) :+ suggester
        })
      )

    final def terminateAfter(value: Int): R =
      withParams(_.copy(terminateAfter = Some(value)))

    final def timeout(value: Duration): R =
      withParams(_.copy(timeout = Some(value)))

    final def trackTotalHits(value: Boolean): R =
      withParams(_.copy(trackTotalHits = Some(value.toJson)))

    final def trackTotalHits(limit: Int): R =
      withParams(_.copy(trackTotalHits = Some(limit.toJson)))

    final def version(value: Boolean): R =
      withParams(_.copy(version = Some(value)))

    private[elasticsearch] final def withExcluded(fields: Chunk[String]): R =
      withParams(p => p.copy(excluded = p.excluded ++ fields))

    private[elasticsearch] final def withIncluded(fields: Chunk[String]): R =
      withParams(p => p.copy(included = p.included ++ fields))
  }

  sealed trait UpdateRequest[X <: IsExecutable]
      extends BulkableRequest[UpdateOutcome, X]
      with HasRefreshPolicy[UpdateRequest[X]]
      with HasRouting[UpdateRequest[X]] {

    /**
     * Sets `upsert` parameter for [[zio.elasticsearch.ElasticRequest.UpdateRequest]] which allows creation of a
     * document if it does not exists.
     *
     * @param doc
     *   the document to create if it does not exist
     * @tparam A
     *   the type of the document, for which an implicit [[zio.schema.Schema]] is required
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.UpdateRequest]] enriched with the `upsert` parameter.
     */
    def orCreate[A: Schema](doc: A): UpdateRequest[X]
  }

  private[elasticsearch] final case class Update[X <: IsExecutable](
    index: Option[IndexName],
    id: DocumentId,
    doc: Option[Document],
    refresh: Option[RefreshPolicy],
    routing: Option[Routing],
    script: Option[Script],
    upsert: Option[Document]
  ) extends UpdateRequest[X] { self =>
    def index(newIndex: IndexName)(implicit ev: X =:= NotExecutable): UpdateRequest[Executable] =
      Update(Some(newIndex), id, doc, refresh, routing, script, upsert)

    def orCreate[A: Schema](doc: A): UpdateRequest[X] =
      self.copy(upsert = Some(Document.from(doc)))

    def refresh(value: RefreshPolicy): UpdateRequest[X] =
      self.copy(refresh = Some(value))

    def routing(value: Routing): UpdateRequest[X] =
      self.copy(routing = Some(value))

    private[elasticsearch] def body: String = {
      val body = new StringBuilder(32 + doc.fold(0)(_.raw.length) + upsert.fold(0)(_.raw.length)).append('{')

      def field(name: String, value: String): Unit = {
        if (body.length > 1) body.append(',')
        body.append('"').append(name).append("\":").append(value)
        ()
      }

      script.foreach(s => field("script", s.toJson.toString))
      doc.foreach(d => field("doc", d.raw))
      upsert.foreach(u => field("upsert", u.raw))

      body.append('}').toString
    }
  }

  sealed trait UpdateAliasesRequest extends ElasticRequest[Unit, Executable]

  private[elasticsearch] final case class UpdateAliases(actions: Chunk[AliasAction]) extends UpdateAliasesRequest {
    private[elasticsearch] def toJson: Json =
      Obj("actions" -> Arr(actions.map(_.toJson)))
  }

  sealed trait UpdateByQueryRequest
      extends ElasticRequest[UpdateByQueryResult, Executable]
      with HasRefresh[UpdateByQueryRequest]
      with HasRouting[UpdateByQueryRequest] {

    /**
     * Sets the conflict detection mode for the [[zio.elasticsearch.ElasticRequest.UpdateByQueryRequest]].
     *
     * @param value
     *   the [[zio.elasticsearch.request.UpdateConflicts]] value to be set
     * @return
     *   an instance of the [[zio.elasticsearch.ElasticRequest.UpdateByQueryRequest]] with the conflict detection mode
     *   configured.
     */
    def conflicts(value: UpdateConflicts): UpdateByQueryRequest
  }

  private[elasticsearch] final case class UpdateByQuery(
    selectors: String,
    script: Script,
    conflicts: Option[UpdateConflicts],
    query: Option[ElasticQuery[_]],
    refresh: Option[Boolean],
    routing: Option[Routing]
  ) extends UpdateByQueryRequest { self =>

    def conflicts(value: UpdateConflicts): UpdateByQueryRequest =
      self.copy(conflicts = Some(value))

    def refresh(value: Boolean): UpdateByQueryRequest =
      self.copy(refresh = Some(value))

    def routing(value: Routing): UpdateByQueryRequest =
      self.copy(routing = Some(value))

    private[elasticsearch] def toJson: Json =
      query.foldLeft(Obj("script" -> script.toJson))((scriptJson, q) =>
        scriptJson merge Obj("query" -> q.toJson(fieldPath = None))
      )
  }

  sealed trait UpdateSettingsRequest extends ElasticRequest[Unit, Executable]

  private[elasticsearch] final case class UpdateSettings(selectors: String, body: String) extends UpdateSettingsRequest

  private def getActionAndMeta(
    requestType: String,
    index: Option[IndexName],
    id: Option[DocumentId],
    routing: Option[Routing]
  ): String =
    Obj(
      requestType -> Obj(
        Chunk(
          index.map(i => "_index" -> IndexName.unwrap(i).toJson),
          id.map(i => "_id" -> DocumentId.unwrap(i).toJson),
          routing.map(r => "routing" -> Routing.unwrap(r).toJson)
        ).flatten
      )
    ).toString
}
