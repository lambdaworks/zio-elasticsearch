package zio.elasticsearch

import zio.elasticsearch.ElasticAggregation.termsAggregation
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticRequest._
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.IndexSelector.IndexNameSyntax
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.domain.TestDocument
import zio.elasticsearch.highlights.{HighlightField, Highlights}
import zio.elasticsearch.query.InnerHits
import zio.elasticsearch.query.sort.Missing.First
import zio.elasticsearch.query.sort.SortByFieldOptions
import zio.elasticsearch.request.UpdateConflicts.{Abort, Proceed}
import zio.elasticsearch.request.{AliasAction, Document, Executable, IndexSettings, OpType, RefreshPolicy, SearchType}
import zio.elasticsearch.script.Script
import zio.elasticsearch.utils.RichString
import zio.json.ast.Json.{Arr, Bool, Num, Obj, Str}
import zio.test.Assertion.equalTo
import zio.test._
import zio.{Chunk, Duration, durationInt}

import java.time.LocalDate

object ElasticRequestSpec extends ZIOSpecDefault {

  override def spec: Spec[TestEnvironment, Any] =
    suite("ElasticRequest")(
      suite("constructing")(
        test("aggregate") {
          val aggregateRequest = aggregate(index = Index, aggregation = MaxAggregation)

          assert(aggregateRequest)(equalTo(Aggregate(selectors = Index.toSelector, aggregation = MaxAggregation)))
        },
        test("aliasExists") {
          assert(aliasExists(AliasName))(equalTo(AliasExists(selectors = None, alias = AliasName))) &&
          assert(aliasExists(index = Indices, alias = AliasName))(
            equalTo(AliasExists(selectors = Some("index,index2"), alias = AliasName))
          )
        },
        test("bulk") {
          val bulkRequest            = bulk(create(index = Index, doc = Doc1), upsert(index = Index, id = DocId, doc = Doc2))
          val bulkRequestWithRefresh =
            bulk(create(index = Index, doc = Doc1), upsert(index = Index, id = DocId, doc = Doc2)).refreshTrue
          val bulkRequestWithRouting =
            bulk(create(index = Index, doc = Doc1), upsert(index = Index, id = DocId, doc = Doc2)).routing(RoutingValue)
          val bulkRequestWithAllParams =
            bulk(create(index = Index, doc = Doc1), upsert(index = Index, id = DocId, doc = Doc2)).refreshTrue
              .routing(RoutingValue)

          assert(bulkRequest)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = Some(Index), document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = None,
                refresh = None,
                routing = None
              )
            )
          ) && assert(bulkRequestWithRefresh)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = Some(Index), document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = None,
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) && assert(bulkRequestWithRouting)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = Some(Index), document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = None,
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(bulkRequestWithAllParams)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = Some(Index), document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = None,
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("bulk with global index") {
          val bulkRequestWithGlobalIndex =
            bulk(Index, create(doc = Doc1), upsert(id = DocId, doc = Doc2))

          val bulkRequestWithMixedIndices =
            bulk(Index, create(doc = Doc1), upsert(index = Index2, id = DocId, doc = Doc2))

          val bulkRequestWithAllIndividualIndices =
            bulk(Index, create(index = Index2, doc = Doc1), upsert(index = Index2, id = DocId, doc = Doc2))

          val bulkRequestWithGlobalIndexAndRefresh =
            bulk(Index, create(doc = Doc1), upsert(id = DocId, doc = Doc2)).refreshTrue

          val bulkRequestWithGlobalIndexAndRouting =
            bulk(Index, create(doc = Doc1), upsert(id = DocId, doc = Doc2)).routing(RoutingValue)

          val bulkRequestWithGlobalIndexAndAllParams =
            bulk(Index, create(doc = Doc1), upsert(id = DocId, doc = Doc2)).refreshTrue.routing(RoutingValue)

          val bulkRequestWithOverlappingRefresh =
            bulk(Index, create(doc = Doc1).refreshFalse, upsert(id = DocId, doc = Doc2)).refreshTrue

          val bulkRequestWithOverlappingRouting =
            bulk(Index, create(doc = Doc1).routing(RoutingValue2), upsert(id = DocId, doc = Doc2)).routing(RoutingValue)

          assert(bulkRequestWithGlobalIndex)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = None,
                routing = None
              )
            )
          ) &&
          assert(bulkRequestWithMixedIndices)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index2),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = None,
                routing = None
              )
            )
          ) &&
          assert(bulkRequestWithAllIndividualIndices)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = Some(Index2), document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = Some(Index2),
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = None,
                routing = None
              )
            )
          ) &&
          assert(bulkRequestWithGlobalIndexAndRefresh)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) &&
          assert(bulkRequestWithGlobalIndexAndRouting)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) &&
          assert(bulkRequestWithGlobalIndexAndAllParams)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = None),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          ) &&
          assert(bulkRequestWithOverlappingRefresh)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(
                    index = None,
                    document = Document.from(Doc1),
                    refresh = Some(RefreshPolicy.False),
                    routing = None
                  ),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) &&
          assert(bulkRequestWithOverlappingRouting)(
            equalTo(
              Bulk(
                requests = Chunk(
                  Create(index = None, document = Document.from(Doc1), refresh = None, routing = Some(RoutingValue2)),
                  CreateOrUpdate(
                    index = None,
                    id = DocId,
                    document = Document.from(Doc2),
                    refresh = None,
                    routing = None
                  )
                ),
                index = Some(Index),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("refresh policy") {
          val waitFor  = Some(RefreshPolicy.WaitFor)
          val document = Document.from(Doc1)

          assert(create(index = Index, doc = Doc1).refreshWaitFor)(
            equalTo(Create[Executable](index = Some(Index), document = document, refresh = waitFor, routing = None))
          ) &&
          assert(create(index = Index, id = DocId, doc = Doc1).refresh(RefreshPolicy.WaitFor))(
            equalTo(
              CreateWithId[Executable](
                index = Some(Index),
                id = DocId,
                document = document,
                refresh = waitFor,
                routing = None
              )
            )
          ) &&
          assert(upsert(index = Index, id = DocId, doc = Doc1).refreshWaitFor)(
            equalTo(
              CreateOrUpdate[Executable](
                index = Some(Index),
                id = DocId,
                document = document,
                refresh = waitFor,
                routing = None
              )
            )
          ) &&
          assert(deleteById(index = Index, id = DocId).refreshWaitFor)(
            equalTo(DeleteById[Executable](index = Some(Index), id = DocId, refresh = waitFor, routing = None))
          ) &&
          assert(updateByScript(index = Index, id = DocId, script = Script1).refreshWaitFor)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = waitFor,
                routing = None,
                script = Some(Script1),
                upsert = None
              )
            )
          ) &&
          assert(bulk(create(index = Index, doc = Doc1)).refreshWaitFor)(
            equalTo(
              Bulk(
                requests =
                  Chunk(Create[Executable](index = Some(Index), document = document, refresh = None, routing = None)),
                index = None,
                refresh = waitFor,
                routing = None
              )
            )
          ) &&
          assert(create(index = Index, doc = Doc1).refreshTrue)(
            equalTo(
              Create[Executable](
                index = Some(Index),
                document = document,
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) &&
          assert(create(index = Index, doc = Doc1).refresh(false))(
            equalTo(
              Create[Executable](
                index = Some(Index),
                document = document,
                refresh = Some(RefreshPolicy.False),
                routing = None
              )
            )
          ) &&
          assert(RefreshPolicy.WaitFor.toString)(equalTo("wait_for"))
        },
        test("closeIndex") {
          assert(closeIndex(Index))(equalTo(CloseIndex(Index.toSelector))) &&
          assert(closeIndex(Indices))(equalTo(CloseIndex(Indices.toSelector))) &&
          assert(closeIndex(Pattern))(equalTo(CloseIndex(Pattern.toSelector)))
        },
        test("count") {
          val countRequest              = count(Index)
          val countRequestWithQuery     = count(Index, Query)
          val countRequestWithRouting   = count(Index).routing(RoutingValue)
          val countRequestWithAllParams = count(Index, Query).routing(RoutingValue)

          assert(countRequest)(equalTo(Count(selectors = Index.toSelector, query = None, routing = None))) &&
          assert(countRequestWithQuery)(
            equalTo(Count(selectors = Index.toSelector, query = Some(Query), routing = None))
          ) &&
          assert(countRequestWithRouting)(
            equalTo(Count(selectors = Index.toSelector, query = None, routing = Some(RoutingValue)))
          ) &&
          assert(countRequestWithAllParams)(
            equalTo(Count(selectors = Index.toSelector, query = Some(Query), routing = Some(RoutingValue)))
          )
        },
        test("count, delete by query and update by query accept multiple indices and index patterns") {
          val pattern = IndexPattern("index*")

          assert(count(Indices))(equalTo(Count(selectors = "index,index2", query = None, routing = None))) &&
          assert(count(pattern, Query))(equalTo(Count(selectors = "index*", query = Some(Query), routing = None))) &&
          assert(deleteByQuery(index = Indices, query = Query))(
            equalTo(
              DeleteByQuery(selectors = "index,index2", query = Query, conflicts = None, refresh = None, routing = None)
            )
          ) &&
          assert(updateAllByQuery(index = pattern, script = Script1))(
            equalTo(
              UpdateByQuery(
                selectors = "index*",
                script = Script1,
                conflicts = None,
                query = None,
                refresh = None,
                routing = None
              )
            )
          ) &&
          assert(updateByQuery(index = Indices, query = Query, script = Script1))(
            equalTo(
              UpdateByQuery(
                selectors = "index,index2",
                script = Script1,
                conflicts = None,
                query = Some(Query),
                refresh = None,
                routing = None
              )
            )
          )
        },
        test("create") {
          val createRequest              = create(index = Index, doc = Doc1)
          val createRequestWithRefresh   = create(index = Index, doc = Doc1).refreshTrue
          val createRequestWithRouting   = create(index = Index, doc = Doc1).routing(RoutingValue)
          val createRequestWithAllParams = create(index = Index, doc = Doc1).refreshTrue.routing(RoutingValue)

          assert(createRequest)(
            equalTo(
              Create[Executable](index = Some(Index), document = Document.from(Doc1), refresh = None, routing = None)
            )
          ) && assert(createRequestWithRefresh)(
            equalTo(
              Create[Executable](
                index = Some(Index),
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) && assert(createRequestWithRouting)(
            equalTo(
              Create[Executable](
                index = Some(Index),
                document = Document.from(Doc1),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(createRequestWithAllParams)(
            equalTo(
              Create[Executable](
                index = Some(Index),
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("create with ID") {
          val createRequest              = create(index = Index, id = DocId, doc = Doc1)
          val createRequestWithRefresh   = create(index = Index, id = DocId, doc = Doc1).refreshTrue
          val createRequestWithRouting   = create(index = Index, id = DocId, doc = Doc1).routing(RoutingValue)
          val createRequestWithAllParams =
            create(index = Index, id = DocId, doc = Doc1).refreshTrue.routing(RoutingValue)

          assert(createRequest)(
            equalTo(
              CreateWithId[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = None,
                routing = None
              )
            )
          ) && assert(createRequestWithRefresh)(
            equalTo(
              CreateWithId[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) && assert(createRequestWithRouting)(
            equalTo(
              CreateWithId[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(createRequestWithAllParams)(
            equalTo(
              CreateWithId[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("createIndex") {
          val createIndexRequest               = createIndex(Index)
          val createIndexRequestWithDefinition = createIndex(index = Index, definition = "definition")

          assert(createIndexRequest)(equalTo(CreateIndex(index = Index, definition = None))) &&
          assert(createIndexRequestWithDefinition)(equalTo(CreateIndex(index = Index, definition = Some("definition"))))
        },
        test("createIndex with mapping and settings") {
          val withMapping            = createIndex(index = Index, mapping = Mapping1)
          val withSettings           = createIndex(index = Index, settings = Settings1)
          val withSettingsAndMapping = createIndex(index = Index, settings = Settings1, mapping = Mapping1)
          val expectedSettings       = """{"index.number_of_shards":1,"index.number_of_replicas":0}"""
          val expectedMapping        = """{"properties":{"stringField":{"type":"keyword"}}}"""

          assert(withMapping)(
            equalTo(CreateIndex(index = Index, definition = Some(s"""{"mappings":$expectedMapping}""")))
          ) &&
          assert(withSettings)(
            equalTo(CreateIndex(index = Index, definition = Some(s"""{"settings":$expectedSettings}""")))
          ) &&
          assert(withSettingsAndMapping)(
            equalTo(
              CreateIndex(
                index = Index,
                definition = Some(s"""{"settings":$expectedSettings,"mappings":$expectedMapping}""")
              )
            )
          )
        },
        test("deleteAlias") {
          assert(deleteAlias(index = Index, alias = AliasName))(
            equalTo(DeleteAlias(selectors = "index", alias = AliasName))
          ) &&
          assert(deleteAlias(index = IndexPattern("index*"), alias = AliasName))(
            equalTo(DeleteAlias(selectors = "index*", alias = AliasName))
          )
        },
        test("deleteById") {
          val deleteByIdRequest              = deleteById(index = Index, id = DocId)
          val deleteByIdRequestWithRefresh   = deleteById(index = Index, id = DocId).refreshTrue
          val deleteByIdRequestWithRouting   = deleteById(index = Index, id = DocId).routing(RoutingValue)
          val deleteByIdRequestWithAllParams = deleteById(index = Index, id = DocId).refreshTrue.routing(RoutingValue)

          assert(deleteByIdRequest)(
            equalTo(DeleteById[Executable](index = Some(Index), id = DocId, refresh = None, routing = None))
          ) && assert(deleteByIdRequestWithRefresh)(
            equalTo(
              DeleteById[Executable](
                index = Some(Index),
                id = DocId,
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) && assert(deleteByIdRequestWithRouting)(
            equalTo(
              DeleteById[Executable](index = Some(Index), id = DocId, refresh = None, routing = Some(RoutingValue))
            )
          ) && assert(deleteByIdRequestWithAllParams)(
            equalTo(
              DeleteById[Executable](
                index = Some(Index),
                id = DocId,
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("deleteByQuery") {
          val deleteByQueryRequest              = deleteByQuery(index = Index, query = Query)
          val deleteByQueryRequestWithConflicts = deleteByQuery(index = Index, query = Query).conflicts(Abort)
          val deleteByQueryRequestWithRefresh   = deleteByQuery(index = Index, query = Query).refreshTrue
          val deleteByQueryRequestWithRouting   = deleteByQuery(index = Index, query = Query).routing(RoutingValue)
          val deleteByQueryRequestWithAllParams =
            deleteByQuery(index = Index, query = Query).conflicts(Abort).refreshTrue.routing(RoutingValue)

          assert(deleteByQueryRequest)(
            equalTo(
              DeleteByQuery(
                selectors = Index.toSelector,
                query = Query,
                conflicts = None,
                refresh = None,
                routing = None
              )
            )
          ) && assert(deleteByQueryRequestWithConflicts)(
            equalTo(
              DeleteByQuery(
                selectors = Index.toSelector,
                query = Query,
                conflicts = Some(Abort),
                refresh = None,
                routing = None
              )
            )
          ) && assert(deleteByQueryRequestWithRefresh)(
            equalTo(
              DeleteByQuery(
                selectors = Index.toSelector,
                query = Query,
                conflicts = None,
                refresh = Some(true),
                routing = None
              )
            )
          ) && assert(deleteByQueryRequestWithRouting)(
            equalTo(
              DeleteByQuery(
                selectors = Index.toSelector,
                query = Query,
                conflicts = None,
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(deleteByQueryRequestWithAllParams)(
            equalTo(
              DeleteByQuery(
                selectors = Index.toSelector,
                query = Query,
                conflicts = Some(Abort),
                refresh = Some(true),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("deleteIndex") {
          val deleteIndexRequest = deleteIndex(Index)

          assert(deleteIndexRequest)(equalTo(DeleteIndex(Index)))
        },
        test("exists") {
          val existsRequest            = exists(index = Index, id = DocId)
          val existsRequestWithRouting = exists(index = Index, id = DocId).routing(RoutingValue)

          assert(existsRequest)(equalTo(Exists(index = Index, id = DocId, routing = None))) &&
          assert(existsRequestWithRouting)(equalTo(Exists(index = Index, id = DocId, routing = Some(RoutingValue))))
        },
        test("getAlias and getAliases") {
          assert(getAlias(AliasName))(equalTo(GetAliases(selectors = None, alias = Some(AliasName)))) &&
          assert(getAlias(index = Index, alias = AliasName))(
            equalTo(GetAliases(selectors = Some("index"), alias = Some(AliasName)))
          ) &&
          assert(getAliases(Indices))(equalTo(GetAliases(selectors = Some("index,index2"), alias = None)))
        },
        test("getMapping") {
          assert(getMapping(Index))(equalTo(GetMapping(Index.toSelector))) &&
          assert(getMapping(Indices))(equalTo(GetMapping(Indices.toSelector))) &&
          assert(getMapping(Pattern))(equalTo(GetMapping(Pattern.toSelector)))
        },
        test("getById") {
          val getByIdRequest              = getById(index = Index, id = DocId)
          val getByIdRequestWithRefresh   = getById(index = Index, id = DocId).refreshTrue
          val getByIdRequestWithRouting   = getById(index = Index, id = DocId).routing(RoutingValue)
          val getByIdRequestWithAllParams = getById(index = Index, id = DocId).refreshTrue.routing(RoutingValue)

          assert(getByIdRequest)(equalTo(GetById(index = Index, id = DocId, refresh = None, routing = None))) &&
          assert(getByIdRequestWithRefresh)(
            equalTo(GetById(index = Index, id = DocId, refresh = Some(true), routing = None))
          ) && assert(getByIdRequestWithRouting)(
            equalTo(GetById(index = Index, id = DocId, refresh = None, routing = Some(RoutingValue)))
          ) && assert(getByIdRequestWithAllParams)(
            equalTo(GetById(index = Index, id = DocId, refresh = Some(true), routing = Some(RoutingValue)))
          )
        },
        test("getSettings") {
          assert(getSettings(Index))(equalTo(GetSettings(Index.toSelector))) &&
          assert(getSettings(Indices))(equalTo(GetSettings(Indices.toSelector))) &&
          assert(getSettings(Pattern))(equalTo(GetSettings(Pattern.toSelector)))
        },
        test("knnSearch") {
          val knnSearchRequest            = knnSearch(index = Index, query = KnnQuery)
          val knnSearchRequestWithFilter  = knnSearch(index = Index, query = KnnQuery).filter(query = Query)
          val knnSearchRequestWithRouting =
            knnSearch(index = Index, query = KnnQuery.similarity(3.14)).routing(RoutingValue)
          val knnSearchRequestWithAllParams =
            knnSearch(index = Index, query = KnnQuery).filter(query = Query).routing(RoutingValue)

          assert(knnSearchRequest)(
            equalTo(KNN(knn = KnnQuery, selectors = Index.toSelector, filter = None, routing = None))
          ) &&
          assert(knnSearchRequestWithFilter)(
            equalTo(KNN(knn = KnnQuery, selectors = Index.toSelector, filter = Some(Query), routing = None))
          ) &&
          assert(knnSearchRequestWithRouting)(
            equalTo(
              KNN(
                knn = KnnQuery.similarity(3.14),
                selectors = Index.toSelector,
                filter = None,
                routing = Some(RoutingValue)
              )
            )
          ) &&
          assert(knnSearchRequestWithAllParams)(
            equalTo(
              KNN(knn = KnnQuery, selectors = Index.toSelector, filter = Some(Query), routing = Some(RoutingValue))
            )
          )
        },
        test("multiGet") {
          val multiGetRequest              = multiGet(index = Index, id = DocId, ids = DocId2)
          val multiGetRequestWithAllParams =
            multiGet(index = Index, id = DocId, ids = DocId2)
              .includes(TestDocument.stringField, TestDocument.intField)
              .excludes("booleanField")
              .realtime(false)
              .refreshTrue
              .routing(RoutingValue)
          val multiGetRequestAcrossIndices = multiGet(doc = (Index, DocId), docs = (Index2, DocId2))

          assert(multiGetRequest)(
            equalTo(
              MultiGet(
                target = MultiGetTarget.Ids(index = Index, ids = Chunk(DocId, DocId2)),
                excluded = Chunk.empty,
                included = Chunk.empty,
                realtime = None,
                refresh = None,
                routing = None
              )
            )
          ) && assert(multiGetRequestWithAllParams)(
            equalTo(
              MultiGet(
                target = MultiGetTarget.Ids(index = Index, ids = Chunk(DocId, DocId2)),
                excluded = Chunk("booleanField"),
                included = Chunk("stringField", "intField"),
                realtime = Some(false),
                refresh = Some(true),
                routing = Some(RoutingValue)
              )
            )
          ) && assert(multiGetRequestAcrossIndices)(
            equalTo(
              MultiGet(
                target = MultiGetTarget.Docs(docs = Chunk((Index, DocId), (Index2, DocId2))),
                excluded = Chunk.empty,
                included = Chunk.empty,
                realtime = None,
                refresh = None,
                routing = None
              )
            )
          )
        },
        test("multiSearch") {
          val multiSearchRequest =
            multiSearch(
              search(index = Index, query = Query),
              aggregate(index = Indices, aggregation = MaxAggregation)
            )
          val multiSearchRequestWithMaxConcurrentSearches =
            multiSearch(search(index = Index, query = Query)).maxConcurrentSearches(2)

          assert(multiSearchRequest)(
            equalTo(
              MultiSearch(
                requests = Chunk(
                  search(index = Index, query = Query),
                  aggregate(index = Indices, aggregation = MaxAggregation)
                ),
                maxConcurrentSearches = None
              )
            )
          ) && assert(multiSearchRequestWithMaxConcurrentSearches)(
            equalTo(
              MultiSearch(requests = Chunk(search(index = Index, query = Query)), maxConcurrentSearches = Some(2))
            )
          )
        },
        test("openIndex") {
          assert(openIndex(Index))(equalTo(OpenIndex(Index.toSelector))) &&
          assert(openIndex(Indices))(equalTo(OpenIndex(Indices.toSelector))) &&
          assert(openIndex(Pattern))(equalTo(OpenIndex(Pattern.toSelector)))
        },
        test("putMapping") {
          assert(putMapping(index = Index, mapping = Mapping1))(
            equalTo(PutMapping(selectors = Index.toSelector, body = Mapping1.toJson.toString))
          ) &&
          assert(putMapping(index = Indices, mapping = "definition"))(
            equalTo(PutMapping(selectors = Indices.toSelector, body = "definition"))
          ) &&
          assert(putMapping(index = Pattern, mapping = Mapping1))(
            equalTo(PutMapping(selectors = Pattern.toSelector, body = Mapping1.toJson.toString))
          )
        },
        test("refresh") {
          val refreshRequest        = refresh(Index)
          val refreshWithMultiIndex = refresh(Indices)
          assert(refreshRequest)(equalTo(Refresh(Index.toSelector))) &&
          assert(refreshWithMultiIndex)(equalTo(Refresh(Indices.toSelector)))
        },
        test("reindex") {
          val reindexRequest               = reindex(source = Index, dest = Index2)
          val reindexRequestWithMultiIndex = reindex(source = Indices, dest = Index2)
          val reindexRequestWithPattern    = reindex(source = IndexPattern("index*"), dest = Index2)
          val reindexRequestWithSlicesAuto = reindex(source = Index, dest = Index2).slicesAuto
          val reindexRequestWithBackground = reindex(source = Index, dest = Index2).query(Query).inBackground
          val reindexRequestWithAllParams  =
            reindex(source = Index, dest = Index2)
              .batchSize(100)
              .conflicts(Proceed)
              .maxDocs(1000)
              .opType(OpType.Create)
              .pipeline("pipeline")
              .query(Query)
              .refreshTrue
              .requestsPerSecond(500)
              .script(Script1)
              .slices(5)

          val expected = Reindex(
            source = Index.toSelector,
            dest = Index2,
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

          assert(reindexRequest)(equalTo(expected)) &&
          assert(reindexRequestWithMultiIndex)(equalTo(expected.copy(source = "index,index2"))) &&
          assert(reindexRequestWithPattern)(equalTo(expected.copy(source = "index*"))) &&
          assert(reindexRequestWithSlicesAuto)(equalTo(expected.copy(slices = Some("auto")))) &&
          assert(reindexRequestWithBackground)(
            equalTo(ReindexInBackground(request = expected.copy(query = Some(Query))))
          ) &&
          assert(reindexRequestWithAllParams)(
            equalTo(
              expected.copy(
                batchSize = Some(100),
                conflicts = Some(Proceed),
                maxDocs = Some(1000),
                opType = Some(OpType.Create),
                pipeline = Some("pipeline"),
                query = Some(Query),
                refresh = Some(true),
                requestsPerSecond = Some(500.0),
                script = Some(Script1),
                slices = Some("5")
              )
            )
          )
        },
        test("search") {
          val searchRequest                    = search(index = Index, query = Query)
          val searchRequestWithSort            = search(index = Index, query = Query).sort(sortBy(TestDocument.intField))
          val searchRequestWithSourceFiltering =
            search(index = Index, query = Query).includes("stringField", "doubleField").excludes("booleanField")
          val searchRequestWithFrom       = search(index = Index, query = Query).from(5)
          val searchRequestWithHighlights =
            search(index = Index, query = Query).highlights(highlight(TestDocument.intField))
          val searchRequestWithRouting     = search(index = Index, query = Query).routing(RoutingValue)
          val searchRequestWithSearchAfter = search(index = Index, query = Query).searchAfter(Arr(Str("12345")))
          val searchRequestWithSize        = search(index = Index, query = Query).size(5)
          val searchRequestWithAllParams   = search(index = Index, query = Query)
            .sort(sortBy("intField"))
            .includes("stringField", "doubleField")
            .excludes("booleanField")
            .from(5)
            .highlights(highlight("intField"))
            .routing(RoutingValue)
            .searchAfter(Arr(Str("12345")))
            .size(5)

          assert(searchRequest)(
            equalTo(
              Search(params = SearchParams(selectors = Index.toSelector, query = Query))
            )
          ) && assert(searchRequestWithSort)(
            equalTo(
              Search(params =
                SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  sortBy = Chunk(
                    SortByFieldOptions(
                      field = "intField",
                      format = None,
                      missing = None,
                      mode = None,
                      numericType = None,
                      order = None,
                      unmappedType = None
                    )
                  )
                )
              )
            )
          ) && assert(searchRequestWithSourceFiltering)(
            equalTo(
              Search(params =
                SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  excluded = Chunk("booleanField"),
                  included = Chunk("stringField", "doubleField")
                )
              )
            )
          ) && assert(searchRequestWithFrom)(
            equalTo(
              Search(params = SearchParams(selectors = Index.toSelector, query = Query, from = Some(5)))
            )
          ) && assert(searchRequestWithHighlights)(
            equalTo(
              Search(params =
                SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  highlights = Some(
                    Highlights(
                      fields = Chunk(HighlightField(field = "intField", config = Map.empty)),
                      config = Map.empty
                    )
                  )
                )
              )
            )
          ) && assert(searchRequestWithRouting)(
            equalTo(
              Search(params = SearchParams(selectors = Index.toSelector, query = Query, routing = Some(RoutingValue)))
            )
          ) && assert(searchRequestWithSearchAfter)(
            equalTo(
              Search(params =
                SearchParams(selectors = Index.toSelector, query = Query, searchAfter = Some(Arr(Str("12345"))))
              )
            )
          ) && assert(searchRequestWithSize)(
            equalTo(
              Search(params = SearchParams(selectors = Index.toSelector, query = Query, size = Some(5)))
            )
          ) && assert(searchRequestWithAllParams)(
            equalTo(
              Search(params =
                SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  excluded = Chunk("booleanField"),
                  included = Chunk("stringField", "doubleField"),
                  sortBy = Chunk(
                    SortByFieldOptions(
                      field = "intField",
                      format = None,
                      missing = None,
                      mode = None,
                      numericType = None,
                      order = None,
                      unmappedType = None
                    )
                  ),
                  from = Some(5),
                  highlights = Some(
                    Highlights(
                      fields = Chunk(HighlightField(field = "intField", config = Map.empty)),
                      config = Map.empty
                    )
                  ),
                  routing = Some(RoutingValue),
                  searchAfter = Some(Arr(Str("12345"))),
                  size = Some(5)
                )
              )
            )
          )
        },
        test("search + aggregate") {
          val searchAndAggRequest         = search(index = Index, query = Query, aggregation = MaxAggregation)
          val searchAndAggRequestWithSort =
            search(index = Index, query = Query, aggregation = MaxAggregation).sort(sortBy(TestDocument.intField))
          val searchAndAggRequestWithSourceFiltering =
            search(index = Index, query = Query, aggregation = MaxAggregation)
              .includes("stringField", "doubleField")
              .excludes("booleanField")
          val searchAndAggRequestWithFrom =
            search(index = Index, query = Query, aggregation = MaxAggregation).from(5)
          val searchAndAggRequestWithHighlights =
            search(index = Index, query = Query, aggregation = MaxAggregation).highlights(
              highlight(TestDocument.intField)
            )
          val searchAndAggRequestWithRouting =
            search(index = Index, query = Query, aggregation = MaxAggregation).routing(RoutingValue)
          val searchAndAggRequestWithSearchAfter =
            search(index = Index, query = Query, aggregation = MaxAggregation).searchAfter(Arr(Str("12345")))
          val searchAndAggRequestWithSize =
            search(index = Index, query = Query, aggregation = MaxAggregation).size(5)
          val searchAndAggRequestWithAllParams = search(index = Index, query = Query, aggregation = MaxAggregation)
            .sort(sortBy("intField"))
            .includes("stringField", "doubleField")
            .excludes("booleanField")
            .from(5)
            .highlights(highlight("intField"))
            .routing(RoutingValue)
            .searchAfter(Arr(Str("12345")))
            .size(5)

          assert(searchAndAggRequest)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(selectors = Index.toSelector, query = Query)
              )
            )
          ) && assert(searchAndAggRequestWithSort)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  sortBy = Chunk(
                    SortByFieldOptions(
                      field = "intField",
                      format = None,
                      missing = None,
                      mode = None,
                      numericType = None,
                      order = None,
                      unmappedType = None
                    )
                  )
                )
              )
            )
          ) && assert(searchAndAggRequestWithSourceFiltering)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  excluded = Chunk("booleanField"),
                  included = Chunk("stringField", "doubleField")
                )
              )
            )
          ) && assert(searchAndAggRequestWithFrom)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(selectors = Index.toSelector, query = Query, from = Some(5))
              )
            )
          ) && assert(searchAndAggRequestWithHighlights)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  highlights = Some(
                    Highlights(
                      fields = Chunk(HighlightField(field = "intField", config = Map.empty)),
                      config = Map.empty
                    )
                  )
                )
              )
            )
          ) && assert(searchAndAggRequestWithRouting)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(selectors = Index.toSelector, query = Query, routing = Some(RoutingValue))
              )
            )
          ) && assert(searchAndAggRequestWithSearchAfter)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params =
                  SearchParams(selectors = Index.toSelector, query = Query, searchAfter = Some(Arr(Str("12345"))))
              )
            )
          ) && assert(searchAndAggRequestWithSize)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(selectors = Index.toSelector, query = Query, size = Some(5))
              )
            )
          ) && assert(searchAndAggRequestWithAllParams)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  excluded = Chunk("booleanField"),
                  included = Chunk("stringField", "doubleField"),
                  sortBy = Chunk(
                    SortByFieldOptions(
                      field = "intField",
                      format = None,
                      missing = None,
                      mode = None,
                      numericType = None,
                      order = None,
                      unmappedType = None
                    )
                  ),
                  from = Some(5),
                  highlights = Some(
                    Highlights(
                      fields = Chunk(HighlightField(field = "intField", config = Map.empty)),
                      config = Map.empty
                    )
                  ),
                  routing = Some(RoutingValue),
                  searchAfter = Some(Arr(Str("12345"))),
                  size = Some(5)
                )
              )
            )
          )
        },
        test("search + aggregate from search request") {
          val searchAndAggRequestWithAllParams = search(index = Index, query = Query)
            .sort(sortBy("intField"))
            .includes("stringField", "doubleField")
            .excludes("booleanField")
            .from(5)
            .highlights(highlight("intField"))
            .routing(RoutingValue)
            .searchAfter(Arr(Str("12345")))
            .size(5)
            .aggregate(MaxAggregation)

          assert(searchAndAggRequestWithAllParams)(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  excluded = Chunk("booleanField"),
                  included = Chunk("stringField", "doubleField"),
                  sortBy = Chunk(
                    SortByFieldOptions(
                      field = "intField",
                      format = None,
                      missing = None,
                      mode = None,
                      numericType = None,
                      order = None,
                      unmappedType = None
                    )
                  ),
                  from = Some(5),
                  highlights = Some(
                    Highlights(
                      fields = Chunk(HighlightField(field = "intField", config = Map.empty)),
                      config = Map.empty
                    )
                  ),
                  routing = Some(RoutingValue),
                  searchAfter = Some(Arr(Str("12345"))),
                  size = Some(5)
                )
              )
            )
          )
        },
        test("search and search + aggregate share the same parameters") {
          val searchReq =
            search(index = Index, query = Query)
              .sort(sortBy("intField"))
              .includes("stringField", "doubleField")
              .excludes("booleanField")
              .from(5)
              .highlights(highlight("intField"))
              .routing(RoutingValue)
              .searchAfter(Arr(Str("12345")))
              .size(5)
              .allowPartialSearchResults(false)
              .explain(true)
              .minScore(0.5)
              .preference("_local")
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(100)
              .timeout(2.seconds)
              .trackTotalHits(true)

          (searchReq, searchReq.aggregate(MaxAggregation)) match {
            case (searchReq: Search, searchAndAggReq: SearchAndAggregate) =>
              assert(searchAndAggReq.params)(equalTo(searchReq.params)) &&
              assert(searchAndAggReq.toJson)(equalTo(searchReq.toJson.merge(Obj("aggs" -> MaxAggregation.toJson))))
            case (searchReq, searchAndAggReq) =>
              assertNever(s"Unexpected request types: ${searchReq.getClass}, ${searchAndAggReq.getClass}")
          }
        },
        test("search with execution parameters") {
          val searchRequest =
            search(index = Index, query = Query)
              .allowPartialSearchResults(false)
              .explain(true)
              .minScore(0.5)
              .preference("_local")
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(100)
              .timeout(2.seconds)
              .trackTotalHits(true)

          assert(searchRequest)(
            equalTo(
              Search(params =
                SearchParams(
                  selectors = Index.toSelector,
                  query = Query,
                  allowPartialSearchResults = Some(false),
                  explain = Some(true),
                  minScore = Some(0.5),
                  preference = Some("_local"),
                  searchType = Some(SearchType.DfsQueryThenFetch),
                  terminateAfter = Some(100),
                  timeout = Some(2.seconds),
                  trackTotalHits = Some(Bool(true))
                )
              )
            )
          )
        },
        test("search + aggregate built from search matches search with aggregation") {
          assert(search(index = Index, query = Query).from(5).aggregate(MaxAggregation))(
            equalTo(search(index = Index, query = Query, aggregation = MaxAggregation).from(5))
          )
        },
        test("search and search + aggregate with collapse") {
          val fieldCollapse = collapse(TestDocument.intField).innerHits(InnerHits().name("top"))

          assert(search(index = Index, query = Query).collapse(fieldCollapse))(
            equalTo(Search(params = SearchParams(Index.toSelector, Query, collapse = Some(fieldCollapse))))
          ) &&
          assert(search(index = Index, query = Query, aggregation = MaxAggregation).collapse(fieldCollapse))(
            equalTo(
              SearchAndAggregate(
                aggregation = MaxAggregation,
                params = SearchParams(Index.toSelector, Query, collapse = Some(fieldCollapse))
              )
            )
          ) &&
          assert(search(index = Index, query = Query).collapse(fieldCollapse).aggregate(MaxAggregation))(
            equalTo(search(index = Index, query = Query, aggregation = MaxAggregation).collapse(fieldCollapse))
          )
        },
        test("update") {
          val updateRequest              = update(Index, DocId, Doc1)
          val updateRequestWithRefresh   = update(Index, DocId, Doc1).refreshTrue
          val updateRequestWithRouting   = update(Index, DocId, Doc1).routing(RoutingValue)
          val updateRequestWithUpsert    = update(Index, DocId, Doc1).orCreate(Doc2)
          val updateRequestWithAllParams = update(Index, DocId, Doc1).refreshTrue.routing(RoutingValue).orCreate(Doc2)

          assert(updateRequest)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = Some(Document.from(Doc1)),
                refresh = None,
                routing = None,
                script = None,
                upsert = None
              )
            )
          ) && assert(updateRequestWithRefresh)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = Some(Document.from(Doc1)),
                refresh = Some(RefreshPolicy.True),
                routing = None,
                script = None,
                upsert = None
              )
            )
          ) && assert(updateRequestWithRouting)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = Some(Document.from(Doc1)),
                refresh = None,
                routing = Some(RoutingValue),
                script = None,
                upsert = None
              )
            )
          ) && assert(updateRequestWithUpsert)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = Some(Document.from(Doc1)),
                refresh = None,
                routing = None,
                script = None,
                upsert = Some(Document.from(Doc2))
              )
            )
          ) && assert(updateRequestWithAllParams)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = Some(Document.from(Doc1)),
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue),
                script = None,
                upsert = Some(Document.from(Doc2))
              )
            )
          )
        },
        test("updateAliases") {
          val updateAliasesRequest =
            updateAliases(
              AliasAction.add(index = Index, alias = AliasName),
              AliasAction.add(index = Index2, alias = AliasName).filter(Query).routing(RoutingValue).isWriteIndex(true),
              AliasAction.remove(index = Indices, alias = AliasName),
              AliasAction.remove(index = Index, alias = AliasName).mustExist(true),
              AliasAction.removeIndex(IndexPattern("old-*"))
            )

          assert(updateAliasesRequest)(
            equalTo(
              UpdateAliases(
                actions = Chunk(
                  AliasAction.Add(
                    selectors = "index",
                    alias = AliasName,
                    filter = None,
                    isWriteIndex = None,
                    routing = None
                  ),
                  AliasAction.Add(
                    selectors = "index2",
                    alias = AliasName,
                    filter = Some(Query),
                    isWriteIndex = Some(true),
                    routing = Some(RoutingValue)
                  ),
                  AliasAction.Remove(selectors = "index,index2", alias = AliasName, mustExist = None),
                  AliasAction.Remove(selectors = "index", alias = AliasName, mustExist = Some(true)),
                  AliasAction.RemoveIndex(selectors = "old-*")
                )
              )
            )
          )
        },
        test("updateAllByQuery") {
          val updateByQueryRequest              = updateAllByQuery(index = Index, script = Script1)
          val updateByQueryRequestWithConflicts = updateAllByQuery(index = Index, script = Script1).conflicts(Abort)
          val updateByQueryRequestWithRefresh   = updateAllByQuery(index = Index, script = Script1).refreshTrue
          val updateByQueryRequestWithRouting   = updateAllByQuery(index = Index, script = Script1).routing(RoutingValue)
          val updateByQueryRequestWithAllParams =
            updateAllByQuery(index = Index, script = Script1).conflicts(Abort).refreshTrue.routing(RoutingValue)

          assert(updateByQueryRequest)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = None,
                refresh = None,
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithConflicts)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = Some(Abort),
                query = None,
                refresh = None,
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithRefresh)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = None,
                refresh = Some(true),
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithRouting)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = None,
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(updateByQueryRequestWithAllParams)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = Some(Abort),
                query = None,
                refresh = Some(true),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("updateByQuery") {
          val updateByQueryRequest              = updateByQuery(index = Index, query = Query, script = Script1)
          val updateByQueryRequestWithConflicts =
            updateByQuery(index = Index, query = Query, script = Script1).conflicts(Abort)
          val updateByQueryRequestWithRefresh =
            updateByQuery(index = Index, query = Query, script = Script1).refreshTrue
          val updateByQueryRequestWithRouting =
            updateByQuery(index = Index, query = Query, script = Script1).routing(RoutingValue)
          val updateByQueryRequestWithAllParams =
            updateByQuery(index = Index, query = Query, script = Script1)
              .conflicts(Abort)
              .refreshTrue
              .routing(RoutingValue)

          assert(updateByQueryRequest)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = Some(Query),
                refresh = None,
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithConflicts)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = Some(Abort),
                query = Some(Query),
                refresh = None,
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithRefresh)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = Some(Query),
                refresh = Some(true),
                routing = None
              )
            )
          ) && assert(updateByQueryRequestWithRouting)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = None,
                query = Some(Query),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(updateByQueryRequestWithAllParams)(
            equalTo(
              UpdateByQuery(
                selectors = Index.toSelector,
                script = Script1,
                conflicts = Some(Abort),
                query = Some(Query),
                refresh = Some(true),
                routing = Some(RoutingValue)
              )
            )
          )
        },
        test("updateSettings") {
          assert(updateSettings(index = Index, settings = Settings1))(
            equalTo(UpdateSettings(selectors = Index.toSelector, body = Settings1.toJson.toString))
          ) &&
          assert(updateSettings(index = Indices, settings = "definition"))(
            equalTo(UpdateSettings(selectors = Indices.toSelector, body = "definition"))
          ) &&
          assert(updateSettings(index = Pattern, settings = Settings1))(
            equalTo(UpdateSettings(selectors = Pattern.toSelector, body = Settings1.toJson.toString))
          )
        },
        test("updateByScript") {
          val updateRequest              = updateByScript(Index, DocId, Script1)
          val updateRequestWithRefresh   = updateByScript(Index, DocId, Script1).refreshTrue
          val updateRequestWithRouting   = updateByScript(Index, DocId, Script1).routing(RoutingValue)
          val updateRequestWithUpsert    = updateByScript(Index, DocId, Script1).orCreate(Doc2)
          val updateRequestWithAllParams =
            updateByScript(Index, DocId, Script1).refreshTrue.routing(RoutingValue).orCreate(Doc2)

          assert(updateRequest)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = None,
                routing = None,
                script = Some(Script1),
                upsert = None
              )
            )
          ) && assert(updateRequestWithRefresh)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = Some(RefreshPolicy.True),
                routing = None,
                script = Some(Script1),
                upsert = None
              )
            )
          ) && assert(updateRequestWithRouting)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = None,
                routing = Some(RoutingValue),
                script = Some(Script1),
                upsert = None
              )
            )
          ) && assert(updateRequestWithUpsert)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = None,
                routing = None,
                script = Some(Script1),
                upsert = Some(Document.from(Doc2))
              )
            )
          ) && assert(updateRequestWithAllParams)(
            equalTo(
              Update[Executable](
                index = Some(Index),
                id = DocId,
                doc = None,
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue),
                script = Some(Script1),
                upsert = Some(Document.from(Doc2))
              )
            )
          )
        },
        test("upsert") {
          val upsertRequest              = upsert(index = Index, id = DocId, doc = Doc1)
          val upsertRequestWithRefresh   = upsert(index = Index, id = DocId, doc = Doc1).refreshTrue
          val upsertRequestWithRouting   = upsert(index = Index, id = DocId, doc = Doc1).routing(RoutingValue)
          val upsertRequestWithAllParams =
            upsert(index = Index, id = DocId, doc = Doc1).refreshTrue.routing(RoutingValue)

          assert(upsertRequest)(
            equalTo(
              CreateOrUpdate[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = None,
                routing = None
              )
            )
          ) && assert(upsertRequestWithRefresh)(
            equalTo(
              CreateOrUpdate[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = None
              )
            )
          ) && assert(upsertRequestWithRouting)(
            equalTo(
              CreateOrUpdate[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = None,
                routing = Some(RoutingValue)
              )
            )
          ) && assert(upsertRequestWithAllParams)(
            equalTo(
              CreateOrUpdate[Executable](
                index = Some(Index),
                id = DocId,
                document = Document.from(Doc1),
                refresh = Some(RefreshPolicy.True),
                routing = Some(RoutingValue)
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        test("aggregate") {
          val jsonRequest = aggregate(Index, MaxAggregation) match {
            case r: ElasticRequest.Aggregate => r.toJson
          }

          val expected =
            """
              |{
              |  "size": 0,
              |  "aggs": {
              |    "aggregation" : {
              |      "max" : {
              |        "field" : "intField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("bulk") {
          val requestBody = bulk(
            create(index = Index, doc = Doc1).routing(RoutingValue),
            upsert(index = Index, id = DocId, doc = Doc2)
          ) match {
            case r: Bulk => r.body
          }

          val expected =
            """|{"create":{"_index":"index","routing":"routing"}}
               |{"stringField":"stringField1","subDocumentList":[],"dateField":"2020-10-10","intField":5,"doubleField":7.0,"booleanField":true,"geoPointField":{"lat":20.0,"lon":21.0},"vectorField":[]}
               |{"index":{"_index":"index","_id":"documentid"}}
               |{"stringField":"stringField2","subDocumentList":[],"dateField":"2022-10-10","intField":10,"doubleField":17.0,"booleanField":false,"geoPointField":{"lat":10.0,"lon":11.0},"vectorField":[]}
               |""".stripMargin

          assert(requestBody)(equalTo(expected))
        },
        test("bulk with global index") {
          val doc1Json =
            """{"stringField":"stringField1","subDocumentList":[],"dateField":"2020-10-10","intField":5,"doubleField":7.0,"booleanField":true,"geoPointField":{"lat":20.0,"lon":21.0},"vectorField":[]}"""
          val doc2Json =
            """{"stringField":"stringField2","subDocumentList":[],"dateField":"2022-10-10","intField":10,"doubleField":17.0,"booleanField":false,"geoPointField":{"lat":10.0,"lon":11.0},"vectorField":[]}"""

          val bodyGlobalIndexOnly = bulk(Index, create(doc = Doc1), upsert(id = DocId, doc = Doc2)) match {
            case r: Bulk => r.body
          }
          val expectedGlobalIndexOnly =
            s"""|{"create":{"_index":"index"}}
                |$doc1Json
                |{"index":{"_index":"index","_id":"documentid"}}
                |$doc2Json
                |""".stripMargin

          val bodyMixedIndices = bulk(Index, create(doc = Doc1), upsert(index = Index2, id = DocId, doc = Doc2)) match {
            case r: Bulk => r.body
          }
          val expectedMixedIndices =
            s"""|{"create":{"_index":"index"}}
                |$doc1Json
                |{"index":{"_index":"index2","_id":"documentid"}}
                |$doc2Json
                |""".stripMargin

          val bodyAllIndividualIndices =
            bulk(Index, create(index = Index2, doc = Doc1), upsert(index = Index2, id = DocId, doc = Doc2)) match {
              case r: Bulk => r.body
            }
          val expectedAllIndividualIndices =
            s"""|{"create":{"_index":"index2"}}
                |$doc1Json
                |{"index":{"_index":"index2","_id":"documentid"}}
                |$doc2Json
                |""".stripMargin

          val bodyIndividualRoutingOverridesGlobal =
            bulk(Index, create(doc = Doc1).routing(RoutingValue2), upsert(id = DocId, doc = Doc2))
              .routing(RoutingValue) match { case r: Bulk => r.body }
          val expectedIndividualRoutingOverridesGlobal =
            s"""|{"create":{"_index":"index","routing":"routing2"}}
                |$doc1Json
                |{"index":{"_index":"index","_id":"documentid"}}
                |$doc2Json
                |""".stripMargin

          assert(bodyGlobalIndexOnly)(equalTo(expectedGlobalIndexOnly)) &&
          assert(bodyMixedIndices)(equalTo(expectedMixedIndices)) &&
          assert(bodyAllIndividualIndices)(equalTo(expectedAllIndividualIndices)) &&
          assert(bodyIndividualRoutingOverridesGlobal)(equalTo(expectedIndividualRoutingOverridesGlobal))
        },
        test("bulk with special characters in action metadata") {
          val doc1Json =
            """{"stringField":"stringField1","subDocumentList":[],"dateField":"2020-10-10","intField":5,"doubleField":7.0,"booleanField":true,"geoPointField":{"lat":20.0,"lon":21.0},"vectorField":[]}"""

          val requestBody =
            bulk(
              Index,
              create(id = DocumentId("a\"b\\c"), doc = Doc1).routing(Routing("r\"\\")),
              deleteById(DocumentId("x\",\"_index\":\"other"))
            ) match {
              case r: Bulk => r.body
            }

          val expected =
            s"""|{"create":{"_index":"index","_id":"a\\"b\\\\c","routing":"r\\"\\\\"}}
                |$doc1Json
                |{"delete":{"_index":"index","_id":"x\\",\\"_index\\":\\"other"}}
                |""".stripMargin

          assert(requestBody)(equalTo(expected))
        },
        test("bulk with update and delete") {
          val requestBody =
            bulk(
              Index,
              update(id = DocId, doc = Doc1),
              updateByScript(id = DocId, script = Script1),
              deleteById(DocId)
            ) match {
              case r: Bulk => r.body
            }

          val expected =
            """|{"update":{"_index":"index","_id":"documentid"}}
               |{"doc":{"stringField":"stringField1","subDocumentList":[],"dateField":"2020-10-10","intField":5,"doubleField":7.0,"booleanField":true,"geoPointField":{"lat":20.0,"lon":21.0},"vectorField":[]}}
               |{"update":{"_index":"index","_id":"documentid"}}
               |{"script":{"source":"doc['intField'].value * params['factor']","params":{"factor":2}}}
               |{"delete":{"_index":"index","_id":"documentid"}}
               |""".stripMargin

          assert(requestBody)(equalTo(expected))
        },
        test("bulk with update or create") {
          val doc1Json =
            """{"stringField":"stringField1","subDocumentList":[],"dateField":"2020-10-10","intField":5,"doubleField":7.0,"booleanField":true,"geoPointField":{"lat":20.0,"lon":21.0},"vectorField":[]}"""
          val doc2Json =
            """{"stringField":"stringField2","subDocumentList":[],"dateField":"2022-10-10","intField":10,"doubleField":17.0,"booleanField":false,"geoPointField":{"lat":10.0,"lon":11.0},"vectorField":[]}"""

          val requestBody =
            bulk(
              Index,
              update(id = DocId, doc = Doc1).orCreate(Doc2),
              updateByScript(Index, DocId, Script1).orCreate(Doc2)
            ) match {
              case r: Bulk => r.body
            }

          val expected =
            s"""|{"update":{"_index":"index","_id":"documentid"}}
                |{"doc":$doc1Json,"upsert":$doc2Json}
                |{"update":{"_index":"index","_id":"documentid"}}
                |{"script":{"source":"doc['intField'].value * params['factor']","params":{"factor":2}},"upsert":$doc2Json}
                |""".stripMargin

          assert(requestBody)(equalTo(expected))
        },
        test("count") {
          val jsonRequest = count(Index) match {
            case r: Count => r.toJson
          }
          val jsonRequestWithQuery = count(Index, Query) match {
            case r: Count => r.toJson
          }

          val expected =
            "{}"
          val expectedWithQuery =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithQuery)(equalTo(expectedWithQuery.toJson))
        },
        test("create") {
          val jsonRequest = create(Index, Doc1) match {
            case r: Create[Executable] => r.toJson
          }

          val expected =
            """
              |{
              |  "stringField": "stringField1",
              |  "subDocumentList": [],
              |  "dateField": "2020-10-10",
              |  "intField": 5,
              |  "doubleField": 7.0,
              |  "booleanField": true,
              |  "geoPointField": {
              |    "lat": 20.0,
              |    "lon": 21.0
              |  },
              |  "vectorField": []
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("create with ID") {
          val jsonRequest = create(index = Index, id = DocId, doc = Doc1) match {
            case r: CreateWithId[Executable] => r.toJson
          }

          val expected =
            """
              |{
              |  "stringField": "stringField1",
              |  "subDocumentList": [],
              |  "dateField": "2020-10-10",
              |  "intField": 5,
              |  "doubleField": 7.0,
              |  "booleanField": true,
              |  "geoPointField": {
              |    "lat": 20.0,
              |    "lon": 21.0
              |  },
              |  "vectorField": []
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("createIndex") {
          val definition =
            """
              |{
              |  "settings": {
              |    "number_of_shards": 3
              |  }
              |}
              |""".stripMargin
          val jsonRequest = createIndex(Index) match {
            case r: CreateIndex => r.toJson
          }
          val jsonRequestWithDefinition = createIndex(index = Index, definition = definition) match {
            case r: CreateIndex => r.toJson
          }

          assert(jsonRequest)(equalTo("")) &&
          assert(jsonRequestWithDefinition)(equalTo(definition))
        },
        test("deleteByQuery") {
          val jsonRequest = deleteByQuery(index = Index, query = Query) match {
            case r: DeleteByQuery => r.toJson
          }

          val expected =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("putMapping") {
          val jsonRequest = putMapping(index = Index, mapping = Mapping1) match {
            case r: PutMapping => r.body
          }

          val expected =
            """
              |{
              |  "properties": {
              |    "stringField": { "type": "keyword" }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest.toJson)(equalTo(expected.toJson))
        },
        test("knnSearch") {
          val jsonRequest = knnSearch(index = Index, query = KnnQuery) match {
            case r: ElasticRequest.KNN => r.toJson
          }
          val jsonRequestWithFilter =
            knnSearch(index = Index, query = KnnQuery.similarity(3.14)).filter(query = Query) match {
              case r: ElasticRequest.KNN => r.toJson
            }

          val expected =
            """
              |{
              |  "knn": {
              |    "field": "stringField",
              |    "query_vector": [1.1, 3.3],
              |    "k": 10,
              |    "num_candidates": 21
              |  },
              |  "size": 10
              |}
              |""".stripMargin

          val expectedWithFilter =
            """
              |{
              |  "knn": {
              |    "field": "stringField",
              |    "query_vector": [1.1, 3.3],
              |    "k": 10,
              |    "num_candidates": 21,
              |    "similarity": 3.14,
              |    "filter": {
              |      "range": {
              |        "intField": {
              |          "gte": 10
              |        }
              |      }
              |    }
              |  },
              |  "size": 10
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) && assert(jsonRequestWithFilter)(
            equalTo(expectedWithFilter.toJson)
          )
        },
        test("multiGet") {
          val jsonRequest = multiGet(index = Index, id = DocId, ids = DocId2) match {
            case r: ElasticRequest.MultiGet => r.toJson
          }
          val jsonRequestAcrossIndices = multiGet(doc = (Index, DocId), docs = (Index2, DocId2)) match {
            case r: ElasticRequest.MultiGet => r.toJson
          }

          val expected =
            """
              |{
              |  "ids": ["documentid", "documentid2"]
              |}
              |""".stripMargin

          val expectedAcrossIndices =
            """
              |{
              |  "docs": [
              |    { "_index": "index", "_id": "documentid" },
              |    { "_index": "index2", "_id": "documentid2" }
              |  ]
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestAcrossIndices)(equalTo(expectedAcrossIndices.toJson))
        },
        test("multiSearch") {
          val requestBody = multiSearch(
            search(index = Index, query = Query).routing(RoutingValue).size(5),
            search(index = Indices, query = Query, aggregation = TermsAggregation),
            aggregate(index = Index, aggregation = MaxAggregation),
            search(index = Index, query = Query)
              .allowPartialSearchResults(false)
              .preference("_local")
              .routing(RoutingValue)
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(10)
              .trackTotalHits(false)
          ) match {
            case r: MultiSearch => r.body
          }

          val expected =
            """|{"index":"index","routing":"routing"}
               |{"query":{"range":{"intField":{"gte":10}}},"size":5}
               |{"index":"index,index2"}
               |{"query":{"range":{"intField":{"gte":10}}},"aggs":{"aggregation":{"terms":{"field":"intField"}}}}
               |{"index":"index"}
               |{"size":0,"aggs":{"aggregation":{"max":{"field":"intField"}}}}
               |{"index":"index","allow_partial_search_results":false,"preference":"_local","routing":"routing","search_type":"dfs_query_then_fetch"}
               |{"query":{"range":{"intField":{"gte":10}}},"terminate_after":10,"track_total_hits":false}
               |""".stripMargin

          assert(requestBody)(equalTo(expected))
        },
        test("reindex") {
          val jsonRequest = reindex(source = Index, dest = Index2) match {
            case r: Reindex => r.toJson
          }
          val jsonRequestWithAllParams =
            reindex(source = Indices, dest = Index2)
              .batchSize(100)
              .conflicts(Proceed)
              .maxDocs(1000)
              .opType(OpType.Create)
              .pipeline("pipeline")
              .query(Query)
              .refreshTrue
              .requestsPerSecond(500)
              .script(Script1)
              .slicesAuto match {
              case r: Reindex => r.toJson
            }

          val expected =
            """
              |{
              |  "source": {
              |    "index": "index"
              |  },
              |  "dest": {
              |    "index": "index2"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "conflicts": "proceed",
              |  "max_docs": 1000,
              |  "source": {
              |    "index": "index,index2",
              |    "query": {
              |      "range": {
              |        "intField": {
              |          "gte": 10
              |        }
              |      }
              |    },
              |    "size": 100
              |  },
              |  "dest": {
              |    "index": "index2",
              |    "op_type": "create",
              |    "pipeline": "pipeline"
              |  },
              |  "script": {
              |    "source": "doc['intField'].value * params['factor']",
              |    "params": {
              |      "factor": 2
              |    }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithAllParams)(equalTo(expectedWithAllParams.toJson))
        },
        test("search") {
          val jsonRequest = search(Index, Query) match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithSearchAfter = search(Index, Query).searchAfter(Arr(Str("12345"))) match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithSize = search(Index, Query).size(20) match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithExcludes = search(Index, Query).excludes("subDocumentList") match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithIncludes = search(Index, Query).includes("stringField", "doubleField") match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithInclSchema = search(Index, Query).includes[TestDocument] match {
            case r: ElasticRequest.Search => r.toJson
          }
          val jsonRequestWithAllParams = search(Index, Query)
            .size(20)
            .sort(sortBy(TestDocument.intField).missing(First))
            .excludes("intField")
            .from(10)
            .highlights(highlight(TestDocument.intField))
            .includes("stringField")
            .searchAfter(Arr(Str("12345")))
            .size(20) match {
            case r: ElasticRequest.Search => r.toJson
          }

          val expected =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSearchAfter =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  },
              |  "search_after" : [
              |     "12345"
              |   ]
              |}
              |""".stripMargin

          val expectedWithSize =
            """
              |{
              |  "size" : 20,
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithExcludes =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  },
              |  "_source" : {
              |    "excludes" : [
              |      "subDocumentList"
              |    ]
              |  }
              |}
              |""".stripMargin

          val expectedWithIncludes =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  },
              |  "_source" : {
              |    "includes" : [
              |      "stringField",
              |      "doubleField"
              |    ]
              |  }
              |}
              |""".stripMargin

          val expectedWithInclSchema =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  },
              |  "_source" : {
              |    "includes" : [
              |      "stringField",
              |      "subDocumentList.stringField",
              |      "subDocumentList.nestedField.stringField",
              |      "subDocumentList.nestedField.longField",
              |      "subDocumentList.intField",
              |      "subDocumentList.intFieldList",
              |      "dateField",
              |      "intField",
              |      "doubleField",
              |      "booleanField",
              |      "geoPointField.lat",
              |      "geoPointField.lon",
              |      "vectorField"
              |    ]
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "from" : 10,
              |  "size" : 20,
              |  "highlight" : {
              |    "fields" : {
              |      "intField" : {}
              |    }
              |  },
              |  "sort": [
              |    {
              |      "intField": {
              |        "missing": "_first"
              |      }
              |    }
              |  ],
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  },
              |  "search_after" : [
              |     "12345"
              |  ],
              |  "_source" : {
              |    "includes" : [
              |      "stringField"
              |    ],
              |    "excludes" : [
              |      "intField"
              |    ]
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithSearchAfter)(equalTo(expectedWithSearchAfter.toJson)) &&
          assert(jsonRequestWithSize)(equalTo(expectedWithSize.toJson)) &&
          assert(jsonRequestWithExcludes)(equalTo(expectedWithExcludes.toJson)) &&
          assert(jsonRequestWithIncludes)(equalTo(expectedWithIncludes.toJson)) &&
          assert(jsonRequestWithInclSchema)(equalTo(expectedWithInclSchema.toJson)) &&
          assert(jsonRequestWithAllParams)(equalTo(expectedWithAllParams.toJson))
        },
        test("search and search + aggregate with collapse") {
          val request =
            search(Index, Query)
              .collapse(collapse("stringField.keyword").innerHits(InnerHits().name("top").size(2)))
              .sort(sortBy("stringField.keyword"))
              .searchAfter(Arr(Str("12345")))

          val expected =
            """
              |{
              |  "query": {
              |    "range": {
              |      "intField": {
              |        "gte": 10
              |      }
              |    }
              |  },
              |  "sort": ["stringField.keyword"],
              |  "search_after": ["12345"],
              |  "collapse": {
              |    "field": "stringField.keyword",
              |    "inner_hits": {
              |      "size": 2,
              |      "name": "top"
              |    }
              |  }
              |}
              |""".stripMargin.toJson

          assert(request.toJson)(equalTo(expected)) &&
          assert(request.aggregate(MaxAggregation).toJson)(
            equalTo(expected.merge(Obj("aggs" -> MaxAggregation.toJson)))
          )
        },
        test("search and search + aggregate with execution parameters") {
          val request =
            search(Index, Query)
              .allowPartialSearchResults(false)
              .explain(true)
              .minScore(0.5)
              .preference("_local")
              .searchType(SearchType.QueryThenFetch)
              .terminateAfter(100)
              .timeout(1500.millis)

          val expected =
            Obj(
              "query"           -> Query.toJson(fieldPath = None),
              "explain"         -> Bool(true),
              "min_score"       -> Num(0.5),
              "terminate_after" -> Num(100),
              "timeout"         -> Str("1500ms")
            )

          assert(request.toJson)(equalTo(expected)) &&
          assert(request.aggregate(MaxAggregation).toJson)(
            equalTo(expected.merge(Obj("aggs" -> MaxAggregation.toJson)))
          )
        },
        test("search and search + aggregate with track_total_hits as a boolean and as a limit") {
          def expected(trackTotalHits: zio.json.ast.Json) =
            Obj("query" -> Query.toJson(fieldPath = None), "track_total_hits" -> trackTotalHits)

          assert(search(Index, Query).trackTotalHits(true).toJson)(equalTo(expected(Bool(true)))) &&
          assert(search(Index, Query).trackTotalHits(false).toJson)(equalTo(expected(Bool(false)))) &&
          assert(search(Index, Query).trackTotalHits(50000).toJson)(equalTo(expected(Num(50000)))) &&
          assert(search(Index, Query).trackTotalHits(true).trackTotalHits(5).toJson)(equalTo(expected(Num(5)))) &&
          assert(search(Index, Query, MaxAggregation).trackTotalHits(50000).toJson)(
            equalTo(expected(Num(50000)).merge(Obj("aggs" -> MaxAggregation.toJson)))
          )
        },
        test("search timeout as an Elasticsearch time value") {
          assert(SearchParams.timeValue(2.seconds))(equalTo("2s")) &&
          assert(SearchParams.timeValue(Duration.Zero))(equalTo("0s")) &&
          assert(SearchParams.timeValue(Duration.fromNanos(1500000)))(equalTo("1500micros")) &&
          assert(SearchParams.timeValue(Duration.fromNanos(1500)))(equalTo("1500nanos")) &&
          assert(SearchParams.timeValue(Duration.Infinity))(equalTo("-1")) &&
          assert(SearchParams.timeValue(java.time.Duration.ofDays(1000000)))(equalTo("-1")) &&
          assert(SearchParams.timeValue(java.time.Duration.ofMillis(-5)))(equalTo("0s"))
        },
        test("search and search + aggregate with version and seq_no_primary_term") {
          val expectedVersioning = Obj("seq_no_primary_term" -> Bool(true), "version" -> Bool(false))

          assert(search(Index, Query).seqNoPrimaryTerm(true).version(false).toJson)(
            equalTo(Obj("query" -> Query.toJson(fieldPath = None)).merge(expectedVersioning))
          ) &&
          assert(search(Index, Query).seqNoPrimaryTerm(true).version(false).aggregate(MaxAggregation).toJson)(
            equalTo(
              Obj("query" -> Query.toJson(fieldPath = None), "aggs" -> MaxAggregation.toJson).merge(expectedVersioning)
            )
          )
        },
        test("search + aggregate") {
          val jsonRequest = search(index = Index, query = Query, aggregation = TermsAggregation) match {
            case r: SearchAndAggregate => r.toJson
          }
          val jsonRequestWithFrom =
            search(index = Index, query = Query, aggregation = TermsAggregation).from(10) match {
              case r: SearchAndAggregate => r.toJson
            }
          val jsonRequestWithSortAndHighlights =
            search(index = Index, query = Query, aggregation = TermsAggregation)
              .sort(sortBy(TestDocument.intField).missing(First))
              .highlights(highlight(TestDocument.intField)) match {
              case r: SearchAndAggregate => r.toJson
            }
          val jsonRequestWithAllParams = search(index = Index, query = Query)
            .aggregate(TermsAggregation)
            .from(10)
            .size(20)
            .highlights(highlight(TestDocument.intField))
            .sort(sortBy(TestDocument.intField).missing(First))
            .includes("stringField")
            .excludes("intField")
            .searchAfter(Arr(Str("12345"))) match {
            case r: ElasticRequest.SearchAndAggregate => r.toJson
          }

          val expected =
            """
              |{
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |        "gte" : 10
              |      }
              |    }
              |  },
              |  "aggs": {
              |    "aggregation" : {
              |      "terms" : {
              |        "field" : "intField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithFrom =
            """
              {
              |  "from": 10,
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |        "gte" : 10
              |      }
              |    }
              |  },
              |  "aggs": {
              |    "aggregation" : {
              |      "terms" : {
              |        "field" : "intField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSortAndHighlights =
            """
              |{
              |  "highlight" : {
              |    "fields" : {
              |      "intField" : {}
              |    }
              |  },
              |  "sort": [
              |    {
              |      "intField": {
              |        "missing": "_first"
              |      }
              |    }
              |  ],
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |        "gte" : 10
              |      }
              |    }
              |  },
              |  "aggs": {
              |     "aggregation" : {
              |       "terms" : {
              |         "field" : "intField"
              |       }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "from" : 10,
              |  "size" : 20,
              |  "highlight" : {
              |    "fields" : {
              |      "intField" : {}
              |    }
              |  },
              |  "sort": [
              |    {
              |      "intField": {
              |        "missing": "_first"
              |      }
              |    }
              |  ],
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |        "gte" : 10
              |      }
              |    }
              |  },
              |  "aggs": {
              |   "aggregation" : {
              |     "terms" : {
              |       "field" : "intField"
              |     }
              |   }
              |  },
              |  "search_after" : [
              |    "12345"
              |  ],
              |  "_source" : {
              |    "includes" : [
              |      "stringField"
              |    ],
              |    "excludes" : [
              |      "intField"
              |    ]
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithFrom)(equalTo(expectedWithFrom.toJson)) &&
          assert(jsonRequestWithSortAndHighlights)(equalTo(expectedWithSortAndHighlights.toJson)) &&
          assert(jsonRequestWithAllParams)(equalTo(expectedWithAllParams.toJson))
        },
        test("search + aggregate from search request with search after") {
          val jsonRequest = search(index = Index, query = Query)
            .sort(sortBy(TestDocument.intField))
            .searchAfter(Arr(Str("12345")))
            .aggregate(TermsAggregation) match {
            case r: SearchAndAggregate => r.toJson
          }

          val expected =
            """
              |{
              |  "sort": [
              |    "intField"
              |  ],
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |        "gte" : 10
              |      }
              |    }
              |  },
              |  "aggs": {
              |    "aggregation" : {
              |      "terms" : {
              |        "field" : "intField"
              |      }
              |    }
              |  },
              |  "search_after" : [
              |    "12345"
              |  ]
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("update") {
          val jsonRequest = update(index = Index, id = DocId, doc = Doc1) match {
            case r: Update[Executable] => r.body.toJson
          }
          val jsonRequestWithUpsert = update(index = Index, id = DocId, doc = Doc1).orCreate(Doc2) match {
            case r: Update[Executable] => r.body.toJson
          }

          val expected =
            """
              |{
              |  "doc": {
              |    "stringField": "stringField1",
              |    "subDocumentList": [],
              |    "dateField": "2020-10-10",
              |    "intField": 5,
              |    "doubleField": 7.0,
              |    "booleanField": true,
              |    "geoPointField": {
              |      "lat": 20.0,
              |      "lon": 21.0
              |    },
              |    "vectorField": []
              |  }
              |}
              |""".stripMargin

          val expectedWithUpsert =
            """
              |{
              |  "doc": {
              |    "stringField": "stringField1",
              |    "subDocumentList": [],
              |    "dateField": "2020-10-10",
              |    "intField": 5,
              |    "doubleField": 7.0,
              |    "booleanField": true,
              |    "geoPointField": {
              |      "lat": 20.0,
              |      "lon": 21.0
              |    },
              |    "vectorField": []
              |  },
              |  "upsert": {
              |    "stringField": "stringField2",
              |    "subDocumentList": [],
              |    "dateField": "2022-10-10",
              |    "intField": 10,
              |    "doubleField": 17.0,
              |    "booleanField": false,
              |    "geoPointField": {
              |      "lat": 10.0,
              |      "lon": 11.0
              |    },
              |    "vectorField": []
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithUpsert)(equalTo(expectedWithUpsert.toJson))
        },
        test("updateAliases") {
          val jsonRequest =
            updateAliases(
              AliasAction.add(index = Index, alias = AliasName).filter(Query).routing(RoutingValue).isWriteIndex(true),
              AliasAction.add(index = Indices, alias = AliasName),
              AliasAction.remove(index = IndexPattern("index*"), alias = AliasName),
              AliasAction.remove(index = Index, alias = AliasName).mustExist(true),
              AliasAction.removeIndex(Index2)
            ) match {
              case r: UpdateAliases => r.toJson
            }

          val expected =
            """
              |{
              |  "actions": [
              |    {
              |      "add": {
              |        "index": "index",
              |        "alias": "alias",
              |        "filter": {
              |          "range": {
              |            "intField": {
              |              "gte": 10
              |            }
              |          }
              |        },
              |        "routing": "routing",
              |        "is_write_index": true
              |      }
              |    },
              |    {
              |      "add": {
              |        "indices": ["index", "index2"],
              |        "alias": "alias"
              |      }
              |    },
              |    {
              |      "remove": {
              |        "index": "index*",
              |        "alias": "alias"
              |      }
              |    },
              |    {
              |      "remove": {
              |        "index": "index",
              |        "alias": "alias",
              |        "must_exist": true
              |      }
              |    },
              |    {
              |      "remove_index": {
              |        "index": "index2"
              |      }
              |    }
              |  ]
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        },
        test("updateSettings") {
          val jsonRequest =
            updateSettings(
              index = Index,
              settings = IndexSettings.empty.numberOfReplicas(2).refreshInterval(30.seconds)
            ) match {
              case r: UpdateSettings => r.body
            }

          val expected =
            """
              |{
              |  "index.number_of_replicas": 2,
              |  "index.refresh_interval": "30s"
              |}
              |""".stripMargin

          assert(jsonRequest.toJson)(equalTo(expected.toJson))
        },
        test("updateByQuery") {
          val jsonRequest = updateAllByQuery(index = Index, script = Script1) match {
            case r: UpdateByQuery => r.toJson
          }
          val jsonRequestWithQuery = updateByQuery(index = Index, query = Query, script = Script1) match {
            case r: UpdateByQuery => r.toJson
          }

          val expected =
            """
              |{
              |  "script": {
              |    "source": "doc['intField'].value * params['factor']",
              |    "params": {
              |      "factor": 2
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithQuery =
            """
              |{
              |  "script": {
              |    "source": "doc['intField'].value * params['factor']",
              |    "params": {
              |      "factor": 2
              |    }
              |  },
              |  "query" : {
              |    "range" : {
              |      "intField" : {
              |       "gte" : 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithQuery)(equalTo(expectedWithQuery.toJson))
        },
        test("updateByScript") {
          val jsonRequest = updateByScript(index = Index, id = DocId, script = Script1) match {
            case r: Update[Executable] => r.body.toJson
          }
          val jsonRequestWithUpsert = updateByScript(index = Index, id = DocId, script = Script1).orCreate(Doc2) match {
            case r: Update[Executable] => r.body.toJson
          }

          val expected =
            """
              |{
              |  "script": {
              |    "source": "doc['intField'].value * params['factor']",
              |    "params": {
              |      "factor": 2
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithUpsert =
            """
              |{
              |  "script": {
              |    "source": "doc['intField'].value * params['factor']",
              |    "params": {
              |      "factor": 2
              |    }
              |  },
              |  "upsert": {
              |    "stringField": "stringField2",
              |    "subDocumentList": [],
              |    "dateField": "2022-10-10",
              |    "intField": 10,
              |    "doubleField": 17.0,
              |    "booleanField": false,
              |    "geoPointField": {
              |      "lat": 10.0,
              |      "lon": 11.0
              |    },
              |    "vectorField": []
              |  }
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson)) &&
          assert(jsonRequestWithUpsert)(equalTo(expectedWithUpsert.toJson))
        },
        test("upsert") {
          val jsonRequest = upsert(index = Index, id = DocId, doc = Doc1) match {
            case r: CreateOrUpdate[Executable] => r.toJson
          }

          val expected =
            """
              |{
              |  "stringField": "stringField1",
              |  "subDocumentList": [],
              |  "dateField": "2020-10-10",
              |  "intField": 5,
              |  "doubleField": 7.0,
              |  "booleanField": true,
              |  "geoPointField": {
              |    "lat": 20.0,
              |    "lon": 21.0
              |  },
              |  "vectorField": []
              |}
              |""".stripMargin

          assert(jsonRequest)(equalTo(expected.toJson))
        }
      )
    )

  private val Doc1 = TestDocument(
    stringField = "stringField1",
    subDocumentList = List(),
    dateField = LocalDate.parse("2020-10-10"),
    intField = 5,
    doubleField = 7.0,
    booleanField = true,
    geoPointField = GeoPoint(20.0, 21.0),
    vectorField = List()
  )
  private val Doc2 = TestDocument(
    stringField = "stringField2",
    subDocumentList = List(),
    dateField = LocalDate.parse("2022-10-10"),
    intField = 10,
    doubleField = 17.0,
    booleanField = false,
    geoPointField = GeoPoint(10.0, 11.0),
    vectorField = List()
  )
  private val AliasName        = IndexName("alias")
  private val DocId            = DocumentId("documentid")
  private val DocId2           = DocumentId("documentid2")
  private val Index            = IndexName("index")
  private val Index2           = IndexName("index2")
  private val Mapping1         = ElasticMapping.mapping(ElasticMapping.keywordProperty(TestDocument.stringField))
  private val Pattern          = IndexPattern("index*")
  private val Settings1        = IndexSettings.empty.numberOfShards(1).numberOfReplicas(0)
  private val MaxAggregation   = ElasticAggregation.maxAggregation(name = "aggregation", field = TestDocument.intField)
  private val Indices          = MultiIndex.names(Index, IndexName("index2"))
  private val Query            = ElasticQuery.range(TestDocument.intField).gte(10)
  private val KnnQuery         = ElasticQuery.kNN(TestDocument.stringField, 10, 21, Chunk(1.1, 3.3))
  private val RoutingValue     = Routing("routing")
  private val RoutingValue2    = Routing("routing2")
  private val Script1          = Script("doc['intField'].value * params['factor']").params("factor" -> 2)
  private val TermsAggregation = termsAggregation(name = "aggregation", field = "intField")
}
