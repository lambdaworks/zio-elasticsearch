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

package zio.elasticsearch.executor

import sttp.client4.httpclient.zio.SttpClient
import sttp.client4.ziojson._
import sttp.client4.{Request, Response, SttpClientException, UriContext, asStringAlways, basicRequest => request}
import sttp.model.MediaType.ApplicationJson
import sttp.model.StatusCode.{
  BadRequest => HttpBadRequest,
  Conflict => HttpConflict,
  Created => HttpCreated,
  Forbidden => HttpForbidden,
  NotFound => HttpNotFound,
  Ok => HttpOk,
  Unauthorized => HttpUnauthorized
}
import sttp.model.{HeaderNames, MediaType, StatusCode, Uri}
import zio.ZIO.{logDebug, logWarning}
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.ElasticRequest._
import zio.elasticsearch._
import zio.elasticsearch.executor.response.{
  AliasActionResult,
  AliasesResponse,
  BulkResponse,
  ByQueryResponse,
  CountResponse,
  CreateResponse,
  GetResponse,
  Hit,
  MultiGetResponse,
  MultiSearchResponse,
  MultiSearchResponseError,
  ReindexResponse,
  SearchWithAggregationsResponse,
  TaskResponse,
  UpdateAliasesResponse
}
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome, Executable, UpdateOutcome}
import zio.elasticsearch.result._
import zio.json.ast.Json.{Arr, Obj, Str}
import zio.json.ast.{Json, JsonCursor}
import zio.json.{DecoderOps, DeriveJsonDecoder, JsonDecoder}
import zio.schema.Schema
import zio.stream.{Stream, ZStream}
import zio.{Chunk, Clock, Duration, IO, Ref, Task, UIO, ZIO, duration2DurationOps, durationInt}

import java.net.http.HttpConnectTimeoutException
import java.net.{ConnectException, NoRouteToHostException, PortUnreachableException, UnknownHostException}
import java.util.concurrent.atomic.{AtomicInteger, AtomicLong}
import scala.concurrent.duration.{Duration => ScalaDuration}

private[elasticsearch] final class HttpExecutor private (esConfig: ElasticConfig, client: SttpClient)
    extends Elasticsearch {

  import HttpExecutor._

  private val nodes: Chunk[ElasticNode] = esConfig.nodes

  private val nextNode: AtomicInteger = new AtomicInteger(0)

  /**
   * For each node, the time (in nanoseconds of the ZIO clock) until which the node is considered down because a
   * connection to it failed. A node that is down is only tried if every node that is not down failed.
   */
  private val downUntil: Chunk[AtomicLong] = nodes.map(_ => new AtomicLong(Long.MinValue))

  private val baseRequest = {
    val authenticated = esConfig.credentials match {
      case Some(ElasticCredentials.Basic(username, password)) => request.auth.basic(username, password)
      case Some(ElasticCredentials.ApiKey(encoded))           => request.header(HeaderNames.Authorization, s"ApiKey $encoded")
      case Some(ElasticCredentials.BearerToken(token))        => request.auth.bearer(token)
      case None                                               => request
    }

    esConfig.requestTimeout
      .fold(authenticated) {
        case Duration.Infinity => authenticated.readTimeout(ScalaDuration.Inf)
        case timeout           => authenticated.readTimeout(timeout.asScala)
      }
      .response(asStringAlways)
  }

  def execute[A](request: ElasticRequest[A, Executable]): Task[A] =
    ZIO.suspend[Any, A] {
      request match {
        case r: Aggregate                  => executeAggregate(r)
        case r: AliasExists                => executeAliasExists(r)
        case r: Bulk                       => executeBulk(r)
        case r: CloseIndex                 => executeCloseIndex(r)
        case r: Count                      => executeCount(r)
        case r: Create[Executable]         => executeCreate(r)
        case r: CreateWithId[Executable]   => executeCreateWithId(r)
        case r: CreateIndex                => executeCreateIndex(r)
        case r: CreateOrUpdate[Executable] => executeCreateOrUpdate(r)
        case r: DeleteAlias                => executeDeleteAlias(r)
        case r: DeleteById[Executable]     => executeDeleteById(r)
        case r: DeleteByQuery              => executeDeleteByQuery(r)
        case r: DeleteIndex                => executeDeleteIndex(r)
        case r: Exists                     => executeExists(r)
        case r: GetAliases                 => executeGetAliases(r)
        case r: GetById                    => executeGetById(r)
        case r: GetMapping                 => executeGetMapping(r)
        case r: GetSettings                => executeGetSettings(r)
        case r: KNN                        => executeKnn(r)
        case r: MultiGet                   => executeMultiGet(r)
        case r: MultiSearch                => executeMultiSearch(r)
        case r: OpenIndex                  => executeOpenIndex(r)
        case r: PutMapping                 => executePutMapping(r)
        case r: Refresh                    => executeRefresh(r)
        case r: Reindex                    => executeReindex(r)
        case r: ReindexInBackground        => executeReindexInBackground(r)
        case r: Search                     => executeSearch(r)
        case r: SearchAndAggregate         => executeSearchAndAggregate(r)
        case r: Update[Executable]         => executeUpdate(r)
        case r: UpdateAliases              => executeUpdateAliases(r)
        case r: UpdateByQuery              => executeUpdateByQuery(r)
        case r: UpdateSettings             => executeUpdateSettings(r)
      }
    }

  def stream(request: SearchRequest): Stream[Throwable, Item] =
    stream(request, StreamConfig.Default)

  def stream(request: SearchRequest, config: StreamConfig): Stream[Throwable, Item] =
    request match {
      case r: Search =>
        // Elasticsearch doesn't support collapsing with the scroll API, so a collapsed request uses search_after.
        if (config.searchAfter || r.params.collapse.isDefined) streamWithSearchAfter(r, config)
        else streamWithScroll(r, config)
    }

  def streamAs[A: Schema](request: SearchRequest): Stream[Throwable, A] =
    streamAs(request, StreamConfig.Default)

  def streamAs[A: Schema](request: SearchRequest, config: StreamConfig): Stream[Throwable, A] =
    stream(request, config).mapChunksZIO(
      _.mapZIO(item =>
        ZIO
          .fromEither(item.documentAs[A])
          .mapError(e => DecodingException(s"Could not parse the document: ${e.message}"))
      )
    )

  /**
   * Succeeds if Elasticsearch acknowledged the request, and fails with [[zio.elasticsearch.result.ElasticException]] if
   * it responded with `acknowledged: false`, which means the change was not confirmed by the cluster before the timeout
   * and may not be in effect yet.
   */
  private def acknowledged(body: String): Task[Unit] =
    decode[AcknowledgedResponse](body).flatMap { response =>
      if (response.acknowledged) ZIO.unit
      else ZIO.fail(new ElasticException("The request was not acknowledged by Elasticsearch before the timeout."))
    }

  private def aggregations(
    response: SearchWithAggregationsResponse
  ): IO[DecodingException, Map[String, AggregationResult]] =
    ZIO.fromEither(response.aggs).mapError(error => DecodingException(s"Could not parse aggregations: $error"))

  /**
   * Decodes a response that holds an object for each index, such as the response of get mapping or get settings, and
   * takes the given field of the object of each index.
   */
  private def byIndex(body: String, field: String): IO[DecodingException, Map[String, Json]] =
    decode[Map[String, Json]](body).flatMap { indices =>
      ZIO
        .foreach(indices) { case (index, json) =>
          json.get(JsonCursor.field(field)) match {
            case Right(value) => ZIO.succeed(index -> value)
            case Left(_)      =>
              ZIO.fail(DecodingException(s"Could not parse the response: missing field $field of index $index."))
          }
        }
    }

  private def decode[A: JsonDecoder](body: String, subject: String = "the response"): IO[DecodingException, A] =
    ZIO.fromEither(body.fromJson[A]).mapError(error => DecodingException(s"Could not parse $subject: $error"))

  private def decodeAliases(body: String): IO[DecodingException, Chunk[IndexAlias]] =
    ZIO
      .fromEither(AliasesResponse.decode(body))
      .mapError(error => DecodingException(s"Could not parse aliases: $error"))

  private def executeAggregate(r: Aggregate): Task[AggregateResult] =
    send(jsonRequest(post(searchUri(r.selectors), TypedKeysParam -> Some(true)), r.toJson)) { case (HttpOk, body) =>
      decode[SearchWithAggregationsResponse](body).flatMap(aggregations).map(new AggregateResult(_))
    }

  private def executeAliasExists(r: AliasExists): Task[Boolean] =
    send(baseRequest.head(uri"${esConfig.uri}/${r.selectors}/$Alias/${r.alias}")) {
      case (HttpOk, _)       => ZIO.succeed(true)
      case (HttpNotFound, _) => ZIO.succeed(false)
    }

  /**
   * Elasticsearch rejects a bulk request without actions, so an empty one succeeds without being sent.
   */
  private def executeBulk(r: Bulk): Task[BulkResponse] =
    if (r.requests.isEmpty) ZIO.succeed(BulkResponse(took = 0, errors = false, items = Chunk.empty))
    else {
      val uri = r.index.fold(uri"${esConfig.uri}/$Bulk")(index => uri"${esConfig.uri}/$index/$Bulk")

      send(post(uri, RefreshParam -> r.refresh, RoutingParam -> r.routing).contentType(ApplicationJson).body(r.body)) {
        case (HttpOk, body) => decode[BulkResponse](body)
      }
    }

  private def executeClearScroll(scrollId: String): UIO[Unit] =
    executeReleaseSearchContext(
      jsonRequest(baseRequest.delete(uri"${esConfig.uri}/$Search/$Scroll"), Obj(ScrollId -> scrollId.toJson)),
      failureMessage = "Could not clear the scroll context."
    )

  private def executeCloseIndex(r: CloseIndex): Task[Unit] =
    send(post(uri"${esConfig.uri}/${r.selectors}/$Close")) { case (HttpOk, body) => acknowledged(body) }

  private def executeClosePointInTime(pitId: String): UIO[Unit] =
    executeReleaseSearchContext(
      jsonRequest(baseRequest.delete(uri"${esConfig.uri}/$PointInTime"), Obj("id" -> pitId.toJson)),
      failureMessage = "Could not close the point in time."
    )

  private def executeCount(r: Count): Task[Long] = {
    val req = baseRequest
      .get(withQueryParams(uri"${esConfig.uri}/${r.selectors}/$Count", RoutingParam -> r.routing))
      .contentType(ApplicationJson)

    send(r.query.fold(req)(_ => req.body(asJson(r.toJson)))) { case (HttpOk, body) =>
      decode[CountResponse](body).map(_.count)
    }
  }

  private def executeCreate(r: Create[Executable]): Task[DocumentId] =
    send(
      post(uri"${esConfig.uri}/${r.index}/$Doc", RefreshParam -> r.refresh, RoutingParam -> r.routing)
        .contentType(ApplicationJson)
        .body(r.document.raw)
    ) { case (HttpCreated, body) =>
      decode[CreateResponse](body).map(response => DocumentId(response.id))
    }

  private def executeCreateIndex(r: CreateIndex): Task[CreationOutcome] =
    send(baseRequest.put(uri"${esConfig.uri}/${r.index}").contentType(ApplicationJson).body(r.toJson)) {
      case (HttpOk, _)                                     => ZIO.succeed(CreationOutcome.Created)
      case (HttpBadRequest, body) if isAlreadyExists(body) => ZIO.succeed(CreationOutcome.AlreadyExists)
    }

  private def executeCreateOrUpdate(r: CreateOrUpdate[Executable]): Task[Unit] =
    send(
      baseRequest
        .put(
          withQueryParams(
            uri"${esConfig.uri}/${r.index}/$Doc/${r.id}",
            RefreshParam -> r.refresh,
            RoutingParam -> r.routing
          )
        )
        .contentType(ApplicationJson)
        .body(r.document.raw)
    ) { case (HttpOk | HttpCreated, _) =>
      ZIO.unit
    }

  private def executeCreateWithId(r: CreateWithId[Executable]): Task[CreationOutcome] =
    send(
      post(uri"${esConfig.uri}/${r.index}/$Create/${r.id}", RefreshParam -> r.refresh, RoutingParam -> r.routing)
        .contentType(ApplicationJson)
        .body(r.document.raw)
    ) {
      case (HttpCreated, _)  => ZIO.succeed(CreationOutcome.Created)
      case (HttpConflict, _) => ZIO.succeed(CreationOutcome.AlreadyExists)
    }

  private def executeDeleteAlias(r: DeleteAlias): Task[DeletionOutcome] =
    send(baseRequest.delete(uri"${esConfig.uri}/${r.selectors}/$Alias/${r.alias}")) {
      case (HttpOk, _)       => ZIO.succeed(DeletionOutcome.Deleted)
      case (HttpNotFound, _) => ZIO.succeed(DeletionOutcome.NotFound)
    }

  private def executeDeleteById(r: DeleteById[Executable]): Task[DeletionOutcome] =
    send(
      baseRequest.delete(
        withQueryParams(
          uri"${esConfig.uri}/${r.index}/$Doc/${r.id}",
          RefreshParam -> r.refresh,
          RoutingParam -> r.routing
        )
      )
    ) {
      case (HttpOk, _)                                   => ZIO.succeed(DeletionOutcome.Deleted)
      case (HttpNotFound, body) if !isMissingIndex(body) => ZIO.succeed(DeletionOutcome.NotFound)
    }

  private def executeDeleteByQuery(r: DeleteByQuery): Task[DeleteByQueryResult] =
    send(
      jsonRequest(
        post(
          uri"${esConfig.uri}/${r.selectors}/$DeleteByQuery",
          "conflicts"  -> r.conflicts,
          RefreshParam -> r.refresh,
          RoutingParam -> r.routing
        ),
        r.toJson
      )
    ) {
      case (HttpOk, body) =>
        decode[ByQueryResponse](body).map(DeleteByQueryResult.from)
      case (HttpConflict, body) =>
        versionConflict[ByQueryResponse](body)(response =>
          VersionConflictException(succeeded = response.deleted, failed = response.versionConflicts)
        )
    }

  private def executeDeleteIndex(r: DeleteIndex): Task[DeletionOutcome] =
    send(baseRequest.delete(uri"${esConfig.uri}/${r.index}")) {
      case (HttpOk, _)       => ZIO.succeed(DeletionOutcome.Deleted)
      case (HttpNotFound, _) => ZIO.succeed(DeletionOutcome.NotFound)
    }

  private def executeExists(r: Exists): Task[Boolean] =
    send(baseRequest.head(withQueryParams(uri"${esConfig.uri}/${r.index}/$Doc/${r.id}", RoutingParam -> r.routing))) {
      case (HttpOk, _)       => ZIO.succeed(true)
      case (HttpNotFound, _) => ZIO.succeed(false)
    }

  /**
   * A missing alias is reported with `404 Not Found` and a plain string `error` (unlike a missing index, which is
   * reported with an error object), so that response is decoded as the aliases that were found.
   */
  private def executeGetAliases(r: GetAliases): Task[Chunk[IndexAlias]] =
    send(baseRequest.get(uri"${esConfig.uri}/${r.selectors}/$Alias/${r.alias}")) {
      case (HttpOk, body)                               => decodeAliases(body)
      case (HttpNotFound, body) if isMissingAlias(body) => decodeAliases(body)
    }

  private def executeGetById(r: GetById): Task[GetResult] =
    send(
      baseRequest.get(
        withQueryParams(
          uri"${esConfig.uri}/${r.index}/$Doc/${r.id}",
          RefreshParam -> r.refresh,
          RoutingParam -> r.routing
        )
      )
    ) {
      case (HttpOk, body) =>
        decode[GetResponse](body, subject = "the document").map(value =>
          new GetResult(doc =
            Some(
              Item(
                raw = value.source,
                index = value.index,
                id = DocumentId(value.id),
                version = value.version,
                seqNo = value.seqNo,
                primaryTerm = value.primaryTerm,
                routing = Item.toRouting(value.routing)
              )
            )
          )
        )
      case (HttpNotFound, body) if !isMissingIndex(body) =>
        ZIO.succeed(new GetResult(doc = None))
    }

  /**
   * Gets the next page of a scroll. Elasticsearch applies `allow_partial_search_results` only to the first request of a
   * scroll, so a page with failed shards fails here when the request does not allow partial results. The scroll ID
   * returned with the page is recorded in `scrollIdRef` before that, so the scroll context it names gets cleared.
   */
  private def executeGetByScroll(
    r: Search,
    scrollId: String,
    scrollIdRef: Ref[Option[String]],
    config: StreamConfig
  ): Task[(Chunk[Item], String)] =
    send(
      jsonRequest(
        post(uri"${esConfig.uri}/$Search/$Scroll", Scroll -> Some(config.keepAlive)),
        Obj(ScrollId                                      -> scrollId.toJson)
      )
    ) { case (HttpOk, body) =>
      decode[SearchWithAggregationsResponse](body).flatMap { response =>
        val nextScrollId = response.scrollId.getOrElse(scrollId)

        scrollIdRef.set(Some(nextScrollId)) *> {
          if (r.params.allowPartialSearchResults.contains(false) && response.shards.failed > 0)
            ZIO.fail(
              new ElasticException(
                s"Could not get the next page of the scroll, the search failed on ${response.shards.failed} of " +
                  s"${response.shards.total} shards and partial search results are not allowed."
              )
            )
          else itemsWithInnerHits(response).map((_, nextScrollId))
        }
      }
    }

  private def executeGetMapping(r: GetMapping): Task[GetMappingResult] =
    send(baseRequest.get(uri"${esConfig.uri}/${r.selectors}/$Mapping")) { case (HttpOk, body) =>
      byIndex(body, field = "mappings").map(new GetMappingResult(_))
    }

  private def executeGetSettings(r: GetSettings): Task[GetSettingsResult] =
    send(baseRequest.get(uri"${esConfig.uri}/${r.selectors}/$Settings")) { case (HttpOk, body) =>
      byIndex(body, field = "settings").map(new GetSettingsResult(_))
    }

  private def executeKnn(r: KNN): Task[KNNSearchResult] =
    send(jsonRequest(post(searchUri(r.selectors), RoutingParam -> r.routing), r.toJson)) { case (HttpOk, body) =>
      decode[SearchWithAggregationsResponse](body).map(response =>
        new KNNSearchResult(itemsFromHits(response.hits.hits))
      )
    }

  private def executeMultiGet(r: MultiGet): Task[MultiGetResult] =
    send(
      jsonRequest(
        post(
          uri"${esConfig.uri}/${r.index}/$Mget",
          "_source_excludes" -> Some(r.excluded.mkString(",")).filter(_.nonEmpty),
          "_source_includes" -> Some(r.included.mkString(",")).filter(_.nonEmpty),
          "realtime"         -> r.realtime,
          RefreshParam       -> r.refresh,
          RoutingParam       -> r.routing
        ),
        r.toJson
      )
    ) { case (HttpOk, body) =>
      decode[MultiGetResponse](body).map { response =>
        new MultiGetResult(response.docs.map { doc =>
          val id = DocumentId(doc.id)
          (doc.error, doc.found) match {
            case (Some(error), _) => MultiGetItem.Failed(index = doc.index, id = id, error = error)
            case (_, Some(true))  =>
              MultiGetItem.Found(
                index = doc.index,
                id = id,
                item = doc.source.map(source =>
                  Item(
                    raw = source,
                    index = doc.index,
                    id = id,
                    version = doc.version,
                    seqNo = doc.seqNo,
                    primaryTerm = doc.primaryTerm,
                    routing = Item.toRouting(doc.routing)
                  )
                )
              )
            case _ => MultiGetItem.NotFound(index = doc.index, id = id)
          }
        })
      }
    }

  private def executeMultiSearch(r: MultiSearch): Task[MultiSearchResult] =
    send(
      post(
        uri"${esConfig.uri}/$Msearch",
        "max_concurrent_searches" -> r.maxConcurrentSearches,
        TypedKeysParam            -> Some(true)
      ).contentType(ApplicationNdJson).body(r.body)
    ) { case (HttpOk, body) =>
      decode[MultiSearchResponse](body).map(response => new MultiSearchResult(response.responses.map(multiSearchItem)))
    }

  private def executeOpenIndex(r: OpenIndex): Task[Unit] =
    send(post(uri"${esConfig.uri}/${r.selectors}/$Open")) { case (HttpOk, body) => acknowledged(body) }

  private def executeOpenPointInTime(r: Search, config: StreamConfig): Task[String] =
    send(
      post(
        uri"${esConfig.uri}/${r.selectors}/$PointInTime",
        KeepAlive       -> Some(config.keepAlive),
        PreferenceParam -> r.params.preference,
        RoutingParam    -> r.routing
      ).contentType(ApplicationJson)
    ) { case (HttpOk, body) =>
      decode[PointInTimeResponse](body).map(_.id)
    }

  private def executePutMapping(r: PutMapping): Task[Unit] =
    send(baseRequest.put(uri"${esConfig.uri}/${r.selectors}/$Mapping").contentType(ApplicationJson).body(r.body)) {
      case (HttpOk, body) => acknowledged(body)
    }

  private def executeRefresh(r: Refresh): Task[Boolean] =
    send(baseRequest.get(uri"${esConfig.uri}/${r.selectors}/$Refresh")) {
      case (HttpOk, _)       => ZIO.succeed(true)
      case (HttpNotFound, _) => ZIO.succeed(false)
    }

  private def executeReindex(r: Reindex): Task[ReindexResult] =
    send(reindexRequest(r, waitForCompletion = None)) {
      case (HttpOk, body) =>
        decode[ReindexResponse](body).map(ReindexResult.from)
      case (HttpConflict, body) =>
        versionConflict[ReindexResponse](body)(response =>
          VersionConflictException(
            succeeded = response.created + response.updated + response.deleted,
            failed = response.versionConflicts
          )
        )
    }

  private def executeReindexInBackground(r: ReindexInBackground): Task[TaskId] =
    send(reindexRequest(r.request, waitForCompletion = Some(false))) { case (HttpOk, body) =>
      decode[TaskResponse](body).map(response => TaskId(response.task))
    }

  /**
   * Releases a scroll context or a point in time. Runs in the finalizer of a stream, which is uninterruptible, so the
   * request is made interruptible for `timeoutFail` to cut it off after `ReleaseTimeout`, which keeps an unresponsive
   * cluster from blocking the interruption of the stream.
   *
   * `timeoutFail` runs the request on a child fiber, and an interruption that reaches the fiber of the stream during
   * the release (e.g. when a slice is stopped by its siblings) is forwarded to its children, which would cancel the
   * request and leak the context. `disconnect` runs the release on a daemon fiber, which is not interrupted that way.
   */
  private def executeReleaseSearchContext(req: Request[String], failureMessage: String): UIO[Unit] =
    send(req) { case (HttpOk | HttpNotFound, _) => ZIO.unit }.interruptible
      .timeoutFail(new ElasticException(s"Request timed out after $ReleaseTimeout."))(ReleaseTimeout)
      .catchAllCause(cause => ZIO.logWarningCause(failureMessage, cause))
      .disconnect

  private def executeSearch(r: Search): Task[SearchResult] =
    send(
      jsonRequest(
        post(
          searchUri(r.selectors),
          searchParams(r.params) :+ (TypedKeysParam -> (if (r.params.suggesters.isEmpty) None else Some(true))): _*
        ),
        r.toJson
      )
    ) { case (HttpOk, body) =>
      for {
        response    <- decode[SearchWithAggregationsResponse](body)
        items       <- itemsWithInnerHits(response)
        suggestions <- suggestions(response)
      } yield new SearchResult(items, suggestions, response)
    }

  private def executeSearchAfterRequest(
    r: Search,
    pitId: String,
    config: StreamConfig,
    searchAfter: Option[Json],
    slice: Option[Slice]
  ): Task[SearchAfterPage] =
    ZIO.suspend[Any, SearchAfterPage] {
      val pointInTimeJson =
        Obj(
          "pit" -> Obj(
            "id"      -> pitId.toJson,
            KeepAlive -> config.keepAlive.toJson
          )
        )

      val defaultSortJson =
        if (r.params.sortBy.isEmpty)
          Obj("sort" -> Arr(r.params.collapse.fold(ShardDoc)(_.field).toJson), "track_total_hits" -> false.toJson)
        else Obj()

      send(
        jsonRequest(
          post(
            uri"${esConfig.uri}/$Search",
            AllowPartialSearchResultsParam -> r.params.allowPartialSearchResults,
            SearchTypeParam                -> r.params.searchType
          ),
          streamRequestBody(r, config, slice) merge
            pointInTimeJson merge
            defaultSortJson merge
            searchAfter.fold(Obj())(sa => Obj("search_after" -> sa))
        )
      ) { case (HttpOk, body) =>
        for {
          response <- decode[SearchWithAggregationsResponse](body)
          items    <- itemsWithInnerHits(response)
          page      = SearchAfterPage(items = items, pitId = response.pitId.getOrElse(pitId), searchAfter = None)
          result   <-
            if (items.isEmpty) {
              ZIO.succeed(page)
            } else {
              response.lastSortField match {
                case Some(lastSort) =>
                  ZIO.succeed(page.copy(searchAfter = Some(nextSearchAfter(r, lastSort))))
                case None =>
                  ZIO.fail(
                    new ElasticException("Unexpected response from Elasticsearch, search_after field is missing.")
                  )
              }
            }
        } yield result
      }
    }

  private def executeSearchAndAggregate(r: SearchAndAggregate): Task[SearchAndAggregateResult] =
    send(
      jsonRequest(post(searchUri(r.selectors), searchParams(r.params) :+ (TypedKeysParam -> Some(true)): _*), r.toJson)
    ) { case (HttpOk, body) =>
      for {
        response    <- decode[SearchWithAggregationsResponse](body)
        aggs        <- aggregations(response)
        items       <- itemsWithInnerHits(response)
        suggestions <- suggestions(response)
      } yield new SearchAndAggregateResult(items, aggs, suggestions, response)
    }

  private def executeSearchWithScroll(
    r: Search,
    config: StreamConfig,
    slice: Option[Slice]
  ): Task[(Chunk[Item], Option[String])] =
    ZIO.suspend[Any, (Chunk[Item], Option[String])] {
      val defaultSortJson = if (r.params.sortBy.isEmpty) Obj("sort" -> Arr(Doc.toJson)) else Obj()

      send(
        jsonRequest(
          post(searchUri(r.selectors), (Scroll -> Some(config.keepAlive)) +: searchParams(r.params): _*),
          streamRequestBody(r, config, slice) merge defaultSortJson
        )
      ) { case (HttpOk, body) =>
        decode[SearchWithAggregationsResponse](body)
          .flatMap(response => itemsWithInnerHits(response).map((_, response.scrollId)))
          .tapError(_ => ZIO.foreachDiscard(scrollIdOf(body))(executeClearScroll))
      }
    }

  private def executeUpdate(r: Update[Executable]): Task[UpdateOutcome] =
    send(
      post(uri"${esConfig.uri}/${r.index}/$Update/${r.id}", RefreshParam -> r.refresh, RoutingParam -> r.routing)
        .contentType(ApplicationJson)
        .body(r.body)
    ) {
      case (HttpOk, body)   => ZIO.succeed(if (isNoop(body)) UpdateOutcome.Noop else UpdateOutcome.Updated)
      case (HttpCreated, _) => ZIO.succeed(UpdateOutcome.Created)
    }

  /**
   * Elasticsearch 8.14 and later respond with `200 OK` even if some of the actions failed, and apply the others, so the
   * result of each action is checked and the request fails with the error of the first failed action.
   */
  private def executeUpdateAliases(r: UpdateAliases): Task[Unit] =
    send(jsonRequest(post(uri"${esConfig.uri}/$Aliases"), r.toJson)) { case (HttpOk, body) =>
      decode[UpdateAliasesResponse](body).flatMap { response =>
        response.actionResults.getOrElse(Chunk.empty).collectFirst { case AliasActionResult(status, Some(error)) =>
          ElasticHttpException.fromResponse(status = status, body = Obj("error" -> error).toString).copy(body = body)
        } match {
          case Some(error) => ZIO.fail(error)
          case None        => ZIO.unit
        }
      }
    }

  private def executeUpdateByQuery(r: UpdateByQuery): Task[UpdateByQueryResult] =
    send(
      jsonRequest(
        post(
          uri"${esConfig.uri}/${r.selectors}/$UpdateByQuery",
          "conflicts"  -> r.conflicts,
          RefreshParam -> r.refresh,
          RoutingParam -> r.routing
        ),
        r.toJson
      )
    ) {
      case (HttpOk, body) =>
        decode[ByQueryResponse](body).map(UpdateByQueryResult.from)
      case (HttpConflict, body) =>
        versionConflict[ByQueryResponse](body)(response =>
          VersionConflictException(succeeded = response.updated + response.deleted, failed = response.versionConflicts)
        )
    }

  private def executeUpdateSettings(r: UpdateSettings): Task[Unit] =
    send(baseRequest.put(uri"${esConfig.uri}/${r.selectors}/$Settings").contentType(ApplicationJson).body(r.body)) {
      case (HttpOk, body) => acknowledged(body)
    }

  private def failure(status: StatusCode, body: String): ElasticException =
    status match {
      case HttpUnauthorized =>
        UnauthorizedException(ElasticHttpException.fromResponse(status = status.code, body = body))
      case HttpForbidden => ForbiddenException(ElasticHttpException.fromResponse(status = status.code, body = body))
      case _             => ElasticHttpException.fromResponse(status = status.code, body = body)
    }

  private def innerHits(
    response: SearchWithAggregationsResponse
  ): IO[DecodingException, Chunk[Map[String, Chunk[Hit]]]] =
    ZIO
      .fromEither(response.innerHitsResults)
      .mapError(error => DecodingException(s"Could not parse inner_hits: $error"))

  private def isAlreadyExists(body: String): Boolean =
    ElasticHttpException.fromResponse(status = HttpBadRequest.code, body = body).`type`.contains(AlreadyExistsError)

  /**
   * Retry only connection failures known to occur before sending the request.
   */
  private def isConnectFailure(e: Throwable): Boolean =
    e match {
      case e: SttpClientException.ConnectException =>
        e.getCause match {
          case _: ConnectException | _: UnknownHostException | _: NoRouteToHostException |
              _: PortUnreachableException =>
            true
          case _ => false
        }
      case e: SttpClientException.TimeoutException => e.getCause.isInstanceOf[HttpConnectTimeoutException]
      case _                                       => false
    }

  private def isMissingAlias(body: String): Boolean =
    body.fromJson[Obj].toOption.flatMap(_.get("error")).exists(_.isInstanceOf[Str])

  private def isMissingIndex(body: String): Boolean =
    ElasticHttpException.fromResponse(status = HttpNotFound.code, body = body).`type`.contains(IndexNotFoundError)

  private def isNoop(body: String): Boolean =
    body.fromJson[Obj].toOption.flatMap(_.get("result")).contains(Str("noop"))

  private def itemsFromHits(hits: Chunk[Hit]): Chunk[Item] =
    hits.map(hit => Item.fromHit(hit, innerHits = Map.empty))

  private def itemsFromHitsWithInnerHits(hits: Chunk[Hit], innerHits: Chunk[Map[String, Chunk[Hit]]]): Chunk[Item] =
    hits.zip(innerHits).map { case (hit, innerHits) => Item.fromHit(hit, innerHits = innerHits) }

  private def itemsWithInnerHits(response: SearchWithAggregationsResponse): IO[DecodingException, Chunk[Item]] =
    innerHits(response).map(itemsFromHitsWithInnerHits(response.hits.hits, _))

  private def jsonRequest(req: Request[String], body: Json): Request[String] =
    req.contentType(ApplicationJson).body(asJson(body))

  private def markDown(node: Int): UIO[Unit] =
    Clock.nanoTime.map(now => downUntil(node).set(now + NodeDownTimeout.toNanos))

  private def multiSearchItem(json: Json): MultiSearchItem = {
    val status = json.get(MultiSearchStatus).flatMap(_.as[Int]).getOrElse(HttpOk.code)

    val item: Either[String, MultiSearchItem] = json.get(MultiSearchError) match {
      case Right(_) =>
        json.as[MultiSearchResponseError].map(r => MultiSearchItem.Failed(status = r.status, error = r.error.toError))
      case Left(_) =>
        for {
          response    <- json.as[SearchWithAggregationsResponse]
          innerHits   <- response.innerHitsResults
          aggs        <- response.aggs
          suggestions <- response.suggestions
        } yield MultiSearchItem.Succeeded(
          status = status,
          result = new SearchAndAggregateResult(
            itemsFromHitsWithInnerHits(response.hits.hits, innerHits),
            aggs,
            suggestions,
            response
          )
        )
    }

    item.fold(error => MultiSearchItem.Undecodable(status = status, response = json, message = error), identity)
  }

  /**
   * The `search_after` value of the page after the one whose last hit has the given sort values. Elasticsearch adds an
   * implicit `_shard_doc` tiebreaker to the sort values of a search with a point in time, but accepts only the value of
   * the collapse field as `search_after` of a collapsed search, so the tiebreaker is left out for a collapsed search.
   */
  private def nextSearchAfter(r: Search, lastSort: Json): Json =
    (r.params.collapse, lastSort) match {
      case (Some(_), Arr(values)) => Arr(values.take(1))
      case _                      => lastSort
    }

  private def post(uri: Uri, params: (String, Option[Any])*): Request[String] =
    baseRequest.post(withQueryParams(uri, params: _*))

  private def reindexRequest(r: Reindex, waitForCompletion: Option[Boolean]): Request[String] =
    jsonRequest(
      post(
        uri"${esConfig.uri}/$Reindex",
        RefreshParam          -> r.refresh,
        "requests_per_second" -> r.requestsPerSecond,
        "slices"              -> r.slices,
        "wait_for_completion" -> waitForCompletion
      ),
      r.toJson
    )

  /**
   * Reads the scroll ID from a response that could not be decoded, so that the scroll context created by Elasticsearch
   * can still be cleared.
   */
  private def scrollIdOf(body: String): Option[String] =
    body.fromJson[Json].flatMap(_.get(ResponseScrollId)).toOption.collect { case Str(scrollId) => scrollId }

  /**
   * The parameters of a search that Elasticsearch accepts in the URL but not in the body of the request.
   */
  private def searchParams(params: SearchParams): Seq[(String, Option[Any])] =
    Seq(
      AllowPartialSearchResultsParam -> params.allowPartialSearchResults,
      PreferenceParam                -> params.preference,
      RoutingParam                   -> params.routing,
      SearchTypeParam                -> params.searchType
    )

  private def searchUri(selectors: String): Uri =
    uri"${esConfig.uri}/$selectors/$Search"

  /**
   * Sends the request and passes the status code and the body of the response to `handle`. Responses that `handle` is
   * not defined for fail with [[zio.elasticsearch.result.UnauthorizedException]],
   * [[zio.elasticsearch.result.ForbiddenException]] or [[zio.elasticsearch.result.ElasticHttpException]].
   */
  private def send[A](req: Request[String])(handle: PartialFunction[(StatusCode, String), Task[A]]): Task[A] =
    for {
      response <- sendWithFailover(req)
      result   <- handle.applyOrElse[(StatusCode, String), Task[A]](
                  (response.code, response.body),
                  { case (status, body) => ZIO.fail(failure(status, body)) }
                )
    } yield result

  private def sendTo(req: Request[String], node: ElasticNode): Task[Response[String]] = {
    val sent =
      if (node == nodes.head) req
      else req.copy(uri = req.uri.scheme(if (node.useSSL) "https" else "http").host(node.host).port(node.port))

    for {
      _    <- logDebug(s"[es-req]: ${sent.show(includeBody = true, includeHeaders = true)}")
      resp <- sent.send(client)
      _    <- logDebug(s"[es-res]: ${resp.show(includeBody = true, includeHeaders = true)}")
    } yield resp
  }

  /**
   * Sends the request to a node. With several nodes, the first node is chosen in round-robin order among the nodes that
   * are not down. If a node cannot be connected to, it is marked down for [[NodeDownTimeout]] and the request is sent
   * to the next node, until every node has been tried once. Nodes that are down are tried last, starting with the
   * earliest recovery deadline.
   */
  private def sendWithFailover(req: Request[String]): Task[Response[String]] =
    if (nodes.length == 1) sendTo(req, nodes.head)
    else
      Clock.nanoTime.flatMap { now =>
        val deadlines  = downUntil.map(_.get)
        val (up, down) = nodes.indices.partition(i => deadlines(i) <= now)
        val start      = if (up.isEmpty) 0 else Math.floorMod(nextNode.getAndIncrement(), up.length)
        val order      = (up.drop(start) ++ up.take(start) ++ down.sortBy(deadlines(_))).toList

        def attempt(order: List[Int], failures: Chunk[Throwable]): Task[Response[String]] =
          order match {
            case Nil =>
              ZIO.dieMessage("No Elasticsearch node to send the request to.")
            case i :: rest =>
              sendTo(req, nodes(i)).foldZIO(
                {
                  case e if isConnectFailure(e) =>
                    markDown(i) *> (
                      if (rest.nonEmpty)
                        logWarning(s"Could not connect to ${nodes(i).uri}, trying the next node: ${e.getMessage}") *>
                          attempt(rest, failures :+ e)
                      else ZIO.succeed(failures.foreach(e.addSuppressed)) *> ZIO.fail(e)
                    )
                  case e =>
                    ZIO.fail(e)
                },
                response =>
                  ZIO.succeed(if (downUntil(i).get != Long.MinValue) downUntil(i).set(Long.MinValue)).as(response)
              )
          }

        attempt(order, Chunk.empty)
      }

  /**
   * The body of the requests of a stream. Suggesters are left out, since a stream produces only the found documents.
   * `terminate_after` and `timeout` apply to each page separately, so they could silently end the stream early or skip
   * documents, and are left out like `from` and `size`. `track_total_hits` is left out because a stream does not return
   * the total hits, and Elasticsearch rejects a scroll that disables it.
   */
  private def streamRequestBody(r: Search, config: StreamConfig, slice: Option[Slice]): Json =
    r.params
      .copy(
        from = None,
        searchAfter = None,
        size = config.pageSize,
        suggesters = Chunk.empty,
        terminateAfter = None,
        timeout = None,
        trackTotalHits = None
      )
      .toJson merge
      slice.fold(Obj())(s => Obj("slice" -> Obj("id" -> s.id.toJson, "max" -> s.max.toJson)))

  /**
   * The slices to read concurrently, or a single `None` when the stream is not sliced. Elasticsearch collapses each
   * slice separately, which would return a group once per slice, so a collapsed search is never sliced.
   */
  private def slicesOf(r: Search, config: StreamConfig): Chunk[Option[Slice]] =
    config.slices.filter(_ > 1 && r.params.collapse.isEmpty) match {
      case Some(max) => Chunk.fromIterable(0 until max).map(id => Some(Slice(id, max)))
      case None      => Chunk.single(None)
    }

  private def mergeSlices(slices: Chunk[Option[Slice]])(
    f: Option[Slice] => Stream[Throwable, Item]
  ): Stream[Throwable, Item] =
    if (slices.size == 1) f(slices.head) else ZStream.mergeAll(slices.size)(slices.map(f): _*)

  private def streamWithScroll(r: Search, config: StreamConfig): Stream[Throwable, Item] =
    mergeSlices(slicesOf(r, config))(slice => streamSliceWithScroll(r, config, slice))

  private def streamSliceWithScroll(r: Search, config: StreamConfig, slice: Option[Slice]): Stream[Throwable, Item] =
    ZStream
      .acquireReleaseWith(
        executeSearchWithScroll(r, config, slice).flatMap { case (items, scrollId) =>
          Ref.make(scrollId).map(scrollIdRef => (items, scrollId, scrollIdRef))
        }
      ) { case (_, _, scrollIdRef) => scrollIdRef.get.flatMap(ZIO.foreachDiscard(_)(executeClearScroll)) }
      .flatMap { case (firstItems, firstScrollId, scrollIdRef) =>
        val nextPages = firstScrollId.filter(_ => firstItems.nonEmpty) match {
          case Some(scrollId) =>
            ZStream.paginateChunkZIO(scrollId) { currentScrollId =>
              executeGetByScroll(r, currentScrollId, scrollIdRef, config).map { case (items, nextScrollId) =>
                (items, if (items.isEmpty) None else Some(nextScrollId))
              }
            }
          case None =>
            ZStream.empty
        }

        ZStream.fromChunk(firstItems) ++ nextPages
      }

  private def streamWithSearchAfter(r: Search, config: StreamConfig): Stream[Throwable, Item] =
    if (r.params.searchAfter.isDefined && r.params.sortBy.isEmpty && r.params.collapse.isEmpty) {
      ZStream.fail(
        new ElasticException(
          "Streaming with search_after requires the request to be sorted when its searchAfter value is set."
        )
      )
    } else {
      ZStream
        .acquireReleaseWith(executeOpenPointInTime(r, config).flatMap(Ref.make(_)))(
          _.get.flatMap(executeClosePointInTime)
        )
        .flatMap { pitIdRef =>
          mergeSlices(slicesOf(r, config))(slice => streamSliceWithSearchAfter(r, config, pitIdRef, slice))
        }
    }

  private def streamSliceWithSearchAfter(
    r: Search,
    config: StreamConfig,
    pitIdRef: Ref[String],
    slice: Option[Slice]
  ): Stream[Throwable, Item] =
    ZStream.paginateChunkZIO(r.params.searchAfter) { searchAfter =>
      for {
        pitId <- pitIdRef.get
        page  <-
          executeSearchAfterRequest(r = r, pitId = pitId, config = config, searchAfter = searchAfter, slice = slice)
        // A response to a request sent with an outdated ID must not overwrite an ID received from another slice.
        _ <- pitIdRef.update(current => if (current == pitId) page.pitId else current)
      } yield (page.items, if (page.items.isEmpty) None else page.searchAfter.map(Some(_)))
    }

  private def suggestions(
    response: SearchWithAggregationsResponse
  ): IO[DecodingException, Map[String, Chunk[Suggestion]]] =
    ZIO.fromEither(response.suggestions).mapError(error => DecodingException(s"Could not parse suggestions: $error"))

  /**
   * Fails with [[zio.elasticsearch.result.VersionConflictException]] built from the body of a `409 Conflict` response,
   * or with [[zio.elasticsearch.result.ElasticHttpException]] when the body does not contain the expected counts.
   */
  private def versionConflict[R: JsonDecoder](body: String)(toException: R => VersionConflictException): Task[Nothing] =
    body.fromJson[R] match {
      case Right(response) => ZIO.fail(toException(response))
      case Left(_)         => ZIO.fail(failure(HttpConflict, body))
    }

  private def withQueryParams(uri: Uri, params: (String, Option[Any])*): Uri =
    params.foldLeft(uri) {
      case (uri, (name, Some(value))) => uri.addParam(name, value.toString)
      case (uri, _)                   => uri
    }
}

private[elasticsearch] object HttpExecutor {

  private final val Alias         = "_alias"
  private final val Aliases       = "_aliases"
  private final val Bulk          = "_bulk"
  private final val Close         = "_close"
  private final val Count         = "_count"
  private final val Create        = "_create"
  private final val DeleteByQuery = "_delete_by_query"
  private final val Doc           = "_doc"
  private final val KeepAlive     = "keep_alive"
  private final val Mapping       = "_mapping"
  private final val Mget          = "_mget"
  private final val Msearch       = "_msearch"
  private final val Open          = "_open"
  private final val PointInTime   = "_pit"
  private final val Refresh       = "_refresh"
  private final val Reindex       = "_reindex"
  private final val Scroll        = "scroll"
  private final val ScrollId      = "scroll_id"
  private final val Search        = "_search"
  private final val Settings      = "_settings"
  private final val ShardDoc      = "_shard_doc"
  private final val Update        = "_update"
  private final val UpdateByQuery = "_update_by_query"

  private final val AllowPartialSearchResultsParam = "allow_partial_search_results"
  private final val AlreadyExistsError             = "resource_already_exists_exception"
  private final val ApplicationNdJson              = MediaType("application", "x-ndjson")
  private final val IndexNotFoundError             = "index_not_found_exception"
  private final val MultiSearchError               = JsonCursor.field("error")
  private final val MultiSearchStatus              = JsonCursor.field("status")
  private final val PreferenceParam                = "preference"
  private final val ResponseScrollId               = JsonCursor.field("_scroll_id")
  private final val RefreshParam                   = "refresh"
  private final val RoutingParam                   = "routing"
  private final val SearchTypeParam                = "search_type"
  private final val TypedKeysParam                 = "typed_keys"

  private[elasticsearch] final val ReleaseTimeout: Duration = 10.seconds

  /**
   * How long a node that could not be connected to is tried only after the other nodes.
   */
  private[elasticsearch] final val NodeDownTimeout: Duration = 30.seconds

  private final case class SearchAfterPage(items: Chunk[Item], pitId: String, searchAfter: Option[Json])

  private final case class Slice(id: Int, max: Int)

  private[elasticsearch] final case class AcknowledgedResponse(acknowledged: Boolean)
  object AcknowledgedResponse {
    implicit val decoder: JsonDecoder[AcknowledgedResponse] =
      DeriveJsonDecoder.gen[AcknowledgedResponse]
  }

  private[elasticsearch] final case class PointInTimeResponse(id: String)
  object PointInTimeResponse {
    implicit val decoder: JsonDecoder[PointInTimeResponse] =
      DeriveJsonDecoder.gen[PointInTimeResponse]
  }

  def apply(esConfig: ElasticConfig, client: SttpClient) =
    new HttpExecutor(esConfig, client)
}
