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

import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticIntervalRule._
import zio.elasticsearch.ElasticMapping.{
  dateProperty,
  geoPointProperty,
  keywordProperty,
  longProperty,
  mapping,
  nestedProperty,
  textProperty
}
import zio.elasticsearch.ElasticQuery.{contains => _, _}
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.ElasticSuggester.{completionSuggester, phraseSuggester, termSuggester}
import zio.elasticsearch.aggregation.{
  AggregationOrder,
  CalendarInterval,
  CollectMode,
  CompositeSource,
  DateHistogramBounds,
  DateRangeBound,
  ExecutionHint,
  FixedInterval,
  GapPolicy,
  HistogramBounds,
  IpRangeBound,
  RangeBound,
  ValueType
}
import zio.elasticsearch.data.GeoShape.{Circle, Envelope, Polygon}
import zio.elasticsearch.data.{GeoPoint, IndexedShape, PinnedDocument}
import zio.elasticsearch.domain.{
  ChildJoinDocument,
  JoinRelation,
  NumericDocument,
  ParentJoinDocument,
  PartialTestDocument,
  ShapeDocument,
  TestDocument,
  TestNestedField,
  TestSubDocument
}
import zio.elasticsearch.mappings.{DynamicMapping, Mapping}
import zio.elasticsearch.query.DistanceUnit.Kilometers
import zio.elasticsearch.query.FunctionScoreFunction.{fieldValueFactor, randomScoreFunction, weightFunction}
import zio.elasticsearch.query.GeoShapeRelation.{Contains, Disjoint, Within}
import zio.elasticsearch.query.MultiMatchType._
import zio.elasticsearch.query.sort.Missing.First
import zio.elasticsearch.query.sort.SortMode.Max
import zio.elasticsearch.query.sort.SortOrder._
import zio.elasticsearch.query.sort.SourceType.NumberType
import zio.elasticsearch.query.{
  Distance,
  ElasticQuery => ElasticQueryType,
  FunctionScoreBoostMode,
  FunctionScoreFunction,
  Fuzziness,
  GeoHash,
  GeoShapeQuery,
  HasChildQuery,
  InnerHits,
  IntervalRule,
  MatchQuery,
  MinimumShouldMatch,
  MultiMatchType,
  Operator,
  RangeRelation,
  RegexpFlag,
  RewriteMethod,
  SimpleQueryStringFlag,
  ZeroTermsQuery
}
import zio.elasticsearch.request.UpdateConflicts.{Abort, Proceed}
import zio.elasticsearch.request.{
  AliasAction,
  CreationOutcome,
  DeletionOutcome,
  IndexSettings,
  OpType,
  SearchType,
  UpdateOutcome
}
import zio.elasticsearch.result.{
  BucketMetricValueAggregationResult,
  CompletionSuggestOption,
  CompositeAggregationBucketResult,
  CompositeAggregationResult,
  DateHistogramAggregationBucketResult,
  DateHistogramAggregationResult,
  DateRangeAggregationBucketResult,
  DateRangeAggregationResult,
  DecodingException,
  DerivativeAggregationResult,
  ElasticException,
  ElasticHttpException,
  FilterAggregationResult,
  FiltersAggregationBucketResult,
  FiltersAggregationResult,
  HistogramAggregationBucketResult,
  HistogramAggregationResult,
  IndexAlias,
  IpRangeAggregationBucketResult,
  IpRangeAggregationResult,
  Item,
  MaxAggregationResult,
  MissingAggregationResult,
  MultiGetItem,
  MultiSearchItem,
  NestedAggregationResult,
  PhraseSuggestOption,
  RangeAggregationBucketResult,
  RangeAggregationResult,
  ReindexResult,
  ReverseNestedAggregationResult,
  SamplerAggregationResult,
  SimpleValueAggregationResult,
  StatsAggregationResult,
  SumAggregationResult,
  TermSuggestOption,
  TermsAggregationBucketResult,
  TermsAggregationResult,
  TotalHits,
  TotalHitsRelation,
  UpdateByQueryResult,
  VersionConflictException
}
import zio.elasticsearch.script.{Painless, Script}
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Num, Obj, Str}
import zio.schema.codec.JsonCodec
import zio.stream.{Sink, ZSink}
import zio.test.Assertion._
import zio.test.TestAspect._
import zio.test._
import zio.{Chunk, Schedule, URIO, ZIO, durationInt}

import java.time.{Duration, LocalDate, ZoneId, ZoneOffset}
import scala.util.Random

object HttpExecutorSpec extends IntegrationSpec {

  private val deleteMappingSettingsIndices: URIO[Elasticsearch, Unit] =
    Elasticsearch.execute(ElasticRequest.deleteIndex(firstMappingSettingsIndex)).ignore *>
      Elasticsearch.execute(ElasticRequest.deleteIndex(secondMappingSettingsIndex)).ignore

  private val deleteSelectorIndices: URIO[Elasticsearch, Unit] =
    Elasticsearch.execute(ElasticRequest.deleteIndex(firstSelectorIndex)).ignore *>
      Elasticsearch.execute(ElasticRequest.deleteIndex(secondSelectorIndex)).ignore

  /**
   * The second index is deleted first, as the first index is replaced by an alias of the second index in one test.
   */
  private val deleteAliasIndices: URIO[Elasticsearch, Unit] =
    Elasticsearch.execute(ElasticRequest.deleteIndex(secondAliasIndex)).ignore *>
      Elasticsearch.execute(ElasticRequest.deleteIndex(firstAliasIndex)).ignore

  private val deleteReindexIndices: URIO[Elasticsearch, Unit] =
    ZIO.foreachDiscard(Chunk(firstReindexSourceIndex, secondReindexSourceIndex, reindexDestIndex))(index =>
      Elasticsearch.execute(ElasticRequest.deleteIndex(index)).ignore
    )

  def spec: Spec[TestEnvironment, Any] = {
    (suite("Executor")(
      suite("aggregation")(
        test("avg aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(doubleField = 20))
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(doubleField = 10))
                      .refreshTrue
                  )
                aggregation = avgAggregation(name = "aggregationDouble", field = TestDocument.doubleField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asAvgAggregation("aggregationDouble")
              } yield assert(aggsRes.head.value)(isSome(equalTo(15.0)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("cardinality aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 10))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 20))
                         .refreshTrue
                     )
                aggregation = cardinalityAggregation(name = "aggregationInt", field = TestDocument.intField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))

                cardinalityAgg <- aggsRes.asCardinalityAggregation("aggregationInt")
              } yield assert(cardinalityAgg.map(_.value))(isSome(equalTo(2L)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("composite aggregation with sub aggregation, paged with the after key") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  compositeAggregation(
                    "aggregation",
                    CompositeSource.terms("name", TestDocument.stringField.keyword),
                    CompositeSource
                      .dateHistogram("month", TestDocument.dateField, CalendarInterval.Month)
                      .format("yyyy-MM")
                      .order(Desc)
                  ).size(2).withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                firstPage <- Elasticsearch
                               .execute(ElasticRequest.aggregate(firstSearchIndex, aggregation))
                               .asCompositeAggregation("aggregation")
                               .someOrFailException
                afterKey   <- ZIO.fromOption(firstPage.afterKey).orElseFail(new NoSuchElementException("after_key"))
                secondPage <- Elasticsearch
                                .execute(ElasticRequest.aggregate(firstSearchIndex, aggregation.after(afterKey)))
                                .asCompositeAggregation("aggregation")
              } yield {
                def bucket(name: String, month: String, max: Double) =
                  CompositeAggregationBucketResult(
                    key = Map("name" -> Str(name), "month" -> Str(month)),
                    docCount = 1,
                    subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(max)))
                  )

                assert(firstPage)(
                  equalTo(
                    CompositeAggregationResult(
                      afterKey = Some(Map("name" -> Str("a"), "month" -> Str("2024-01"))),
                      buckets = Chunk(bucket("a", "2024-03", 40), bucket("a", "2024-01", 10))
                    )
                  )
                ) &&
                assert(secondPage.map(_.buckets))(isSome(equalTo(Chunk(bucket("b", "2024-01", 25)))))
              }
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("composite aggregation streamed over all pages, with a null value in the keys") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  compositeAggregation(
                    "aggregation",
                    CompositeSource.terms("unmapped", "unmappedField").missingBucket.missingOrder(First),
                    CompositeSource.histogram("int", TestDocument.intField, 10)
                  ).size(1)
                buckets <- Elasticsearch
                             .streamAggregation(
                               ElasticRequest.search(firstSearchIndex, range(TestDocument.intField).gte(20)),
                               aggregation
                             )
                             .runCollect
              } yield assert(buckets.map(bucket => (bucket.key("unmapped"), bucket.key("int"), bucket.docCount)))(
                equalTo(Chunk[(Json, Json, Long)]((Json.Null, Num(20.0), 1L), (Json.Null, Num(40.0), 1L)))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("composite aggregation with geotile grid source inside a nested aggregation and at the top level") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val mapping =
              """
                |{
                |  "mappings": {
                |    "properties": {
                |      "geoPointField": { "type": "geo_point" },
                |      "subDocumentList": { "type": "nested" }
                |    }
                |  }
                |}
                |""".stripMargin
            val subDocuments = List(1, 1, 2).map(intField =>
              TestSubDocument(
                stringField = "sub",
                nestedField = TestNestedField("nested", 1L),
                intField = intField,
                intFieldList = Nil
              )
            )

            for {
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex, mapping))
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .upsert[TestDocument](
                         firstSearchIndex,
                         documentId,
                         document.copy(geoPointField = GeoPoint(52.37, 4.89), subDocumentList = subDocuments)
                       )
                       .refreshTrue
                   )
              aggregation =
                compositeAggregation(
                  "tiles",
                  CompositeSource
                    .geotileGrid("tile", TestDocument.geoPointField)
                    .bounds(topLeft = GeoPoint(53, 4), bottomRight = GeoPoint(52, 5))
                    .precision(8)
                ).withAgg(
                  nestedAggregation("nested", TestDocument.subDocumentList).withSubAgg(
                    compositeAggregation("ints", CompositeSource.terms("int", "subDocumentList.intField"))
                  )
                )
              result <- Elasticsearch.execute(ElasticRequest.aggregate(firstSearchIndex, aggregation))
              tiles  <- result.asCompositeAggregation("tiles")
              nested <- result
                          .asNestedAggregation("nested")
                          .someOrFail(new NoSuchElementException("nested"))
              ints <- ZIO.fromEither(nested.subAggregationAs[CompositeAggregationResult]("ints"))
            } yield assert(tiles.map(_.buckets.map(bucket => bucket.key -> bucket.docCount)))(
              isSome(equalTo(Chunk(Map[String, Json]("tile" -> Str("8/131/84")) -> 1L)))
            ) &&
              assert(ints.map(_.buckets.map(bucket => bucket.key -> bucket.docCount)))(
                isSome(
                  equalTo(Chunk(Map[String, Json]("int" -> Num(1)) -> 2L, Map[String, Json]("int" -> Num(2)) -> 1L))
                )
              )
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie),
        test("date histogram aggregation with parent and sibling pipeline aggregations") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  dateHistogramAggregation("aggregation", TestDocument.dateField, CalendarInterval.Month)
                    .withSubAgg(sumAggregation("sum", TestDocument.intField))
                    .withSubAgg(cumulativeSumAggregation("cumulativeSum", "sum"))
                    .withSubAgg(
                      derivativeAggregation("derivative", "sum")
                        .gapPolicy(GapPolicy.InsertZeros)
                        .unit(CalendarInterval.Day)
                    )
                    .withSubAgg(bucketScriptAggregation("doubled", Script("params.sum * 2"), Map("sum" -> "sum")))
                    .withAgg(avgBucketAggregation("avgBucket", "aggregation>sum"))
                    .withAgg(sumBucketAggregation("sumBucket", "aggregation>sum").format("0.00"))
                    .withAgg(minBucketAggregation("minBucket", "aggregation>sum"))
                    .withAgg(maxBucketAggregation("maxBucket", "aggregation>sum"))
                    .withAgg(statsBucketAggregation("statsBucket", "aggregation>sum").format("0.00"))
                result <-
                  Elasticsearch.execute(
                    ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation)
                  )
                dateHistogram <- result.asDateHistogramAggregation("aggregation")
                avgBucket     <- result.asAvgBucketAggregation("avgBucket")
                sumBucket     <- result.asSumBucketAggregation("sumBucket")
                minBucket     <- result.asMinBucketAggregation("minBucket")
                maxBucket     <- result.asMaxBucketAggregation("maxBucket")
                statsBucket   <- result.asStatsBucketAggregation("statsBucket")
              } yield assert(dateHistogram)(
                isSome(
                  equalTo(
                    DateHistogramAggregationResult(
                      buckets = Chunk(
                        DateHistogramAggregationBucketResult(
                          key = 1704067200000L,
                          keyAsString = Some("2024-01-01T00:00:00.000Z"),
                          docCount = 2,
                          subAggregations = Map(
                            "sum"           -> SumAggregationResult(value = 35.0),
                            "cumulativeSum" -> SimpleValueAggregationResult(value = Some(35.0), valueAsString = None),
                            "doubled"       -> SimpleValueAggregationResult(value = Some(70.0), valueAsString = None)
                          )
                        ),
                        DateHistogramAggregationBucketResult(
                          key = 1706745600000L,
                          keyAsString = Some("2024-02-01T00:00:00.000Z"),
                          docCount = 0,
                          subAggregations = Map(
                            "sum"           -> SumAggregationResult(value = 0.0),
                            "cumulativeSum" -> SimpleValueAggregationResult(value = Some(35.0), valueAsString = None),
                            "derivative"    -> DerivativeAggregationResult(
                              value = Some(-35.0),
                              valueAsString = None,
                              normalizedValue = Some(-35.0 / 31)
                            )
                          )
                        ),
                        DateHistogramAggregationBucketResult(
                          key = 1709251200000L,
                          keyAsString = Some("2024-03-01T00:00:00.000Z"),
                          docCount = 1,
                          subAggregations = Map(
                            "sum"           -> SumAggregationResult(value = 40.0),
                            "cumulativeSum" -> SimpleValueAggregationResult(value = Some(75.0), valueAsString = None),
                            "derivative"    -> DerivativeAggregationResult(
                              value = Some(40.0),
                              valueAsString = None,
                              normalizedValue = Some(40.0 / 29)
                            ),
                            "doubled" -> SimpleValueAggregationResult(value = Some(80.0), valueAsString = None)
                          )
                        )
                      )
                    )
                  )
                )
              ) &&
                assert(avgBucket)(
                  isSome(equalTo(SimpleValueAggregationResult(value = Some(37.5), valueAsString = None)))
                ) &&
                assert(sumBucket)(
                  isSome(equalTo(SimpleValueAggregationResult(value = Some(75.0), valueAsString = Some("75.00"))))
                ) &&
                assert(minBucket)(
                  isSome(
                    equalTo(
                      BucketMetricValueAggregationResult(
                        value = Some(35.0),
                        valueAsString = None,
                        keys = Chunk("2024-01-01T00:00:00.000Z")
                      )
                    )
                  )
                ) &&
                assert(maxBucket)(
                  isSome(
                    equalTo(
                      BucketMetricValueAggregationResult(
                        value = Some(40.0),
                        valueAsString = None,
                        keys = Chunk("2024-03-01T00:00:00.000Z")
                      )
                    )
                  )
                ) &&
                assert(statsBucket)(
                  isSome(
                    equalTo(
                      StatsAggregationResult(
                        count = 2,
                        min = Some(35.0),
                        max = Some(40.0),
                        avg = Some(37.5),
                        sum = 75.0,
                        minAsString = Some("35.00"),
                        maxAsString = Some("40.00"),
                        avgAsString = Some("37.50"),
                        sumAsString = Some("75.00")
                      )
                    )
                  )
                )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("date histogram aggregation with fixed interval, offset, time zone, format and bounds") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  dateHistogramAggregation("fixed", TestDocument.dateField, FixedInterval.days(1))
                    .offset(Duration.ofHours(6))
                    .minDocCount(1)
                    .withAgg(
                      dateHistogramAggregation("calendar", TestDocument.dateField, CalendarInterval.Month)
                        .timeZone(ZoneOffset.ofHours(1))
                        .format("yyyy-MM-dd")
                        .hardBounds(DateHistogramBounds().max(LocalDate.of(2024, 2, 15)))
                        .keyed
                    )
                    .withAgg(
                      dateHistogramAggregation("extended", TestDocument.dateField, CalendarInterval.Month)
                        .extendedBounds(
                          DateHistogramBounds().min(LocalDate.of(2023, 12, 1)).max(LocalDate.of(2024, 4, 30))
                        )
                        .orderByKeyDesc
                    )
                result <-
                  Elasticsearch.execute(
                    ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation)
                  )
                fixed    <- result.asDateHistogramAggregation("fixed")
                calendar <- result.asDateHistogramAggregation("calendar")
                extended <- result.asDateHistogramAggregation("extended")
              } yield assert(fixed.map(_.buckets.map(bucket => (bucket.keyAsString, bucket.docCount))))(
                isSome(
                  equalTo(
                    Chunk(
                      (Some("2024-01-04T06:00:00.000Z"), 1L),
                      (Some("2024-01-19T06:00:00.000Z"), 1L),
                      (Some("2024-03-01T06:00:00.000Z"), 1L)
                    )
                  )
                )
              ) &&
                assert(calendar)(
                  isSome(
                    equalTo(
                      DateHistogramAggregationResult(
                        buckets = Chunk(
                          DateHistogramAggregationBucketResult(
                            key = 1704063600000L,
                            keyAsString = Some("2024-01-01"),
                            docCount = 2,
                            subAggregations = Map.empty
                          )
                        )
                      )
                    )
                  )
                ) &&
                assert(extended.map(_.buckets.map(bucket => (bucket.keyAsString, bucket.docCount))))(
                  isSome(
                    equalTo(
                      Chunk(
                        (Some("2024-04-01T00:00:00.000Z"), 0L),
                        (Some("2024-03-01T00:00:00.000Z"), 1L),
                        (Some("2024-02-01T00:00:00.000Z"), 0L),
                        (Some("2024-01-01T00:00:00.000Z"), 2L),
                        (Some("2023-12-01T00:00:00.000Z"), 0L)
                      )
                    )
                  )
                )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("date range aggregation with max sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  dateRangeAggregation(
                    name = "aggregation",
                    field = TestDocument.dateField,
                    range = DateRangeBound().to(LocalDate.of(2024, 2, 1)),
                    ranges = DateRangeBound().from(LocalDate.of(2024, 2, 1)).to(LocalDate.of(2025, 1, 1))
                  ).withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                            .asDateRangeAggregation("aggregation")
              } yield assert(result)(
                isSome(
                  equalTo(
                    DateRangeAggregationResult(
                      buckets = Chunk(
                        DateRangeAggregationBucketResult(
                          key = "*-2024-02-01T00:00:00.000Z",
                          from = None,
                          fromAsString = None,
                          to = Some(1706745600000L),
                          toAsString = Some("2024-02-01T00:00:00.000Z"),
                          docCount = 2,
                          subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(25.0)))
                        ),
                        DateRangeAggregationBucketResult(
                          key = "2024-02-01T00:00:00.000Z-2025-01-01T00:00:00.000Z",
                          from = Some(1706745600000L),
                          fromAsString = Some("2024-02-01T00:00:00.000Z"),
                          to = Some(1735689600000L),
                          toAsString = Some("2025-01-01T00:00:00.000Z"),
                          docCount = 1,
                          subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(40.0)))
                        )
                      )
                    )
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("date range aggregation with date math, keyed buckets, format and time zone") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  dateRangeAggregation(
                    name = "aggregation",
                    field = TestDocument.dateField,
                    range = DateRangeBound().from("2024-01-15||/M").to("2024-01-15||+1M/M").key("january"),
                    ranges = DateRangeBound().from("2024-01-15||+1M/M").key("later")
                  ).format("yyyy-MM-dd")
                    .timeZone(ZoneOffset.ofHours(1))
                    .keyed
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                            .asDateRangeAggregation("aggregation")
              } yield assert(
                result.map(
                  _.buckets.map(bucket =>
                    (bucket.key, bucket.from, bucket.fromAsString, bucket.toAsString, bucket.docCount)
                  )
                )
              )(
                isSome(
                  hasSameElements(
                    Chunk(
                      ("january", Some(1704063600000L), Some("2024-01-01"), Some("2024-02-01"), 2L),
                      ("later", Some(1706742000000L), Some("2024-02-01"), None, 1L)
                    )
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("extended stats aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 100))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 50))
                         .refreshTrue
                     )
                aggregation = extendedStatsAggregation(name = "aggregation", field = TestDocument.intField).sigma(3)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asExtendedStatsAggregation("aggregation")
              } yield assert(aggsRes.head.count)(equalTo(2L)) &&
                assert(aggsRes.head.min)(isSome(equalTo(50.0))) &&
                assert(aggsRes.head.max)(isSome(equalTo(100.0))) &&
                assert(aggsRes.head.avg)(isSome(equalTo(75.0))) &&
                assert(aggsRes.head.sum)(equalTo(150.0)) &&
                assert(aggsRes.head.sumOfSquares)(isSome(equalTo(12500.0))) &&
                assert(aggsRes.head.variance)(isSome(equalTo(625.0))) &&
                assert(aggsRes.head.variancePopulation)(isSome(equalTo(625.0))) &&
                assert(aggsRes.head.varianceSampling)(isSome(equalTo(1250.0))) &&
                assert(aggsRes.head.stdDeviation)(isSome(equalTo(25.0))) &&
                assert(aggsRes.head.stdDeviationPopulation)(isSome(equalTo(25.0))) &&
                assert(aggsRes.head.stdDeviationSampling)(isSome(equalTo(35.35533905932738))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.upper)(isSome(equalTo(150.0))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.lower)(isSome(equalTo(0.0))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.upperPopulation)(isSome(equalTo(150.0))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.lowerPopulation)(isSome(equalTo(0.0))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.upperSampling)(isSome(equalTo(181.06601717798213))) &&
                assert(aggsRes.head.stdDeviationBoundsResult.lowerSampling)(isSome(equalTo(-31.066017177982133)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("filter aggregation with max sub aggregation") {
          val expectedResult =
            FilterAggregationResult(
              docCount = 2,
              subAggregations = Map(
                "subAggregation" -> MaxAggregationResult(value = Some(5.0))
              ),
              meta = Map("color" -> Str("blue"))
            )
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _                    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated  = firstDocument.copy(stringField = "test", intField = 7)
                secondDocumentUpdated =
                  secondDocument.copy(stringField = "filterAggregation", intField = 3)
                thirdDocumentUpdated =
                  thirdDocument.copy(stringField = "filterAggregation", intField = 5)
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](
                         firstSearchIndex,
                         firstDocumentId,
                         firstDocumentUpdated
                       )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           firstSearchIndex,
                           secondDocumentId,
                           secondDocumentUpdated
                         )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           firstSearchIndex,
                           thirdDocumentId,
                           thirdDocumentUpdated
                         )
                         .refreshTrue
                     )
                query       = term(field = TestDocument.stringField, value = secondDocumentUpdated.stringField.toLowerCase)
                aggregation =
                  filterAggregation(name = "aggregation", query = query)
                    .meta("color", "blue")
                    .withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asFilterAggregation("aggregation")
              } yield assert(aggsRes)(isSome(equalTo(expectedResult)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("filters aggregation with named and anonymous filters") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  filtersAggregation(
                    "named",
                    "a" -> term(TestDocument.stringField.keyword, "a"),
                    "b" -> term(TestDocument.stringField.keyword, "b")
                  ).otherBucketKey("rest")
                    .withSubAgg(maxAggregation("max", TestDocument.intField))
                    .withAgg(
                      filtersAggregation(
                        "anonymous",
                        term(TestDocument.stringField.keyword, "a"),
                        range(TestDocument.intField).gte(30)
                      ).otherBucketKey("rest")
                    )
                result <-
                  Elasticsearch.execute(
                    ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation)
                  )
                named     <- result.asFiltersAggregation("named")
                anonymous <- result.asFiltersAggregation("anonymous")
              } yield assert(named)(
                isSome(
                  equalTo(
                    FiltersAggregationResult(
                      buckets = Chunk(
                        FiltersAggregationBucketResult(
                          key = Some("a"),
                          docCount = 2,
                          subAggregations = Map("max" -> MaxAggregationResult(value = Some(40.0)))
                        ),
                        FiltersAggregationBucketResult(
                          key = Some("b"),
                          docCount = 1,
                          subAggregations = Map("max" -> MaxAggregationResult(value = Some(25.0)))
                        ),
                        FiltersAggregationBucketResult(
                          key = Some("rest"),
                          docCount = 0,
                          subAggregations = Map("max" -> MaxAggregationResult(value = None))
                        )
                      )
                    )
                  )
                )
              ) &&
                assert(anonymous.map(_.buckets.map(bucket => (bucket.key, bucket.docCount))))(
                  isSome(equalTo(Chunk((None, 2L), (None, 1L), (None, 1L))))
                )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("histogram aggregation with bounds, offset and keyed buckets") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- indexHistogramDocuments(
                       firstDocumentId  -> firstDocument,
                       secondDocumentId -> secondDocument,
                       thirdDocumentId  -> thirdDocument
                     )
                aggregation =
                  histogramAggregation("histogram", TestDocument.intField, 20)
                    .withSubAgg(maxAggregation("max", TestDocument.intField))
                    .withAgg(
                      histogramAggregation("extended", TestDocument.intField, 20)
                        .offset(5)
                        .extendedBounds(HistogramBounds().min(0).max(60))
                    )
                    .withAgg(
                      histogramAggregation("hard", TestDocument.intField, 20)
                        .hardBounds(HistogramBounds().max(30))
                        .keyed
                    )
                result <-
                  Elasticsearch.execute(
                    ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation)
                  )
                histogram <- result.asHistogramAggregation("histogram")
                extended  <- result.asHistogramAggregation("extended")
                hard      <- result.asHistogramAggregation("hard")
              } yield assert(histogram)(
                isSome(
                  equalTo(
                    HistogramAggregationResult(
                      buckets = Chunk(
                        HistogramAggregationBucketResult(
                          key = 0.0,
                          keyAsString = None,
                          docCount = 1,
                          subAggregations = Map("max" -> MaxAggregationResult(value = Some(10.0)))
                        ),
                        HistogramAggregationBucketResult(
                          key = 20.0,
                          keyAsString = None,
                          docCount = 1,
                          subAggregations = Map("max" -> MaxAggregationResult(value = Some(25.0)))
                        ),
                        HistogramAggregationBucketResult(
                          key = 40.0,
                          keyAsString = None,
                          docCount = 1,
                          subAggregations = Map("max" -> MaxAggregationResult(value = Some(40.0)))
                        )
                      )
                    )
                  )
                )
              ) &&
                assert(extended.map(_.buckets.map(bucket => (bucket.key, bucket.docCount))))(
                  isSome(equalTo(Chunk((-15.0, 0L), (5.0, 1L), (25.0, 2L), (45.0, 0L))))
                ) &&
                assert(hard.map(_.buckets.map(bucket => (bucket.key, bucket.docCount))))(
                  isSome(equalTo(Chunk((0.0, 1L), (20.0, 1L))))
                )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("IP range aggregation with max sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val indexDefinition =
                """
                  |{
                  |  "mappings": {
                  |    "properties": {
                  |      "stringField": {
                  |        "type": "ip"
                  |      }
                  |    }
                  |  }
                  |}
                  |""".stripMargin

              for {
                _ <- Elasticsearch.execute(ElasticRequest.createIndex(ipRangeIndex, indexDefinition))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](
                         ipRangeIndex,
                         firstDocumentId,
                         firstDocument.copy(stringField = "10.0.0.10", intField = 7)
                       )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           ipRangeIndex,
                           secondDocumentId,
                           secondDocument.copy(stringField = "10.0.0.200", intField = 3)
                         )
                         .refreshTrue
                     )
                aggregation =
                  ipRangeAggregation(
                    name = "aggregation",
                    field = TestDocument.stringField,
                    range = IpRangeBound().to("10.0.0.100"),
                    ranges = IpRangeBound().from("10.0.0.100")
                  ).withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = ipRangeIndex, aggregation = aggregation))
                            .asIpRangeAggregation("aggregation")
              } yield assert(result)(
                isSome(
                  equalTo(
                    IpRangeAggregationResult(
                      buckets =
                        Chunk(
                          IpRangeAggregationBucketResult(
                            key = "*-10.0.0.100",
                            from = None,
                            to = Some("10.0.0.100"),
                            docCount = 1,
                            subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(7.0)))
                          ),
                          IpRangeAggregationBucketResult(
                            key = "10.0.0.100-*",
                            from = Some("10.0.0.100"),
                            to = None,
                            docCount = 1,
                            subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(3.0)))
                          )
                        )
                    )
                  )
                )
              )
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(ipRangeIndex)).orDie),
        test("IP range aggregation with CIDR masks") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val indexDefinition =
                """
                  |{
                  |  "mappings": {
                  |    "properties": {
                  |      "stringField": {
                  |        "type": "ip"
                  |      }
                  |    }
                  |  }
                  |}
                  |""".stripMargin

              for {
                _ <- Elasticsearch.execute(ElasticRequest.createIndex(ipRangeIndex, indexDefinition))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](
                         ipRangeIndex,
                         firstDocumentId,
                         firstDocument.copy(stringField = "10.0.0.10")
                       )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           ipRangeIndex,
                           secondDocumentId,
                           secondDocument.copy(stringField = "10.0.0.200")
                         )
                         .refreshTrue
                     )
                aggregation =
                  ipRangeAggregation(
                    name = "aggregation",
                    field = TestDocument.stringField,
                    range = IpRangeBound().mask("10.0.0.0/25").key("low"),
                    ranges = IpRangeBound().mask("10.0.0.128/25").key("high")
                  ).keyed
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = ipRangeIndex, aggregation = aggregation))
                            .asIpRangeAggregation("aggregation")
              } yield assert(result.map(_.buckets.map(bucket => (bucket.key, bucket.docCount))))(
                isSome(hasSameElements(Chunk("low" -> 1L, "high" -> 1L)))
              )
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(ipRangeIndex)).orDie),
        test("max aggregation") {
          val expectedResponse = ("aggregationInt", MaxAggregationResult(value = Some(20.0)))
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 20))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 10))
                         .refreshTrue
                     )
                aggregation = maxAggregation(name = "aggregationInt", field = TestDocument.intField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .aggregations
              } yield assert(aggsRes.head)(equalTo(expectedResponse))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("min aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 200))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 23))
                         .refreshTrue
                     )
                aggregation = minAggregation(name = "aggregationInt", field = TestDocument.intField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asMinAggregation("aggregationInt")
              } yield assert(aggsRes.head.value)(isSome(equalTo(23.0)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("percentile ranks aggregation") {
          val expectedResult = Map("500.0" -> Some(55.55555555555555), "600.0" -> Some(100.0))
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 400))
                     )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 500))
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument.copy(intField = 550))
                         .refreshTrue
                     )
                aggregation =
                  percentileRanksAggregation(name = "aggregation", field = "intField", value = 500.0, values = 600.0)
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asPercentileRanksAggregation("aggregation")
              } yield assert(aggsRes.head.values)(equalTo(expectedResult))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("percentiles aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation =
                  percentilesAggregation(name = "aggregationInt", field = TestDocument.intField).percents(25, 50, 90)
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asPercentilesAggregation("aggregationInt")
              } yield assert(aggsRes.head.values.size)(equalTo(3))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("percentiles, percentile ranks and cardinality aggregations with optional parameters") {
          checkOnce(genTestDocument) { document =>
            val aggregation =
              percentilesAggregation(name = "percentiles", field = TestDocument.intField)
                .percents(50, 100)
                .tdigest(200)
                .keyed(false)
                .withAgg(
                  percentilesAggregation(name = "hdrPercentiles", field = TestDocument.intField)
                    .percents(100)
                    .hdr(3)
                    .script(Script("_value * 2"))
                )
                .withAgg(
                  percentileRanksAggregation(name = "hdrRanks", field = TestDocument.intField, value = 1000)
                    .hdr(3)
                    .keyed(false)
                )
                .withAgg(
                  percentileRanksAggregation(name = "tdigestRanks", field = TestDocument.intField, value = 1000)
                    .tdigest(200)
                    .script(Script("_value * 1000"))
                )
                .withAgg(
                  cardinalityAggregation(name = "cardinality", field = TestDocument.intField)
                    .precisionThreshold(100)
                    .script(Script("_value % 10"))
                )

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .bulk(
                         Chunk(10, 20, 30).map(value =>
                           ElasticRequest.create[TestDocument](firstSearchIndex, document.copy(intField = value))
                         ): _*
                       )
                       .refreshTrue
                   )
              result       <- Elasticsearch.execute(ElasticRequest.aggregate(firstSearchIndex, aggregation))
              tdigest      <- result.asPercentilesAggregation("percentiles")
              hdr          <- result.asPercentilesAggregation("hdrPercentiles")
              hdrRanks     <- result.asPercentileRanksAggregation("hdrRanks")
              tdigestRanks <- result.asPercentileRanksAggregation("tdigestRanks")
              cardinality  <- result.asCardinalityAggregation("cardinality")
            } yield assert(tdigest.map(_.values))(
              isSome(equalTo(Map("50.0" -> Some(20.0), "100.0" -> Some(30.0))))
            ) &&
              assert(hdr.flatMap(_.values.get("100.0").flatten))(isSome(approximatelyEquals(60.0, 0.1))) &&
              assert(hdrRanks.map(_.values))(isSome(equalTo(Map("1000.0" -> Some(100.0))))) &&
              assert(tdigestRanks.map(_.values))(isSome(equalTo(Map("1000.0" -> Some(0.0))))) &&
              assert(cardinality.map(_.value))(isSome(equalTo(1L)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("percentiles aggregation with multi index") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](secondSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation =
                  percentilesAggregation(name = "aggregationInt", field = TestDocument.intField).percents(25, 50, 90)
                aggsRes <- Elasticsearch
                             .execute(
                               ElasticRequest.aggregate(
                                 index = MultiIndex.names(firstSearchIndex, secondSearchIndex),
                                 aggregation = aggregation
                               )
                             )
                             .asPercentilesAggregation("aggregationInt")
              } yield assert(aggsRes.head.values.size)(equalTo(3))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("percentiles aggregation with index pattern") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](secondSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation =
                  percentilesAggregation(name = "aggregationInt", field = TestDocument.intField).percents(25, 50, 90)
                aggsRes <- Elasticsearch
                             .execute(
                               ElasticRequest.aggregate(
                                 index = IndexPatternAll,
                                 aggregation = aggregation
                               )
                             )
                             .asPercentilesAggregation("aggregationInt")
              } yield assert(aggsRes.head.values.size)(equalTo(3))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("percentiles aggregation as sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation =
                  termsAggregation(name = "first", field = TestDocument.stringField.keyword)
                    .withSubAgg(percentilesAggregation(name = "second", field = TestSubDocument.intField))
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .aggregations
              } yield assert(aggsRes)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("range aggregation with max sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 20))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 120))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument.copy(intField = 180))
                         .refreshTrue
                     )
                aggregation =
                  rangeAggregation(
                    name = "aggregation",
                    field = TestDocument.intField,
                    range = RangeBound().to(100),
                    ranges = RangeBound().from(100).to(200)
                  ).withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                            .asRangeAggregation("aggregation")
              } yield assert(result)(
                isSome(
                  equalTo(
                    RangeAggregationResult(
                      buckets = Chunk(
                        RangeAggregationBucketResult(
                          key = "*-100.0",
                          from = None,
                          to = Some(100.0),
                          docCount = 1,
                          subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(20.0)))
                        ),
                        RangeAggregationBucketResult(
                          key = "100.0-200.0",
                          from = Some(100.0),
                          to = Some(200.0),
                          docCount = 2,
                          subAggregations = Map("subAggregation" -> MaxAggregationResult(value = Some(180.0)))
                        )
                      )
                    )
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("range aggregation with keyed buckets") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 20))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 120))
                         .refreshTrue
                     )
                aggregation =
                  rangeAggregation(
                    name = "aggregation",
                    field = TestDocument.intField,
                    range = RangeBound().to(100).key("low"),
                    ranges = RangeBound().from(100).key("high")
                  ).keyed
                result <- Elasticsearch
                            .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                            .asRangeAggregation("aggregation")
              } yield assert(result.map(_.buckets.map(bucket => (bucket.key, bucket.docCount))))(
                isSome(hasSameElements(Chunk("low" -> 1L, "high" -> 1L)))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("sampler aggregation with sum and terms sub aggregations") {
          (
            "sampler_agg",
            SamplerAggregationResult(
              docCount = 4,
              subAggregations = Map(
                "total_sum_field"   -> SumAggregationResult(value = 50.0),
                "string_categories" -> TermsAggregationResult(
                  docErrorCount = 0,
                  sumOtherDocCount = 0,
                  buckets = Chunk(
                    TermsAggregationBucketResult(
                      key = "abc",
                      keyAsString = None,
                      docCount = 1,
                      subAggregations = Map.empty
                    ),
                    TermsAggregationBucketResult(
                      key = "def",
                      keyAsString = None,
                      docCount = 1,
                      subAggregations = Map.empty
                    ),
                    TermsAggregationBucketResult(
                      key = "ghi",
                      keyAsString = None,
                      docCount = 1,
                      subAggregations = Map.empty
                    ),
                    TermsAggregationBucketResult(
                      key = "jkl",
                      keyAsString = None,
                      docCount = 1,
                      subAggregations = Map.empty
                    )
                  )
                )
              )
            )
          )
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (docIdA, docA, docIdB, docB, docIdC, docC) =>
              for {
                _        <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                documentA = docA.copy(stringField = "abc", intField = 10)
                documentB = docB.copy(stringField = "def", intField = 20)
                documentC = docC.copy(stringField = "ghi", intField = 15)
                _        <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdA, documentA))
                _        <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdB, documentB))
                _        <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdC, documentC).refreshTrue
                     )
                aggregation = samplerAggregation(
                                "sampler_agg",
                                sumAggregation("total_sum_field", TestDocument.intField)
                              ).withSubAgg(termsAggregation("string_categories", TestDocument.stringField.keyword))
                                .maxDocumentsPerShard(100)
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .aggregations
                    .map(_.head)

                expectedResult =
                  (
                    "sampler_agg",
                    SamplerAggregationResult(
                      docCount = 3,
                      subAggregations = Map(
                        "total_sum_field"   -> SumAggregationResult(value = 45.0),
                        "string_categories" -> TermsAggregationResult(
                          docErrorCount = 0,
                          sumOtherDocCount = 0,
                          buckets = Chunk(
                            TermsAggregationBucketResult(
                              key = "abc",
                              keyAsString = None,
                              docCount = 1,
                              subAggregations = Map.empty
                            ),
                            TermsAggregationBucketResult(
                              key = "def",
                              keyAsString = None,
                              docCount = 1,
                              subAggregations = Map.empty
                            ),
                            TermsAggregationBucketResult(
                              key = "ghi",
                              keyAsString = None,
                              docCount = 1,
                              subAggregations = Map.empty
                            )
                          )
                        )
                      )
                    )
                  )
              } yield assert(aggsRes)(equalTo(expectedResult))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("stats aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 7))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 6))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument.copy(intField = 10))
                         .refreshTrue
                     )
                aggregation = statsAggregation(name = "aggregation", field = TestDocument.intField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asStatsAggregation("aggregation")
              } yield assert(aggsRes.head.count)(equalTo(3L)) &&
                assert(aggsRes.head.min)(isSome(equalTo(6.0))) &&
                assert(aggsRes.head.max)(isSome(equalTo(10.0))) &&
                assert(aggsRes.head.avg)(isSome(equalTo(7.666666666666667))) &&
                assert(aggsRes.head.sum)(equalTo(23.0))

          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("sum aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 200))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 23))
                         .refreshTrue
                     )
                aggregation = sumAggregation(name = "aggregationInt", field = TestDocument.intField)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asSumAggregation("aggregationInt")
              } yield assert(aggsRes.head.value)(equalTo(223.0))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms aggregation with max sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation =
                  termsAggregation(name = "aggregationString", field = TestDocument.stringField.keyword).withSubAgg(
                    maxAggregation("subAggregation", TestDocument.intField)
                  )
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .aggregations
              } yield assert(aggsRes)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms aggregation with optional parameters") {
          checkOnce(genTestDocument) { document =>
            def terms(name: String) = termsAggregation(name = name, field = TestDocument.stringField.keyword)

            val aggregation = multipleAggregations.aggregations(
              terms("values")
                .include("apple", "banana")
                .exclude("banana")
                .collectMode(CollectMode.BreadthFirst)
                .executionHint(ExecutionHint.Map)
                .shardMinDocCount(1)
                .shardSize(50)
                .showTermDocCountError,
              terms("regex").includeRegex("a.*").excludeRegex(".*o").executionHint(ExecutionHint.GlobalOrdinals),
              terms("firstPartition").includePartition(partition = 0, numPartitions = 2),
              terms("secondPartition").includePartition(partition = 1, numPartitions = 2),
              terms("script").script(Script("_value.toUpperCase()")),
              termsAggregation(name = "numbers", field = TestDocument.intField).include(1, 2).exclude(2),
              termsAggregation(name = "unmapped", field = "unmappedField").missing(7).valueType(ValueType.Long)
            )

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .bulk(
                         Chunk("apple" -> 1, "avocado" -> 2, "banana" -> 3).map { case (string, int) =>
                           ElasticRequest.create[TestDocument](
                             firstSearchIndex,
                             document.copy(stringField = string, intField = int)
                           )
                         }: _*
                       )
                       .refreshTrue
                   )
              result <- Elasticsearch.execute(ElasticRequest.aggregate(firstSearchIndex, aggregation))
              keys    =
                (name: String) => result.asTermsAggregation(name).map(_.fold(Chunk.empty[String])(_.buckets.map(_.key)))
              values          <- result.asTermsAggregation("values")
              regex           <- keys("regex")
              firstPartition  <- keys("firstPartition")
              secondPartition <- keys("secondPartition")
              script          <- keys("script")
              numbers         <- keys("numbers")
              unmapped        <- keys("unmapped")
            } yield assert(values.map(_.buckets))(
              isSome(
                equalTo(
                  Chunk(
                    TermsAggregationBucketResult(
                      key = "apple",
                      keyAsString = None,
                      docCount = 1,
                      subAggregations = Map.empty,
                      docCountErrorUpperBound = Some(0)
                    )
                  )
                )
              )
            ) &&
              assert(regex)(equalTo(Chunk("apple"))) &&
              assert(firstPartition ++ secondPartition)(hasSameElements(Chunk("apple", "avocado", "banana"))) &&
              assert(script)(equalTo(Chunk("APPLE", "AVOCADO", "BANANA"))) &&
              assert(numbers)(equalTo(Chunk("1"))) &&
              assert(unmapped)(equalTo(Chunk("7")))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms aggregations on boolean and date fields") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val date = LocalDate.of(2023, 10, 1)
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](
                         firstSearchIndex,
                         firstDocumentId,
                         firstDocument.copy(booleanField = true, dateField = date)
                       )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           firstSearchIndex,
                           secondDocumentId,
                           secondDocument.copy(booleanField = false, dateField = date)
                         )
                         .refreshTrue
                     )
                aggregation = multipleAggregations.aggregations(
                                termsAggregation(name = "aggregationBoolean", field = "booleanField"),
                                termsAggregation(name = "aggregationDate", field = "dateField")
                              )
                aggsRes <- Elasticsearch
                             .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                booleanAgg <- aggsRes.asTermsAggregation("aggregationBoolean")
                dateAgg    <- aggsRes.asTermsAggregation("aggregationDate")
              } yield assert(booleanAgg.map(_.buckets))(
                isSome(
                  equalTo(
                    Chunk(
                      TermsAggregationBucketResult(
                        key = "0",
                        keyAsString = Some("false"),
                        docCount = 1,
                        subAggregations = Map.empty
                      ),
                      TermsAggregationBucketResult(
                        key = "1",
                        keyAsString = Some("true"),
                        docCount = 1,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              ) && assert(dateAgg.map(_.buckets))(
                isSome(
                  equalTo(
                    Chunk(
                      TermsAggregationBucketResult(
                        key = "1696118400000",
                        keyAsString = Some("2023-10-01T00:00:00.000Z"),
                        docCount = 2,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("missing aggregations") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation = multipleAggregations.aggregations(
                                missingAggregation(
                                  name = "aggregationString",
                                  field = TestDocument.stringField.keyword
                                ),
                                missingAggregation(name = "aggregationString", field = "stringField.keyword")
                              )
                aggsRes <- Elasticsearch
                             .execute(
                               ElasticRequest
                                 .aggregate(index = firstSearchIndex, aggregation = aggregation)
                             )
                             .aggregations
              } yield assert(aggsRes)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("missing aggregation with max sub aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation = missingAggregation(name = "aggregation", field = "nonExistingField")
                                .withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
                aggsRes <- Elasticsearch
                             .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                             .asMissingAggregation("aggregation")
              } yield assert(aggsRes)(
                isSome(
                  equalTo(
                    MissingAggregationResult(
                      docCount = 2,
                      subAggregations = Map(
                        "subAggregation" -> MaxAggregationResult(
                          value = Some(math.max(firstDocument.intField, secondDocument.intField).toDouble)
                        )
                      )
                    )
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested aggregation with reverse nested sub aggregation") {
          checkOnce(genDocumentId, genTestDocument) { (id, document) =>
            val aggregation = nestedAggregation("children", TestDocument.subDocumentList)
              .withSubAgg(reverseNestedAggregation("parents"))
            val parents  = ReverseNestedAggregationResult(1L, Map.empty)
            val expected = NestedAggregationResult(document.subDocumentList.size.toLong, Map("parents" -> parents))
            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, id, document).refreshTrue)
              result <- Elasticsearch
                          .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                          .asNestedAggregation("children")
            } yield assert(result)(isSome(equalTo(expected)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested aggregation with terms and reverse nested sub aggregations") {
          checkOnce(genDocumentId, genTestDocument, genTestSubDocument) { (id, original, child) =>
            val user        = child.copy(stringField = "alice")
            val document    = original.copy(subDocumentList = List(user, user))
            val aggregation = nestedAggregation("children", TestDocument.subDocumentList)
              .withSubAgg(
                termsAggregation("users", "subDocumentList.stringField").withSubAgg(reverseNestedAggregation("parents"))
              )
            val parents = ReverseNestedAggregationResult(1L, Map.empty)
            val users   = TermsAggregationResult(
              docErrorCount = 0,
              sumOtherDocCount = 0,
              buckets = Chunk(
                TermsAggregationBucketResult(
                  key = "alice",
                  keyAsString = None,
                  docCount = 2,
                  subAggregations = Map("parents" -> parents)
                )
              )
            )
            val expected = NestedAggregationResult(2L, Map("users" -> users))
            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, id, document).refreshTrue)
              result <- Elasticsearch
                          .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                          .asNestedAggregation("children")
            } yield assert(result)(isSome(equalTo(expected)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested", "properties": { "stringField": { "type": "keyword" } } } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("multiple terms aggregations") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                aggregation = multipleAggregations.aggregations(
                                termsAggregation(
                                  name = "aggregationString",
                                  field = TestDocument.stringField.keyword
                                ),
                                termsAggregation(name = "aggregationInt", field = "intField.keyword")
                              )
                aggsRes <- Elasticsearch
                             .execute(
                               ElasticRequest
                                 .aggregate(index = firstSearchIndex, aggregation = aggregation)
                             )
                             .aggregations
              } yield assert(aggsRes)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms aggregation with nested max and bucket sort") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 5))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 2))
                         .refreshTrue
                     )
                aggregation =
                  termsAggregation(
                    name = "aggregationString",
                    field = TestDocument.stringField.keyword
                  ).orderBy(AggregationOrder("aggregationInt", Desc))
                    .withSubAgg(maxAggregation(name = "aggregationInt", field = "intField"))
                    .withSubAgg(
                      bucketSortAggregation("aggregationBucket").sort(
                        ElasticSort.sortBy("aggregationInt").order(Desc)
                      )
                    )
                    .size(1)
                aggsRes <- Elasticsearch
                             .execute(
                               ElasticRequest
                                 .aggregate(index = firstSearchIndex, aggregation = aggregation)
                             )
                agg <- aggsRes.asTermsAggregation("aggregationString")
              } yield assert(agg.map(_.buckets.size))(isSome(equalTo(1)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("value count aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](
                        firstSearchIndex,
                        firstDocumentId,
                        firstDocument.copy(stringField = "test")
                      )
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](
                        firstSearchIndex,
                        secondDocumentId,
                        secondDocument.copy(stringField = "test")
                      )
                      .refreshTrue
                  )
                aggregation = valueCountAggregation(name = "aggregation", field = TestDocument.stringField.keyword)
                aggsRes    <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asValueCountAggregation("aggregation")

              } yield assert(aggsRes.head.value)(equalTo(2L))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("weighted avg aggregation") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](
                        firstSearchIndex,
                        firstDocumentId,
                        firstDocument.copy(doubleField = 5, intField = 2)
                      )
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](
                        firstSearchIndex,
                        secondDocumentId,
                        secondDocument.copy(doubleField = 10, intField = 3)
                      )
                      .refreshTrue
                  )
                aggregation = weightedAvgAggregation(
                                name = "weightedAggregation",
                                valueField = TestDocument.doubleField,
                                weightField = TestDocument.intField
                              )
                aggsRes <-
                  Elasticsearch
                    .execute(ElasticRequest.aggregate(index = firstSearchIndex, aggregation = aggregation))
                    .asWeightedAvgAggregation("weightedAggregation")
              } yield assert(aggsRes.head.value)(isSome(equalTo(8.0)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("weighted avg aggregation with format, value type and scripts") {
          checkOnce(genTestDocument) { document =>
            val withFormat =
              weightedAvgAggregation(
                name = "withFormat",
                valueField = TestDocument.doubleField,
                weightField = TestDocument.intField
              ).format("0.00")
            val withScripts =
              weightedAvgAggregation(
                name = "withScripts",
                valueField = TestDocument.doubleField,
                weightField = TestDocument.intField
              ).valueScript(Script("doc['doubleField'].value * 2"))
                .weightScript(Script("doc['intField'].value - 1"))
                .valueType(ValueType.Double)

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .bulk(
                         ElasticRequest
                           .create[TestDocument](firstSearchIndex, document.copy(doubleField = 5, intField = 2)),
                         ElasticRequest
                           .create[TestDocument](firstSearchIndex, document.copy(doubleField = 10, intField = 3))
                       )
                       .refreshTrue
                   )
              result <-
                Elasticsearch.execute(ElasticRequest.aggregate(firstSearchIndex, withFormat.withAgg(withScripts)))
              formatted <- result.asWeightedAvgAggregation("withFormat")
              scripted  <- result.asWeightedAvgAggregation("withScripts")
            } yield assert(formatted.flatMap(_.valueAsString))(isSome(equalTo("8.00"))) &&
              assert(scripted.flatMap(_.value))(isSome(approximatelyEquals(50.0 / 3, 0.0001)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ),
      suite("search with aggregation")(
        test("metric aggregations over a query with no matches") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              aggregation =
                avgAggregation(name = "aggregationAvg", field = TestDocument.doubleField)
                  .withAgg(statsAggregation(name = "aggregationStats", field = TestDocument.doubleField))
                  .withAgg(
                    extendedStatsAggregation(name = "aggregationExtendedStats", field = TestDocument.doubleField)
                  )
              res <- Elasticsearch.execute(
                       ElasticRequest.search(
                         index = firstSearchIndex,
                         query = ids("non-existing-id"),
                         aggregation = aggregation
                       )
                     )
              avg           <- res.asAvgAggregation("aggregationAvg")
              stats         <- res.aggregationAs[StatsAggregationResult]("aggregationStats")
              extendedStats <- res.asExtendedStatsAggregation("aggregationExtendedStats")
            } yield assert(avg.map(_.value))(isSome(isNone)) &&
              assert(stats.map(s => (s.count, s.min, s.max, s.avg)))(isSome(equalTo((0L, None, None, None)))) &&
              assert(extendedStats.map(s => (s.count, s.variance, s.stdDeviationBoundsResult.upper)))(
                isSome(equalTo((0L, None, None)))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match all with multiple terms aggregations") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query       = matchAll
                aggregation = termsAggregation(
                                name = "aggregationString",
                                field = TestDocument.stringField.keyword
                              ).withAgg(termsAggregation("aggregationInt", "intField"))
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .search(
                             index = firstSearchIndex,
                             query = query,
                             aggregation = aggregation
                           )
                           .from(0)
                           .size(1)
                       )
                docs <- res.documentAs[TestDocument]
                aggs <- res.aggregations
              } yield assert(docs.length)(equalTo(1)) && assert(aggs)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match all with terms aggregations and search after") {
          checkOnce(genTestDocument) { firstDocument =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs = (0 to 20).map { i =>
                       ElasticRequest.create[TestDocument](
                         firstSearchIndex,
                         firstDocument.copy(stringField = Random.alphanumeric.take(5).mkString, intField = i)
                       )
                     }
              _          <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query       = matchAll
              aggregation = termsAggregation(
                              name = "aggregationString",
                              field = TestDocument.stringField.keyword
                            ).withAgg(termsAggregation("aggregationInt", "intField"))
              res <- Elasticsearch
                       .execute(
                         ElasticRequest
                           .search(index = firstSearchIndex, query = query, aggregation = aggregation)
                           .size(10)
                           .sort(
                             sortBy(TestDocument.intField).order(Asc)
                           )
                       )
              sa   <- res.lastSortValue
              res2 <- Elasticsearch
                        .execute(
                          ElasticRequest
                            .search(index = firstSearchIndex, query = query, aggregation = aggregation)
                            .searchAfter(sa.get)
                            .size(10)
                            .sort(
                              sortBy(TestDocument.intField).order(Asc)
                            )
                        )
              docs <- res2.documentAs[TestDocument]
              aggs <- res2.aggregations
            } yield assert(docs.length)(equalTo(10)) && assert(aggs)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match all with terms aggregations and descending sort") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val firstDocumentWithFixedIntField  = firstDocument.copy(intField = 25)
              val secondDocumentWithFixedIntField = secondDocument.copy(intField = 32)
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentWithFixedIntField)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentWithFixedIntField)
                         .refreshTrue
                     )
                query       = matchAll
                aggregation =
                  termsAggregation(
                    name = "aggregationString",
                    field = TestDocument.stringField.keyword
                  ).withAgg(termsAggregation("aggregationInt", "intField.keyword"))
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .search(
                             index = firstSearchIndex,
                             query = query,
                             aggregation = aggregation
                           )
                           .sort(sortBy(field = TestDocument.intField).order(Desc))
                       )
                docs <- res.documentAs[TestDocument]
                aggs <- res.aggregations
              } yield assert(docs)(equalTo(Chunk(secondDocumentWithFixedIntField, firstDocumentWithFixedIntField))) &&
                assert(aggs)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("sampler aggregation") {
          val expectedAggResult = SamplerAggregationResult(
            docCount = 2,
            subAggregations = Map(
              "sampled_strings" -> TermsAggregationResult(
                docErrorCount = 0,
                sumOtherDocCount = 0,
                buckets = Chunk(
                  TermsAggregationBucketResult(
                    key = "zio",
                    keyAsString = None,
                    docCount = 1,
                    subAggregations = Map.empty
                  ),
                  TermsAggregationBucketResult(
                    key = "zio-elasticsearch",
                    keyAsString = None,
                    docCount = 1,
                    subAggregations = Map.empty
                  )
                )
              )
            )
          )
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (docIdA, docA, docIdB, docB, docIdC, docC) =>
              val documentA          = docA.copy(stringField = "zio")
              val documentB          = docB.copy(stringField = "elasticsearch")
              val documentC          = docC.copy(stringField = "zio-elasticsearch")
              val expectedSearchDocs = Chunk(documentA, documentC)
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdA, documentA))
                _ <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdB, documentB))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, docIdC, documentC).refreshTrue
                     )
                searchQuery = matches(TestDocument.stringField, "zio")
                aggregation = samplerAggregation(
                                "sampler_agg",
                                termsAggregation("sampled_strings", TestDocument.stringField.keyword)
                              )
                                .maxDocumentsPerShard(2)
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .search(
                             index = firstSearchIndex,
                             query = searchQuery,
                             aggregation = aggregation
                           )
                       )
                docs       <- res.documentAs[TestDocument]
                samplerAgg <- res.aggregation("sampler_agg")
              } yield assert(docs.length)(equalTo(2)) &&
                assert(docs.toSet)(equalTo(expectedSearchDocs.toSet)) &&
                assert(samplerAgg)(isSome(equalTo(expectedAggResult)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms aggregations with nested max and bucketSelector") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument.copy(intField = 5))
                     )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument.copy(intField = 100))
                      .refreshTrue
                  )
                query       = matchAll
                aggregation =
                  termsAggregation(
                    name = "aggregationString",
                    field = TestDocument.stringField.keyword
                  ).withSubAgg(maxAggregation(name = "aggregationInt", field = TestDocument.intField))
                    .withSubAgg(
                      bucketSelectorAggregation(
                        name = "aggregationSelector",
                        script = Script("params.aggregation_int > 10"),
                        bucketsPath = Map("aggregation_int" -> "aggregationInt")
                      )
                    )
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .search(
                             index = firstSearchIndex,
                             query = query,
                             aggregation = aggregation
                           )
                       )
                docs     <- res.documentAs[TestDocument]
                termsAgg <- res.asTermsAggregation("aggregationString")
              } yield assert(docs)(isNonEmpty) && assert(
                termsAgg.map(_.buckets.size)
              )(isSome(equalTo(1)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("counting")(
        test("count with query") {
          checkOnce(genTestDocument) { document =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstCountIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](firstCountIndex, document).refreshTrue
                   )
              res <- Elasticsearch.execute(ElasticRequest.count(firstCountIndex, matchAll))
            } yield assert(res)(equalTo(1L))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstCountIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstCountIndex)).orDie
        ),
        test("count without query") {
          checkOnce(genTestDocument) { document =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondCountIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](secondCountIndex, document).refreshTrue
                   )
              res <- Elasticsearch.execute(ElasticRequest.count(secondCountIndex))
            } yield assert(res)(equalTo(1L))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondCountIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondCountIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("index selectors in count, update by query and delete by query")(
        test("count, update by query and delete by query across multiple indices and index patterns") {
          checkOnce(genTestDocument, genTestDocument) { (firstDocument, secondDocument) =>
            val indices = MultiIndex.names(firstSelectorIndex, secondSelectorIndex)
            val pattern = IndexPattern("selector-index-*")

            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](firstSelectorIndex, firstDocument).refreshTrue
                   )
              _ <-
                Elasticsearch.execute(
                  ElasticRequest.create[TestDocument](secondSelectorIndex, secondDocument).refreshTrue
                )
              countAll     <- Elasticsearch.execute(ElasticRequest.count(indices))
              countPattern <- Elasticsearch.execute(ElasticRequest.count(pattern, matchAll))
              _            <-
                Elasticsearch.execute(
                  ElasticRequest
                    .updateAllByQuery(pattern, Script("ctx._source['intField'] = params['value']").params("value" -> 7))
                    .refreshTrue
                )
              countUpdated <- Elasticsearch.execute(ElasticRequest.count(indices, term(TestDocument.intField, 7)))
              _            <- Elasticsearch.execute(ElasticRequest.deleteByQuery(indices, matchAll).refreshTrue)
              countDeleted <- Elasticsearch.execute(ElasticRequest.count(pattern))
            } yield assert(countAll)(equalTo(2L)) &&
              assert(countPattern)(equalTo(2L)) &&
              assert(countUpdated)(equalTo(2L)) &&
              assert(countDeleted)(equalTo(0L))
          }
        },
        test("pattern that matches no index") {
          val pattern = IndexPattern("selector-index-missing-*")

          for {
            count    <- Elasticsearch.execute(ElasticRequest.count(pattern))
            deletion <- Elasticsearch.execute(ElasticRequest.deleteByQuery(pattern, matchAll))
          } yield assert(count)(equalTo(0L)) && assert(deletion.deleted)(equalTo(0L))
        },
        test("multiple indices with a missing index") {
          val indices = MultiIndex.names(firstSelectorIndex, IndexName("selector-index-missing"))

          checkOnce(genDocumentId, genTestDocument) { (id, document) =>
            val updateScript =
              Script("ctx._source['intField'] = params['value']").params("value" -> (document.intField ^ 1))
            val missingIndex =
              isSubtype[ElasticHttpException](hasField("type", _.`type`, isSome(equalTo("index_not_found_exception"))))

            for {
              _        <- Elasticsearch.execute(ElasticRequest.create(firstSelectorIndex, id, document).refreshTrue)
              deletion <- Elasticsearch.execute(ElasticRequest.deleteByQuery(indices, matchAll).refreshTrue).either
              update   <- Elasticsearch.execute(ElasticRequest.updateAllByQuery(indices, updateScript).refreshTrue).either
              count    <- Elasticsearch.execute(ElasticRequest.count(indices)).either
              existing <- Elasticsearch.execute(
                            ElasticRequest.count(firstSelectorIndex, term(TestDocument.intField, document.intField))
                          )
            } yield assert(deletion)(isLeft(missingIndex)) && assert(update)(isLeft(missingIndex)) &&
              assert(count)(isLeft(missingIndex)) && assert(existing)(equalTo(1L))
          }
        }
      ) @@ around(
        deleteSelectorIndices *>
          Elasticsearch.execute(ElasticRequest.createIndex(firstSelectorIndex)) *>
          Elasticsearch.execute(ElasticRequest.createIndex(secondSelectorIndex)),
        deleteSelectorIndices
      ) @@ sequential @@ shrinks(0),
      suite("primitive types")(
        test("range queries with Short and BigInt values on short and unsigned_long fields") {
          val docs = Chunk(
            NumericDocument(shortField = 1, bigField = BigInt(5)),
            NumericDocument(shortField = 10, bigField = BigInt("18446744073709551615"))
          )

          for {
            _ <- ZIO.foreachDiscard(docs.zipWithIndex) { case (doc, i) =>
                   Elasticsearch.execute(ElasticRequest.upsert(primitivesIndex, DocumentId(s"doc-$i"), doc).refreshTrue)
                 }
            shortCount <-
              Elasticsearch.execute(
                ElasticRequest.count(primitivesIndex, range(NumericDocument.shortField).gte(5.toShort))
              )
            bigCount <- Elasticsearch.execute(
                          ElasticRequest.count(
                            primitivesIndex,
                            range(NumericDocument.bigField).gt(BigInt("9223372036854775807"))
                          )
                        )
          } yield assert(shortCount)(equalTo(1L)) && assert(bigCount)(equalTo(1L))
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              primitivesIndex,
              """{ "mappings": { "properties": { "shortField": { "type": "short" }, "bigField": { "type": "unsigned_long" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(primitivesIndex)).orDie
        )
      ),
      suite("creating document")(
        test("create document with refresh wait_for") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.create[TestDocument](index, documentId, document).refreshWaitFor)
              res <- Elasticsearch
                       .execute(ElasticRequest.search(index, ids(DocumentId.unwrap(documentId))))
                       .documentAs[TestDocument]
            } yield assert(res)(equalTo(Chunk(document)))
          }
        },
        test("create document") {
          checkOnce(genTestDocument) { document =>
            for {
              docId <- Elasticsearch.execute(ElasticRequest.create[TestDocument](index, document))
              res   <- Elasticsearch.execute(ElasticRequest.getById(index, docId)).documentAs[TestDocument]
            } yield assert(res)(isSome(equalTo(document)))
          }
        },
        test("create document with ID") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            assertZIO(Elasticsearch.execute(ElasticRequest.create[TestDocument](index, documentId, document)))(
              equalTo(CreationOutcome.Created)
            )
          }
        },
        test("return AlreadyExists for existing document") {
          checkOnce(genDocumentId, genTestDocument, genTestDocument) { (documentId, firstDocument, secondDocument) =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, firstDocument))
              res <- Elasticsearch.execute(ElasticRequest.create[TestDocument](index, documentId, secondDocument))
            } yield assert(res)(equalTo(CreationOutcome.AlreadyExists))
          }
        }
      ),
      suite("creating index")(
        test("create index and return AlreadyExists for existing") {
          for {
            res1 <- Elasticsearch.execute(ElasticRequest.createIndex(createIndexTestName))
            res2 <- Elasticsearch.execute(ElasticRequest.createIndex(createIndexTestName))
          } yield assert(res1)(equalTo(CreationOutcome.Created)) &&
            assert(res2)(equalTo(CreationOutcome.AlreadyExists))
        },
        test("fail to create index with invalid mapping") {
          assertZIO(
            Elasticsearch
              .execute(
                ElasticRequest.createIndex(
                  createIndexTestName,
                  """{ "mappings": { "properties": { "id": { "type": "not_a_type" } } } }"""
                )
              )
              .exit
          )(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Int]("status", _.status, equalTo(400)) &&
                  hasField[ElasticHttpException, Option[String]](
                    "type",
                    _.`type`,
                    isSome(equalTo("mapper_parsing_exception"))
                  ) &&
                  assertException("mapper_parsing_exception")
              )
            )
          )
        }
      ) @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(createIndexTestName)).orDie),
      suite("index mappings and settings")(
        test("create index with typed settings and mapping") {
          val settings = IndexSettings.empty.numberOfShards(1).numberOfReplicas(0)
          val mapping  =
            ElasticMapping
              .mapping(
                keywordProperty(TestDocument.stringField).ignoreAbove(256),
                nestedProperty(TestDocument.subDocumentList, longProperty(TestSubDocument.intField))
              )
              .dynamic(DynamicMapping.Strict)

          for {
            created      <- Elasticsearch.execute(ElasticRequest.createIndex(firstMappingSettingsIndex, settings, mapping))
            mappings     <- Elasticsearch.execute(ElasticRequest.getMapping(firstMappingSettingsIndex))
            allSettings  <- Elasticsearch.execute(ElasticRequest.getSettings(firstMappingSettingsIndex))
            indexMapping  = mappings.mapping(firstMappingSettingsIndex)
            indexSettings = allSettings.settings(firstMappingSettingsIndex)
          } yield assert(created)(equalTo(CreationOutcome.Created)) &&
            assert(jsonAt(indexMapping, "dynamic"))(isSome(equalTo(Str("strict")))) &&
            assert(jsonAt(indexMapping, "properties", "stringField", "type"))(isSome(equalTo(Str("keyword")))) &&
            assert(jsonAt(indexMapping, "properties", "stringField", "ignore_above"))(isSome(equalTo(Num(256)))) &&
            assert(jsonAt(indexMapping, "properties", "subDocumentList", "type"))(isSome(equalTo(Str("nested")))) &&
            assert(jsonAt(indexMapping, "properties", "subDocumentList", "properties", "intField", "type"))(
              isSome(equalTo(Str("long")))
            ) &&
            assert(jsonAt(indexSettings, "index", "number_of_shards"))(isSome(equalTo(Str("1")))) &&
            assert(jsonAt(indexSettings, "index", "number_of_replicas"))(isSome(equalTo(Str("0"))))
        },
        test("create index with a mapping derived from schema that matches the indexed documents") {
          checkOnce(genTestDocument) { document =>
            for {
              mapping <- ZIO.fromEither(
                           Mapping.fromSchema[TestDocument](
                             keywordProperty(TestDocument.stringField),
                             nestedProperty(TestDocument.subDocumentList, longProperty(TestSubDocument.intField))
                           )
                         )
              _ <- Elasticsearch.execute(
                     ElasticRequest.createIndex(firstMappingSettingsIndex, mapping.dynamic(DynamicMapping.Strict))
                   )
              before <- Elasticsearch.execute(ElasticRequest.getMapping(firstMappingSettingsIndex))
              _      <- Elasticsearch.execute(ElasticRequest.create(firstMappingSettingsIndex, document).refreshTrue)
              after  <- Elasticsearch.execute(ElasticRequest.getMapping(firstMappingSettingsIndex))
              found  <- Elasticsearch
                         .execute(
                           ElasticRequest.search(
                             firstMappingSettingsIndex,
                             ElasticQuery.term(TestDocument.stringField, document.stringField)
                           )
                         )
                         .documentAs[TestDocument]
              indexMapping = before.mapping(firstMappingSettingsIndex)
              propertyType = (path: List[String]) => jsonAt(indexMapping, "properties" :: path ::: List("type"): _*)
              subDocument  = List("subDocumentList", "properties")
              nestedField  = subDocument ::: List("nestedField", "properties")
            } yield assert(found)(equalTo(Chunk(document))) &&
              assert(after.mapping(firstMappingSettingsIndex))(equalTo(indexMapping)) &&
              assert(propertyType(List("stringField")))(isSome(equalTo(Str("keyword")))) &&
              assert(propertyType(List("dateField")))(isSome(equalTo(Str("date")))) &&
              assert(propertyType(List("geoPointField")))(isSome(equalTo(Str("geo_point")))) &&
              assert(propertyType(List("vectorField")))(isSome(equalTo(Str("integer")))) &&
              assert(propertyType(List("subDocumentList")))(isSome(equalTo(Str("nested")))) &&
              assert(propertyType(subDocument :+ "intField"))(isSome(equalTo(Str("long")))) &&
              assert(propertyType(subDocument :+ "stringField"))(isSome(equalTo(Str("text")))) &&
              assert(propertyType(nestedField ::: List("stringField", "fields", "keyword")))(
                isSome(equalTo(Str("keyword")))
              ) &&
              assert(propertyType(nestedField :+ "longField"))(isSome(equalTo(Str("long"))))
          }
        },
        test("put mapping adds properties and fails on a conflicting change") {
          for {
            _ <- Elasticsearch.execute(
                   ElasticRequest.createIndex(
                     firstMappingSettingsIndex,
                     ElasticMapping.mapping(keywordProperty(TestDocument.stringField))
                   )
                 )
            _ <- Elasticsearch.execute(
                   ElasticRequest.putMapping(
                     firstMappingSettingsIndex,
                     ElasticMapping.mapping(
                       dateProperty("addedLater").format("yyyy-MM-dd"),
                       textProperty("title").fields(keywordProperty("raw"))
                     )
                   )
                 )
            _ <- Elasticsearch.execute(
                   ElasticRequest.putMapping(
                     firstMappingSettingsIndex,
                     """{"properties":{"addedAsJson":{"type":"boolean"}}}"""
                   )
                 )
            mappings <- Elasticsearch.execute(ElasticRequest.getMapping(firstMappingSettingsIndex))
            conflict <- Elasticsearch
                          .execute(
                            ElasticRequest.putMapping(
                              firstMappingSettingsIndex,
                              ElasticMapping.mapping(longProperty(TestDocument.stringField))
                            )
                          )
                          .exit
            indexMapping = mappings.mapping(firstMappingSettingsIndex)
          } yield assert(jsonAt(indexMapping, "properties", "stringField", "type"))(isSome(equalTo(Str("keyword")))) &&
            assert(jsonAt(indexMapping, "properties", "addedLater", "type"))(isSome(equalTo(Str("date")))) &&
            assert(jsonAt(indexMapping, "properties", "addedLater", "format"))(isSome(equalTo(Str("yyyy-MM-dd")))) &&
            assert(jsonAt(indexMapping, "properties", "title", "fields", "raw", "type"))(
              isSome(equalTo(Str("keyword")))
            ) &&
            assert(jsonAt(indexMapping, "properties", "addedAsJson", "type"))(isSome(equalTo(Str("boolean")))) &&
            assert(conflict)(
              fails(
                isSubtype[ElasticHttpException](
                  hasField[ElasticHttpException, Int]("status", _.status, equalTo(400)) &&
                    hasField[ElasticHttpException, Option[String]](
                      "type",
                      _.`type`,
                      isSome(equalTo("illegal_argument_exception"))
                    )
                )
              )
            )
        },
        test("update settings") {
          for {
            _ <- Elasticsearch.execute(ElasticRequest.createIndex(firstMappingSettingsIndex))
            _ <- Elasticsearch.execute(
                   ElasticRequest.updateSettings(
                     firstMappingSettingsIndex,
                     IndexSettings.empty.numberOfReplicas(0).refreshInterval(Duration.ofSeconds(30))
                   )
                 )
            _ <- Elasticsearch.execute(
                   ElasticRequest.updateSettings(
                     firstMappingSettingsIndex,
                     """{"index":{"max_result_window":20000}}"""
                   )
                 )
            allSettings  <- Elasticsearch.execute(ElasticRequest.getSettings(firstMappingSettingsIndex))
            indexSettings = allSettings.settings(firstMappingSettingsIndex)
          } yield assert(jsonAt(indexSettings, "index", "number_of_replicas"))(isSome(equalTo(Str("0")))) &&
            assert(jsonAt(indexSettings, "index", "refresh_interval"))(isSome(equalTo(Str("30s")))) &&
            assert(jsonAt(indexSettings, "index", "max_result_window"))(isSome(equalTo(Str("20000"))))
        },
        test("close an index, update a static setting and open it again") {
          for {
            _            <- Elasticsearch.execute(ElasticRequest.createIndex(firstMappingSettingsIndex))
            _            <- Elasticsearch.execute(ElasticRequest.closeIndex(firstMappingSettingsIndex))
            searchClosed <- Elasticsearch.execute(ElasticRequest.search(firstMappingSettingsIndex, matchAll)).exit
            _            <- Elasticsearch.execute(
                   ElasticRequest.updateSettings(
                     firstMappingSettingsIndex,
                     IndexSettings.empty.setting("index.codec", "best_compression")
                   )
                 )
            _            <- Elasticsearch.execute(ElasticRequest.openIndex(firstMappingSettingsIndex))
            searchOpened <- Elasticsearch.execute(ElasticRequest.search(firstMappingSettingsIndex, matchAll)).exit
            allSettings  <- Elasticsearch.execute(ElasticRequest.getSettings(firstMappingSettingsIndex))
            indexSettings = allSettings.settings(firstMappingSettingsIndex)
          } yield assert(searchClosed)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_closed_exception"))
                )
              )
            )
          ) &&
            assert(searchOpened)(succeeds(anything)) &&
            assert(jsonAt(indexSettings, "index", "codec"))(isSome(equalTo(Str("best_compression"))))
        },
        test("get mappings and settings of several indices") {
          val mapping = ElasticMapping.mapping(keywordProperty(TestDocument.stringField))

          for {
            _        <- Elasticsearch.execute(ElasticRequest.createIndex(firstMappingSettingsIndex, mapping))
            _        <- Elasticsearch.execute(ElasticRequest.createIndex(secondMappingSettingsIndex, mapping))
            settings <- Elasticsearch.execute(
                          ElasticRequest.getSettings(
                            MultiIndex.names(firstMappingSettingsIndex, secondMappingSettingsIndex)
                          )
                        )
            mappings <- Elasticsearch.execute(ElasticRequest.getMapping(IndexPattern("mapping-settings-index-*")))
          } yield assert(settings.allSettings.keySet)(
            equalTo(Set("mapping-settings-index-1", "mapping-settings-index-2"))
          ) &&
            assert(mappings.allMappings.keySet)(equalTo(Set("mapping-settings-index-1", "mapping-settings-index-2"))) &&
            assert(jsonAt(mappings.mapping(secondMappingSettingsIndex), "properties", "stringField", "type"))(
              isSome(equalTo(Str("keyword")))
            )
        },
        test("fail with index_not_found_exception for a missing index") {
          val missing = IndexName("mapping-settings-missing-index")

          val indexNotFound =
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

          for {
            getMapping <- Elasticsearch.execute(ElasticRequest.getMapping(missing)).exit
            putMapping <-
              Elasticsearch
                .execute(ElasticRequest.putMapping(missing, ElasticMapping.mapping(keywordProperty("name"))))
                .exit
            getSettings    <- Elasticsearch.execute(ElasticRequest.getSettings(missing)).exit
            updateSettings <-
              Elasticsearch
                .execute(ElasticRequest.updateSettings(missing, IndexSettings.empty.numberOfReplicas(0)))
                .exit
            openIndex  <- Elasticsearch.execute(ElasticRequest.openIndex(missing)).exit
            closeIndex <- Elasticsearch.execute(ElasticRequest.closeIndex(missing)).exit
          } yield assert(getMapping)(indexNotFound) &&
            assert(putMapping)(indexNotFound) &&
            assert(getSettings)(indexNotFound) &&
            assert(updateSettings)(indexNotFound) &&
            assert(openIndex)(indexNotFound) &&
            assert(closeIndex)(indexNotFound)
        }
      ) @@ after(deleteMappingSettingsIndices),
      suite("upserting document")(
        test("upsert create and update") {
          checkOnce(genDocumentId, genTestDocument, genTestDocument) { (documentId, firstDocument, secondDocument) =>
            for {
              _    <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, firstDocument))
              doc1 <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
              _    <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, secondDocument))
              doc2 <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(doc1)(isSome(equalTo(firstDocument))) &&
              assert(doc2)(isSome(equalTo(secondDocument)))
          }
        }
      ),
      suite("deleting by ID")(
        test("delete existing and return NotFound for missing") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId) { (documentId, document, missingId) =>
            for {
              _    <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res1 <- Elasticsearch.execute(ElasticRequest.deleteById(index, documentId))
              res2 <- Elasticsearch.execute(ElasticRequest.deleteById(index, missingId))
            } yield assert(res1)(equalTo(DeletionOutcome.Deleted)) &&
              assert(res2)(equalTo(DeletionOutcome.NotFound))
          }
        }
      ),
      suite("deleting index")(
        test("delete existing and return NotFound for missing") {
          checkOnce(genIndexName, genIndexName) { (name, missingName) =>
            for {
              _    <- Elasticsearch.execute(ElasticRequest.createIndex(name))
              res1 <- Elasticsearch.execute(ElasticRequest.deleteIndex(name))
              res2 <- Elasticsearch.execute(ElasticRequest.deleteIndex(missingName))
            } yield assert(res1)(equalTo(DeletionOutcome.Deleted)) &&
              assert(res2)(equalTo(DeletionOutcome.NotFound))
          }
        }
      ),
      suite("aliases")(
        test("add aliases with options and retrieve, check and delete them") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstId, firstDocument, secondId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstAliasIndex, firstId, firstDocument.copy(intField = 1))
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstAliasIndex, secondId, secondDocument.copy(intField = 2))
                         .refreshTrue
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest.updateAliases(
                         AliasAction
                           .add(index = firstAliasIndex, alias = testAlias)
                           .filter(term(TestDocument.intField, 1)),
                         AliasAction
                           .add(index = secondAliasIndex, alias = testAlias)
                           .routing(Routing("routing"))
                           .isWriteIndex(true)
                       )
                     )
                aliases       <- Elasticsearch.execute(ElasticRequest.getAlias(testAlias))
                indexAliases  <- Elasticsearch.execute(ElasticRequest.getAliases(IndexPattern("alias-index-*")))
                exists        <- Elasticsearch.execute(ElasticRequest.aliasExists(testAlias))
                existsOnIndex <-
                  Elasticsearch.execute(ElasticRequest.aliasExists(index = secondAliasIndex, alias = testAlias))
                found   <- Elasticsearch.execute(ElasticRequest.search(testAlias, matchAll)).flatMap(_.items)
                deleted <-
                  Elasticsearch.execute(ElasticRequest.deleteAlias(index = secondAliasIndex, alias = testAlias))
                existsOnIndexAfterDelete <-
                  Elasticsearch.execute(ElasticRequest.aliasExists(index = secondAliasIndex, alias = testAlias))
                aliasesAfterDelete <- Elasticsearch.execute(ElasticRequest.getAlias(testAlias))
              } yield assert(aliases.map(alias => (alias.index, alias.alias)))(
                equalTo(Chunk(("alias-index-1", "alias-test"), ("alias-index-2", "alias-test")))
              ) &&
                assert(aliases.headOption.flatMap(_.filter))(isSome) &&
                assert(aliases.lift(1))(
                  isSome(
                    equalTo(
                      IndexAlias(
                        index = "alias-index-2",
                        alias = "alias-test",
                        indexRouting = Some(Routing("routing")),
                        searchRouting = Some(Routing("routing")),
                        isWriteIndex = Some(true)
                      )
                    )
                  )
                ) &&
                assert(indexAliases)(equalTo(aliases)) &&
                assert(exists)(isTrue) &&
                assert(existsOnIndex)(isTrue) &&
                assert(found.map(_.id))(equalTo(Chunk(firstId))) &&
                assert(deleted)(equalTo(DeletionOutcome.Deleted)) &&
                assert(existsOnIndexAfterDelete)(isFalse) &&
                assert(aliasesAfterDelete.map(_.index))(equalTo(Chunk("alias-index-1")))
          }
        },
        test("report missing aliases") {
          for {
            exists         <- Elasticsearch.execute(ElasticRequest.aliasExists(testAlias))
            aliases        <- Elasticsearch.execute(ElasticRequest.getAlias(testAlias))
            aliasesOnIndex <- Elasticsearch.execute(ElasticRequest.getAlias(index = firstAliasIndex, alias = testAlias))
            indexAliases   <- Elasticsearch.execute(ElasticRequest.getAliases(firstAliasIndex))
            deleted        <- Elasticsearch.execute(ElasticRequest.deleteAlias(index = firstAliasIndex, alias = testAlias))
          } yield assert(exists)(isFalse) &&
            assert(aliases)(isEmpty) &&
            assert(aliasesOnIndex)(isEmpty) &&
            assert(indexAliases)(isEmpty) &&
            assert(deleted)(equalTo(DeletionOutcome.NotFound))
        },
        test("swap an index for an alias atomically") {
          for {
            _ <- Elasticsearch.execute(
                   ElasticRequest.updateAliases(
                     AliasAction.add(index = secondAliasIndex, alias = firstAliasIndex),
                     AliasAction.removeIndex(firstAliasIndex)
                   )
                 )
            aliases <- Elasticsearch.execute(ElasticRequest.getAlias(firstAliasIndex))
          } yield assert(aliases)(equalTo(Chunk(IndexAlias(index = "alias-index-2", alias = "alias-index-1"))))
        },
        test("add an alias to several indices and remove it from them") {
          val indices = MultiIndex.names(firstAliasIndex, secondAliasIndex)

          for {
            _ <-
              Elasticsearch.execute(ElasticRequest.updateAliases(AliasAction.add(index = indices, alias = testAlias)))
            added <- Elasticsearch.execute(ElasticRequest.getAlias(testAlias))
            _     <- Elasticsearch.execute(
                   ElasticRequest.updateAliases(AliasAction.remove(index = indices, alias = testAlias))
                 )
            removed <- Elasticsearch.execute(ElasticRequest.aliasExists(testAlias))
          } yield assert(added.map(_.index))(equalTo(Chunk("alias-index-1", "alias-index-2"))) &&
            assert(removed)(isFalse)
        },
        test("fail to update aliases when an action fails") {
          for {
            missingIndex <- Elasticsearch
                              .execute(
                                ElasticRequest.updateAliases(
                                  AliasAction.add(index = IndexName("missing-alias-index"), alias = testAlias)
                                )
                              )
                              .exit
            missingAlias <- Elasticsearch
                              .execute(
                                ElasticRequest.updateAliases(
                                  AliasAction.remove(index = firstAliasIndex, alias = IndexName("missing-alias"))
                                )
                              )
                              .exit
          } yield assert(missingIndex)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("index_not_found_exception"))
                )
              )
            )
          ) && assert(missingAlias)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                  hasField[ElasticHttpException, Option[String]](
                    "type",
                    _.`type`,
                    isSome(equalTo("aliases_not_found_exception"))
                  )
              )
            )
          )
        },
        test("fail to update aliases when one of several actions fails") {
          // older versions ignore the removal of a missing alias if another action of the request succeeds
          for {
            result <- Elasticsearch
                        .execute(
                          ElasticRequest.updateAliases(
                            AliasAction.add(index = firstAliasIndex, alias = testAlias),
                            AliasAction.remove(index = firstAliasIndex, alias = IndexName("missing-alias"))
                          )
                        )
                        .exit
          } yield assert(result)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                  hasField[ElasticHttpException, Option[String]](
                    "type",
                    _.`type`,
                    isSome(equalTo("aliases_not_found_exception"))
                  )
              )
            )
          )
        } @@ requiresElasticsearch(major = 8, minor = 14),
        test("fail to update aliases without applying any action when an alias that must exist is missing") {
          // Elasticsearch 7.x reports the missing alias as a `resource_not_found_exception`
          for {
            result <-
              Elasticsearch
                .execute(
                  ElasticRequest.updateAliases(
                    AliasAction.add(index = firstAliasIndex, alias = testAlias),
                    AliasAction.remove(index = secondAliasIndex, alias = IndexName("missing-alias")).mustExist(true)
                  )
                )
                .exit
            added <- Elasticsearch.execute(ElasticRequest.aliasExists(testAlias))
          } yield assert(result)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                  hasField[ElasticHttpException, Option[String]](
                    "type",
                    _.`type`,
                    isSome(isOneOf(Chunk("aliases_not_found_exception", "resource_not_found_exception")))
                  )
              )
            )
          ) && assert(added)(isFalse)
        }
      ) @@ around(
        deleteAliasIndices *>
          Elasticsearch.execute(ElasticRequest.createIndex(firstAliasIndex)) *>
          Elasticsearch.execute(ElasticRequest.createIndex(secondAliasIndex)),
        deleteAliasIndices
      ),
      suite("finding document")(
        test("exists and not exists") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId) { (documentId, document, missingId) =>
            for {
              _    <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res1 <- Elasticsearch.execute(ElasticRequest.exists(index, documentId))
              res2 <- Elasticsearch.execute(ElasticRequest.exists(index, missingId))
            } yield assert(res1)(isTrue) &&
              assert(res2)(isFalse)
          }
        }
      ),
      suite("retrieving by ID")(
        test("return document") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(res)(isSome(equalTo(document)))
          }
        },
        test("return document metadata") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](index, documentId, document).routing(Routing("routing"))
                   )
              item <-
                Elasticsearch
                  .execute(ElasticRequest.getById(index, documentId).routing(Routing("routing")))
                  .flatMap(_.item)
            } yield assert(item.map(_.index))(isSome(equalTo(IndexName.unwrap(index)))) &&
              assert(item.map(_.id))(isSome(equalTo(documentId))) &&
              assert(item.flatMap(_.version))(isSome(isGreaterThanEqualTo(1L))) &&
              assert(item.flatMap(_.seqNo))(isSome(isGreaterThanEqualTo(0L))) &&
              assert(item.flatMap(_.primaryTerm))(isSome(isGreaterThanEqualTo(1L))) &&
              assert(item.flatMap(_.routing))(isSome(equalTo(Routing("routing"))))
          }
        },
        test("return None for missing document") {
          checkOnce(genDocumentId) { documentId =>
            assertZIO(Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument])(isNone)
          }
        },
        test("fail on decoding error") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val result = for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestSubDocument]
            } yield res

            assertZIO(result.exit)(
              fails(isSubtype[Exception](assertException("Could not parse the document: .nestedField(missing)")))
            )
          }
        },
        test("fail with index_not_found_exception for a missing index") {
          val isMissingIndex =
            fails(
              isSubtype[ElasticHttpException](hasField("type", _.`type`, isSome(equalTo("index_not_found_exception"))))
            )

          checkOnce(genDocumentId) { documentId =>
            assertZIO(Elasticsearch.execute(ElasticRequest.getById(refreshFailIndex, documentId)).exit)(
              isMissingIndex
            ) &&
            assertZIO(Elasticsearch.execute(ElasticRequest.deleteById(refreshFailIndex, documentId)).exit)(
              isMissingIndex
            )
          }
        },
        test("return the metadata and fail on decoding when the found document has no _source") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val result = for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              res      <- Elasticsearch.execute(ElasticRequest.getById(firstSearchIndex, documentId))
              item     <- res.item
              found    <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll)).flatMap(_.items)
              document <- res.documentAs[TestDocument].exit
            } yield assert(item.map(_.id))(isSome(equalTo(documentId))) &&
              assert(found.map(_.id))(equalTo(Chunk(documentId))) &&
              assert(document)(
                fails(
                  isSubtype[DecodingException](
                    assertException(
                      s"Document [$firstSearchIndex/$documentId] was found, but its _source is not available"
                    )
                  )
                )
              )

            result
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(firstSearchIndex, """{ "mappings": { "_source": { "enabled": false } } }""")
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ),
      suite("multi get")(
        test("return found documents and report missing ones from a single index") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, missingDocumentId) =>
              for {
                _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, firstDocumentId, firstDocument))
                _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, secondDocumentId, secondDocument))
                res <- Elasticsearch.execute(
                         ElasticRequest.multiGet(index, firstDocumentId, missingDocumentId, secondDocumentId)
                       )
                docs    <- res.documentAs[TestDocument]
                missing <- res.missing
                items   <- res.items
              } yield assert(docs)(equalTo(Chunk(Some(firstDocument), None, Some(secondDocument)))) &&
                assert(missing)(equalTo(Chunk(MultiGetItem.NotFound(IndexName.unwrap(index), missingDocumentId)))) &&
                assert(items.map(_.id))(equalTo(Chunk(firstDocumentId, missingDocumentId, secondDocumentId)))
          }
        },
        test("return documents across indices") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, firstDocumentId, firstDocument))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                     )
                docs <-
                  Elasticsearch
                    .execute(ElasticRequest.multiGet((index, firstDocumentId), (firstSearchIndex, secondDocumentId)))
                    .documentAs[TestDocument]
              } yield assert(docs)(equalTo(Chunk(Some(firstDocument), Some(secondDocument))))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("report failures for missing indices and fail on documentAs") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _        <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res      <- Elasticsearch.execute(ElasticRequest.multiGet((index, documentId), (refreshFailIndex, documentId)))
              failures <- res.failures
              docs     <- res.documentAs[TestDocument].exit
            } yield assert(failures.map(f => (f.index, f.id, f.error.`type`)))(
              equalTo(Chunk((IndexName.unwrap(refreshFailIndex), documentId, "index_not_found_exception")))
            ) && assert(docs)(
              fails(
                isSubtype[ElasticException](
                  assertException(s"[${IndexName.unwrap(refreshFailIndex)}/$documentId] index_not_found_exception")
                )
              )
            )
          }
        },
        test("report found documents without _source and fail on decoding") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              res   <- Elasticsearch.execute(ElasticRequest.multiGet(firstSearchIndex, documentId))
              items <- res.items
              docs  <- res.documentAs[TestDocument].exit
            } yield assert(items)(
              equalTo(Chunk(MultiGetItem.Found(IndexName.unwrap(firstSearchIndex), documentId, None)))
            ) && assert(docs)(
              fails(isSubtype[DecodingException](assertException("its _source is not available")))
            )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(firstSearchIndex, """{ "mappings": { "_source": { "enabled": false } } }""")
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("apply source filtering, realtime and refresh parameters") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .upsert[TestDocument](firstSearchIndex, documentId, document)
                       .routing(Routing("routing"))
                   )
              notRealtime <- Elasticsearch.execute(
                               ElasticRequest
                                 .multiGet(firstSearchIndex, documentId)
                                 .routing(Routing("routing"))
                                 .realtime(false)
                             )
              missing <- notRealtime.missing
              res     <- Elasticsearch.execute(
                       ElasticRequest
                         .multiGet(firstSearchIndex, documentId)
                         .includes(TestDocument.stringField, TestDocument.intField)
                         .excludes(TestDocument.intField)
                         .routing(Routing("routing"))
                         .realtime(false)
                         .refreshTrue
                     )
              items <- res.items
            } yield assert(missing.map(_.id))(equalTo(Chunk(documentId))) &&
              assert(items.collect { case MultiGetItem.Found(_, _, Some(item)) => item.raw })(
                equalTo(Chunk(Obj("stringField" -> Str(document.stringField))))
              )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest
              .createIndex(firstSearchIndex, """{ "settings": { "index": { "refresh_interval": "-1" } } }""")
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fail on decoding error") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val result = for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              res <- Elasticsearch.execute(ElasticRequest.multiGet(index, documentId)).documentAs[TestSubDocument]
            } yield res

            assertZIO(result.exit)(
              fails(isSubtype[Exception](assertException("Could not parse all documents successfully")))
            )
          }
        }
      ),
      suite("multi search")(
        test("execute searches and aggregations across indices") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              val firstDocumentUpdated  = firstDocument.copy(intField = 1)
              val secondDocumentUpdated = secondDocument.copy(intField = 2)
              val thirdDocumentUpdated  = thirdDocument.copy(intField = 3)
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                         .refreshTrue
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](secondSearchIndex, thirdDocumentId, thirdDocumentUpdated)
                         .refreshTrue
                     )
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .multiSearch(
                             ElasticRequest
                               .search(firstSearchIndex, matchAll)
                               .sort(sortBy(TestDocument.intField).order(Desc)),
                             ElasticRequest.search(
                               secondSearchIndex,
                               matchAll,
                               maxAggregation(name = "aggregationInt", field = TestDocument.intField)
                             ),
                             ElasticRequest.aggregate(
                               MultiIndex.names(firstSearchIndex, secondSearchIndex),
                               maxAggregation(name = "aggregationInt", field = TestDocument.intField)
                             )
                           )
                           .maxConcurrentSearches(1)
                       )
                items        <- res.items
                results      <- res.results
                firstSearch  <- results(0).documentAs[TestDocument]
                secondSearch <- results(1).documentAs[TestDocument]
                secondMax    <- results(1).asMaxAggregation("aggregationInt")
                aggregateMax <- results(2).asMaxAggregation("aggregationInt")
              } yield assert(items.map(_.status))(equalTo(Chunk(200, 200, 200))) &&
                assert(firstSearch)(equalTo(Chunk(secondDocumentUpdated, firstDocumentUpdated))) &&
                assert(secondSearch)(equalTo(Chunk(thirdDocumentUpdated))) &&
                assert(secondMax.flatMap(_.value))(isSome(equalTo(3.0))) &&
                assert(aggregateMax.flatMap(_.value))(isSome(equalTo(3.0)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)) *>
            Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie *>
            Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("report failed searches without failing the whole request") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              res <- Elasticsearch.execute(
                       ElasticRequest.multiSearch(
                         ElasticRequest.search(firstSearchIndex, matchAll),
                         ElasticRequest.search(refreshFailIndex, matchAll)
                       )
                     )
              items    <- res.items
              failures <- res.failures
              found    <- ZIO.foreach(items.collect { case MultiSearchItem.Succeeded(_, result) => result })(
                         _.documentAs[TestDocument]
                       )
              docs <- res.documentAs[TestDocument].exit
            } yield assert(items.map(_.status))(equalTo(Chunk(200, 404))) &&
              assert(found)(equalTo(Chunk(Chunk(document)))) &&
              assert(failures.map(_.error.`type`))(equalTo(Chunk("index_not_found_exception"))) &&
              assert(docs)(
                fails(isSubtype[ElasticException](assertException("[1] index_not_found_exception")))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fail on invalid max concurrent searches") {
          assertZIO(
            Elasticsearch
              .execute(ElasticRequest.multiSearch(ElasticRequest.search(index, matchAll)).maxConcurrentSearches(0))
              .exit
          )(fails(isSubtype[ElasticException](anything)))
        }
      ),
      suite("refreshing")(
        test("refresh single, multiple, all indices and return false for missing") {
          for {
            res1 <- Elasticsearch.execute(ElasticRequest.refresh(index))
            _    <- Elasticsearch.execute(ElasticRequest.createIndex(createIndexTestName))
            res2 <- Elasticsearch.execute(ElasticRequest.refresh(MultiIndex.names(index, createIndexTestName)))
            res3 <- Elasticsearch.execute(ElasticRequest.refresh(IndexPatternAll))
            res4 <- Elasticsearch.execute(ElasticRequest.refresh(refreshFailIndex))
          } yield assert(res1)(isTrue) &&
            assert(res2)(isTrue) &&
            assert(res3)(isTrue) &&
            assert(res4)(isFalse)
        }
      ) @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(createIndexTestName)).orDie),
      suite("retrieving by IDs")(
        test("find by IDs") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = ids(firstDocumentId.toString, secondDocumentId.toString)
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest.search(firstSearchIndex, query)
                  )
                items <- res.items
              } yield assert(items != null)(isTrue)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ),
      suite("kNN search")(
        test("top two results") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _                    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated  = firstDocument.copy(vectorField = List(1, 5, -20))
                secondDocumentUpdated = secondDocument.copy(vectorField = List(42, 8, -15))
                thirdDocumentUpdated  = thirdDocument.copy(vectorField = List(15, 11, 23))
                req1                  = ElasticRequest.create(firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                req2                  = ElasticRequest.create(firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                req3                  = ElasticRequest.create(firstSearchIndex, thirdDocumentId, thirdDocumentUpdated)
                _                    <- Elasticsearch.execute(ElasticRequest.bulk(req1, req2, req3).refreshTrue)
                query                 = ElasticQuery.kNN(TestDocument.vectorField, 2, 3, Chunk(-5.0, 9.0, -12.0))
                res                  <- Elasticsearch.execute(ElasticRequest.knnSearch(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(withoutVectors(res))(
                equalTo(withoutVectors(Chunk(firstDocumentUpdated, thirdDocumentUpdated)))
              )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "vectorField": { "type": "dense_vector", "dims": 3, "similarity": "l2_norm", "index": true } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ requiresElasticsearch(8, 4),
        test("top two results with filters") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _                    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated  = firstDocument.copy(intField = 15, vectorField = List(1, 5, -20))
                secondDocumentUpdated = secondDocument.copy(intField = 21, vectorField = List(42, 8, -15))
                thirdDocumentUpdated  = thirdDocument.copy(intField = 4, vectorField = List(15, 11, 23))
                req1                  = ElasticRequest.create(firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                req2                  = ElasticRequest.create(firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                req3                  = ElasticRequest.create(firstSearchIndex, thirdDocumentId, thirdDocumentUpdated)
                _                    <- Elasticsearch.execute(ElasticRequest.bulk(req1, req2, req3).refreshTrue)
                query                 = ElasticQuery.kNN(TestDocument.vectorField, 2, 3, Chunk(-5.0, 9.0, -12.0))
                filter                = ElasticQuery.range(TestDocument.intField).gt(10)
                res                  <- Elasticsearch
                         .execute(ElasticRequest.knnSearch(firstSearchIndex, query).filter(filter))
                         .documentAs[TestDocument]
              } yield assert(withoutVectors(res))(
                equalTo(withoutVectors(Chunk(firstDocumentUpdated, secondDocumentUpdated)))
              )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "vectorField": { "type": "dense_vector", "dims": 3, "similarity": "l2_norm", "index": true } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ requiresElasticsearch(8, 4),
        test("results within similarity") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _                    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated  = firstDocument.copy(vectorField = List(1, 5, -20))
                secondDocumentUpdated = secondDocument.copy(vectorField = List(42, 8, -15))
                thirdDocumentUpdated  = thirdDocument.copy(vectorField = List(15, 11, 23))
                req1                  = ElasticRequest.create(firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                req2                  = ElasticRequest.create(firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                req3                  = ElasticRequest.create(firstSearchIndex, thirdDocumentId, thirdDocumentUpdated)
                _                    <- Elasticsearch.execute(ElasticRequest.bulk(req1, req2, req3).refreshTrue)
                query                 = ElasticQuery.kNN(TestDocument.vectorField, 3, 3, Chunk(-5.0, 9.0, -12.0)).similarity(20.0)
                res                  <- Elasticsearch.execute(ElasticRequest.knnSearch(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(withoutVectors(res))(equalTo(withoutVectors(Chunk(firstDocumentUpdated))))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "vectorField": { "type": "dense_vector", "dims": 3, "similarity": "l2_norm", "index": true } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ requiresElasticsearch(8, 8)
      ) @@ shrinks(0),
      suite("search")(
        test("boosting query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated =
                  firstDocument.copy(stringField = s"this is a ${firstDocument.stringField} test", intField = 7)
                secondDocumentUpdated =
                  secondDocument.copy(
                    stringField = s"this is another ${secondDocument.stringField} test",
                    intField = 5
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                         .refreshTrue
                     )
                query = boosting(
                          negativeBoost = 0.1,
                          negativeQuery =
                            term(field = TestDocument.stringField, value = firstDocument.stringField.toLowerCase),
                          positiveQuery = matchPhrase(
                            field = TestDocument.stringField,
                            value = "test"
                          )
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(secondDocumentUpdated, firstDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("constant score query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(stringField = "this is a test")
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = constantScore(
                          matchPhrase(
                            field = TestDocument.stringField,
                            value = "test"
                          )
                        ).boost(2.1)
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(document)) && assert(res)(!Assertion.contains(secondDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("range query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument)
                         .refreshTrue
                     )
                query = range(TestDocument.doubleField).gte(100.0)
                res  <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query).from(0).size(2))
                         .documentAs[TestDocument]
              } yield assert(res.length)(equalTo(2))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("range query with date format") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              val firstDocumentUpdated  = firstDocument.copy(dateField = LocalDate.now.minusDays(2))
              val secondDocumentUpdated = secondDocument.copy(dateField = LocalDate.now)
              val thirdDocumentUpdated  = thirdDocument.copy(dateField = LocalDate.now.plusDays(2))
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocumentUpdated)
                         .refreshTrue
                     )
                query = range(TestDocument.dateField).gte(LocalDate.now).format("yyyy-MM-dd").boost(1.0)
                res  <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(secondDocumentUpdated, thirdDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("source filtering") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument)
                         .refreshTrue
                     )
                query = range(TestDocument.doubleField).gte(100.0)
                res  <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query).includes[PartialTestDocument])
                items <- res.items
              } yield assert(items.map(item => Right(item.raw)))(
                hasSameElements(
                  List(firstDocument, secondDocument, thirdDocument).map(document =>
                    TestDocument.schema.migrate(PartialTestDocument.schema).flatMap(_(document)).flatMap {
                      partialDocument =>
                        JsonCodec.jsonEncoder(PartialTestDocument.schema).toJsonAST(partialDocument)
                    }
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fail on excluded source field decode") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              val result =
                for {
                  _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                  _ <- Elasticsearch.execute(
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                       )
                  _ <- Elasticsearch.execute(
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                       )
                  _ <- Elasticsearch.execute(
                         ElasticRequest
                           .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument)
                           .refreshTrue
                       )
                  query = range(TestDocument.doubleField).gte(100.0)
                  _    <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query).excludes("intField"))
                         .documentAs[TestDocument]
                } yield ()

              assertZIO(result.exit)(
                fails(
                  isSubtype[Exception](
                    assertException("Could not parse all documents successfully: .intField(missing)")
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fail on decode error") {
          checkOnce(genDocumentId, genDocumentId, genTestDocument, genTestSubDocument) {
            (documentId, subDocumentId, document, subDocument) =>
              val result =
                for {
                  _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
                  _ <-
                    Elasticsearch.execute(ElasticRequest.upsert[TestDocument](secondSearchIndex, documentId, document))
                  _ <- Elasticsearch.execute(
                         ElasticRequest
                           .upsert[TestSubDocument](secondSearchIndex, subDocumentId, subDocument)
                           .refreshTrue
                       )
                  query = range(TestDocument.intField).gte(0)
                  res  <- Elasticsearch.execute(ElasticRequest.search(secondSearchIndex, query)).documentAs[TestDocument]
                } yield res

              assertZIO(result.exit)(
                fails(
                  isSubtype[Exception](
                    assertException("Could not parse all documents successfully: .dateField(missing)")
                  )
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("prefix query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = ElasticQuery.prefix(
                          field = TestDocument.stringField.keyword,
                          value = firstDocument.stringField.take(3)
                        )
                res <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fuzzy, prefix, range, regexp and wildcard queries with optional parameters") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val first  = firstDocument.copy(stringField = "apple", dateField = LocalDate.of(2020, 1, 1))
              val second = secondDocument.copy(stringField = "banana", dateField = LocalDate.of(2021, 1, 1))

              def search[S](query: ElasticQueryType[S]) =
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, first),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, second)
                         )
                         .refreshTrue
                     )
                withTranspositions <- search(
                                        ElasticQuery
                                          .fuzzy(TestDocument.stringField.keyword, "appel")
                                          .fuzziness(Fuzziness.EditDistance.One)
                                          .boost(2.0)
                                          .name("name")
                                          .rewrite(RewriteMethod.ConstantScore)
                                      )
                withoutTranspositions <- search(
                                           ElasticQuery
                                             .fuzzy(TestDocument.stringField.keyword, "appel")
                                             .fuzziness(Fuzziness.EditDistance.One)
                                             .transpositions(false)
                                         )
                prefixed <- search(
                              ElasticQuery
                                .prefix(TestDocument.stringField.keyword, "app")
                                .boost(2.0)
                                .name("name")
                                .rewrite(RewriteMethod.ConstantScore)
                            )
                withIntersection <- search(
                                      ElasticQuery
                                        .regexp(TestDocument.stringField.keyword, "a.*&.*e")
                                        .flags(RegexpFlag.Intersection)
                                        .maxDeterminizedStates(5000)
                                        .boost(2.0)
                                        .name("name")
                                        .rewrite(RewriteMethod.ConstantScore)
                                    )
                withoutOperators <-
                  search(
                    ElasticQuery.regexp(TestDocument.stringField.keyword, "a.*&.*e").flags(RegexpFlag.None)
                  )
                inTimeZone <- search(
                                range(TestDocument.dateField)
                                  .gte(LocalDate.of(2020, 1, 1))
                                  .lt(LocalDate.of(2020, 1, 2))
                                  .name("name")
                                  .relation(RangeRelation.Intersects)
                                  .timeZone(ZoneId.of("+01:00"))
                              )
                outsideTimeZone <- search(
                                     range(TestDocument.dateField)
                                       .gte(LocalDate.of(2020, 1, 1))
                                       .lt(LocalDate.of(2020, 1, 2))
                                       .timeZone(ZoneId.of("-01:00"))
                                   )
                withWildcard <- search(
                                  ElasticQuery
                                    .wildcard(TestDocument.stringField.keyword, "a*e")
                                    .rewrite(RewriteMethod.ConstantScore)
                                )
              } yield assert(withTranspositions)(equalTo(Chunk(first))) &&
                assert(withoutTranspositions)(isEmpty) &&
                assert(prefixed)(equalTo(Chunk(first))) &&
                assert(withIntersection)(equalTo(Chunk(first))) &&
                assert(withoutOperators)(isEmpty) &&
                assert(inTimeZone)(equalTo(Chunk(first))) &&
                assert(outsideTimeZone)(isEmpty) &&
                assert(withWildcard)(equalTo(Chunk(first)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("disjunction max query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated =
                  firstDocument.copy(stringField = s"This is a ${firstDocument.stringField} test.")
                secondDocumentUpdated =
                  secondDocument.copy(stringField =
                    s"This is a ${secondDocument.stringField} test. It should be in the list before ${firstDocument.stringField}, because it has higher relevance score than ${firstDocument.stringField}"
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated)
                     )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                      .refreshTrue
                  )
                query = disjunctionMax(
                          term(
                            field = TestDocument.stringField,
                            value = firstDocument.stringField.toLowerCase
                          ),
                          matchPhrase(
                            field = TestDocument.stringField,
                            value = secondDocument.stringField
                          )
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(secondDocumentUpdated, firstDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("fuzzy query") {
          checkOnce(genDocumentId, genTestDocument) { (firstDocumentId, firstDocument) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <-
                Elasticsearch.execute(
                  ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument).refreshTrue
                )
              query = ElasticQuery.fuzzy(
                        field = TestDocument.stringField.keyword,
                        value = firstDocument.stringField.substring(1)
                      )
              res <- Elasticsearch
                       .execute(ElasticRequest.search(firstSearchIndex, query))
                       .documentAs[TestDocument]
            } yield {
              assert(res)(Assertion.contains(firstDocument))
            }
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("simple query string query") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString(), genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, multiWordString, secondDocumentId, secondDocument) =>
              val firstDoc = firstDocument.copy(stringField = multiWordString)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, firstDocumentId, firstDoc))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert(firstSearchIndex, secondDocumentId, secondDocument).refreshTrue
                     )
                searchTerm = multiWordString.split("\\s+").head
                query      = simpleQueryString(searchTerm).fields(Chunk(TestDocument.stringField))
                res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDoc))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("simple query string with empty fields") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString(), genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, multiWordString, secondDocumentId, secondDocument) =>
              val firstDoc = firstDocument.copy(stringField = multiWordString)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, firstDocumentId, firstDoc))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert(firstSearchIndex, secondDocumentId, secondDocument).refreshTrue
                     )
                searchTerm = multiWordString.split("\\s+").head
                query      = simpleQueryString(searchTerm)
                res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDoc))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("simple query string with non-existent field") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString()) { (docId, doc, multiWordString) =>
            val docWithMultiWord = doc.copy(stringField = multiWordString)

            for {
              _         <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, docId, docWithMultiWord).refreshTrue)
              searchTerm = multiWordString.split("\\s+").head
              query      = simpleQueryString(searchTerm).fields("nonExistentField")
              res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
            } yield assert(res)(Assertion.isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("query string query") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString(), genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, multiWordString, secondDocumentId, secondDocument) =>
              val firstDoc = firstDocument.copy(stringField = multiWordString)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, firstDocumentId, firstDoc))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert(firstSearchIndex, secondDocumentId, secondDocument).refreshTrue
                     )
                searchTerm = multiWordString.split("\\s+").head
                query      = queryString(searchTerm).fields(Chunk(TestDocument.stringField))
                res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDoc))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("query string and simple query string queries with optional parameters") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val first  = firstDocument.copy(stringField = "quick brown fox", dateField = LocalDate.of(2020, 1, 1))
              val second = secondDocument.copy(stringField = "quick red dog", dateField = LocalDate.of(2021, 1, 1))

              def search[S](query: ElasticQueryType[S]) =
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, first),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, second)
                         )
                         .refreshTrue
                     )
                queryStringParams <- search(
                                       queryString("quikc~ AND bro*")
                                         .fields(TestDocument.stringField)
                                         .allowLeadingWildcard(false)
                                         .analyzeWildcard(true)
                                         .analyzer("standard")
                                         .autoGenerateSynonymsPhraseQuery(false)
                                         .boost(2.0)
                                         .defaultOperator(Operator.And)
                                         .enablePositionIncrements(true)
                                         .fuzziness(Fuzziness.Auto)
                                         .fuzzyMaxExpansions(10)
                                         .fuzzyPrefixLength(1)
                                         .fuzzyTranspositions(true)
                                         .lenient(true)
                                         .matchingType(MultiMatchType.BestFields)
                                         .maxDeterminizedStates(5000)
                                         .name("name")
                                         .phraseSlop(1)
                                         .quoteAnalyzer("standard")
                                         .quoteFieldSuffix(".exact")
                                         .rewrite(RewriteMethod.ConstantScore)
                                         .tieBreaker(0.3)
                                         .timeZone(ZoneId.of("+01:00"))
                                     )
                anyTerm <- search(
                             queryString("quick fox").fields(TestDocument.stringField)
                           )
                allTerms <- search(
                              queryString("quick fox").fields(TestDocument.stringField).defaultOperator(Operator.And)
                            )
                phraseSlop <- search(
                                queryString("\"quick fox\"").fields(TestDocument.stringField).phraseSlop(1)
                              )
                inTimeZone <- search(
                                queryString("dateField:[2020-01-01 TO 2020-01-01]").timeZone(ZoneId.of("+01:00"))
                              )
                outsideTimeZone <- search(
                                     queryString("dateField:[2020-01-01 TO 2020-01-01]").timeZone(ZoneId.of("-01:00"))
                                   )
                simpleParams <- search(
                                  simpleQueryString("quikc~1 bro*", TestDocument.stringField)
                                    .analyzeWildcard(true)
                                    .analyzer("standard")
                                    .autoGenerateSynonymsPhraseQuery(false)
                                    .boost(2.0)
                                    .defaultOperator(Operator.And)
                                    .flags(
                                      SimpleQueryStringFlag.Fuzzy,
                                      SimpleQueryStringFlag.Prefix,
                                      SimpleQueryStringFlag.Whitespace
                                    )
                                    .fuzzyMaxExpansions(10)
                                    .fuzzyPrefixLength(1)
                                    .fuzzyTranspositions(true)
                                    .lenient(true)
                                    .name("name")
                                    .quoteFieldSuffix(".exact")
                                )
                withPrefixOperator <-
                  search(
                    simpleQueryString("bro*", TestDocument.stringField).flags(SimpleQueryStringFlag.Prefix)
                  )
                withoutOperators <-
                  search(
                    simpleQueryString("bro*", TestDocument.stringField).flags(SimpleQueryStringFlag.None)
                  )
              } yield assert(queryStringParams)(equalTo(Chunk(first))) &&
                assert(anyTerm)(hasSameElements(List(first, second))) &&
                assert(allTerms)(equalTo(Chunk(first))) &&
                assert(phraseSlop)(equalTo(Chunk(first))) &&
                assert(inTimeZone)(equalTo(Chunk(first))) &&
                assert(outsideTimeZone)(isEmpty) &&
                assert(simpleParams)(equalTo(Chunk(first))) &&
                assert(withPrefixOperator)(equalTo(Chunk(first))) &&
                assert(withoutOperators)(isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("query string query with empty fields") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString(), genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, multiWordString, secondDocumentId, secondDocument) =>
              val firstDoc = firstDocument.copy(stringField = multiWordString)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, firstDocumentId, firstDoc))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert(firstSearchIndex, secondDocumentId, secondDocument).refreshTrue
                     )
                searchTerm = multiWordString.split("\\s+").head
                query      = queryString(searchTerm)
                res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDoc))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("query string query with non-existent field") {
          checkOnce(genDocumentId, genTestDocument, genMultiWordString()) { (docId, doc, multiWordString) =>
            val docWithMultiWord = doc.copy(stringField = multiWordString)

            for {
              _         <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, docId, docWithMultiWord).refreshTrue)
              searchTerm = multiWordString.split("\\s+").head
              query      = queryString(searchTerm).fields("nonExistentField")
              res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
            } yield assert(res)(Assertion.isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("wildcard contains query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = ElasticQuery.contains(
                          field = TestDocument.stringField.keyword,
                          value = firstDocument.stringField.take(3)
                        )
                res <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("wildcard startsWith query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = ElasticQuery.startsWith(
                          field = TestDocument.stringField.keyword,
                          value = firstDocument.stringField.take(3)
                        )
                res <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("wildcard contains query matches wildcard characters literally") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val literalDocument = firstDocument.copy(stringField = "50%*off")
              val otherDocument   = secondDocument.copy(stringField = "50%off")
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, literalDocument),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, otherDocument)
                         )
                         .refreshTrue
                     )
                res <- Elasticsearch
                         .execute(
                           ElasticRequest.search(
                             firstSearchIndex,
                             ElasticQuery.contains(field = TestDocument.stringField.keyword, value = "50%*")
                           )
                         )
                         .documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(literalDocument)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("wildcard pattern query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = wildcard(
                          field = TestDocument.stringField.keyword,
                          value = s"${firstDocument.stringField.take(2)}*${firstDocument.stringField.takeRight(2)}"
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match all with index pattern") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
                firstDocumentCopy = firstDocument.copy(stringField = "this is test")
                _                <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentCopy)
                      .refreshTrue
                  )
                secondDocumentCopy = secondDocument.copy(stringField = "this is test")
                _                 <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](secondSearchIndex, secondDocumentId, secondDocumentCopy)
                         .refreshTrue
                     )
                query = matchAll
                res  <- Elasticsearch
                         .execute(ElasticRequest.search(IndexPattern("search-index*"), query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocumentCopy)) && assert(res)(
                Assertion.contains(secondDocumentCopy)
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("match boolean prefix query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document          = firstDocument.copy(stringField = "test this is boolean")
                unrelatedDocument = secondDocument.copy(stringField = "unrelated text")
                _                <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, unrelatedDocument)
                         .refreshTrue
                     )
                query = matchBooleanPrefix(TestDocument.stringField, "this is test bo")
                res  <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("queries with a name") {
          checkOnce(genTestDocument) { document =>
            val point       = GeoPoint(10.0, 10.0)
            val topLeft     = GeoPoint(11.0, 9.0)
            val bottomRight = GeoPoint(9.0, 11.0)
            val queries     =
              Chunk[ElasticQueryType[_]](
                filter(matchAll).name("name"),
                boosting(0.5, matchNone, matchAll).name("name"),
                constantScore(matchAll).name("name"),
                disjunctionMax(matchAll).name("name"),
                ElasticQuery.exists(TestDocument.stringField).name("name"),
                functionScore(weightFunction(2.0)).name("name"),
                geoBoundingBox(TestDocument.geoPointField, topLeft, bottomRight).name("name"),
                geoShape(TestDocument.geoPointField, Envelope(topLeft, bottomRight)).name("name"),
                ids("1").name("name"),
                intervals("stringField", intervalPrefix("te")).name("name"),
                matchAll.name("name"),
                nested("subDocumentList", matchAll).name("name"),
                ElasticQuery.script(Script("true")).name("name"),
                scriptScore(matchAll, Script("1")).name("name"),
                term("stringField", "test").name("name"),
                terms("stringField", "test", "other").name("name"),
                termsSetScript("stringField", Script("1"), "test", "other").name("name"),
                wildcard("stringField", "te*").name("name")
              )

            def search(query: ElasticQueryType[_]) =
              Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).flatMap(_.items)

            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.createIndex(
                       firstSearchIndex,
                       """{ "mappings": { "properties": { "geoPointField": { "type": "geo_point" }, "subDocumentList": { "type": "nested" } } } }"""
                     )
                   )
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .upsert[TestDocument](
                         firstSearchIndex,
                         DocumentId("1"),
                         document.copy(stringField = "test", geoPointField = point)
                       )
                       .refreshTrue
                   )
              results <- ZIO.foreach(queries)(search)
              none    <- search(matchNone.name("name"))
            } yield assert(results.map(_.map(_.matchedQueries)))(forall(equalTo(Chunk(Chunk("name"))))) && assert(none)(
              isEmpty
            )
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie),
        test("match none query") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchNone)).documentAs[TestDocument]
              all <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll)).documentAs[TestDocument]
            } yield assert(res)(isEmpty) && assert(all)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match phrase query with multi index") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
                firstDocumentCopy = firstDocument.copy(stringField = "this is test")
                _                <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentCopy)
                      .refreshTrue
                  )
                secondDocumentCopy = secondDocument.copy(stringField = "this is test")
                _                 <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](secondSearchIndex, secondDocumentId, secondDocumentCopy)
                         .refreshTrue
                     )
                query = matchPhrase(
                          field = TestDocument.stringField,
                          value = firstDocumentCopy.stringField
                        )

                res <- Elasticsearch
                         .execute(ElasticRequest.search(MultiIndex.names(firstSearchIndex, secondSearchIndex), query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocumentCopy)) && assert(res)(
                Assertion.contains(secondDocumentCopy)
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("match phrase query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(stringField = s"this is ${firstDocument.stringField} test")
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = matchPhrase(
                          field = TestDocument.stringField,
                          value = firstDocument.stringField
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(document))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match phrase slop allows an intervening token") {
          checkOnce(genDocumentId, genTestDocument) { (id, source) =>
            val document = source.copy(stringField = "quick brown fox")
            val query    = matchPhrase(TestDocument.stringField, "quick fox")
            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, id, document).refreshTrue)
              exact   <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              relaxed <- Elasticsearch
                           .execute(ElasticRequest.search(firstSearchIndex, query.slop(1)))
                           .documentAs[TestDocument]
            } yield assert(exact)(Assertion.isEmpty) && assert(relaxed)(Assertion.contains(document))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match phrase zeroTermsQuery can match all for a stop-word-only query") {
          checkOnce(genDocumentId, genTestDocument) { (id, source) =>
            val document = source.copy(stringField = "visible")
            val query    = matchPhrase(TestDocument.stringField, "zero")
            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, id, document).refreshTrue)
              none <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              all  <- Elasticsearch
                       .execute(ElasticRequest.search(firstSearchIndex, query.zeroTermsQuery(ZeroTermsQuery.All)))
                       .documentAs[TestDocument]
            } yield assert(none)(Assertion.isEmpty) && assert(all)(Assertion.contains(document))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{
                |  "settings": {
                |    "analysis": {
                |      "filter": {
                |        "zero_term_filter": { "type": "stop", "stopwords": ["zero"] }
                |      },
                |      "analyzer": {
                |        "zero_term_analyzer": {
                |          "tokenizer": "standard",
                |          "filter": ["lowercase", "zero_term_filter"]
                |        }
                |      }
                |    }
                |  },
                |  "mappings": {
                |    "properties": {
                |      "stringField": { "type": "text", "analyzer": "zero_term_analyzer" }
                |    }
                |  }
                |}""".stripMargin
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match phrase prefix query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(stringField = s"${firstDocument.stringField} test")
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = matchPhrasePrefix(
                          field = TestDocument.stringField,
                          value = s"${firstDocument.stringField} te"
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(document)) && assert(res)(!Assertion.contains(secondDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("match query with optional parameters") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val brownDocument = firstDocument.copy(stringField = "quick brown")
              val redDocument   = secondDocument.copy(stringField = "quick red")
              val withAllParams = matches(TestDocument.stringField, "quick borwn")
                .analyzer("standard")
                .autoGenerateSynonymsPhraseQuery(false)
                .boost(2.0)
                .fuzziness(Fuzziness.Auto)
                .fuzzyRewrite(RewriteMethod.TopTerms(10))
                .fuzzyTranspositions(true)
                .lenient(true)
                .maxExpansions(10)
                .minimumShouldMatch(2)
                .name("match")
                .operator(Operator.Or)
                .prefixLength(1)
                .zeroTermsQuery(ZeroTermsQuery.None)
              val transposed    = matches(TestDocument.stringField, "borwn").fuzziness(Fuzziness.EditDistance.One)
              val onlyStopWords = matches(TestDocument.stringField, "the").analyzer("stop")

              def search[S](query: MatchQuery[S]) =
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, brownDocument),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, redDocument)
                         )
                         .refreshTrue
                     )
                anyTerm               <- search(matches(TestDocument.stringField, "quick brown"))
                allTerms              <- search(matches(TestDocument.stringField, "quick brown").operator(Operator.And))
                allParams             <- search(withAllParams)
                withTranspositions    <- search(transposed)
                withoutTranspositions <- search(transposed.fuzzyTranspositions(false))
                lenient               <- search(matches("intField", "text").lenient(true))
                zeroTermsNone         <- search(onlyStopWords)
                zeroTermsAll          <- search(onlyStopWords.zeroTermsQuery(ZeroTermsQuery.All))
              } yield assert(anyTerm)(hasSameElements(List(brownDocument, redDocument))) &&
                assert(allTerms)(equalTo(Chunk(brownDocument))) &&
                assert(allParams)(equalTo(Chunk(brownDocument))) &&
                assert(withTranspositions)(equalTo(Chunk(brownDocument))) &&
                assert(withoutTranspositions)(isEmpty) &&
                assert(lenient)(isEmpty) &&
                assert(zeroTermsNone)(isEmpty) &&
                assert(zeroTermsAll)(hasSameElements(List(brownDocument, redDocument)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("combined fields query") {
          checkOnce(genDocumentId, genTestSubDocument, genDocumentId, genTestSubDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val allTermsDocument =
                firstDocument.copy(
                  stringField = "quick brown",
                  nestedField = firstDocument.nestedField.copy(stringField = "fox")
                )
              val oneTermDocument =
                secondDocument.copy(
                  stringField = "quick red",
                  nestedField = secondDocument.nestedField.copy(stringField = "dog")
                )
              val anyTermQuery = combinedFields(
                "quick fox",
                TestSubDocument.stringField,
                TestSubDocument.nestedField / TestNestedField.stringField
              )
              val allTermsQuery = anyTermQuery.operator(Operator.And)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestSubDocument](firstSearchIndex, firstDocumentId, allTermsDocument),
                           ElasticRequest.upsert[TestSubDocument](firstSearchIndex, secondDocumentId, oneTermDocument)
                         )
                         .refreshTrue
                     )
                anyTermRes <- Elasticsearch
                                .execute(ElasticRequest.search(firstSearchIndex, anyTermQuery))
                                .documentAs[TestSubDocument]
                allTermsRes <- Elasticsearch
                                 .execute(ElasticRequest.search(firstSearchIndex, allTermsQuery))
                                 .documentAs[TestSubDocument]
              } yield assert(anyTermRes)(hasSameElements(List(allTermsDocument, oneTermDocument))) &&
                assert(allTermsRes)(equalTo(Chunk(allTermsDocument)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test(
          "match boolean prefix, match phrase, match phrase prefix and multi match queries with optional parameters"
        ) {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val first  = firstDocument.copy(stringField = "quick brown fox")
              val second = secondDocument.copy(stringField = "quick red dog")

              def search[S](query: ElasticQueryType[S]) =
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, first),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, second)
                         )
                         .refreshTrue
                     )
                booleanPrefix <- search(
                                   matchBooleanPrefix(TestDocument.stringField, "quikc bro")
                                     .analyzer("standard")
                                     .boost(2.0)
                                     .name("name")
                                     .fuzziness(Fuzziness.Auto)
                                     .fuzzyRewrite(RewriteMethod.TopTerms(10))
                                     .fuzzyTranspositions(true)
                                     .maxExpansions(10)
                                     .operator(Operator.And)
                                     .prefixLength(1)
                                 )
                phrase <- search(
                            matchPhrase(TestDocument.stringField, "quick fox")
                              .analyzer("standard")
                              .boost(2.0)
                              .name("name")
                              .slop(1)
                          )
                phrasePrefix <- search(
                                  matchPhrasePrefix(TestDocument.stringField, "quick fo")
                                    .analyzer("standard")
                                    .boost(2.0)
                                    .name("name")
                                    .maxExpansions(10)
                                    .slop(1)
                                )
                phrasePrefixWithoutSlop <- search(
                                             matchPhrasePrefix(TestDocument.stringField, "quick fo")
                                           )
                phrasePrefixZeroTerms <- search(
                                           matchPhrasePrefix(TestDocument.stringField, "the")
                                             .analyzer("stop")
                                             .zeroTermsQuery(ZeroTermsQuery.All)
                                         )
                multi <- search(
                           multiMatch("quikc borwn")
                             .fields(TestDocument.stringField)
                             .analyzer("standard")
                             .boost(2.0)
                             .name("name")
                             .fuzziness(Fuzziness.Auto)
                             .fuzzyRewrite(RewriteMethod.TopTerms(10))
                             .fuzzyTranspositions(true)
                             .maxExpansions(10)
                             .operator(Operator.And)
                             .prefixLength(1)
                             .autoGenerateSynonymsPhraseQuery(false)
                             .lenient(true)
                             .tieBreaker(0.3)
                             .zeroTermsQuery(ZeroTermsQuery.None)
                         )
                multiPhrase <- search(
                                 multiMatch("quick fox").fields(TestDocument.stringField).matchingType(Phrase).slop(1)
                               )
              } yield assert(booleanPrefix)(equalTo(Chunk(first))) &&
                assert(phrase)(equalTo(Chunk(first))) &&
                assert(phrasePrefix)(equalTo(Chunk(first))) &&
                assert(phrasePrefixWithoutSlop)(isEmpty) &&
                assert(phrasePrefixZeroTerms)(hasSameElements(List(first, second))) &&
                assert(multi)(equalTo(Chunk(first))) &&
                assert(multiPhrase)(equalTo(Chunk(first)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("distance feature query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val date         = LocalDate.parse("2020-10-10")
              val point        = GeoPoint(20.0, 20.0)
              val nearDocument = firstDocument.copy(dateField = date, geoPointField = point)
              val farDocument  =
                secondDocument.copy(dateField = date.minusDays(2), geoPointField = GeoPoint(40.0, 40.0))

              def search[S](query: ElasticQueryType[S]) =
                for {
                  res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query))
                  items     <- res.items
                  documents <- res.documentAs[TestDocument]
                } yield (documents, items.flatMap(_.score))

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, nearDocument),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, farDocument)
                         )
                         .refreshTrue
                     )
                // Elasticsearch rounds an origin without a time up to the end of the day, so the near document is a day away
                dateRes    <- search(distanceFeature(TestDocument.dateField, date, 1.day).boost(2.0).name("recency"))
                instantRes <- search(
                                distanceFeature(
                                  TestDocument.dateField,
                                  date.atStartOfDay.toInstant(ZoneOffset.UTC),
                                  2.days
                                )
                              )
                dateMathRes <- search(distanceFeature(TestDocument.dateField, "2020-10-10T00:00:00.000||-2d", 2.days))
                geoPointRes <- search(distanceFeature(TestDocument.geoPointField, point, Distance(200, Kilometers)))
                geoHashRes  <-
                  search(
                    distanceFeature(TestDocument.geoPointField, GeoHash("s7w1z0gs3y0z"), Distance(200, Kilometers))
                  )
              } yield assert(dateRes)(equalTo((Chunk(nearDocument, farDocument), Chunk(1.0, 0.5)))) &&
                assert(instantRes)(equalTo((Chunk(nearDocument, farDocument), Chunk(1.0, 0.5)))) &&
                assert(dateMathRes)(equalTo((Chunk(farDocument, nearDocument), Chunk(1.0, 0.5)))) &&
                assert(geoPointRes._1)(equalTo(Chunk(nearDocument, farDocument))) &&
                assert(geoHashRes._1)(equalTo(Chunk(nearDocument, farDocument)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              mapping(dateProperty(TestDocument.dateField), geoPointProperty(TestDocument.geoPointField))
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("multi match query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(stringField = "test")
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )

                query =
                  multiMatch(value = "test").fields(TestDocument.stringField).matchingType(BestFields)
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(document)) && assert(res)(!Assertion.contains(secondDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _                    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated  = firstDocument.copy(stringField = s"this is ${firstDocument.stringField} test")
                secondDocumentUpdated =
                  secondDocument.copy(stringField = s"this is ${secondDocument.stringField} another test")
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .bulk(
                        ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated),
                        ElasticRequest
                          .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated),
                        ElasticRequest
                          .upsert[TestDocument](firstSearchIndex, thirdDocumentId, thirdDocument)
                      )
                      .refreshTrue
                  )
                query = terms(
                          field = TestDocument.stringField,
                          values = firstDocument.stringField.toLowerCase,
                          secondDocument.stringField.toLowerCase
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(hasSameElements(List(firstDocumentUpdated, secondDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms set query with minimumShouldMatchField") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated =
                  firstDocument.copy(stringField = s"this is ${firstDocument.stringField} test", intField = 2)
                secondDocumentUpdated =
                  secondDocument.copy(
                    stringField =
                      s"this is ${secondDocument.stringField} another test, not ${firstDocument.stringField}",
                    intField = 2
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .bulk(
                        ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated),
                        ElasticRequest
                          .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                      )
                      .refreshTrue
                  )
                query = termsSet(
                          field = "stringField",
                          minimumShouldMatchField = "intField",
                          terms = secondDocument.stringField.toLowerCase,
                          firstDocument.stringField.toLowerCase
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(hasSameElements(Chunk(secondDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("terms set query with minimumShouldMatchScript") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                firstDocumentUpdated =
                  firstDocument.copy(stringField = s"this is ${firstDocument.stringField} test", intField = 2)
                secondDocumentUpdated =
                  secondDocument.copy(
                    stringField = s"this is ${secondDocument.stringField} test, not ${firstDocument.stringField}",
                    intField = 2
                  )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .bulk(
                        ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentUpdated),
                        ElasticRequest
                          .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentUpdated)
                      )
                      .refreshTrue
                  )
                query = termsSetScript(
                          field = TestDocument.stringField,
                          minimumShouldMatchScript = Script("doc['intField'].value"),
                          terms = firstDocument.stringField.toLowerCase,
                          secondDocument.stringField.toLowerCase
                        )
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(hasSameElements(Chunk(secondDocumentUpdated)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(path = TestDocument.subDocumentList, query = matchAll)
                res <-
                  Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(hasSameElements(List(firstDocument, secondDocument)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested query with multi match query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genTestSubDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, subDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(subDocumentList = List(subDocument.copy(stringField = "test")))
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(
                    path = TestDocument.subDocumentList,
                    query = multiMatch(value = "test").fields(TestSubDocument.stringField)
                  )
                res <-
                  Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested query with query string query with fields") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genTestSubDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, subDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(subDocumentList = List(subDocument.copy(stringField = "test")))
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(
                    path = TestDocument.subDocumentList,
                    query = queryString(query = "test").fields(TestSubDocument.stringField)
                  )
                res <-
                  Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested query with query string query with default field") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genTestSubDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, subDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(subDocumentList = List(subDocument.copy(stringField = "test")))
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(
                    path = TestDocument.subDocumentList,
                    query = queryString(query = "test").defaultField("stringField")
                  )
                res <-
                  Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("nested query with simple query string query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genTestSubDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, subDocument) =>
              for {
                _       <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                document = firstDocument.copy(subDocumentList = List(subDocument.copy(stringField = "test")))
                _       <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, document)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(
                    path = TestDocument.subDocumentList,
                    query = simpleQueryString(query = "test").fields(TestSubDocument.stringField)
                  )
                res <-
                  Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(equalTo(Chunk(document)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("should with satisfying minimumShouldMatch") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(
                          matches(TestDocument.stringField, firstDocument.stringField),
                          matches(TestDocument.intField, firstDocument.intField),
                          matches(TestDocument.doubleField, firstDocument.doubleField + 1)
                        ).minimumShouldMatch(2)
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("script query") {
          checkN(4)(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = ElasticQuery.script(Script("doc['booleanField'].value == true"))
                res  <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(hasSameElements(List(firstDocument, secondDocument).filter(_.booleanField == true)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("script score query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                lowScoreDocument  = firstDocument.copy(intField = 500)
                highScoreDocument = secondDocument.copy(intField = 1500)
                _                <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, lowScoreDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, highScoreDocument)
                         .refreshTrue
                     )
                query = scriptScore(matchAll, Script("doc['intField'].value")).minScore(1000)
                res  <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(highScoreDocument)) &&
                assert(res)(!Assertion.contains(lowScoreDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("pinned query") {
          checkOnce(genTestDocument) { document =>
            val matching    = document.copy(intField = 1)
            val notMatching = document.copy(intField = 2)
            val organic     = term(TestDocument.intField, 1)
            val firstId     = DocumentId("1")
            val secondId    = DocumentId("2")
            val thirdId     = DocumentId("3")

            def search(query: ElasticQueryType[TestDocument]) =
              Elasticsearch
                .execute(ElasticRequest.search(MultiIndex.names(firstSearchIndex, secondSearchIndex), query))
                .flatMap(_.items)

            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .bulk(
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, firstId, matching),
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, secondId, notMatching),
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, thirdId, notMatching),
                         ElasticRequest.upsert[TestDocument](secondSearchIndex, secondId, notMatching)
                       )
                       .refreshTrue
                   )
              byIds       <- search(pinned(organic, thirdId, firstId).name("pinned"))
              byDocuments <- search(
                               pinnedDocuments(
                                 organic,
                                 PinnedDocument(secondSearchIndex, secondId),
                                 PinnedDocument(firstSearchIndex, thirdId)
                               )
                             )
              withoutPinned <- search(pinned(organic))
            } yield assert(byIds.map(_.id))(equalTo(Chunk(thirdId, firstId))) &&
              assert(byIds.map(_.matchedQueries))(forall(equalTo(Chunk("pinned")))) &&
              assert(byDocuments.map(item => (item.index, item.id)))(
                equalTo(
                  Chunk(
                    (IndexName.unwrap(secondSearchIndex), secondId),
                    (IndexName.unwrap(firstSearchIndex), thirdId),
                    (IndexName.unwrap(firstSearchIndex), firstId)
                  )
                )
              ) &&
              assert(withoutPinned.map(_.id))(equalTo(Chunk(firstId)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)) *>
            Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie *>
            Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("rank feature query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val popularDocument   = firstDocument.copy(intField = 24)
              val unpopularDocument = secondDocument.copy(intField = 8)
              val query             = rankFeature(TestDocument.intField)

              def search[S](query: ElasticQueryType[S]) =
                for {
                  res       <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query))
                  items     <- res.items
                  documents <- res.documentAs[TestDocument]
                } yield (documents, items.flatMap(_.score))

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, popularDocument),
                           ElasticRequest.upsert[TestDocument](firstSearchIndex, secondDocumentId, unpopularDocument)
                         )
                         .refreshTrue
                     )
                defaultRes    <- search(query)
                linearRes     <- search(query.linear)
                logRes        <- search(query.log(4))
                saturationRes <- search(query.saturation(8).boost(2.0).name("popularity"))
                sigmoidRes    <- search(query.sigmoid(pivot = 8, exponent = 1))
                expected       = Chunk(popularDocument, unpopularDocument)
              } yield assert(defaultRes._1)(equalTo(expected)) &&
                assert(linearRes)(equalTo((expected, Chunk(24.0, 8.0)))) &&
                assert(logRes._1)(equalTo(expected)) &&
                assert(saturationRes)(equalTo((expected, Chunk(1.5, 1.0)))) &&
                assert(sigmoidRes)(equalTo((expected, Chunk(0.75, 0.5))))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "intField": { "type": "rank_feature" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("regexp query without case insensitive") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  ElasticQuery.regexp(
                    field = TestDocument.stringField,
                    value =
                      s"${firstDocument.stringField.take(1)}.*${firstDocument.stringField.takeRight(1)}".toUpperCase
                  )
                res <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query))
                         .documentAs[TestDocument]
              } yield assert(res)(!Assertion.contains(firstDocument))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("regexp query with case insensitive") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                secondDocumentCopy = secondDocument.copy(stringField = "12345")
                _                 <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocumentCopy)
                         .refreshTrue
                     )
                query = ElasticQuery
                          .regexp(
                            field = TestDocument.stringField,
                            value = s"${firstDocument.stringField.take(1)}.*${firstDocument.stringField.takeRight(1)}"
                          )
                          .caseInsensitiveTrue
                res <- Elasticsearch
                         .execute(ElasticRequest.search(firstSearchIndex, query))
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.contains(firstDocument)) && assert(res)(
                !Assertion.contains(secondDocumentCopy)
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("should with unsatisfying minimumShouldMatch") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(
                          matches(TestDocument.stringField, firstDocument.stringField),
                          matches(TestDocument.intField, firstDocument.intField + 1),
                          matches(TestDocument.doubleField, firstDocument.doubleField + 1)
                        ).minimumShouldMatch(2)
                res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
              } yield assert(res)(isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("should with percentage minimumShouldMatch") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(
                          matches(TestDocument.stringField, firstDocument.stringField),
                          matches(TestDocument.intField, firstDocument.intField),
                          matches(TestDocument.doubleField, firstDocument.doubleField + 1)
                        )
                // 67% of 3 clauses rounds down to 2 required clauses
                satisfyingRes <- Elasticsearch
                                   .execute(
                                     ElasticRequest.search(
                                       firstSearchIndex,
                                       query.minimumShouldMatch(MinimumShouldMatch.Percentage(67))
                                     )
                                   )
                                   .documentAs[TestDocument]
                // 100% of 3 clauses means all 3 clauses are required
                unsatisfyingRes <- Elasticsearch
                                     .execute(
                                       ElasticRequest.search(
                                         firstSearchIndex,
                                         query.minimumShouldMatch(MinimumShouldMatch.Percentage(100))
                                       )
                                     )
                                     .documentAs[TestDocument]
              } yield assert(satisfyingRes)(Assertion.contains(firstDocument)) && assert(unsatisfyingRes)(isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("should with combination minimumShouldMatch") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(
                          matches(TestDocument.stringField, firstDocument.stringField),
                          matches(TestDocument.intField, firstDocument.intField),
                          matches(TestDocument.doubleField, firstDocument.doubleField + 1)
                        )
                // with 3 clauses, only the condition with the highest threshold below 3 applies (3 - 1 = 2 required clauses),
                // while the first condition would require all 3 clauses
                satisfyingRes <- Elasticsearch
                                   .execute(
                                     ElasticRequest.search(
                                       firstSearchIndex,
                                       query.minimumShouldMatch(
                                         MinimumShouldMatch
                                           .Combination(
                                             MinimumShouldMatch.Condition(1, MinimumShouldMatch.Percentage(100))
                                           )
                                           .addCondition(MinimumShouldMatch.Condition(2, MinimumShouldMatch.Count(-1)))
                                       )
                                     )
                                   )
                                   .documentAs[TestDocument]
                // with 3 clauses, which is not above the threshold of 3, all 3 clauses are required
                unsatisfyingRes <- Elasticsearch
                                     .execute(
                                       ElasticRequest.search(
                                         firstSearchIndex,
                                         query.minimumShouldMatch(
                                           MinimumShouldMatch.Combination(
                                             MinimumShouldMatch.Condition(3, MinimumShouldMatch.Count(-1))
                                           )
                                         )
                                       )
                                     )
                                     .documentAs[TestDocument]
              } yield assert(satisfyingRes)(Assertion.contains(firstDocument)) && assert(unsatisfyingRes)(isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with inner hits")(
        test("nested query with inner hits") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query =
                  nested(path = TestDocument.subDocumentList, query = matchAll).innerHits
                result <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query))
                items  <- result.items
                res     =
                  items.map(_.innerHitAs[TestSubDocument]("subDocumentList")).collect { case Right(value) => value }
              } yield assert(res)(
                hasSameElements(List(firstDocument.subDocumentList, secondDocument.subDocumentList))
              ) && assert(items.map(_.id))(hasSameElements(List(firstDocumentId, secondDocumentId))) &&
                assert(items.map(_.index))(forall(equalTo(IndexName.unwrap(firstSearchIndex)))) &&
                assert(items.map(_.score))(forall(isSome(anything))) &&
                assert(
                  items.flatMap(item => item.innerHit("subDocumentList").toList.flatten.map(_.id -> item.id))
                )(forall(assertion("inner hit has the ID of its parent document") { case (child, parent) =>
                  child == parent
                }))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("search + aggregate with nested query with inner hits") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              query   = nested(path = TestDocument.subDocumentList, query = matchAll).innerHits
              result <- Elasticsearch.execute(
                          ElasticRequest.search(firstSearchIndex, query, maxAggregation("max", TestDocument.intField))
                        )
              items <- result.items
            } yield assert(items.map(_.innerHitAs[TestSubDocument]("subDocumentList").map(_.toList)))(
              equalTo(Chunk[Either[DecodingException, List[TestSubDocument]]](Right(document.subDocumentList)))
            )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("return the names of the queries that each hit and inner hit matched") {
          checkOnce(genTestDocument, genTestSubDocument) { (document, subDocument) =>
            val first = document.copy(
              stringField = "quick fox",
              subDocumentList = List(subDocument.copy(stringField = "red"), subDocument.copy(stringField = "blue"))
            )
            val second = document.copy(stringField = "quick dog", subDocumentList = Nil)
            val query  =
              must(combinedFields("quick", TestDocument.stringField).name("quick")).should(
                combinedFields("fox", TestDocument.stringField).name("fox"),
                nested(
                  path = TestDocument.subDocumentList,
                  query = combinedFields("red", TestSubDocument.stringField).name("red")
                ).innerHits
              )

            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .bulk(
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, DocumentId("1"), first),
                         ElasticRequest.upsert[TestDocument](firstSearchIndex, DocumentId("2"), second)
                       )
                       .refreshTrue
                   )
              items    <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).flatMap(_.items)
              streamed <- Elasticsearch.stream(ElasticRequest.search(firstSearchIndex, query)).runCollect
              unnamed  <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll)).flatMap(_.items)
              names     = items.map(item => item.id.toString -> item.matchedQueries.toSet).toMap
              inner     = items.flatMap(_.innerHit("subDocumentList")).flatten.map(_.matchedQueries)
            } yield assert(names.get("1"))(isSome(equalTo(Set("quick", "fox")))) &&
              assert(names.get("2"))(isSome(equalTo(Set("quick")))) &&
              assert(streamed.map(item => item.id.toString -> item.matchedQueries.toSet).toMap)(equalTo(names)) &&
              assert(inner)(equalTo(Chunk(Chunk("red")))) &&
              assert(unnamed.map(_.matchedQueries))(equalTo(Chunk(Chunk.empty[String], Chunk.empty[String])))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with collapse")(
        test("collapse search results on a keyword field and expand the groups with inner hits") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs = (1 to 5).map { i =>
                       ElasticRequest.create[TestDocument](
                         firstSearchIndex,
                         document.copy(stringField = s"group-${i % 2}", intField = i)
                       )
                     }
              _      <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              result <- Elasticsearch.execute(
                          ElasticRequest
                            .search(firstSearchIndex, matchAll)
                            .collapse(
                              collapse(TestDocument.stringField.keyword)
                                .innerHits(InnerHits().name("group").size(5))
                                .maxConcurrentGroupSearches(2)
                            )
                        )
              items <- result.items
            } yield assert(items.flatMap(_.documentAs[TestDocument].toOption).map(_.stringField))(
              hasSameElements(Chunk("group-0", "group-1"))
            ) && assert(items.map(_.innerHitAs[TestDocument]("group").map(_.map(_.intField).sorted)))(
              hasSameElements(
                Chunk[Either[DecodingException, Chunk[Int]]](Right(Chunk(2, 4)), Right(Chunk(1, 3, 5)))
              )
            )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("collapse search results on a numeric field and expand the groups with multiple inner hits") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs = (1 to 5).map { i =>
                       ElasticRequest.create[TestDocument](
                         firstSearchIndex,
                         document.copy(stringField = s"document-$i", intField = i % 2)
                       )
                     }
              _      <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              result <- Elasticsearch.execute(
                          ElasticRequest
                            .search(firstSearchIndex, matchAll)
                            .collapse(
                              collapse("intField")
                                .innerHits(InnerHits().name("first").size(1), InnerHits().name("all").size(5))
                            )
                        )
              items <- result.items
            } yield assert(items.flatMap(_.documentAs[TestDocument].toOption).map(_.intField))(
              hasSameElements(Chunk(0, 1))
            ) && assert(items.map(_.innerHit("first").map(_.size)))(equalTo(Chunk(Some(1), Some(1)))) &&
              assert(items.map(_.innerHit("all").map(_.size)))(hasSameElements(Chunk(Some(2), Some(3))))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("collapse search results with search after") {
          checkOnce(genTestDocument) { document =>
            val request =
              ElasticRequest
                .search(firstSearchIndex, matchAll)
                .collapse(collapse(TestDocument.stringField.keyword))
                .sort(sortBy(TestDocument.stringField.keyword))
                .size(2)

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs =
                (0 until 10).map { i =>
                  ElasticRequest.create[TestDocument](firstSearchIndex, document.copy(stringField = s"group-${i % 5}"))
                }
              _            <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              firstPage    <- Elasticsearch.execute(request)
              firstGroups  <- firstPage.documentAs[TestDocument].map(_.map(_.stringField))
              searchAfter  <- firstPage.lastSortValue
              secondGroups <- Elasticsearch
                                .execute(request.searchAfter(searchAfter.get))
                                .documentAs[TestDocument]
                                .map(_.map(_.stringField))
            } yield assert(firstGroups)(equalTo(Chunk("group-0", "group-1"))) &&
              assert(secondGroups)(equalTo(Chunk("group-2", "group-3")))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("PIT stream collapsed search results") {
          checkOnce(genTestDocument) { document =>
            val request =
              ElasticRequest
                .search(firstSearchIndex, matchAll)
                .collapse(collapse(TestDocument.stringField.keyword).innerHits(InnerHits().name("group").size(5)))
            val config = StreamConfig.SearchAfter.withPageSize(3)

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs =
                (0 until 30).map { i =>
                  ElasticRequest.create[TestDocument](firstSearchIndex, document.copy(stringField = s"group-${i % 10}"))
                }
              _          <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              ascending  <- Elasticsearch.stream(request, config).runCollect
              descending <-
                Elasticsearch
                  .stream(request.sort(sortBy(TestDocument.stringField.keyword).order(Desc)), config)
                  .runCollect
              groups = (0 until 10).map(i => s"group-$i")
            } yield assert(ascending.flatMap(_.documentAs[TestDocument].toOption).map(_.stringField))(
              equalTo(Chunk.fromIterable(groups))
            ) && assert(ascending.map(_.innerHit("group").map(_.size)))(forall(isSome(equalTo(3)))) &&
              assert(descending.flatMap(_.documentAs[TestDocument].toOption).map(_.stringField))(
                equalTo(Chunk.fromIterable(groups.reverse))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("stream collapsed search results with search after when the scroll API is configured") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs =
                (0 until 6).map { i =>
                  ElasticRequest.create[TestDocument](firstSearchIndex, document.copy(stringField = s"group-${i % 3}"))
                }
              _      <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              before <- openSearchContexts
              result <- Elasticsearch
                          .streamAs[TestDocument](
                            ElasticRequest
                              .search(firstSearchIndex, matchAll)
                              .collapse(collapse(TestDocument.stringField.keyword)),
                            StreamConfig.Scroll.withPageSize(2)
                          )
                          .runCollect
              after <- openSearchContexts
            } yield assert(result.map(_.stringField))(equalTo(Chunk("group-0", "group-1", "group-2"))) &&
              assert(after)(isLessThanEqualTo(before))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("stream every collapsed group once when slicing is configured") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs =
                (0 until 60).map { i =>
                  ElasticRequest.create[TestDocument](firstSearchIndex, document.copy(stringField = s"group-${i % 3}"))
                }
              _      <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              result <- Elasticsearch
                          .streamAs[TestDocument](
                            ElasticRequest
                              .search(firstSearchIndex, matchAll)
                              .collapse(collapse(TestDocument.stringField.keyword)),
                            StreamConfig.SearchAfter.withPageSize(2).withSlices(3)
                          )
                          .runCollect
            } yield assert(result.map(_.stringField))(equalTo(Chunk("group-0", "group-1", "group-2")))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with versioning")(
        test("return version, sequence number and primary term when requested") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              withVersioning <-
                Elasticsearch.execute(
                  ElasticRequest.search(firstSearchIndex, matchAll).seqNoPrimaryTerm(true).version(true)
                )
              withItems    <- withVersioning.items
              withoutItems <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll)).flatMap(_.items)
            } yield assert(withItems.map(item => (item.version, item.seqNo, item.primaryTerm)))(
              forall(assertion("all present") { case (v, s, p) => v.isDefined && s.isDefined && p.isDefined })
            ) && assert(withItems)(isNonEmpty) &&
              assert(withoutItems.map(item => (item.version, item.seqNo, item.primaryTerm)))(
                forall(equalTo((None, None, None)))
              )
          }
        },
        test("return version, sequence number and primary term in multi search when requested") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              res <- Elasticsearch.execute(
                       ElasticRequest.multiSearch(
                         ElasticRequest.search(firstSearchIndex, matchAll).seqNoPrimaryTerm(true).version(true),
                         ElasticRequest.search(firstSearchIndex, matchAll)
                       )
                     )
              results      <- res.results
              withItems    <- results(0).items
              withoutItems <- results(1).items
            } yield assert(
              withItems.map(item => (item.id, item.version.isDefined, item.seqNo.isDefined, item.primaryTerm.isDefined))
            )(
              equalTo(Chunk((documentId, true, true, true)))
            ) &&
              assert(withoutItems.map(item => (item.id, item.version, item.seqNo, item.primaryTerm)))(
                equalTo(Chunk((documentId, Option.empty[Long], Option.empty[Long], Option.empty[Long])))
              )
          }
        }
      ) @@ around(
        Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
        Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
      ) @@ shrinks(0),
      suite("search with execution parameters")(
        test("return the score explanation of each hit when requested") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              withExplanation <-
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll).explain(true)).flatMap(_.items)
              withoutExplanation <-
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll)).flatMap(_.items)
            } yield assert(withExplanation.map(item => (item.id, item.explanation.isDefined)))(
              equalTo(Chunk((documentId, true)))
            ) && assert(withoutExplanation.map(item => (item.id, item.explanation)))(
              equalTo(Chunk((documentId, Option.empty[Json])))
            )
          }
        },
        test("stop collecting documents on each shard after the given number when terminateAfter is set") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                request          = ElasticRequest.search(firstSearchIndex, matchAll).terminateAfter(1)
                result          <- Elasticsearch.execute(request)
                items           <- result.items
                terminatedEarly <- result.terminatedEarly
                aggregated      <-
                  Elasticsearch.execute(request.aggregate(maxAggregation("max", TestDocument.intField)))
                aggregatedTerminatedEarly <- aggregated.terminatedEarly
                notTerminated             <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll))
                notTerminatedEarly        <- notTerminated.terminatedEarly
              } yield assert(items)(hasSize(equalTo(1))) && assert(terminatedEarly)(isTrue) &&
                assert(aggregatedTerminatedEarly)(isTrue) && assert(notTerminatedEarly)(isFalse)
          }
        },
        test("return only the documents with at least the given score when minScore is set") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              below <-
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll).minScore(0.5)).flatMap(_.items)
              above <-
                Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll).minScore(1.5)).flatMap(_.items)
            } yield assert(below.map(_.id))(equalTo(Chunk(documentId))) && assert(above)(isEmpty)
          }
        },
        test("count the total hits accurately, up to a limit or not at all depending on trackTotalHits") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val request     = ElasticRequest.search(firstSearchIndex, matchAll)
              val aggregation = maxAggregation("max", TestDocument.intField)

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                default    <- Elasticsearch.execute(request).flatMap(_.totalHits)
                accurate   <- Elasticsearch.execute(request.trackTotalHits(true)).flatMap(_.totalHits)
                limited    <- Elasticsearch.execute(request.trackTotalHits(1)).flatMap(_.totalHits)
                untracked  <- Elasticsearch.execute(request.trackTotalHits(false)).flatMap(_.totalHits)
                aggregated <-
                  Elasticsearch.execute(request.aggregate(aggregation).trackTotalHits(1)).flatMap(_.totalHits)
              } yield assert(default)(isSome(equalTo(TotalHits(2, TotalHitsRelation.EqualTo)))) &&
                assert(accurate)(isSome(equalTo(TotalHits(2, TotalHitsRelation.EqualTo)))) &&
                assert(limited)(isSome(equalTo(TotalHits(1, TotalHitsRelation.GreaterThanOrEqualTo)))) &&
                assert(untracked)(isNone) &&
                assert(aggregated)(isSome(equalTo(TotalHits(1, TotalHitsRelation.GreaterThanOrEqualTo))))
          }
        },
        test("accept preference, search type, partial results and timeout parameters") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val request =
              ElasticRequest
                .search(firstSearchIndex, matchAll)
                .allowPartialSearchResults(false)
                .preference("_local")
                .searchType(SearchType.DfsQueryThenFetch)
                .timeout(Duration.ofSeconds(10))

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              search      <- Elasticsearch.execute(request).documentAs[TestDocument]
              aggregate   <- Elasticsearch.execute(request.aggregate(maxAggregation("max", TestDocument.intField)))
              aggregated  <- aggregate.documentAs[TestDocument]
              multiSearch <- Elasticsearch.execute(ElasticRequest.multiSearch(request, request.explain(true)))
              results     <- multiSearch.results
              explained   <- results(1).items
            } yield assert(search)(equalTo(Chunk(document))) &&
              assert(aggregated)(equalTo(Chunk(document))) &&
              assert(results)(hasSize(equalTo(2))) &&
              assert(explained.map(item => (item.id, item.explanation.isDefined)))(equalTo(Chunk((documentId, true))))
          }
        },
        test("stream a request with trackTotalHits, which is not allowed in a scroll") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val request = ElasticRequest.search(firstSearchIndex, matchAll).trackTotalHits(false)

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              scroll      <- Elasticsearch.stream(request, StreamConfig.Scroll).map(_.id).runCollect
              searchAfter <- Elasticsearch.stream(request, StreamConfig.SearchAfter).map(_.id).runCollect
            } yield assert(scroll)(equalTo(Chunk(documentId))) && assert(searchAfter)(equalTo(Chunk(documentId)))
          }
        },
        test("stream with preference, search type, partial results and timeout parameters") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val request =
              ElasticRequest
                .search(firstSearchIndex, matchAll)
                .allowPartialSearchResults(false)
                .preference("_local")
                .searchType(SearchType.DfsQueryThenFetch)
                .timeout(Duration.ofSeconds(10))

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](firstSearchIndex, documentId, document).refreshTrue
                   )
              scroll      <- Elasticsearch.stream(request, StreamConfig.Scroll).map(_.id).runCollect
              searchAfter <- Elasticsearch.stream(request, StreamConfig.SearchAfter).map(_.id).runCollect
            } yield assert(scroll)(equalTo(Chunk(documentId))) && assert(searchAfter)(equalTo(Chunk(documentId)))
          }
        },
        test("fail with an Elasticsearch error for an invalid preference") {
          assertZIO(
            Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, matchAll).preference("_invalid")).exit
          )(fails(isSubtype[ElasticHttpException](hasField("status", _.status, equalTo(400)))))
        }
      ) @@ around(
        Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
        Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
      ) @@ shrinks(0),
      suite("search with suggesters")(
        test("term suggester suggests corrections for each misspelled term") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _      <- indexSuggesterDocument(documentId, document)
              result <-
                Elasticsearch
                  .execute(
                    ElasticRequest
                      .search(suggesterIndex, matchAll)
                      .size(0)
                      .suggest(
                        termSuggester(name = "spelling", field = TestDocument.stringField, text = "quikc brwn fox")
                      )
                  )
                  .suggestion("spelling")
            } yield assert(result.map(_.map(entry => entry.text -> entry.options.map(_.text))))(
              isSome(equalTo(Chunk("quikc" -> Chunk("quick"), "brwn" -> Chunk("brown"), "fox" -> Chunk.empty[String])))
            ) && assert(result.flatMap(_.headOption).flatMap(_.options.headOption))(
              isSome(isSubtype[TermSuggestOption](hasField("freq", _.freq, equalTo(1L))))
            ) && assert(result.map(_.map(entry => (entry.offset, entry.length))))(
              isSome(equalTo(Chunk((0, 5), (6, 4), (11, 3))))
            )
          }
        },
        test("phrase suggester suggests a corrected phrase") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _      <- indexSuggesterDocument(documentId, document)
              result <-
                Elasticsearch
                  .execute(
                    ElasticRequest
                      .search(suggesterIndex, matchAll)
                      .size(0)
                      .suggest(
                        phraseSuggester(name = "phrase", field = "stringField", text = "quikc brown fox")
                          .highlight(preTag = "<em>", postTag = "</em>")
                          .size(1)
                      )
                  )
                  .suggestion("phrase")
              options = result.toList.flatMap(_.flatMap(_.options))
            } yield assert(result.map(_.map(_.text)))(isSome(equalTo(Chunk("quikc brown fox")))) &&
              assert(options.map(_.text))(equalTo(List("quick brown fox"))) &&
              assert(options.collect { case option: PhraseSuggestOption => option.highlighted })(
                equalTo(List(Some("<em>quick</em> brown fox")))
              )
          }
        },
        test("completion suggester suggests completions with their documents") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              indexed <- indexSuggesterDocument(documentId, document)
              result  <-
                Elasticsearch.execute(
                  ElasticRequest
                    .search(suggesterIndex, matchAll)
                    .size(0)
                    .suggest(
                      completionSuggester(name = "exact", field = "stringField.completion", prefix = "quick b"),
                      completionSuggester(name = "fuzzy", field = "stringField.completion", prefix = "qiuck")
                        .fuzziness(Fuzziness.Auto)
                        .skipDuplicates(true)
                        .size(5),
                      completionSuggester(name = "none", field = "stringField.completion", prefix = "slow")
                    )
                )
              exact <- result.suggestion("exact")
              fuzzy <- result.suggestion("fuzzy")
              none  <- result.suggestion("none")
              option = exact.flatMap(_.headOption).flatMap(_.options.headOption)
            } yield assert(exact.map(_.map(_.text)))(isSome(equalTo(Chunk("quick b")))) &&
              assert(option.map(_.text))(isSome(equalTo("quick brown fox"))) &&
              assert(option)(
                isSome(
                  isSubtype[CompletionSuggestOption](
                    hasField[CompletionSuggestOption, (String, DocumentId)](
                      "doc",
                      o => (o.index, o.id),
                      equalTo((IndexName.unwrap(suggesterIndex), documentId))
                    ) &&
                      hasField(
                        "document",
                        _.documentAs[TestDocument].map(d => withoutVectors(Chunk(d))),
                        isRight(equalTo(withoutVectors(Chunk(indexed))))
                      )
                  )
                )
              ) &&
              assert(fuzzy.map(_.flatMap(_.options.map(_.text))))(isSome(equalTo(Chunk("quick brown fox")))) &&
              assert(none.map(_.flatMap(_.options)))(isSome(isEmpty))
          }
        },
        test("suggestions are returned by search + aggregate and multi search") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val suggester = termSuggester(name = "spelling", field = "stringField", text = "quikc")
            val request   = ElasticRequest.search(suggesterIndex, matchAll).suggest(suggester)

            for {
              _                  <- indexSuggesterDocument(documentId, document)
              searchAndAggregate <-
                Elasticsearch
                  .execute(request.aggregate(maxAggregation(name = "maxInt", field = TestDocument.intField)))
                  .suggestions
              multiSearch         <- Elasticsearch.execute(ElasticRequest.multiSearch(request)).flatMap(_.results)
              multiSearchSuggests <- ZIO.foreach(multiSearch)(_.suggestions)
              expected             = Map("spelling" -> Chunk("quick"))
            } yield assert(searchAndAggregate.map { case (name, entries) =>
              name -> entries.flatMap(_.options.map(_.text))
            })(
              equalTo(expected)
            ) && assert(multiSearchSuggests.map(_.map { case (name, entries) =>
              name -> entries.flatMap(_.options.map(_.text))
            }))(equalTo(Chunk(expected)))
          }
        },
        test("streaming a search ignores its suggesters") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val request =
              ElasticRequest
                .search(suggesterIndex, matchAll)
                .suggest(termSuggester(name = "spelling", field = "stringField", text = "quikc"))

            for {
              indexed <- indexSuggesterDocument(documentId, document)
              scroll  <- Elasticsearch.streamAs[TestDocument](request).runCollect
              pit     <- Elasticsearch.streamAs[TestDocument](request, StreamConfig.SearchAfter).runCollect
            } yield assert(withoutVectors(scroll))(equalTo(withoutVectors(Chunk(indexed)))) &&
              assert(withoutVectors(pit))(equalTo(withoutVectors(Chunk(indexed))))
          }
        },
        test(
          "fails with an Elasticsearch error when a completion suggester targets a field that is not a completion field"
        ) {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _      <- indexSuggesterDocument(documentId, document)
              result <-
                Elasticsearch
                  .execute(
                    ElasticRequest
                      .search(suggesterIndex, matchAll)
                      .suggest(completionSuggester(name = "songs", field = TestDocument.stringField, prefix = "qui"))
                  )
                  .exit
            } yield assert(result)(
              fails(
                isSubtype[ElasticHttpException](
                  hasField[ElasticHttpException, Int]("status", _.status, equalTo(400)) &&
                    hasField[ElasticHttpException, Chunk[Option[String]]](
                      "rootCause",
                      _.rootCause.map(_.reason),
                      Assertion.exists(isSome(containsString("is not a completion suggest field")))
                    )
                )
              )
            )
          }
        }
      ) @@ around(
        Elasticsearch.execute(
          ElasticRequest.createIndex(
            suggesterIndex,
            """
              |{
              |  "mappings": {
              |    "properties": {
              |      "stringField": {
              |        "type": "text",
              |        "fields": {
              |          "completion": {
              |            "type": "completion"
              |          }
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin
          )
        ),
        Elasticsearch.execute(ElasticRequest.deleteIndex(suggesterIndex)).orDie
      ) @@ shrinks(0),
      suite("search with highlights")(
        test("highlight") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(matches("stringField", firstDocument.stringField))
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest.search(firstSearchIndex, query).highlights(highlight("stringField"))
                  )
                items <- res.items
              } yield assert(items.map(_.highlight("stringField")))(
                hasSameElements(List(Some(Chunk(s"<em>${firstDocument.stringField}</em>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("inner hit highlight") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                  )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = nested(
                          path = TestDocument.subDocumentList,
                          query = must(
                            matches(
                              TestSubDocument.stringField,
                              secondDocument.subDocumentList.headOption.map(_.stringField).getOrElse("foo")
                            )
                          )
                        ).innerHits(
                          InnerHits().highlights(highlight(TestSubDocument.stringField))
                        )
                result <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query))
                items  <- result.items
                res     = items
                        .flatMap(_.innerHit("subDocumentList"))
                        .flatten
                        .flatMap(_.highlight("subDocumentList.stringField"))
                        .flatten
              } yield assert(res)(
                Assertion.contains(
                  secondDocument.subDocumentList.headOption
                    .map(doc => s"<em>${doc.stringField}</em>")
                    .getOrElse("<em>foo</em>")
                )
              )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("highlight with field accessor") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(matches("stringField", firstDocument.stringField))
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest.search(firstSearchIndex, query).highlights(highlight(TestDocument.stringField))
                  )
                items <- res.items
              } yield assert(items.map(_.highlight(TestDocument.stringField)))(
                hasSameElements(List(Some(Chunk(s"<em>${firstDocument.stringField}</em>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("highlights map") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(matches("stringField", firstDocument.stringField))
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest.search(firstSearchIndex, query).highlights(highlight("stringField"))
                  )
                items <- res.items
              } yield assert(items.map(_.highlights))(
                hasSameElements(List(Some(Map("stringField" -> Chunk(s"<em>${firstDocument.stringField}</em>")))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("highlight with global config") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(matches("stringField", firstDocument.stringField))
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .search(firstSearchIndex, query)
                      .highlights(
                        highlight(TestDocument.stringField)
                          .withGlobalConfig("pre_tags", Arr(Str("<ul>")))
                          .withGlobalConfig("post_tags", Arr(Str("</ul>")))
                      )
                  )
                items <- res.items
              } yield assert(items.map(_.highlight(TestDocument.stringField)))(
                hasSameElements(List(Some(Chunk(s"<ul>${firstDocument.stringField}</ul>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("highlight with local config overwriting global") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = should(matches("stringField", firstDocument.stringField))
                res  <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .search(firstSearchIndex, query)
                      .highlights(
                        highlight(
                          TestDocument.stringField,
                          config = Map("pre_tags" -> Arr(Str("<ol>")), "post_tags" -> Arr(Str("</ol>")))
                        )
                          .withGlobalConfig("pre_tags", Arr(Str("<ul>")))
                          .withGlobalConfig("post_tags", Arr(Str("</ul>")))
                      )
                  )
                items <- res.items
              } yield assert(items.map(_.highlight(TestDocument.stringField)))(
                hasSameElements(List(Some(Chunk(s"<ol>${firstDocument.stringField}</ol>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ),
      suite("search with sorting")(
        test("sort by descending age and ascending date") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val firstDocumentWithFixedIntField =
                firstDocument.copy(intField = 30, dateField = LocalDate.parse("1993-12-05"))
              val secondDocumentWithFixedIntField =
                secondDocument.copy(intField = 36, dateField = LocalDate.parse("1987-12-05"))
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentWithFixedIntField)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           firstSearchIndex,
                           secondDocumentId,
                           secondDocumentWithFixedIntField
                         )
                         .refreshTrue
                     )
                query = range(TestDocument.intField).gte(20)
                res  <- Elasticsearch
                         .execute(
                           ElasticRequest
                             .search(firstSearchIndex, query)
                             .sort(
                               sortBy(TestDocument.intField).order(Desc),
                               sortBy(TestDocument.dateField).order(Asc).format("strict_date_optional_time_nanos")
                             )
                         )
                         .documentAs[TestDocument]
              } yield assert(res)(
                equalTo(Chunk(secondDocumentWithFixedIntField, firstDocumentWithFixedIntField))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("sort by script ascending") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstEmployee, secondDocumentId, secondEmployee) =>
              val firstDocumentWithFixedIntField =
                firstEmployee.copy(intField = 30, dateField = LocalDate.parse("1993-12-05"))
              val secondDocumentWithFixedIntField =
                secondEmployee.copy(intField = 36, dateField = LocalDate.parse("1987-12-05"))
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocumentWithFixedIntField)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           firstSearchIndex,
                           secondDocumentId,
                           secondDocumentWithFixedIntField
                         )
                         .refreshTrue
                     )
                query = range(TestDocument.intField).gte(20)
                res  <-
                  Elasticsearch
                    .execute(
                      ElasticRequest
                        .search(firstSearchIndex, query)
                        .sort(sortBy(Script("doc['intField'].value").lang(Painless), NumberType).order(Asc))
                    )
                    .documentAs[TestDocument]
              } yield assert(res)(
                equalTo(Chunk(firstDocumentWithFixedIntField, secondDocumentWithFixedIntField))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("sort descending with max mode") {
          checkOnce(genDocumentId, genTestSubDocument, genDocumentId, genTestSubDocument) {
            (firstDocumentId, firstSubDocument, secondDocumentId, secondSubDocument) =>
              val firstSubDocumentWithFixedIntList  = firstSubDocument.copy(intFieldList = List(11, 4, 37))
              val secondSubDocumentWithFixedIntList = secondSubDocument.copy(intFieldList = List(30, 29, 35))
              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestSubDocument](firstSearchIndex, firstDocumentId, firstSubDocumentWithFixedIntList)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestSubDocument](
                           firstSearchIndex,
                           secondDocumentId,
                           secondSubDocumentWithFixedIntList
                         )
                         .refreshTrue
                     )
                query = matchAll
                res  <- Elasticsearch
                         .execute(
                           ElasticRequest
                             .search(firstSearchIndex, query)
                             .sort(sortBy(TestSubDocument.intFieldList).mode(Max).order(Desc))
                         )
                         .documentAs[TestSubDocument]
              } yield assert(res)(
                equalTo(Chunk(firstSubDocumentWithFixedIntList, secondSubDocumentWithFixedIntList))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with scroll API")(
        test("range query") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              val sink: Sink[Throwable, Item, Nothing, Chunk[Item]] = ZSink.collectAll[Item]

              for {
                _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](firstSearchIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](firstSearchIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                query = range(TestDocument.doubleField).gte(100.0)
                res  <- Elasticsearch.stream(ElasticRequest.search(firstSearchIndex, query)).run(sink)
              } yield assert(res)(isNonEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("range query with multiple pages") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, Item, Nothing, Chunk[Item]] = ZSink.collectAll[Item]

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 203).map { _ =>
                       ElasticRequest.create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.doubleField).gte(100.0)
              res  <- Elasticsearch
                       .stream(
                         ElasticRequest.search(secondSearchIndex, query)
                       )
                       .run(sink)
            } yield assert(res)(hasSize(equalTo(204)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("range query with multiple pages and return type") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, TestDocument, Nothing, Chunk[TestDocument]] =
              ZSink.collectAll[TestDocument]

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 200).map { _ =>
                       ElasticRequest.create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.doubleField).gte(100.0)
              res  <- Elasticsearch
                       .streamAs[TestDocument](ElasticRequest.search(secondSearchIndex, query))
                       .run(sink)
            } yield assert(res)(hasSize(equalTo(201)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("scroll stream respects source filtering and highlights") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 24).map { _ =>
                       ElasticRequest.create[TestDocument](secondSearchIndex, document.copy(stringField = "streaming"))
                     }
              _   <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              res <- Elasticsearch
                       .stream(
                         ElasticRequest
                           .search(secondSearchIndex, matches(TestDocument.stringField, "streaming"))
                           .includes(TestDocument.stringField)
                           .highlights(highlight(TestDocument.stringField)),
                         StreamConfig.Scroll.withPageSize(7)
                       )
                       .runCollect
            } yield assert(res)(hasSize(equalTo(25))) &&
              assert(res.map(_.raw).distinct)(equalTo(Chunk(Obj("stringField" -> Str("streaming"))))) &&
              assert(res.map(_.highlight(TestDocument.stringField)).distinct)(
                equalTo(Chunk(Some(Chunk("<em>streaming</em>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("scroll stream releases the scroll context once completed or terminated early") {
          checkOnce(genTestDocument) { document =>
            val request = ElasticRequest.search(secondSearchIndex, matchAll)
            val config  = StreamConfig.Scroll.withPageSize(10)

            for {
              _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs              = (0 to 24).map(_ => ElasticRequest.create[TestDocument](secondSearchIndex, document))
              _                <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              before           <- openSearchContexts
              all              <- Elasticsearch.stream(request, config).runCollect
              afterCompletion  <- openSearchContexts
              first            <- Elasticsearch.stream(request, config).take(1).runCollect
              afterTermination <- openSearchContexts
            } yield assert(all)(hasSize(equalTo(25))) &&
              assert(first)(hasSize(equalTo(1))) &&
              assert(afterCompletion)(isLessThanEqualTo(before)) &&
              assert(afterTermination)(isLessThanEqualTo(before))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("sliced stream returns every document once and releases every scroll context") {
          checkOnce(genTestDocument) { document =>
            val request = ElasticRequest.search(secondSearchIndex, matchAll)
            val config  = StreamConfig.Scroll.withPageSize(20).withSlices(3)

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 until 204).map { i =>
                       ElasticRequest.create[TestDocument](secondSearchIndex, document.copy(intField = i))
                     }
              _                <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              before           <- openSearchContexts
              res              <- Elasticsearch.streamAs[TestDocument](request, config).runCollect
              afterCompletion  <- openSearchContexts
              firstTen         <- Elasticsearch.streamAs[TestDocument](request, config).take(10).runCollect
              afterTermination <- openSearchContexts
            } yield assert(res.map(_.intField).sorted)(equalTo(Chunk.fromIterable(0 until 204))) &&
              assert(firstTen)(hasSize(equalTo(10))) &&
              assert(afterCompletion)(isLessThanEqualTo(before)) &&
              assert(afterTermination)(isLessThanEqualTo(before))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("empty stream") {
          val sink: Sink[Throwable, Item, Nothing, Chunk[Item]] = ZSink.collectAll[Item]

          for {
            _    <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
            query = range(TestDocument.doubleField).gte(100.0)
            res  <- Elasticsearch.stream(ElasticRequest.search(firstSearchIndex, query)).run(sink)
          } yield assert(res)(hasSize(equalTo(0)))
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with PIT")(
        test("PIT stream results") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, Item, Nothing, Chunk[Item]] =
              ZSink.collectAll[Item]

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 200).map { _ =>
                       ElasticRequest.create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.doubleField).gte(100.0)
              res  <- Elasticsearch
                       .stream(ElasticRequest.search(secondSearchIndex, query), StreamConfig.SearchAfter)
                       .run(sink)
            } yield assert(res)(hasSize(equalTo(201)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("PIT stream with custom page size and keep alive") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, Item, Nothing, Chunk[Item]] =
              ZSink.collectAll[Item]

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 200).map { _ =>
                       ElasticRequest.create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.doubleField).gte(100.0)
              res  <- Elasticsearch
                       .stream(
                         ElasticRequest.search(secondSearchIndex, query),
                         StreamConfig.SearchAfter.withPageSize(40).keepAliveFor(2.minutes)
                       )
                       .run(sink)
            } yield assert(res)(hasSize(equalTo(201)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("fail when a document of a typed stream cannot be decoded") {
          checkOnce(genTestDocument) { document =>
            val request = ElasticRequest.search(secondSearchIndex, matchAll)

            for {
              _         <- Elasticsearch.execute(ElasticRequest.create(secondSearchIndex, document).refreshTrue)
              scroll    <- Elasticsearch.streamAs[TestSubDocument](request).runCollect.exit
              pit       <- Elasticsearch.streamAs[TestSubDocument](request, StreamConfig.SearchAfter).runCollect.exit
              isDecoding = fails(isSubtype[DecodingException](assertException("Could not parse the document")))
            } yield assert(scroll)(isDecoding) && assert(pit)(isDecoding)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("PIT stream as specific type") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, TestDocument, Nothing, Chunk[TestDocument]] =
              ZSink.collectAll[TestDocument]

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 200).map { _ =>
                       ElasticRequest.create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.doubleField).gte(100.0)
              res  <- Elasticsearch
                       .streamAs[TestDocument](
                         ElasticRequest.search(secondSearchIndex, query),
                         StreamConfig.SearchAfter
                       )
                       .run(sink)
            } yield assert(res)(hasSize(equalTo(201)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("PIT stream respects source filtering and highlights") {
          checkOnce(genTestDocument) { document =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 to 24).map { _ =>
                       ElasticRequest.create[TestDocument](secondSearchIndex, document.copy(stringField = "streaming"))
                     }
              _   <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              res <- Elasticsearch
                       .stream(
                         ElasticRequest
                           .search(secondSearchIndex, matches(TestDocument.stringField, "streaming"))
                           .includes(TestDocument.stringField)
                           .highlights(highlight(TestDocument.stringField)),
                         StreamConfig.SearchAfter.withPageSize(7)
                       )
                       .runCollect
            } yield assert(res)(hasSize(equalTo(25))) &&
              assert(res.map(_.raw).distinct)(equalTo(Chunk(Obj("stringField" -> Str("streaming"))))) &&
              assert(res.map(_.highlight(TestDocument.stringField)).distinct)(
                equalTo(Chunk(Some(Chunk("<em>streaming</em>"))))
              )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("PIT stream releases the point in time once completed or terminated early") {
          checkOnce(genTestDocument) { document =>
            val request = ElasticRequest.search(secondSearchIndex, matchAll)
            val config  = StreamConfig.SearchAfter.withPageSize(10)

            for {
              _                <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs              = (0 to 24).map(_ => ElasticRequest.create[TestDocument](secondSearchIndex, document))
              _                <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              before           <- openSearchContexts
              all              <- Elasticsearch.stream(request, config).runCollect
              afterCompletion  <- openSearchContexts
              first            <- Elasticsearch.stream(request, config).take(1).runCollect
              afterTermination <- openSearchContexts
            } yield assert(all)(hasSize(equalTo(25))) &&
              assert(first)(hasSize(equalTo(1))) &&
              assert(afterCompletion)(isLessThanEqualTo(before)) &&
              assert(afterTermination)(isLessThanEqualTo(before))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("sliced PIT stream returns every document once and releases the point in time") {
          checkOnce(genTestDocument) { document =>
            val request = ElasticRequest.search(secondSearchIndex, matchAll)
            val config  = StreamConfig.SearchAfter.withPageSize(20).withSlices(3)

            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              reqs = (0 until 204).map { i =>
                       ElasticRequest.create[TestDocument](secondSearchIndex, document.copy(intField = i))
                     }
              _                <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              before           <- openSearchContexts
              res              <- Elasticsearch.streamAs[TestDocument](request, config).runCollect
              afterCompletion  <- openSearchContexts
              firstTen         <- Elasticsearch.streamAs[TestDocument](request, config).take(10).runCollect
              afterTermination <- openSearchContexts
            } yield assert(res.map(_.intField).sorted)(equalTo(Chunk.fromIterable(0 until 204))) &&
              assert(firstTen)(hasSize(equalTo(10))) &&
              assert(afterCompletion)(isLessThanEqualTo(before)) &&
              assert(afterTermination)(isLessThanEqualTo(before))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        ),
        test("PIT empty stream") {
          checkOnce(genTestDocument) { document =>
            def sink: Sink[Throwable, Item, Nothing, Chunk[Item]] =
              ZSink.collectAll[Item]

            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(secondSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .create[TestDocument](
                         secondSearchIndex,
                         document.copy(stringField = Random.alphanumeric.take(5).mkString, doubleField = 150)
                       )
                       .refreshTrue
                   )
              query = range(TestDocument.doubleField).gte(200.0)
              res  <- Elasticsearch
                       .stream(ElasticRequest.search(secondSearchIndex, query), StreamConfig.SearchAfter)
                       .run(sink)
            } yield assert(res)(isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(secondSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(secondSearchIndex)).orDie
        )
      ) @@ shrinks(0),
      suite("search with SearchAfter")(
        test("search after with ascending sort") {
          checkOnce(genTestDocument) { firstDocument =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs = (0 to 100).map { i =>
                       ElasticRequest.create[TestDocument](
                         firstSearchIndex,
                         firstDocument.copy(stringField = Random.alphanumeric.take(5).mkString, intField = i)
                       )
                     }
              _    <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query = range(TestDocument.intField).gte(10)
              res  <- Elasticsearch
                       .execute(
                         ElasticRequest
                           .search(firstSearchIndex, query)
                           .size(10)
                           .sort(
                             sortBy(TestDocument.intField).order(Asc)
                           )
                       )
              sa   <- res.lastSortValue
              res2 <- Elasticsearch
                        .execute(
                          ElasticRequest
                            .search(firstSearchIndex, query)
                            .searchAfter(sa.get)
                            .size(10)
                            .sort(
                              sortBy(TestDocument.intField).order(Asc)
                            )
                        )
                        .documentAs[TestDocument]
            } yield assert(res2.map(_.intField))(
              equalTo(Chunk.fromIterable(20 to 29))
            )
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ shrinks(0),
        test("search after is kept when aggregation is added to search request") {
          checkOnce(genTestDocument) { firstDocument =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              reqs = (0 to 100).map { i =>
                       ElasticRequest.create[TestDocument](
                         firstSearchIndex,
                         firstDocument.copy(stringField = Random.alphanumeric.take(5).mkString, intField = i)
                       )
                     }
              _          <- Elasticsearch.execute(ElasticRequest.bulk(reqs: _*).refreshTrue)
              query       = range(TestDocument.intField).gte(10)
              aggregation = maxAggregation(name = "aggregationInt", field = TestDocument.intField)
              res        <- Elasticsearch
                       .execute(
                         ElasticRequest
                           .search(firstSearchIndex, query)
                           .size(10)
                           .sort(
                             sortBy(TestDocument.intField).order(Asc)
                           )
                       )
              sa   <- res.lastSortValue
              res2 <- Elasticsearch
                        .execute(
                          ElasticRequest
                            .search(firstSearchIndex, query)
                            .searchAfter(sa.get)
                            .size(10)
                            .sort(
                              sortBy(TestDocument.intField).order(Asc)
                            )
                            .aggregate(aggregation)
                        )
              docs <- res2.documentAs[TestDocument]
              max  <- res2.asMaxAggregation("aggregationInt")
            } yield assert(docs.map(_.intField))(
              equalTo(Chunk.fromIterable(20 to 29))
            ) && assert(max.flatMap(_.value))(isSome(equalTo(100.0)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ) @@ shrinks(0)
      ),
      suite("deleting by query")(
        test("delete all matched documents") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument, thirdDocumentId, thirdDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           deleteByQueryIndex,
                           firstDocumentId,
                           firstDocument.copy(doubleField = 150)
                         )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           deleteByQueryIndex,
                           secondDocumentId,
                           secondDocument.copy(doubleField = 350)
                         )
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](
                           deleteByQueryIndex,
                           thirdDocumentId,
                           thirdDocument.copy(doubleField = 400)
                         )
                         .refreshTrue
                     )
                deleteQuery = range(TestDocument.doubleField).gte(300.0)
                _          <- Elasticsearch
                       .execute(ElasticRequest.deleteByQuery(deleteByQueryIndex, deleteQuery).refreshTrue)
                res <- Elasticsearch
                         .execute(ElasticRequest.search(deleteByQueryIndex, matchAll))
                         .documentAs[TestDocument]
              } yield assert(res)(hasSameElements(List(firstDocument.copy(doubleField = 150))))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(deleteByQueryIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(deleteByQueryIndex)).orDie
        ),
        test("return counts of deleted documents") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstDocumentId, firstDocument, secondDocumentId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.upsert[TestDocument](deleteByQueryIndex, firstDocumentId, firstDocument)
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .upsert[TestDocument](deleteByQueryIndex, secondDocumentId, secondDocument)
                         .refreshTrue
                     )
                res <- Elasticsearch.execute(ElasticRequest.deleteByQuery(deleteByQueryIndex, matchAll).refreshTrue)
              } yield assert((res.total, res.deleted, res.versionConflicts))(equalTo((2L, 2L, 0L)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(deleteByQueryIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(deleteByQueryIndex)).orDie
        ),
        test("fail with ElasticHttpException for missing index") {
          checkOnce(genIndexName) { missingIndex =>
            assertZIO(Elasticsearch.execute(ElasticRequest.deleteByQuery(missingIndex, matchAll)).exit)(
              fails(
                isSubtype[ElasticHttpException](
                  hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                    hasField[ElasticHttpException, Option[String]](
                      "type",
                      _.`type`,
                      isSome(equalTo("index_not_found_exception"))
                    ) &&
                    hasField[ElasticHttpException, Option[String]](
                      "index",
                      _.index,
                      isSome(equalTo(IndexName.unwrap(missingIndex)))
                    ) &&
                    hasField[ElasticHttpException, Chunk[String]](
                      "rootCause",
                      _.rootCause.map(_.`type`),
                      equalTo(Chunk("index_not_found_exception"))
                    )
                )
              )
            )
          }
        }
      ),
      suite("bulk")(
        test("succeed without items when there are no requests") {
          for {
            res <- Elasticsearch.execute(ElasticRequest.bulk(index))
          } yield assert(res.items)(Assertion.isEmpty) && assert(res.errors)(isFalse)
        },
        test("execute bulk query") {
          checkOnce(genDocumentId, genDocumentId, genDocumentId, genTestDocument) {
            (firstDocumentId, secondDocumentId, thirdDocumentId, document) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .create[TestDocument](index, firstDocumentId, document.copy(stringField = "randomIdString"))
                     )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest
                      .create[TestDocument](index, secondDocumentId, document.copy(stringField = "randomIdString2"))
                      .refreshTrue
                  )
                req1 = ElasticRequest.create[TestDocument](index, thirdDocumentId, document)
                req2 = ElasticRequest.create[TestDocument](index, document.copy(stringField = "randomIdString3"))
                req3 = ElasticRequest.upsert[TestDocument](index, firstDocumentId, document.copy(doubleField = 3000))
                req4 = ElasticRequest.deleteById(index, secondDocumentId)
                req5 = ElasticRequest.update[TestDocument](index, thirdDocumentId, document.copy(intField = 100))
                req6 = ElasticRequest.updateByScript(
                         index,
                         firstDocumentId,
                         Script("ctx._source.intField = params['factor']").params("factor" -> 100)
                       )
                req7 =
                  ElasticRequest
                    .update[TestDocument](index, DocumentId("invalid-document-id"), document.copy(intField = 100))
                res <-
                  Elasticsearch.execute(ElasticRequest.bulk(req1, req2, req3, req4, req5, req6, req7).refreshTrue)
                doc1 <- Elasticsearch.execute(ElasticRequest.getById(index, firstDocumentId)).documentAs[TestDocument]
                doc2 <- Elasticsearch.execute(ElasticRequest.getById(index, secondDocumentId)).documentAs[TestDocument]
                doc3 <- Elasticsearch.execute(ElasticRequest.getById(index, thirdDocumentId)).documentAs[TestDocument]
              } yield assert(res.items.size)(equalTo(7)) &&
                assert(res.items.map(_.error.isDefined))(
                  equalTo(Chunk(false, false, false, false, false, false, true))
                ) &&
                assert(res.items(6).status)(equalTo(Some(404))) &&
                assert(res.items(6).error.map(_.`type`))(equalTo(Some("document_missing_exception"))) &&
                assert(doc3)(isSome(equalTo(document.copy(intField = 100)))) &&
                assert(doc2)(isNone) && assert(doc1)(
                  isSome(equalTo(document.copy(doubleField = 3000, intField = 100)))
                )
          }
        },
        test("execute bulk update or create") {
          checkOnce(genDocumentId, genDocumentId, genTestDocument, genTestDocument) {
            (firstDocumentId, secondDocumentId, firstDocument, secondDocument) =>
              for {
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .bulk(
                             ElasticRequest
                               .update[TestDocument](index, firstDocumentId, firstDocument.copy(intField = 100))
                               .orCreate(firstDocument),
                             ElasticRequest
                               .updateByScript(
                                 index,
                                 secondDocumentId,
                                 Script("ctx._source.intField += params['factor']").params("factor" -> 2)
                               )
                               .orCreate(secondDocument)
                           )
                           .refreshTrue
                       )
                doc1 <- Elasticsearch.execute(ElasticRequest.getById(index, firstDocumentId)).documentAs[TestDocument]
                doc2 <- Elasticsearch.execute(ElasticRequest.getById(index, secondDocumentId)).documentAs[TestDocument]
              } yield assert(res.items.map(_.error.isDefined))(equalTo(Chunk(false, false))) &&
                assert(doc1)(isSome(equalTo(firstDocument))) &&
                assert(doc2)(isSome(equalTo(secondDocument)))
          }
        },
        test("execute bulk request with special characters in document id and routing") {
          checkOnce(genTestDocument, genTestDocument) { (firstDocument, secondDocument) =>
            val firstDocumentId  = DocumentId("id-with-\"quote\"-and-\\backslash")
            val secondDocumentId = DocumentId("id\",\"_index\":\"other")
            val routing          = Routing("routing-with-\"quote\"-and-\\backslash")
            for {
              res <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.create[TestDocument](index, firstDocumentId, firstDocument).routing(routing),
                           ElasticRequest.upsert[TestDocument](index, secondDocumentId, secondDocument)
                         )
                         .refreshTrue
                     )
              doc1 <- Elasticsearch
                        .execute(ElasticRequest.getById(index, firstDocumentId).routing(routing))
                        .documentAs[TestDocument]
              doc2 <- Elasticsearch.execute(ElasticRequest.getById(index, secondDocumentId)).documentAs[TestDocument]
            } yield assert(res.items.map(_.error.isDefined))(equalTo(Chunk(false, false))) &&
              assert(doc1)(isSome(equalTo(firstDocument))) &&
              assert(doc2)(isSome(equalTo(secondDocument)))
          }
        }
      ),
      suite("updating document")(
        test("return Noop when the document does not change") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _      <- Elasticsearch.execute(ElasticRequest.upsert(index, documentId, document))
              first  <- Elasticsearch.execute(ElasticRequest.update(index, documentId, document.copy(intField = -1)))
              second <- Elasticsearch.execute(ElasticRequest.update(index, documentId, document.copy(intField = -1)))
            } yield assert(first)(equalTo(UpdateOutcome.Updated)) && assert(second)(equalTo(UpdateOutcome.Noop))
          }
        },
        test("update with script") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val intField = document.intField
            val factor   = 2
            for {
              _ <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              _ <- Elasticsearch.execute(
                     ElasticRequest.updateByScript(
                       index,
                       documentId,
                       Script("ctx._source.intField += params['factor']").params("factor" -> factor)
                     )
                   )
              doc <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(doc)(isSome(equalTo(document.copy(intField = intField + factor))))
          }
        },
        test("update with script params that are not strings or numbers") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val script =
              Script("ctx._source.booleanField = params['flag']; ctx._source.intField = params['ids'].size()")
                .params("flag" -> !document.booleanField, "ids" -> List(1, 2, 3))
            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, document))
              _   <- Elasticsearch.execute(ElasticRequest.updateByScript(index, documentId, script))
              doc <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(doc)(isSome(equalTo(document.copy(booleanField = !document.booleanField, intField = 3))))
          }
        },
        test("create if not exists") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .updateByScript(
                         index,
                         documentId,
                         Script("ctx._source.intField += params['factor']").params("factor" -> 2)
                       )
                       .orCreate(document)
                   )
              doc <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(doc)(isSome(equalTo(document)))
          }
        },
        test("update with doc") {
          checkOnce(genDocumentId, genTestDocument, genTestDocument) { (documentId, firstDocument, secondDocument) =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](index, documentId, firstDocument))
              _   <- Elasticsearch.execute(ElasticRequest.update[TestDocument](index, documentId, secondDocument))
              doc <- Elasticsearch.execute(ElasticRequest.getById(index, documentId)).documentAs[TestDocument]
            } yield assert(doc)(isSome(equalTo(secondDocument)))
          }
        }
      ),
      suite("updating by query")(
        test("update with script only") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val stringField = "StringField"
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(updateByQueryIndex, matchAll).refreshTrue)
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](updateByQueryIndex, documentId, document).refreshTrue
                   )
              updateRes <-
                Elasticsearch.execute(
                  ElasticRequest
                    .updateAllByQuery(
                      updateByQueryIndex,
                      Script("ctx._source['stringField'] = params['str']").params("str" -> stringField)
                    )
                    .refreshTrue
                )
              doc <-
                Elasticsearch.execute(ElasticRequest.getById(updateByQueryIndex, documentId)).documentAs[TestDocument]
            } yield assert(updateRes)(
              equalTo(
                UpdateByQueryResult(took = updateRes.took, total = 1, updated = 1, deleted = 0, versionConflicts = 0)
              )
            ) && assert(doc)(isSome(equalTo(document.copy(stringField = stringField))))
          }
        },
        test("update with script and query") {
          checkOnce(genDocumentId, genTestDocument) { (documentId, document) =>
            val newDocument = document.copy(stringField = "StringField")
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(updateByQueryIndex, matchAll).refreshTrue)
              _ <- Elasticsearch.execute(
                     ElasticRequest.upsert[TestDocument](updateByQueryIndex, documentId, newDocument).refreshTrue
                   )
              updateRes <-
                Elasticsearch.execute(
                  ElasticRequest
                    .updateByQuery(
                      index = updateByQueryIndex,
                      query = term(field = TestDocument.stringField.keyword, value = "StringField"),
                      script = Script("ctx._source['intField']++")
                    )
                    .refreshTrue
                )
              doc <-
                Elasticsearch.execute(ElasticRequest.getById(updateByQueryIndex, documentId)).documentAs[TestDocument]
            } yield assert(updateRes)(
              equalTo(
                UpdateByQueryResult(took = updateRes.took, total = 1, updated = 1, deleted = 0, versionConflicts = 0)
              )
            ) && assert(doc)(isSome(equalTo(newDocument.copy(intField = newDocument.intField + 1))))
          }
        }
      ) @@ around(
        Elasticsearch.execute(ElasticRequest.createIndex(updateByQueryIndex)),
        Elasticsearch.execute(ElasticRequest.deleteIndex(updateByQueryIndex)).orDie
      ),
      suite("reindexing")(
        test("reindex all documents") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstId, firstDocument, secondId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, firstId, firstDocument),
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, secondId, secondDocument)
                         )
                         .refreshTrue
                     )
                res <- Elasticsearch.execute(
                         ElasticRequest.reindex(source = firstReindexSourceIndex, dest = reindexDestIndex).refreshTrue
                       )
                doc <-
                  Elasticsearch.execute(ElasticRequest.getById(reindexDestIndex, firstId)).documentAs[TestDocument]
                count <- Elasticsearch.execute(ElasticRequest.count(reindexDestIndex))
              } yield assert(res)(
                equalTo(
                  ReindexResult(took = res.took, total = 2, created = 2, updated = 0, deleted = 0, versionConflicts = 0)
                )
              ) && assert(doc)(isSome(equalTo(firstDocument))) && assert(count)(equalTo(2L))
          }
        },
        test("reindex documents matching a query with a script") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstId, firstDocument, secondId, secondDocument) =>
              val matching    = firstDocument.copy(stringField = "reindexed")
              val notMatching = secondDocument.copy(stringField = "skipped")

              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, firstId, matching),
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, secondId, notMatching)
                         )
                         .refreshTrue
                     )
                res <- Elasticsearch.execute(
                         ElasticRequest
                           .reindex(source = firstReindexSourceIndex, dest = reindexDestIndex)
                           .query(term(field = TestDocument.stringField.keyword, value = "reindexed"))
                           .script(Script("ctx._source['intField'] = params['value']").params("value" -> 7))
                           .batchSize(1)
                           .refreshTrue
                       )
                doc <-
                  Elasticsearch.execute(ElasticRequest.getById(reindexDestIndex, firstId)).documentAs[TestDocument]
                skipped <- Elasticsearch.execute(ElasticRequest.exists(reindexDestIndex, secondId))
              } yield assert(res)(
                equalTo(
                  ReindexResult(took = res.took, total = 1, created = 1, updated = 0, deleted = 0, versionConflicts = 0)
                )
              ) && assert(doc)(isSome(equalTo(matching.copy(intField = 7)))) && assert(skipped)(isFalse)
          }
        },
        test("reindex from multiple indices with slices, throttling and max docs") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstId, firstDocument, secondId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest.create[TestDocument](firstReindexSourceIndex, firstId, firstDocument).refreshTrue
                     )
                _ <-
                  Elasticsearch.execute(
                    ElasticRequest.create[TestDocument](secondReindexSourceIndex, secondId, secondDocument).refreshTrue
                  )
                all <- Elasticsearch.execute(
                         ElasticRequest
                           .reindex(
                             source = MultiIndex.names(firstReindexSourceIndex, secondReindexSourceIndex),
                             dest = reindexDestIndex
                           )
                           .slicesAuto
                           .requestsPerSecond(-1)
                           .refreshTrue
                       )
                limited <- Elasticsearch.execute(
                             ElasticRequest
                               .reindex(source = IndexPattern("reindex-source-index-*"), dest = reindexDestIndex)
                               .maxDocs(1)
                               .slices(1)
                               .refreshTrue
                           )
                count <- Elasticsearch.execute(ElasticRequest.count(reindexDestIndex))
              } yield assert(all)(
                equalTo(
                  ReindexResult(took = all.took, total = 2, created = 2, updated = 0, deleted = 0, versionConflicts = 0)
                )
              ) && assert(limited)(
                equalTo(
                  ReindexResult(
                    took = limited.took,
                    total = 1,
                    created = 0,
                    updated = 1,
                    deleted = 0,
                    versionConflicts = 0
                  )
                )
              ) && assert(count)(equalTo(2L))
          }
        },
        test("reindex with op type create and version conflicts") {
          checkOnce(genDocumentId, genTestDocument, genDocumentId, genTestDocument) {
            (firstId, firstDocument, secondId, secondDocument) =>
              for {
                _ <- Elasticsearch.execute(
                       ElasticRequest
                         .bulk(
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, firstId, firstDocument),
                           ElasticRequest.create[TestDocument](firstReindexSourceIndex, secondId, secondDocument)
                         )
                         .refreshTrue
                     )
                _ <- Elasticsearch.execute(
                       ElasticRequest.create[TestDocument](reindexDestIndex, firstId, firstDocument).refreshTrue
                     )
                aborted <- Elasticsearch
                             .execute(
                               ElasticRequest
                                 .reindex(source = firstReindexSourceIndex, dest = reindexDestIndex)
                                 .opType(OpType.Create)
                                 .conflicts(Abort)
                                 .batchSize(1)
                                 .refreshTrue
                             )
                             .exit
                _         <- Elasticsearch.execute(ElasticRequest.deleteById(reindexDestIndex, secondId).refreshTrue)
                proceeded <- Elasticsearch.execute(
                               ElasticRequest
                                 .reindex(source = firstReindexSourceIndex, dest = reindexDestIndex)
                                 .opType(OpType.Create)
                                 .conflicts(Proceed)
                                 .refreshTrue
                             )
              } yield assert(aborted)(fails(isSubtype[VersionConflictException](anything))) &&
                assert(proceeded)(
                  equalTo(
                    ReindexResult(
                      took = proceeded.took,
                      total = 2,
                      created = 1,
                      updated = 0,
                      deleted = 0,
                      versionConflicts = 1
                    )
                  )
                )
          }
        },
        test("reindex in background") {
          checkOnce(genDocumentId, genTestDocument) { (id, document) =>
            for {
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](firstReindexSourceIndex, id, document).refreshTrue
                   )
              taskId <- Elasticsearch.execute(
                          ElasticRequest.reindex(source = firstReindexSourceIndex, dest = reindexDestIndex).inBackground
                        )
              copied <- Elasticsearch
                          .execute(ElasticRequest.exists(reindexDestIndex, id))
                          .repeat(
                            Schedule.recurUntil[Boolean](copied => copied) <*
                              (Schedule.recurs(50) && Schedule.spaced(100.millis))
                          )
            } yield assert(TaskId.unwrap(taskId))(matchesRegex(".+:[0-9]+")) && assert(copied)(isTrue)
          }
        } @@ withLiveClock,
        test("fail to reindex from a missing index") {
          assertZIO(
            Elasticsearch
              .execute(ElasticRequest.reindex(source = IndexName("reindex-source-missing"), dest = reindexDestIndex))
              .exit
          )(
            fails(
              isSubtype[ElasticHttpException](hasField("type", _.`type`, isSome(equalTo("index_not_found_exception"))))
            )
          )
        }
      ) @@ around(
        deleteReindexIndices *>
          Elasticsearch.execute(ElasticRequest.createIndex(firstReindexSourceIndex)) *>
          Elasticsearch.execute(ElasticRequest.createIndex(secondReindexSourceIndex)) *>
          Elasticsearch.execute(ElasticRequest.createIndex(reindexDestIndex)),
        deleteReindexIndices
      ) @@ sequential @@ shrinks(0),
      suite("geo-bounding-box")(
        test("geo-bounding-box query") {
          checkOnce(genTestDocument) { document =>
            val indexDefinition =
              """
                |{
                |  "mappings": {
                |    "properties": {
                |      "geoPointField": {
                |        "type": "geo_point"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            for {
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(geoBoundingBoxIndex, indexDefinition))
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(geoBoundingBoxIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](geoBoundingBoxIndex, document).refreshTrue
                   )
              result <- Elasticsearch
                          .execute(
                            ElasticRequest.search(
                              geoBoundingBoxIndex,
                              ElasticQuery.geoBoundingBox(
                                field = "geoPointField",
                                topLeft = GeoPoint(
                                  math.min(document.geoPointField.lat + 0.1, 90.0),
                                  document.geoPointField.lon - 0.1
                                ),
                                bottomRight = GeoPoint(
                                  math.max(document.geoPointField.lat - 0.1, -90.0),
                                  document.geoPointField.lon + 0.1
                                )
                              )
                            )
                          )
                          .documentAs[TestDocument]
            } yield assert(result)(equalTo(Chunk(document)))
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(geoBoundingBoxIndex)).orDie)
      ),
      suite("geo-distance")(
        test("geo-distance query") {
          checkOnce(genTestDocument) { document =>
            val indexDefinition =
              """
                |{
                |  "mappings": {
                |      "properties": {
                |        "geoPointField": {
                |          "type": "geo_point"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            def search[S](query: ElasticQueryType[S]) =
              Elasticsearch.execute(ElasticRequest.search(geoDistanceIndex, query)).documentAs[TestDocument]

            for {
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(geoDistanceIndex, indexDefinition))
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(geoDistanceIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](geoDistanceIndex, document).refreshTrue
                   )
              result <- Elasticsearch
                          .execute(
                            ElasticRequest.search(
                              geoDistanceIndex,
                              ElasticQuery
                                .geoDistance(
                                  "geoPointField",
                                  GeoPoint(document.geoPointField.lat, document.geoPointField.lon),
                                  Distance(300, Kilometers)
                                )
                            )
                          )
                          .documentAs[TestDocument]
              mapped <- search(
                          ElasticQuery
                            .geoDistance(
                              "geoPointField",
                              GeoPoint(document.geoPointField.lat, document.geoPointField.lon),
                              Distance(300, Kilometers)
                            )
                            .boost(2.0)
                            .ignoreUnmappedTrue
                            .name("name")
                        )
              unmapped <- search(
                            ElasticQuery
                              .geoDistance(
                                "unmappedField",
                                GeoPoint(document.geoPointField.lat, document.geoPointField.lon),
                                Distance(300, Kilometers)
                              )
                              .ignoreUnmappedTrue
                          )
            } yield assert(result)(equalTo(Chunk(document))) && assert(mapped)(equalTo(Chunk(document))) && assert(
              unmapped
            )(isEmpty)
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(geoDistanceIndex)).orDie)
      ),
      suite("geo-polygon")(
        test("geo-polygon query") {
          checkOnce(genTestDocument) { document =>
            val indexDefinition =
              """
                |{
                |  "mappings": {
                |      "properties": {
                |        "geoPointField": {
                |          "type": "geo_point"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            def search[S](query: ElasticQueryType[S]) =
              Elasticsearch.execute(ElasticRequest.search(geoPolygonIndex, query)).documentAs[TestDocument]

            for {
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(geoPolygonIndex, indexDefinition))
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(geoPolygonIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](geoPolygonIndex, document).refreshTrue
                   )

              r1 <- Elasticsearch
                      .execute(
                        ElasticRequest.search(
                          geoPolygonIndex,
                          ElasticQuery
                            .geoPolygon("geoPointField", Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
                        )
                      )
                      .documentAs[TestDocument]
              mapped <- search(
                          ElasticQuery
                            .geoPolygon("geoPointField", Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
                            .boost(2.0)
                            .ignoreUnmappedTrue
                            .name("name")
                        )
              unmapped <-
                search(
                  ElasticQuery.geoPolygon("unmappedField", Chunk("0, 0", "0, 90", "90, 90", "90, 0")).ignoreUnmappedTrue
                )
            } yield assert(r1)(equalTo(Chunk(document))) && assert(mapped)(equalTo(Chunk(document))) && assert(
              unmapped
            )(isEmpty)
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(geoPolygonIndex)).orDie)
      ),
      suite("geo-shape")(
        test("geo-shape query with an inline shape") {
          checkOnce(genTestDocument) { document =>
            val indexDefinition =
              """
                |{
                |  "mappings": {
                |    "properties": {
                |      "geoPointField": {
                |        "type": "geo_point"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            val point       = document.geoPointField
            val topLeft     = GeoPoint(math.min(point.lat + 0.1, 90.0), point.lon - 0.1)
            val bottomRight = GeoPoint(math.max(point.lat - 0.1, -90.0), point.lon + 0.1)
            val polygon     =
              Polygon(
                Chunk(
                  topLeft,
                  GeoPoint(topLeft.lat, bottomRight.lon),
                  bottomRight,
                  GeoPoint(bottomRight.lat, topLeft.lon)
                )
              )

            def search(query: GeoShapeQuery[TestDocument]) =
              Elasticsearch.execute(ElasticRequest.search(geoShapeIndex, query)).documentAs[TestDocument]

            for {
              _          <- Elasticsearch.execute(ElasticRequest.createIndex(geoShapeIndex, indexDefinition))
              _          <- Elasticsearch.execute(ElasticRequest.deleteByQuery(geoShapeIndex, matchAll))
              _          <- Elasticsearch.execute(ElasticRequest.create[TestDocument](geoShapeIndex, document).refreshTrue)
              byEnvelope <- search(geoShape(TestDocument.geoPointField, Envelope(topLeft, bottomRight)))
              byPolygon  <- search(geoShape(TestDocument.geoPointField, polygon).relation(Within))
              byCircle   <- search(geoShape(TestDocument.geoPointField, Circle(point, Distance(1, Kilometers))))
              disjoint   <-
                search(geoShape(TestDocument.geoPointField, Envelope(topLeft, bottomRight)).relation(Disjoint))
            } yield assert(byEnvelope)(equalTo(Chunk(document))) &&
              assert(byPolygon)(equalTo(Chunk(document))) &&
              assert(byCircle)(equalTo(Chunk(document))) &&
              assert(disjoint)(Assertion.isEmpty)
          }
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(geoShapeIndex)).orDie),
        test("geo-shape query with an inline shape on a geo_shape field") {
          val indexDefinition =
            """
              |{
              |  "mappings": {
              |    "properties": {
              |      "shape": {
              |        "type": "geo_shape"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val document = ShapeDocument("POLYGON ((10 10, 20 10, 20 20, 10 20, 10 10))")
          val outer    = Envelope(GeoPoint(25.0, 5.0), GeoPoint(5.0, 25.0))
          val inner    = Envelope(GeoPoint(16.0, 14.0), GeoPoint(14.0, 16.0))
          val circle   = Circle(GeoPoint(15.0, 15.0), Distance(10, Kilometers))

          def search(query: GeoShapeQuery[Any]) =
            Elasticsearch.execute(ElasticRequest.search(geoShapeIndex, query)).documentAs[ShapeDocument]

          for {
            _                 <- Elasticsearch.execute(ElasticRequest.createIndex(geoShapeIndex, indexDefinition))
            _                 <- Elasticsearch.execute(ElasticRequest.create[ShapeDocument](geoShapeIndex, document).refreshTrue)
            withinOuter       <- search(geoShape("shape", outer).relation(Within))
            containsInner     <- search(geoShape("shape", inner).relation(Contains))
            containsOuter     <- search(geoShape("shape", outer).relation(Contains))
            byCircle          <- search(geoShape("shape", circle))
            disjointFromInner <- search(geoShape("shape", inner).relation(Disjoint))
          } yield assert(withinOuter)(equalTo(Chunk(document))) &&
            assert(containsInner)(equalTo(Chunk(document))) &&
            assert(containsOuter)(Assertion.isEmpty) &&
            assert(byCircle)(equalTo(Chunk(document))) &&
            assert(disjointFromInner)(Assertion.isEmpty)
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(geoShapeIndex)).orDie),
        test("geo-shape query with an indexed shape") {
          checkOnce(genTestDocument) { document =>
            val indexDefinition =
              """
                |{
                |  "mappings": {
                |    "properties": {
                |      "geoPointField": {
                |        "type": "geo_point"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            val shapeIndexDefinition =
              """
                |{
                |  "mappings": {
                |    "properties": {
                |      "shape": {
                |        "type": "geo_shape"
                |      }
                |    }
                |  }
                |}
                |""".stripMargin

            val point            = document.geoPointField
            val (minLon, maxLon) = (point.lon - 0.1, point.lon + 0.1)
            val (minLat, maxLat) = (math.max(point.lat - 0.1, -90.0), math.min(point.lat + 0.1, 90.0))
            val shape            =
              ShapeDocument(
                s"POLYGON (($minLon $minLat, $maxLon $minLat, $maxLon $maxLat, $minLon $maxLat, $minLon $minLat))"
              )
            val shapeId = DocumentId("shape")

            for {
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(geoShapeIndex, indexDefinition))
              _ <- Elasticsearch.execute(ElasticRequest.createIndex(geoShapeSourceIndex, shapeIndexDefinition))
              _ <- Elasticsearch.execute(ElasticRequest.create[TestDocument](geoShapeIndex, document).refreshTrue)
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[ShapeDocument](geoShapeSourceIndex, shapeId, shape).refreshTrue
                   )
              result <- Elasticsearch
                          .execute(
                            ElasticRequest.search(
                              geoShapeIndex,
                              geoShape("geoPointField", IndexedShape(geoShapeSourceIndex, shapeId).path("shape"))
                            )
                          )
                          .documentAs[TestDocument]
            } yield assert(result)(equalTo(Chunk(document)))
          }
        } @@ after(
          Elasticsearch.execute(ElasticRequest.deleteIndex(geoShapeIndex)).orDie *>
            Elasticsearch.execute(ElasticRequest.deleteIndex(geoShapeSourceIndex)).orDie
        )
      ),
      suite("parent-id")(
        test("parent id and has parent queries return only children of the matching parents") {
          val indexDefinition =
            """
              |{
              |  "mappings": {
              |    "properties": {
              |      "relation": {
              |        "type": "join",
              |        "relations": {
              |          "question": "answer"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val firstAnswer  = ChildJoinDocument("first answer", JoinRelation("answer", "first-question"))
          val secondAnswer = ChildJoinDocument("second answer", JoinRelation("answer", "first-question"))
          val otherAnswer  = ChildJoinDocument("other answer", JoinRelation("answer", "second-question"))

          def createQuestion(id: DocumentId) =
            Elasticsearch.execute(
              ElasticRequest.create[ParentJoinDocument](joinIndex, id, ParentJoinDocument("question", "question"))
            )

          def createAnswer(id: DocumentId, routing: Routing, answer: ChildJoinDocument) =
            Elasticsearch.execute(ElasticRequest.create[ChildJoinDocument](joinIndex, id, answer).routing(routing))

          def search[S](query: ElasticQueryType[S]) =
            Elasticsearch.execute(ElasticRequest.search(joinIndex, query)).documentAs[ChildJoinDocument]

          def searchParents[S](query: HasChildQuery[S]) =
            Elasticsearch.execute(ElasticRequest.search(joinIndex, query)).documentAs[ParentJoinDocument]

          for {
            _               <- Elasticsearch.execute(ElasticRequest.createIndex(joinIndex, indexDefinition))
            _               <- createQuestion(DocumentId("first-question"))
            _               <- createQuestion(DocumentId("second-question"))
            _               <- createAnswer(DocumentId("first-answer"), Routing("first-question"), firstAnswer)
            _               <- createAnswer(DocumentId("second-answer"), Routing("first-question"), secondAnswer)
            _               <- createAnswer(DocumentId("other-answer"), Routing("second-question"), otherAnswer)
            _               <- Elasticsearch.execute(ElasticRequest.refresh(joinIndex))
            firstAnswers    <- search(parentId("answer", "first-question"))
            secondAnswers   <- search(parentId("answer", "second-question"))
            unmappedAnswers <- search(parentId("comment", "first-question").ignoreUnmappedTrue)
            namedAnswers    <- search(parentId("answer", "first-question").name("name"))
            allAnswers      <- search(hasParent("question", matchAll).name("name"))
            questions       <- searchParents(hasChild("answer", matchAll).boost(2.0).name("name"))
          } yield assert(firstAnswers)(hasSameElements(Chunk(firstAnswer, secondAnswer))) &&
            assert(secondAnswers)(equalTo(Chunk(otherAnswer))) &&
            assert(unmappedAnswers)(isEmpty) &&
            assert(namedAnswers)(hasSameElements(Chunk(firstAnswer, secondAnswer))) &&
            assert(allAnswers)(hasSameElements(Chunk(firstAnswer, secondAnswer, otherAnswer))) &&
            assert(questions)(hasSize(equalTo(2)))
        } @@ after(Elasticsearch.execute(ElasticRequest.deleteIndex(joinIndex)).orDie)
      ),
      suite("intervals query")(
        test("intervalMatch query returns only matching document") {
          checkOnce(genDocumentId, genTestDocument, Gen.alphaNumericString.filter(_.nonEmpty)) {
            (idMatch, docMatch, targetWord) =>
              val docShouldMatch = docMatch.copy(stringField = s"prefix $targetWord suffix")

              for {
                _   <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
                _   <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, idMatch, docShouldMatch).refreshTrue)
                res <- Elasticsearch
                         .execute(
                           ElasticRequest.search(
                             firstSearchIndex,
                             intervals(TestDocument.stringField, intervalMatch(targetWord))
                           )
                         )
                         .documentAs[TestDocument]
              } yield assert(res)(Assertion.hasSameElements(Chunk(docShouldMatch)))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("intervalMatch query finds document with exact matching term") {
          checkOnce(genDocumentId, genTestDocument) { (docId, doc) =>
            val term        = "apple"
            val docWithTerm = doc.copy(stringField = s"$term banana orange")

            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, docId, docWithTerm))
              _   <- Elasticsearch.execute(ElasticRequest.refresh(firstSearchIndex))
              res <- Elasticsearch
                       .execute(
                         ElasticRequest.search(
                           firstSearchIndex,
                           intervals(
                             TestDocument.stringField,
                             intervalMatch(term)
                           )
                         )
                       )
                       .documentAs[TestDocument]
            } yield assert(res)(Assertion.contains(docWithTerm))
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("intervalMatch query does not find document if term is absent") {
          checkOnce(genDocumentId, genTestDocument) { (docId, doc) =>
            for {
              _   <- Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, docId, doc))
              _   <- Elasticsearch.execute(ElasticRequest.refresh(firstSearchIndex))
              res <- Elasticsearch
                       .execute(
                         ElasticRequest.search(
                           firstSearchIndex,
                           intervals(
                             TestDocument.stringField,
                             intervalMatch("nonexistentterm")
                           )
                         )
                       )
                       .documentAs[TestDocument]
            } yield assert(res)(Assertion.isEmpty)
          }
        } @@ around(
          Elasticsearch.execute(ElasticRequest.createIndex(firstSearchIndex)),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      ),
      suite("search with every option value")(
        test("multiMatch matching types") {
          ZIO
            .foreach(Chunk(BestFields, BoolPrefix, CrossFields, MostFields, Phrase, PhrasePrefix)) { matchingType =>
              Elasticsearch.execute(
                ElasticRequest.search(index, multiMatch("test").fields("stringField").matchingType(matchingType))
              )
            }
            .as(assertCompletes)
        },
        test("interval rules") {
          val rules = Chunk[IntervalRule[Any]](
            intervalAllOf(intervalMatch("a"), intervalPrefix("b")),
            intervalAnyOf(intervalMatch("a"), intervalPrefix("b")),
            intervalContains("a"),
            intervalEndsWith("a"),
            intervalFuzzy("test"),
            intervalMatch("a").filter(intervalFilter(before = Some(intervalMatch("b")))),
            intervalStartsWith("a"),
            intervalWildcard("a*")
          )

          ZIO
            .foreach(rules)(rule => Elasticsearch.execute(ElasticRequest.search(index, intervals("stringField", rule))))
            .as(assertCompletes)
        }
      ),
      suite("search with FunctionScore")(
        test("query and filters on fields of a nested object") {
          checkOnce(genDocumentId, genTestDocument, genTestSubDocument) { (documentId, document, subDocument) =>
            val nestedDocument = document.copy(subDocumentList = List(subDocument.copy(intField = 7)))
            val query          = nested(
              TestDocument.subDocumentList,
              functionScore(
                fieldValueFactor(TestSubDocument.intField),
                weightFunction(2).filter(term(TestSubDocument.intField, 7))
              ).query(term(TestSubDocument.intField, 7))
            )

            for {
              _ <-
                Elasticsearch.execute(ElasticRequest.upsert(firstSearchIndex, documentId, nestedDocument).refreshTrue)
              res <- Elasticsearch.execute(ElasticRequest.search(firstSearchIndex, query)).documentAs[TestDocument]
            } yield assert(res)(equalTo(Chunk(nestedDocument)))
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("randomScore function") {
          checkOnce(genTestDocument, genTestDocument) { (firstDocument, secondDocument) =>
            val secondDocumentUpdated = secondDocument.copy(stringField = firstDocument.stringField)
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](firstSearchIndex, firstDocument).refreshTrue
                   )
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .create[TestDocument](
                         firstSearchIndex,
                         secondDocumentUpdated
                       )
                       .refreshTrue
                   )
              r1 <- Elasticsearch
                      .execute(
                        ElasticRequest.search(
                          firstSearchIndex,
                          ElasticQuery
                            .functionScore(randomScoreFunction())
                            .query(matches("stringField", firstDocument.stringField))
                        )
                      )
                      .documentAs[TestDocument]
            } yield assert(r1)(
              hasSameElements(Chunk(firstDocument, secondDocumentUpdated))
            )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        ),
        test("randomScore and weight functions") {
          checkOnce(genTestDocument, genTestDocument) { (firstDocument, secondDocument) =>
            val secondDocumentUpdated = secondDocument.copy(stringField = firstDocument.stringField)
            for {
              _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
              _ <- Elasticsearch.execute(
                     ElasticRequest.create[TestDocument](firstSearchIndex, firstDocument).refreshTrue
                   )
              _ <- Elasticsearch.execute(
                     ElasticRequest
                       .create[TestDocument](
                         firstSearchIndex,
                         secondDocumentUpdated
                       )
                       .refreshTrue
                   )
              r1 <- Elasticsearch
                      .execute(
                        ElasticRequest.search(
                          firstSearchIndex,
                          ElasticQuery
                            .functionScore(
                              FunctionScoreFunction.randomScoreFunction(),
                              FunctionScoreFunction.weightFunction(2)
                            )
                            .query(matches("stringField", firstDocument.stringField))
                            .boost(2.0)
                            .boostMode(FunctionScoreBoostMode.Max)
                        )
                      )
                      .documentAs[TestDocument]
            } yield assert(r1)(
              hasSameElements(Chunk(firstDocument, secondDocumentUpdated))
            )
          }
        } @@ around(
          Elasticsearch.execute(
            ElasticRequest.createIndex(
              firstSearchIndex,
              """{ "mappings": { "properties": { "subDocumentList": { "type": "nested" } } } }"""
            )
          ),
          Elasticsearch.execute(ElasticRequest.deleteIndex(firstSearchIndex)).orDie
        )
      )
    ) @@ nondeterministic @@ sequential @@ prepareElasticsearchIndexForTests @@ afterAll(
      Elasticsearch.execute(ElasticRequest.deleteIndex(index)).orDie
    )).provideSomeShared[Annotations](
      elasticsearchLayer
    )
  }

  /**
   * Replaces every document of the suggester index with the given document, with the string field set to
   * `quick brown fox`, and returns the indexed document.
   */
  private def indexSuggesterDocument(
    documentId: DocumentId,
    document: TestDocument
  ): ZIO[Elasticsearch, Throwable, TestDocument] = {
    val indexed = document.copy(stringField = "quick brown fox")

    for {
      _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(suggesterIndex, matchAll).refreshTrue)
      _ <- Elasticsearch.execute(ElasticRequest.upsert[TestDocument](suggesterIndex, documentId, indexed).refreshTrue)
    } yield indexed
  }

  /**
   * Indexes the given documents for the histogram, pipeline and filters aggregation tests, as the documents
   * `("a", 2024-01-05, 10)`, `("b", 2024-01-20, 25)` and `("a", 2024-03-02, 40)` (string field, date field and int
   * field).
   */
  private def indexHistogramDocuments(
    first: (DocumentId, TestDocument),
    second: (DocumentId, TestDocument),
    third: (DocumentId, TestDocument)
  ): ZIO[Elasticsearch, Throwable, Unit] = {
    val documents = Chunk(
      first._1  -> first._2.copy(stringField = "a", dateField = LocalDate.of(2024, 1, 5), intField = 10),
      second._1 -> second._2.copy(stringField = "b", dateField = LocalDate.of(2024, 1, 20), intField = 25),
      third._1  -> third._2.copy(stringField = "a", dateField = LocalDate.of(2024, 3, 2), intField = 40)
    )

    for {
      _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(firstSearchIndex, matchAll))
      _ <- ZIO.foreachDiscard(documents) { case (id, document) =>
             Elasticsearch.execute(ElasticRequest.upsert[TestDocument](firstSearchIndex, id, document))
           }
      _ <- Elasticsearch.execute(ElasticRequest.refresh(firstSearchIndex))
    } yield ()
  }

  /**
   * The value at the given path of field names in a JSON object, if there is one.
   */
  private def jsonAt(json: Option[Json], path: String*): Option[Json] =
    path.foldLeft(json)((current, name) => current.flatMap(_.asObject).flatMap(_.get(name)))
}
