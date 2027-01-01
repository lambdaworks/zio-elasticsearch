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

import zio.elasticsearch.ElasticAggregation.termsAggregation
import zio.elasticsearch.ElasticQuery.{kNN, matchAll, term}
import zio.elasticsearch.ElasticSuggester.termSuggester
import zio.elasticsearch.domain.TestDocument
import zio.elasticsearch.executor.response.{
  BulkOperation,
  BulkResponse,
  BulkResponseItem,
  Error,
  Hits,
  SearchWithAggregationsResponse,
  Shards
}
import zio.elasticsearch.request.CreationOutcome.{AlreadyExists, Created}
import zio.elasticsearch.request.DeletionOutcome.{Deleted, NotFound}
import zio.elasticsearch.request.UpdateConflicts.{Abort, Proceed}
import zio.elasticsearch.request.{AliasAction, IndexSettings, OpType, SearchType, UpdateOutcome}
import zio.elasticsearch.result.{
  DecodingException,
  DeleteByQueryResult,
  ElasticException,
  ElasticHttpException,
  IndexAlias,
  Item,
  MultiGetItem,
  MultiGetResult,
  MultiSearchItem,
  MultiSearchResult,
  ReindexResult,
  SearchAndAggregateResult,
  SearchResult,
  Suggestion,
  TermSuggestOption,
  TermsAggregationBucketResult,
  TermsAggregationResult,
  TotalHits,
  TotalHitsRelation,
  UpdateByQueryResult,
  VersionConflictException
}
import zio.elasticsearch.script.Script
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Num, Obj, Str}
import zio.test.Assertion._
import zio.test.{Spec, TestEnvironment, TestResultZIOOps, assertTrue, assertZIO}
import zio.{Chunk, ZIO}

object HttpElasticExecutorSpec extends SttpBackendStubSpec {
  def spec: Spec[TestEnvironment, Any] =
    suite("HttpElasticExecutor")(
      test("aggregation") {
        val executorAggregate =
          Elasticsearch
            .execute(ElasticRequest.aggregate(index, termsAggregation(name = "aggregation1", field = "name")))
            .aggregations

        val expectedTermsAggregationResult =
          Map(
            "aggregation1" -> TermsAggregationResult(
              docErrorCount = 0,
              sumOtherDocCount = 0,
              buckets = Chunk(
                TermsAggregationBucketResult(
                  docCount = 5,
                  key = "name",
                  keyAsString = None,
                  subAggregations = Map.empty
                )
              )
            )
          )

        assertZIO(executorAggregate)(equalTo(expectedTermsAggregationResult))
      },
      test("aliasExists") {
        val executorAliasExists        = Elasticsearch.execute(ElasticRequest.aliasExists(IndexName("alias")))
        val executorMissingAliasExists =
          Elasticsearch.execute(ElasticRequest.aliasExists(index = index, alias = IndexName("missing-alias")))

        assertZIO(executorAliasExists)(isTrue) && assertZIO(executorMissingAliasExists)(isFalse)
      },
      test("bulk") {
        val executorBulk = Elasticsearch.execute(ElasticRequest.bulk(ElasticRequest.create(index, doc)).refreshTrue)

        val expectedBulkResponse =
          BulkResponse(
            took = 3,
            errors = false,
            items = Chunk(
              BulkResponseItem(
                operation = BulkOperation.Create,
                index = "repositories",
                id = Some("123"),
                version = Some(1L),
                result = Some("created"),
                shards = Some(Shards(total = 1, successful = 1, failed = 0)),
                status = Some(201),
                error = None
              )
            )
          )

        assertZIO(executorBulk)(equalTo(expectedBulkResponse))
      },
      test("bulk with error response missing optional error fields") {
        val executorBulk =
          Elasticsearch.execute(ElasticRequest.bulk(ElasticRequest.upsert(index, DocumentId("123"), doc)))

        val expectedBulkResponse =
          BulkResponse(
            took = 3,
            errors = true,
            items = Chunk(
              BulkResponseItem(
                operation = BulkOperation.Update,
                index = "repositories",
                id = Some("123"),
                version = None,
                result = None,
                shards = None,
                status = Some(400),
                error = Some(
                  Error(
                    `type` = "mapper_parsing_exception",
                    reason = Some("failed to parse field [name] of type [integer]"),
                    indexUuid = None,
                    shard = None,
                    index = None,
                    causedBy = None
                  )
                )
              )
            )
          )

        assertZIO(executorBulk)(equalTo(expectedBulkResponse))
      },
      test("bulk without requests does not send a request") {
        assertZIO(Elasticsearch.execute(ElasticRequest.bulk().refreshTrue))(
          equalTo(BulkResponse(took = 0, errors = false, items = Chunk.empty))
        )
      },
      test("closeIndex") {
        assertZIO(Elasticsearch.execute(ElasticRequest.closeIndex(index)))(isUnit)
      },
      test("closeIndex fails when Elasticsearch does not acknowledge it") {
        assertZIO(Elasticsearch.execute(ElasticRequest.closeIndex(IndexName("unacknowledged-index"))).exit)(
          fails(isSubtype[ElasticException](hasMessage(containsString("not acknowledged"))))
        )
      },
      test("count") {
        val executorCount = Elasticsearch.execute(ElasticRequest.count(index, matchAll).routing(Routing("routing")))

        assertZIO(executorCount)(equalTo(2L))
      },
      test("count above Int.MaxValue") {
        val executorCount = Elasticsearch.execute(ElasticRequest.count(largeCountsIndex))

        assertZIO(executorCount)(equalTo(3000000000L))
      },
      test("create") {
        val executorCreate =
          Elasticsearch
            .execute(
              ElasticRequest
                .create[TestDocument](index = index, doc = doc)
                .routing(Routing("routing"))
                .refreshTrue
            )

        assertZIO(executorCreate)(equalTo(DocumentId("V4x8q4UB3agN0z75fv5r")))
      },
      test("create with ID") {
        val executorCreateDocumentId =
          Elasticsearch.execute(
            ElasticRequest
              .create[TestDocument](index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"), doc = doc)
              .routing(Routing("routing"))
              .refreshTrue
          )

        assertZIO(executorCreateDocumentId)(equalTo(Created))
      },
      test("create with ID and wait for refresh") {
        val executorCreateDocumentId =
          Elasticsearch.execute(
            ElasticRequest
              .create[TestDocument](index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"), doc = doc)
              .routing(Routing("routing"))
              .refreshWaitFor
          )

        assertZIO(executorCreateDocumentId)(equalTo(Created))
      },
      test("createIndex") {
        val executorCreateIndex = Elasticsearch.execute(ElasticRequest.createIndex(index = index))

        val mapping =
          """
            |{
            |  "settings": {
            |    "index": {
            |      "number_of_shards": 1
            |    }
            |  },
            |  "mappings": {
            |    "_routing": {
            |      "required": true
            |    },
            |    "properties": {
            |      "id": {
            |        "type": "keyword"
            |      }
            |    }
            |  }
            |}
            |""".stripMargin
        val executorCreateIndexMapping =
          Elasticsearch.execute(ElasticRequest.createIndex(index = index, definition = mapping))

        assertZIO(executorCreateIndex)(equalTo(Created)) &&
        assertZIO(executorCreateIndexMapping)(equalTo(Created))
      },
      test("createIndex returns AlreadyExists when the index already exists") {
        val executorCreateIndex = Elasticsearch.execute(ElasticRequest.createIndex(index = IndexName("existing-index")))

        assertZIO(executorCreateIndex)(equalTo(AlreadyExists))
      },
      test("createIndex fails on other bad requests") {
        val executorCreateIndex =
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              index = IndexName("invalid-mapping-index"),
              definition = """{"mappings":{"properties":{"id":{"type":"not_a_type"}}}}"""
            )
          )

        assertZIO(executorCreateIndex.exit)(
          fails(isSubtype[ElasticException](hasMessage(containsString("mapper_parsing_exception"))))
        )
      },
      test("deleteAlias") {
        val executorDeleteAlias        = Elasticsearch.execute(ElasticRequest.deleteAlias(index, IndexName("alias")))
        val executorDeleteMissingAlias =
          Elasticsearch.execute(ElasticRequest.deleteAlias(index, IndexName("missing-alias")))

        assertZIO(executorDeleteAlias)(equalTo(Deleted)) && assertZIO(executorDeleteMissingAlias)(equalTo(NotFound))
      },
      test("deleteById") {
        val executorDeleteById =
          Elasticsearch.execute(
            ElasticRequest
              .deleteById(index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"))
              .routing(Routing("routing"))
              .refreshTrue
          )

        assertZIO(executorDeleteById)(equalTo(Deleted))
      },
      test("deleteById fails when the index does not exist") {
        val executorDeleteById =
          Elasticsearch.execute(
            ElasticRequest.deleteById(index = IndexName("missing-index"), id = DocumentId("V4x8q4UB3agN0z75fv5r"))
          )

        assertZIO(executorDeleteById.exit)(
          fails(
            isSubtype[ElasticHttpException](
              hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_not_found_exception"))
                )
            )
          )
        )
      },
      test("deleteByQuery") {
        val executorDeleteByQuery =
          Elasticsearch.execute(
            ElasticRequest.deleteByQuery(index = index, query = matchAll).refreshTrue.routing(Routing("routing"))
          )

        assertZIO(executorDeleteByQuery)(
          equalTo(DeleteByQueryResult(took = 2, total = 3, deleted = 3, versionConflicts = 0))
        )
      },
      test("deleteByQuery with version conflicts") {
        val executorDeleteByQuery =
          Elasticsearch.execute(ElasticRequest.deleteByQuery(index = index, query = matchAll))

        assertZIO(executorDeleteByQuery.exit)(fails(equalTo(VersionConflictException(succeeded = 1, failed = 2))))
      },
      test("deleteByQuery proceeding on version conflicts") {
        val executorDeleteByQuery =
          Elasticsearch.execute(ElasticRequest.deleteByQuery(index = index, query = matchAll).conflicts(Proceed))

        assertZIO(executorDeleteByQuery)(
          equalTo(DeleteByQueryResult(took = 2, total = 3, deleted = 1, versionConflicts = 2))
        )
      },
      test("deleteIndex") {
        val executorDeleteIndex = Elasticsearch.execute(ElasticRequest.deleteIndex(index = index))

        assertZIO(executorDeleteIndex)(equalTo(Deleted))
      },
      test("exists") {
        val executorExists =
          Elasticsearch.execute(
            ElasticRequest
              .exists(index = index, id = DocumentId("example-id"))
              .routing(Routing("routing"))
          )

        assertZIO(executorExists)(isTrue)
      },
      test("getAlias") {
        val executorGetAlias        = Elasticsearch.execute(ElasticRequest.getAlias(IndexName("alias")))
        val executorGetMissingAlias =
          Elasticsearch.execute(ElasticRequest.getAlias(index = index, alias = IndexName("missing-alias")))

        assertZIO(executorGetAlias)(
          equalTo(
            Chunk(
              IndexAlias(
                index = "repositories",
                alias = "alias",
                filter = Some(Obj("term" -> Obj("booleanField" -> Json.Bool(true)))),
                indexRouting = Some(Routing("routing")),
                searchRouting = Some(Routing("routing")),
                isWriteIndex = Some(true)
              ),
              IndexAlias(index = "repositories-2", alias = "alias")
            )
          )
        ) && assertZIO(executorGetMissingAlias)(isEmpty)
      },
      test("getAliases") {
        val executorGetAliases = Elasticsearch.execute(ElasticRequest.getAliases(index))

        assertZIO(executorGetAliases)(
          equalTo(
            Chunk(
              IndexAlias(index = "repositories", alias = "first", indexRouting = Some(Routing("routing"))),
              IndexAlias(index = "repositories", alias = "second")
            )
          )
        )
      },
      test("getAliases of an index named status") {
        val executorGetAliases = Elasticsearch.execute(ElasticRequest.getAliases(IndexName("status")))

        assertZIO(executorGetAliases)(equalTo(Chunk(IndexAlias(index = "status", alias = "alias"))))
      },
      test("getAliases fails when an index does not exist") {
        val executorGetAliases = Elasticsearch.execute(ElasticRequest.getAliases(IndexName("missing-index")))

        assertZIO(executorGetAliases.exit)(
          fails(
            isSubtype[ElasticHttpException](
              hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_not_found_exception"))
                )
            )
          )
        )
      },
      test("getAliases fails when the response cannot be decoded") {
        val executorGetAliases = Elasticsearch.execute(ElasticRequest.getAliases(IndexName("undecodable-aliases")))

        assertZIO(executorGetAliases.exit)(
          fails(
            isSubtype[DecodingException](
              hasMessage(startsWithString("Could not parse aliases: alias [undecodable-aliases/alias]"))
            )
          )
        )
      },
      test("getById") {
        val executorGetById =
          Elasticsearch
            .execute(
              ElasticRequest
                .getById(index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"))
                .routing(Routing("routing"))
            )
            .documentAs[TestDocument]

        assertZIO(executorGetById)(isSome(equalTo(doc)))
      },
      test("getById returns the document metadata") {
        val executorGetById =
          Elasticsearch
            .execute(
              ElasticRequest
                .getById(index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"))
                .routing(Routing("routing"))
            )
            .flatMap(_.item)

        assertZIO(executorGetById.map(_.map(_.index)))(isSome(equalTo("repositories"))) &&
        assertZIO(executorGetById.map(_.map(_.id)))(isSome(equalTo(DocumentId("V4x8q4UB3agN0z75fv5r")))) &&
        assertZIO(executorGetById.map(_.map(_.version)))(isSome(isSome(equalTo(3L)))) &&
        assertZIO(executorGetById.map(_.map(_.seqNo)))(isSome(isSome(equalTo(7L)))) &&
        assertZIO(executorGetById.map(_.map(_.primaryTerm)))(isSome(isSome(equalTo(1L)))) &&
        assertZIO(executorGetById.map(_.map(_.routing)))(isSome(isSome(equalTo(Routing("routing")))))
      },
      test("getById fails when the response cannot be decoded") {
        val executorGetById =
          Elasticsearch.execute(ElasticRequest.getById(index = index, id = DocumentId("undecodable-id")))

        assertZIO(executorGetById.exit)(
          fails(isSubtype[DecodingException](hasMessage(startsWithString("Could not parse the document"))))
        )
      },
      test("getById fails when the index does not exist") {
        val executorGetById =
          Elasticsearch.execute(
            ElasticRequest.getById(index = IndexName("missing-index"), id = DocumentId("V4x8q4UB3agN0z75fv5r"))
          )

        assertZIO(executorGetById.exit)(
          fails(
            isSubtype[ElasticHttpException](
              hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_not_found_exception"))
                )
            )
          )
        )
      },
      test("getById succeeds without _source and fails only when decoding the document") {
        val executorGetById =
          Elasticsearch.execute(ElasticRequest.getById(index = index, id = DocumentId("no-source-id")))

        assertZIO(executorGetById.flatMap(_.item).map(_.map(_.id)))(isSome(equalTo(DocumentId("no-source-id")))) &&
        assertZIO(executorGetById.flatMap(_.documentAs[TestDocument]).exit)(
          fails(
            isSubtype[DecodingException](
              hasMessage(
                equalTo(
                  "Could not parse the document: Document [repositories/no-source-id] was found, but its _source is not available"
                )
              )
            )
          )
        )
      },
      test("getMapping") {
        val expected = Obj("properties" -> Obj("stringField" -> Obj("type" -> Str("keyword"))))

        for {
          result <- Elasticsearch.execute(ElasticRequest.getMapping(index))
        } yield assertTrue(
          result.allMappings == Map[String, Json]("repositories" -> expected),
          result.mapping(index).contains(expected),
          result.mapping(IndexName("other-index")).isEmpty
        )
      },
      test("getMapping fails with ElasticHttpException when the index does not exist") {
        assertZIO(Elasticsearch.execute(ElasticRequest.getMapping(IndexName("missing-index"))).exit)(
          fails(
            isSubtype[ElasticHttpException](
              hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_not_found_exception"))
                )
            )
          )
        )
      },
      test("getMapping fails when the response cannot be decoded") {
        assertZIO(Elasticsearch.execute(ElasticRequest.getMapping(IndexName("undecodable-index"))).exit)(
          fails(isSubtype[DecodingException](anything))
        )
      },
      test("getSettings") {
        val expected =
          Obj("index" -> Obj("number_of_replicas" -> Str("1"), "refresh_interval" -> Str("30s")))

        for {
          result <- Elasticsearch.execute(ElasticRequest.getSettings(index))
        } yield assertTrue(
          result.allSettings == Map[String, Json]("repositories" -> expected),
          result.settings(index).contains(expected)
        )
      },
      test("knnSearch") {
        val executorSearch =
          Elasticsearch
            .execute(
              ElasticRequest
                .knnSearch(index = index, query = kNN(TestDocument.vectorField, 2, 5, Chunk(-5.0, 9.0, -12.0)))
            )
            .documentAs[TestDocument]
        assertZIO(executorSearch)(equalTo(Chunk(doc)))
      },
      test("multiGet") {
        val executorMultiGet =
          Elasticsearch.execute(
            ElasticRequest
              .multiGet(index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"), ids = DocumentId("missing-id"))
              .realtime(false)
              .routing(Routing("routing"))
          )

        assertZIO(executorMultiGet.documentAs[TestDocument])(equalTo(Chunk(Some(doc), None))) &&
        assertZIO(executorMultiGet.flatMap(_.missing))(
          equalTo(Chunk(MultiGetItem.NotFound(index = "repositories", id = DocumentId("missing-id"))))
        ) &&
        assertZIO(
          executorMultiGet
            .flatMap(_.items)
            .map(_.collect { case MultiGetItem.Found(_, _, Some(item)) => (item.index, item.id, item.version) })
        )(equalTo(Chunk(("repositories", DocumentId("V4x8q4UB3agN0z75fv5r"), Some(1L)))))
      },
      test("multiGet across indices with failures and missing _source") {
        val documentId       = DocumentId("V4x8q4UB3agN0z75fv5r")
        val executorMultiGet =
          Elasticsearch.execute(ElasticRequest.multiGet((index, documentId), (IndexName("missing-index"), documentId)))

        val expectedFailure =
          MultiGetItem.Failed(
            index = "missing-index",
            id = documentId,
            error = Error(
              `type` = "index_not_found_exception",
              reason = Some("no such index [missing-index]"),
              indexUuid = Some("_na_"),
              shard = None,
              index = Some("missing-index"),
              causedBy = None
            )
          )

        assertZIO(executorMultiGet.flatMap(_.items))(
          equalTo(Chunk(MultiGetItem.Found(index = "repositories", id = documentId, item = None), expectedFailure))
        ) &&
        assertZIO(executorMultiGet.flatMap(_.failures))(equalTo(Chunk(expectedFailure))) &&
        assertZIO(executorMultiGet.documentAs[TestDocument].exit)(
          fails(
            isSubtype[ElasticException](
              hasMessage(
                equalTo(
                  "Could not retrieve all documents: [missing-index/V4x8q4UB3agN0z75fv5r] index_not_found_exception: no such index [missing-index]"
                )
              )
            )
          )
        )
      },
      test("multiGet fails to decode found document without _source") {
        val result =
          new MultiGetResult(
            Chunk(MultiGetItem.Found(index = "repositories", id = DocumentId("V4x8q4UB3agN0z75fv5r"), item = None))
          )

        assertZIO(result.documentAs[TestDocument].exit)(
          fails(
            isSubtype[DecodingException](
              hasMessage(
                equalTo(
                  "Could not parse all documents successfully: Document [repositories/V4x8q4UB3agN0z75fv5r] was found, but its _source is not available"
                )
              )
            )
          )
        )
      },
      test("multiSearch") {
        val terms               = termsAggregation(name = "aggregation1", field = "name")
        val executorMultiSearch =
          Elasticsearch.execute(
            ElasticRequest
              .multiSearch(
                ElasticRequest.search(index = index, query = matchAll, aggregation = terms),
                ElasticRequest.search(index = IndexName("missing-index"), query = matchAll),
                ElasticRequest.search(index = index, query = matchAll),
                ElasticRequest.search(index = index, query = matchAll)
              )
              .maxConcurrentSearches(2)
          )

        val expectedFailures =
          Chunk(
            MultiSearchItem.Failed(
              status = 404,
              error = Error(
                `type` = "index_not_found_exception",
                reason = Some("no such index [missing-index]"),
                indexUuid = Some("_na_"),
                shard = None,
                index = Some("missing-index"),
                causedBy = None
              )
            ),
            MultiSearchItem.Failed(
              status = 500,
              error = Error(
                `type` = "null_pointer_exception",
                reason = None,
                indexUuid = None,
                shard = None,
                index = None,
                causedBy = None
              )
            )
          )

        val expectedTermsAggregationResult =
          TermsAggregationResult(
            docErrorCount = 0,
            sumOtherDocCount = 0,
            buckets = Chunk(
              TermsAggregationBucketResult(key = "name", keyAsString = None, docCount = 5, subAggregations = Map.empty)
            )
          )

        assertZIO(executorMultiSearch.flatMap(_.items).map(_.map(_.status)))(equalTo(Chunk(200, 404, 500, 200))) &&
        assertZIO(executorMultiSearch.flatMap(_.failures))(equalTo(expectedFailures)) &&
        assertZIO(
          executorMultiSearch
            .flatMap(_.undecodable)
            .map(_.map(undecodable => (undecodable.status, undecodable.response)))
        )(equalTo(Chunk((200, Obj("took" -> Num(1), "status" -> Num(200)))))) &&
        assertZIO(
          executorMultiSearch
            .flatMap(_.items)
            .flatMap(items =>
              ZIO.foreach(items.collect { case MultiSearchItem.Succeeded(_, result) => result })(result =>
                result.documentAs[TestDocument] <*> result.asTermsAggregation("aggregation1") <*> result.total
              )
            )
        )(equalTo(Chunk((Chunk(doc), Some(expectedTermsAggregationResult), 1L)))) &&
        assertZIO(executorMultiSearch.documentAs[TestDocument].exit)(
          fails(
            isSubtype[ElasticException](
              hasMessage(
                startsWithString(
                  "Could not execute all searches: [1] index_not_found_exception: no such index [missing-index], " +
                    "[2] null_pointer_exception, [3] could not parse the response: "
                )
              )
            )
          )
        )
      },
      test("multiSearch reports decoding failures of all searches by position") {
        val documentId = DocumentId("V4x8q4UB3agN0z75fv5r")

        def result(source: Json): SearchAndAggregateResult =
          new SearchAndAggregateResult(
            hits = Chunk(Item(raw = source, index = "repositories", id = documentId)),
            aggs = Map.empty,
            suggests = Map.empty,
            fullResponse = SearchWithAggregationsResponse(
              pitId = None,
              scrollId = None,
              took = 1,
              timedOut = false,
              terminatedEarly = None,
              shards = Shards(total = 1, successful = 1, failed = 0),
              hits = Hits(total = None, hits = Chunk.empty),
              aggregations = None,
              suggest = None
            )
          )

        val multiSearchResult =
          new MultiSearchResult(
            Chunk(
              MultiSearchItem.Succeeded(status = 200, result = result(Obj("stringField" -> Str(documentId.toString)))),
              MultiSearchItem.Succeeded(status = 200, result = result(Obj("intField" -> Num(1))))
            )
          )

        assertZIO(multiSearchResult.documentAs[TestDocument].exit)(
          fails(
            isSubtype[DecodingException](
              hasMessage(
                startsWithString("Could not parse all documents successfully: [0] ") &&
                  containsString(", [1] ")
              )
            )
          )
        )
      },
      test("openIndex") {
        assertZIO(Elasticsearch.execute(ElasticRequest.openIndex(index)))(isUnit)
      },
      test("putMapping") {
        val request =
          ElasticRequest.putMapping(
            index,
            ElasticMapping.mapping(ElasticMapping.keywordProperty(TestDocument.stringField))
          )

        assertZIO(Elasticsearch.execute(request))(isUnit)
      },
      test("refresh") {
        val executorRefresh = Elasticsearch.execute(ElasticRequest.refresh(index = index))
        assertZIO(executorRefresh)(equalTo(true))
      },
      test("reindex") {
        val executorReindex =
          Elasticsearch.execute(
            ElasticRequest
              .reindex(source = index, dest = IndexName("repositories-copy"))
              .refreshTrue
              .requestsPerSecond(500)
              .slicesAuto
          )

        val expectedReindexResult =
          ReindexResult(
            took = 1,
            total = 3000000000L,
            created = 1500000000L,
            updated = 1000000000L,
            deleted = 0,
            versionConflicts = 500000000L
          )

        assertZIO(executorReindex)(equalTo(expectedReindexResult))
      },
      test("reindex in background") {
        val executorReindex =
          Elasticsearch.execute(
            ElasticRequest.reindex(source = index, dest = IndexName("repositories-copy")).inBackground
          )

        assertZIO(executorReindex)(equalTo(TaskId("oTUltX4IQMOUUVeiohTt8A:12345")))
      },
      test("reindex with version conflicts") {
        val executorReindex =
          Elasticsearch.execute(
            ElasticRequest
              .reindex(source = index, dest = IndexName("repositories-copy"))
              .conflicts(Abort)
              .opType(OpType.Create)
          )

        assertZIO(executorReindex.exit)(fails(equalTo(VersionConflictException(succeeded = 7, failed = 3))))
      },
      test("search") {
        val executorSearch =
          Elasticsearch
            .execute(ElasticRequest.search(index = index, query = matchAll))
            .documentAs[TestDocument]
        val terms                   = termsAggregation(name = "aggregation1", field = "name")
        val executorSearchWithTerms =
          Elasticsearch
            .execute(ElasticRequest.search(index = index, query = matchAll, aggregation = terms))
            .documentAs[TestDocument]

        assertZIO(executorSearch)(equalTo(Chunk(doc))) && assertZIO(executorSearchWithTerms)(equalTo(Chunk(doc)))
      },
      test("search with suggesters") {
        val request =
          ElasticRequest
            .search(index = IndexName("suggestions"), query = matchAll)
            .suggest(termSuggester(name = "spelling", field = "stringField", text = "tset"))

        val expected =
          Chunk(
            Suggestion(
              text = "tset",
              offset = 0,
              length = 4,
              options = Chunk(TermSuggestOption(text = "test", score = 0.75, freq = 3))
            )
          )

        assertZIO(Elasticsearch.execute(request).suggestions)(equalTo(Map("spelling" -> expected))) &&
        assertZIO(Elasticsearch.execute(request).suggestion("spelling"))(isSome(equalTo(expected))) &&
        assertZIO(Elasticsearch.execute(request).suggestion("missing"))(isNone) &&
        assertZIO(Elasticsearch.execute(request.aggregate(termsAggregation("terms", "name"))).suggestions)(
          equalTo(Map("spelling" -> expected))
        )
      },
      test("search returns the hit metadata") {
        val items =
          Elasticsearch.execute(ElasticRequest.search(index = index, query = matchAll)).flatMap(_.items)

        assertZIO(items.map(_.map(_.index)))(equalTo(Chunk("repositories"))) &&
        assertZIO(items.map(_.map(_.id)))(equalTo(Chunk(DocumentId("111")))) &&
        assertZIO(items.map(_.map(_.score)))(equalTo(Chunk(Some(1.0)))) &&
        assertZIO(items.map(_.map(_.version)))(equalTo(Chunk(None)))
      },
      test("search with execution parameters") {
        val result =
          Elasticsearch.execute(
            ElasticRequest
              .search(index = index, query = matchAll)
              .allowPartialSearchResults(false)
              .explain(true)
              .preference("_local")
              .routing(Routing("routing"))
              .searchType(SearchType.DfsQueryThenFetch)
              .terminateAfter(1)
          )

        assertZIO(result.flatMap(_.documentAs[TestDocument]))(equalTo(Chunk(doc))) &&
        assertZIO(result.flatMap(_.terminatedEarly))(isTrue) &&
        assertZIO(result.flatMap(_.timedOut))(isFalse) &&
        assertZIO(result.flatMap(_.items).map(_.map(_.explanation)))(
          equalTo(Chunk(Some(Obj("value" -> Num(1), "description" -> Str("*:*"), "details" -> Arr()))))
        )
      },
      test("search and search + aggregate return the total hits with their relation") {
        val request         = ElasticRequest.search(index = index, query = matchAll)
        val searchResult    = Elasticsearch.execute(request)
        val aggregateResult =
          Elasticsearch.execute(request.aggregate(termsAggregation(name = "aggregation1", field = "name")))

        assertZIO(searchResult.flatMap(_.totalHits))(isSome(equalTo(TotalHits(2, TotalHitsRelation.EqualTo)))) &&
        assertZIO(searchResult.flatMap(_.total))(equalTo(2L)) &&
        assertZIO(aggregateResult.flatMap(_.totalHits))(
          isSome(equalTo(TotalHits(2, TotalHitsRelation.GreaterThanOrEqualTo)))
        ) &&
        assertZIO(aggregateResult.flatMap(_.total))(equalTo(2L))
      },
      test("total hits are not available when they are not tracked") {
        val response = SearchWithAggregationsResponse(
          pitId = None,
          scrollId = None,
          took = 1,
          timedOut = false,
          terminatedEarly = None,
          shards = Shards(total = 1, successful = 1, failed = 0),
          hits = Hits(total = None, hits = Chunk.empty),
          aggregations = None,
          suggest = None
        )
        val searchResult    = new SearchResult(Chunk.empty, Map.empty, response)
        val aggregateResult = new SearchAndAggregateResult(Chunk.empty, Map.empty, Map.empty, response)

        assertZIO(searchResult.totalHits)(isNone) &&
        assertZIO(searchResult.total.exit)(fails(isSubtype[ElasticException](anything))) &&
        assertZIO(aggregateResult.totalHits)(isNone) &&
        assertZIO(aggregateResult.total.exit)(fails(isSubtype[ElasticException](anything)))
      },
      test("search + aggregate") {
        val terms                      = termsAggregation(name = "aggregation1", field = "name")
        val executorSearchAggregations =
          Elasticsearch
            .execute(ElasticRequest.search(index = index, query = matchAll, aggregation = terms))
            .aggregations

        val expectedTermsAggregationResult =
          Map(
            "aggregation1" -> TermsAggregationResult(
              docErrorCount = 0,
              sumOtherDocCount = 0,
              buckets = Chunk(
                TermsAggregationBucketResult(
                  docCount = 5,
                  key = "name",
                  keyAsString = None,
                  subAggregations = Map.empty
                )
              )
            )
          )

        val executorSearchAggregationsWithRouting =
          Elasticsearch
            .execute(
              ElasticRequest
                .search(index = index, query = matchAll, aggregation = terms)
                .routing(Routing("routing"))
            )
            .aggregations

        assertZIO(executorSearchAggregations)(equalTo(expectedTermsAggregationResult)) &&
        assertZIO(executorSearchAggregationsWithRouting)(equalTo(expectedTermsAggregationResult)) &&
        assertZIO(Elasticsearch.execute(ElasticRequest.search(index, matchAll, terms)).flatMap(_.terminatedEarly))(
          isFalse
        ) &&
        assertZIO(Elasticsearch.execute(ElasticRequest.search(index, matchAll, terms)).flatMap(_.timedOut))(isFalse)
      },
      test("update") {
        val executorUpdate =
          Elasticsearch.execute(
            ElasticRequest
              .update[TestDocument](index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"), doc = doc)
              .orCreate(doc = secondDoc)
              .routing(Routing("routing"))
              .refreshTrue
          )

        assertZIO(executorUpdate)(equalTo(UpdateOutcome.Updated))
      },
      test("update returns Noop when the document is unchanged") {
        val executorUpdate =
          Elasticsearch.execute(
            ElasticRequest.update[TestDocument](index = index, id = DocumentId("noop-id"), doc = doc)
          )

        assertZIO(executorUpdate)(equalTo(UpdateOutcome.Noop))
      },
      test("updateAliases") {
        val executorUpdateAliases =
          Elasticsearch.execute(
            ElasticRequest.updateAliases(
              AliasAction.add(index = index, alias = IndexName("alias")).filter(matchAll).isWriteIndex(true),
              AliasAction.remove(index = IndexName("old-repositories"), alias = IndexName("alias"))
            )
          )

        assertZIO(executorUpdateAliases)(isUnit)
      },
      test("updateAliases fails when an action fails") {
        val executorUpdateAliases =
          Elasticsearch.execute(
            ElasticRequest.updateAliases(
              AliasAction.add(index = index, alias = IndexName("alias")),
              AliasAction.remove(index = index, alias = IndexName("missing-alias"))
            )
          )

        assertZIO(executorUpdateAliases.exit)(
          fails(
            isSubtype[ElasticHttpException](
              hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("aliases_not_found_exception"))
                ) &&
                hasMessage(
                  equalTo(
                    "Elasticsearch responded with status 404, aliases_not_found_exception: aliases [missing-alias] missing"
                  )
                ) &&
                hasField[ElasticHttpException, String]("body", _.body, containsString("action_results"))
            )
          )
        )
      },
      test("updateAllByQuery") {
        val executorUpdateAllByQuery =
          Elasticsearch.execute(
            ElasticRequest
              .updateAllByQuery(index = index, script = Script("ctx._source['intField']++"))
              .conflicts(Proceed)
              .routing(Routing("routing"))
              .refreshTrue
          )

        val expectedUpdateByQueryResult =
          UpdateByQueryResult(took = 1, total = 10, updated = 8, deleted = 0, versionConflicts = 2)

        assertZIO(executorUpdateAllByQuery)(equalTo(expectedUpdateByQueryResult))
      },
      test("updateByQuery") {
        val executorUpdateByQuery =
          Elasticsearch.execute(
            ElasticRequest
              .updateByQuery(
                index = index,
                query = term(field = TestDocument.stringField.keyword, value = "StringField"),
                script = Script("ctx._source['intField']++")
              )
              .conflicts(Proceed)
              .routing(Routing("routing"))
              .refreshTrue
          )

        val expectedUpdateByQueryResult =
          UpdateByQueryResult(took = 1, total = 10, updated = 8, deleted = 0, versionConflicts = 2)

        assertZIO(executorUpdateByQuery)(equalTo(expectedUpdateByQueryResult))
      },
      test("updateAllByQuery with counts above Int.MaxValue") {
        val executorUpdateAllByQuery =
          Elasticsearch.execute(
            ElasticRequest.updateAllByQuery(index = largeCountsIndex, script = Script("ctx._source['intField']++"))
          )

        val expectedUpdateByQueryResult =
          UpdateByQueryResult(
            took = 1,
            total = 3000000000L,
            updated = 1500000000L,
            deleted = 1000000000L,
            versionConflicts = 500000000L
          )

        assertZIO(executorUpdateAllByQuery)(equalTo(expectedUpdateByQueryResult))
      },
      test("updateAllByQuery with version conflicts") {
        val executorUpdateAllByQuery =
          Elasticsearch.execute(
            ElasticRequest
              .updateAllByQuery(index = index, script = Script("ctx._source['intField']++"))
              .conflicts(Abort)
          )

        assertZIO(executorUpdateAllByQuery.exit)(
          fails(equalTo(VersionConflictException(succeeded = 8, failed = 2)))
        )
      },
      test("updateByScript") {
        val executorUpdateByScript =
          Elasticsearch.execute(
            ElasticRequest
              .updateByScript(
                index = index,
                id = DocumentId("V4x8q4UB3agN0z75fv5r"),
                script = Script("ctx._source.intField += params['factor']").params("factor" -> 2)
              )
              .orCreate(doc = secondDoc)
              .routing(Routing("routing"))
              .refreshTrue
          )

        assertZIO(executorUpdateByScript)(equalTo(UpdateOutcome.Updated))
      },
      test("updateSettings") {
        assertZIO(Elasticsearch.execute(ElasticRequest.updateSettings(index, IndexSettings.empty.numberOfReplicas(2))))(
          isUnit
        )
      },
      test("upsert") {
        val executorUpsert =
          Elasticsearch.execute(
            ElasticRequest
              .upsert[TestDocument](index = index, id = DocumentId("V4x8q4UB3agN0z75fv5r"), doc = doc)
              .routing(Routing("routing"))
              .refreshTrue
          )

        assertZIO(executorUpsert)(isUnit)
      }
    ).provideShared(elasticsearchSttpLayer)
}
