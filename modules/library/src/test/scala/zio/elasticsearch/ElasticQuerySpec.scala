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

import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticQuery.{script => _, _}
import zio.elasticsearch.data.GeoShape._
import zio.elasticsearch.data.{GeoPoint, IndexedShape, TermsLookup}
import zio.elasticsearch.domain._
import zio.elasticsearch.query.DistanceType.Plane
import zio.elasticsearch.query.DistanceUnit.{Kilometers, Meters}
import zio.elasticsearch.query.FunctionScoreFunction._
import zio.elasticsearch.query.GeoShapeRelation.{Disjoint, Within}
import zio.elasticsearch.query.MultiMatchType._
import zio.elasticsearch.query.MultiValueMode.Max
import zio.elasticsearch.query.ValidationMethod.IgnoreMalformed
import zio.elasticsearch.query.{ElasticQuery => ElasticQueryType, _}
import zio.elasticsearch.script.{Painless, Script}
import zio.elasticsearch.utils._
import zio.test.Assertion.{equalTo, isLeft, isRight}
import zio.test.{Spec, TestEnvironment, TestResultZIOOps, ZIOSpecDefault, assert, assertZIO, typeCheck}
import zio.{Chunk, NonEmptyChunk, durationInt}

import java.time.{Instant, LocalDate, LocalDateTime, ZoneId, ZoneOffset}

object ElasticQuerySpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticQuery")(
      suite("constructing")(
        suite("bool")(
          test("filter") {
            val query          = filter(matches(TestDocument.stringField, "test"), matches(field = "testField", "test field"))
            val queryWithBoost =
              filter(matches(TestDocument.stringField, "test"), matches(TestDocument.intField, 22))
                .boost(10.21)

            assert(query)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk(
                    Match(field = "stringField", value = "test"),
                    Match(field = "testField", value = "test field")
                  ),
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) && assert(queryWithBoost)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk(
                    Match(field = "stringField", value = "test"),
                    Match(field = "intField", value = 22)
                  ),
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = Some(10.21),
                  minimumShouldMatch = None
                )
              )
            )
          },
          test("must") {
            val query          = must(matches(TestDocument.stringField, "test"), matches("testField", "test field"))
            val queryWithBoost =
              must(matches(TestDocument.stringField.keyword, "test"), matches(TestDocument.intField, 22)).boost(10.21)

            assert(query)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(
                    Match(field = "stringField", value = "test"),
                    Match(field = "testField", value = "test field")
                  ),
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) && assert(queryWithBoost)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(
                    Match(field = "stringField.keyword", value = "test"),
                    Match(field = "intField", value = 22)
                  ),
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = Some(10.21),
                  minimumShouldMatch = None
                )
              )
            )
          },
          test("mustNot") {
            val query          = mustNot(matches(TestDocument.stringField, "test"), matches("testField", "test field"))
            val queryWithBoost =
              mustNot(matches(TestDocument.stringField.keyword, "test"), matches(TestDocument.intField, 22))
                .boost(10.21)

            assert(query)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk(
                    Match(field = "stringField", value = "test"),
                    Match(field = "testField", value = "test field")
                  ),
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) && assert(queryWithBoost)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk(
                    Match(field = "stringField.keyword", value = "test"),
                    Match(field = "intField", value = 22)
                  ),
                  should = Chunk.empty,
                  boost = Some(10.21),
                  minimumShouldMatch = None
                )
              )
            )
          },
          test("should") {
            val query          = should(matches(TestDocument.stringField, "test"), matches("testField", "test field"))
            val queryWithBoost =
              should(matches(TestDocument.stringField.keyword, "test"), matches(TestDocument.intField, 22)).boost(10.21)
            val queryWithMinimumShouldMatch = should(
              matches(TestDocument.stringField.keyword, "test"),
              matches(TestDocument.intField, 22),
              exists(TestDocument.booleanField)
            ).minimumShouldMatch(2)
            val queryWithAllParams = should(
              matches(TestDocument.stringField.keyword, "test"),
              matches(TestDocument.intField, 22),
              exists(TestDocument.booleanField)
            ).boost(3.14).minimumShouldMatch(2)

            assert(query)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk(
                    Match(field = "stringField", value = "test"),
                    Match(field = "testField", value = "test field")
                  ),
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) && assert(queryWithBoost)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk(
                    Match(field = "stringField.keyword", value = "test"),
                    Match(field = "intField", value = 22)
                  ),
                  boost = Some(10.21),
                  minimumShouldMatch = None
                )
              )
            ) && assert(queryWithMinimumShouldMatch)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk(
                    Match(field = "stringField.keyword", value = "test"),
                    Match(field = "intField", value = 22),
                    Exists(field = "booleanField", boost = None)
                  ),
                  boost = None,
                  minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
                )
              )
            ) && assert(queryWithAllParams)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk.empty,
                  mustNot = Chunk.empty,
                  should = Chunk(
                    Match(field = "stringField.keyword", value = "test"),
                    Match(field = "intField", value = 22),
                    Exists(field = "booleanField", boost = None)
                  ),
                  boost = Some(3.14),
                  minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
                )
              )
            )
          },
          test("filter + must + mustNot + should") {
            val query1 =
              filter(matchPhrase(TestDocument.stringField, "test")).must(matches(TestDocument.booleanField, true))
            val query2 = must(terms(TestDocument.stringField, "a", "b", "c"))
              .mustNot(matches(TestDocument.doubleField, 3.14), matches("testField", true), exists("anotherTestField"))
            val query3 = must(terms(TestDocument.stringField, "a", "b", "c"))
              .should(range(TestDocument.intField).gt(1).lte(100), matches(TestDocument.stringField, "test"))
              .mustNot(matches(TestDocument.intField, 50))
            val queryWithBoost              = query1.boost(3.14)
            val queryWithMinimumShouldMatch = query2.minimumShouldMatch(2)
            val queryWithAllParams          = query3.boost(3.14).minimumShouldMatch(3)

            assert(query1)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk(MatchPhrase(field = "stringField", value = "test", boost = None)),
                  must = Chunk(Match(field = "booleanField", value = true)),
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) &&
            assert(query2)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None)),
                  mustNot = Chunk(
                    Match(field = "doubleField", value = 3.14),
                    Match(field = "testField", value = true),
                    Exists(field = "anotherTestField", boost = None)
                  ),
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) &&
            assert(query3)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None)),
                  mustNot = Chunk(Match(field = "intField", value = 50)),
                  should = Chunk(
                    Range(
                      field = "intField",
                      lower = GreaterThan(1),
                      upper = LessThanOrEqualTo(100),
                      boost = None,
                      format = None
                    ),
                    Match(field = "stringField", value = "test")
                  ),
                  boost = None,
                  minimumShouldMatch = None
                )
              )
            ) &&
            assert(queryWithBoost)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk(MatchPhrase(field = "stringField", value = "test", boost = None)),
                  must = Chunk(Match(field = "booleanField", value = true)),
                  mustNot = Chunk.empty,
                  should = Chunk.empty,
                  boost = Some(3.14),
                  minimumShouldMatch = None
                )
              )
            ) &&
            assert(queryWithMinimumShouldMatch)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None)),
                  mustNot = Chunk(
                    Match(field = "doubleField", value = 3.14),
                    Match(field = "testField", value = true),
                    Exists(field = "anotherTestField", boost = None)
                  ),
                  should = Chunk.empty,
                  boost = None,
                  minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
                )
              )
            ) &&
            assert(queryWithAllParams)(
              equalTo(
                Bool[TestDocument](
                  filter = Chunk.empty,
                  must = Chunk(Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None)),
                  mustNot = Chunk(Match(field = "intField", value = 50)),
                  should = Chunk(
                    Range(
                      field = "intField",
                      lower = GreaterThan(1),
                      upper = LessThanOrEqualTo(100),
                      boost = None,
                      format = None
                    ),
                    Match(field = "stringField", value = "test")
                  ),
                  boost = Some(3.14),
                  minimumShouldMatch = Some(MinimumShouldMatch.Count(3))
                )
              )
            )
          },
          test("minimumShouldMatch") {
            val query                = should(matches(TestDocument.stringField, "test"))
            val queryWithCount       = query.minimumShouldMatch(MinimumShouldMatch.Count(-2))
            val queryWithPercentage  = query.minimumShouldMatch(MinimumShouldMatch.Percentage(75))
            val queryWithCombination = query.minimumShouldMatch(
              MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))
            )
            val queryWithCombinations = query.minimumShouldMatch(
              MinimumShouldMatch.Combination(
                MinimumShouldMatch.Condition(2, MinimumShouldMatch.Percentage(-25)),
                MinimumShouldMatch.Condition(9, MinimumShouldMatch.Count(-3))
              )
            )
            val queryWithAddedCondition = query.minimumShouldMatch(
              MinimumShouldMatch
                .Combination(MinimumShouldMatch.Condition(2, MinimumShouldMatch.Percentage(-25)))
                .addCondition(MinimumShouldMatch.Condition(9, MinimumShouldMatch.Count(-3)))
            )
            val expectedBool =
              Bool[TestDocument](
                filter = Chunk.empty,
                must = Chunk.empty,
                mustNot = Chunk.empty,
                should = Chunk(Match(field = "stringField", value = "test")),
                boost = None,
                minimumShouldMatch = None
              )

            assert(queryWithCount)(
              equalTo(expectedBool.copy(minimumShouldMatch = Some(MinimumShouldMatch.Count(-2))))
            ) &&
            assert(queryWithPercentage)(
              equalTo(expectedBool.copy(minimumShouldMatch = Some(MinimumShouldMatch.Percentage(75))))
            ) &&
            assert(queryWithCombination)(
              equalTo(
                expectedBool.copy(minimumShouldMatch =
                  Some(
                    MinimumShouldMatch.Combination(
                      NonEmptyChunk(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))
                    )
                  )
                )
              )
            ) &&
            assert(queryWithCombinations)(
              equalTo(
                expectedBool.copy(minimumShouldMatch =
                  Some(
                    MinimumShouldMatch.Combination(
                      NonEmptyChunk(
                        MinimumShouldMatch.Condition(2, MinimumShouldMatch.Percentage(-25)),
                        MinimumShouldMatch.Condition(9, MinimumShouldMatch.Count(-3))
                      )
                    )
                  )
                )
              )
            ) &&
            assert(queryWithAddedCondition)(equalTo(queryWithCombinations))
          }
        ),
        test("boosting") {
          val query   = boosting(0.5, exists("testField"), terms("booleanField", true, false))
          val queryTs = boosting(0.5, exists(TestDocument.stringField), terms(TestDocument.booleanField, true, false))

          assert(query)(
            equalTo(
              Boosting[Any](
                negativeBoost = 0.5,
                negativeQuery = exists("testField"),
                positiveQuery = terms("booleanField", true, false)
              )
            )
          ) && assert(queryTs)(
            equalTo(
              Boosting[TestDocument](
                negativeBoost = 0.5,
                negativeQuery = exists(TestDocument.stringField),
                positiveQuery = terms(TestDocument.booleanField, true, false)
              )
            )
          )
        },
        test("combinedFields") {
          val query   = combinedFields("this is a test", "stringField1", "stringField2")
          val queryTs = combinedFields(
            "this is a test",
            TestSubDocument.stringField,
            TestSubDocument.nestedField / TestNestedField.stringField
          )
          val queryTsWithOptionalAndMultiValuedFields = combinedFields(
            "this is a test",
            TestSubDocument.stringField,
            Field[TestSubDocument, Option[String]](None, "summary"),
            Field[TestSubDocument, List[String]](None, "tags")
          )
          val queryWithAllParams = combinedFields("this is a test", TestDocument.stringField)
            .operator(Operator.And)
            .minimumShouldMatch(2)
            .zeroTermsQuery(ZeroTermsQuery.All)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .name("combined")

          assert(query)(
            equalTo(
              CombinedFields[Any](
                fields = Chunk("stringField1", "stringField2"),
                value = "this is a test",
                autoGenerateSynonymsPhraseQuery = None,
                boost = None,
                minimumShouldMatch = None,
                operator = None,
                queryName = None,
                zeroTermsQuery = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              CombinedFields[TestSubDocument](
                fields = Chunk("stringField", "nestedField.stringField"),
                value = "this is a test",
                autoGenerateSynonymsPhraseQuery = None,
                boost = None,
                minimumShouldMatch = None,
                operator = None,
                queryName = None,
                zeroTermsQuery = None
              )
            )
          ) &&
          assert(queryTsWithOptionalAndMultiValuedFields)(
            equalTo(
              CombinedFields[TestSubDocument](
                fields = Chunk("stringField", "summary", "tags"),
                value = "this is a test",
                autoGenerateSynonymsPhraseQuery = None,
                boost = None,
                minimumShouldMatch = None,
                operator = None,
                queryName = None,
                zeroTermsQuery = None
              )
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              CombinedFields[TestDocument](
                fields = Chunk("stringField"),
                value = "this is a test",
                autoGenerateSynonymsPhraseQuery = Some(false),
                boost = Some(2.2),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                operator = Some(Operator.And),
                queryName = Some("combined"),
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          )
        },
        test("constantScore") {
          val query          = constantScore(terms("stringField", "a", "b", "c"))
          val queryTs        = constantScore(terms(TestDocument.stringField, "a", "b", "c"))
          val queryWithBoost = constantScore(terms(TestDocument.stringField, "a", "b", "c")).boost(2.2)

          assert(query)(
            equalTo(
              ConstantScore[Any](
                Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None),
                boost = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              ConstantScore[TestDocument](
                Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None),
                boost = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              ConstantScore[TestDocument](
                Terms(field = "stringField", values = Chunk("a", "b", "c"), boost = None),
                boost = Some(2.2)
              )
            )
          )
        },
        test("contains") {
          val query                    = contains("testField", "test")
          val queryTs                  = contains(TestDocument.stringField, "test")
          val queryWithSuffix          = contains(TestDocument.stringField.raw, "test")
          val queryWithBoost           = contains(TestDocument.stringField, "test").boost(10.21)
          val queryWithCaseInsensitive = contains(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryAllParams           = contains(TestDocument.stringField, "test").boost(3.14).caseInsensitiveFalse

          assert(query)(
            equalTo(Wildcard[Any](field = "testField", value = "*test*", boost = None, caseInsensitive = None))
          ) &&
          assert(queryTs)(
            equalTo(
              Wildcard[TestDocument](field = "stringField", value = "*test*", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Wildcard[TestDocument](field = "stringField.raw", value = "*test*", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "*test*",
                boost = Some(10.21),
                caseInsensitive = None
              )
            )
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "*test*",
                boost = None,
                caseInsensitive = Some(true)
              )
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "*test*",
                boost = Some(3.14),
                caseInsensitive = Some(false)
              )
            )
          )
        },
        test("disjunctionMax") {
          val query               = disjunctionMax(exists("existsField"), ids("1", "2", "3"))
          val queryTs             = disjunctionMax(exists(TestDocument.stringField), ids("1", "2", "3"))
          val queryWithTieBreaker = disjunctionMax(exists("existsField"), ids("1", "2", "3")).tieBreaker(0.5)

          assert(query)(
            equalTo(
              DisjunctionMax[Any](
                queries =
                  Chunk(Exists[Any](field = "existsField", boost = None), Ids[Any](values = Chunk("1", "2", "3"))),
                tieBreaker = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              DisjunctionMax[TestDocument](
                queries =
                  Chunk(Exists[Any](field = "stringField", boost = None), Ids[Any](values = Chunk("1", "2", "3"))),
                tieBreaker = None
              )
            )
          ) &&
          assert(queryWithTieBreaker)(
            equalTo(
              DisjunctionMax[Any](
                queries =
                  Chunk(Exists[Any](field = "existsField", boost = None), Ids[Any](values = Chunk("1", "2", "3"))),
                tieBreaker = Some(0.5)
              )
            )
          )
        },
        test("distanceFeature") {
          val date            = LocalDate.parse("2020-10-10")
          val queryDate       = distanceFeature("dateField", date, 7.days)
          val queryDateTs     = distanceFeature(TestDocument.dateField, date, 7.days)
          val queryDateMath   = distanceFeature("dateField", "now-1d", 90.minutes)
          val queryDateMathTs = distanceFeature(TestDocument.dateField, "now-1d", 90.minutes)
          val queryGeoPoint   = distanceFeature("geoPointField", GeoPoint(20.0, 21.1), Distance(200, Kilometers))
          val queryGeoPointTs =
            distanceFeature(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
          val queryGeoHash   = distanceFeature("geoPointField", GeoHash("drm3btev3e86"), Distance(200, Kilometers))
          val queryGeoHashTs =
            distanceFeature(TestDocument.geoPointField, GeoHash("drm3btev3e86"), Distance(200, Kilometers))
          val queryOptionalField =
            distanceFeature(Field[TestDocument, Option[LocalDate]](None, "optionalDate"), date, 7.days)
          val queryWithAllParams = distanceFeature(TestDocument.dateField, date, 7.days).boost(2.2).name("recency")

          assert(queryDate)(
            equalTo(DistanceFeature[Any]("dateField", "2020-10-10", "7d", boost = None, queryName = None))
          ) &&
          assert(queryDateTs)(
            equalTo(DistanceFeature[TestDocument]("dateField", "2020-10-10", "7d", boost = None, queryName = None))
          ) &&
          assert(queryDateMath)(
            equalTo(DistanceFeature[Any]("dateField", "now-1d", "90m", boost = None, queryName = None))
          ) &&
          assert(queryDateMathTs)(
            equalTo(DistanceFeature[TestDocument]("dateField", "now-1d", "90m", boost = None, queryName = None))
          ) &&
          assert(queryGeoPoint)(
            equalTo(
              DistanceFeature[Any]("geoPointField", "20.0,21.1", "200.0km", boost = None, queryName = None)
            )
          ) &&
          assert(queryGeoPointTs)(
            equalTo(
              DistanceFeature[TestDocument](
                "geoPointField",
                "20.0,21.1",
                "200.0km",
                boost = None,
                queryName = None
              )
            )
          ) &&
          assert(queryGeoHash)(
            equalTo(
              DistanceFeature[Any]("geoPointField", "drm3btev3e86", "200.0km", boost = None, queryName = None)
            )
          ) &&
          assert(queryGeoHashTs)(
            equalTo(
              DistanceFeature[TestDocument](
                "geoPointField",
                "drm3btev3e86",
                "200.0km",
                boost = None,
                queryName = None
              )
            )
          ) &&
          assert(queryOptionalField)(
            equalTo(
              DistanceFeature[TestDocument]("optionalDate", "2020-10-10", "7d", boost = None, queryName = None)
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              DistanceFeature[TestDocument](
                "dateField",
                "2020-10-10",
                "7d",
                boost = Some(2.2),
                queryName = Some("recency")
              )
            )
          )
        },
        test("distanceFeature writes the whole fraction of a second of an origin with a time") {
          val dateTime = LocalDateTime.parse("2020-10-10T10:15:30.1")
          val offset   = ZoneOffset.ofHours(2)

          def origin(query: DistanceFeatureQuery[Any]): Option[String] =
            query match {
              case DistanceFeature(_, origin, _, _, _) => Some(origin)
            }

          assert(origin(distanceFeature("dateField", dateTime, 1.day)))(
            equalTo(Some("2020-10-10T10:15:30.100000000"))
          ) &&
          assert(origin(distanceFeature("dateField", dateTime.atOffset(offset), 1.day)))(
            equalTo(Some("2020-10-10T10:15:30.100000000+02:00"))
          ) &&
          assert(origin(distanceFeature("dateField", dateTime.atZone(ZoneId.of("Europe/Belgrade")), 1.day)))(
            equalTo(Some("2020-10-10T10:15:30.100000000+02:00"))
          )
        },
        test("exists") {
          val query          = exists("testField")
          val queryTs        = exists(TestDocument.intField)
          val queryWithBoost = exists(TestDocument.intField).boost(3)

          assert(query)(equalTo(Exists[Any](field = "testField", boost = None))) &&
          assert(queryTs)(equalTo(Exists[TestDocument](field = "intField", boost = None))) &&
          assert(queryWithBoost)(equalTo(Exists[TestDocument](field = "intField", boost = Some(3))))

        },
        test("functionScore") {
          val scriptScore = scriptScoreFunction(Script("params.agg1 + params.agg2 > 10"))
          val weight      = weightFunction(10.0)
          val randomScore = randomScoreFunction()
          val fieldValue  = fieldValueFactor(TestDocument.stringField)
          val decay       = expDecayFunction("field", origin = "11, 12", scale = "2km")
          val typedDecay  = expDecayFunction(TestDocument.intField, origin = "11,12", scale = "2km")

          val fullQuery: FunctionScoreQuery[TestDocument] = functionScore(scriptScore, weight, randomScore)
            .withFunctions(decay)
            .withFunctions(fieldValue)
            .boost(2.0)
            .boostMode(FunctionScoreBoostMode.Avg)
            .maxBoost(42)
            .minScore(32)
            .query(matches("stringField", "value"))
            .scoreMode(FunctionScoreScoreMode.Min)

          val queryWithType: FunctionScoreQuery[TestDocument] =
            functionScore(fieldValue).query(matches(TestDocument.stringField, "value"))
          val queryTypeShrink: FunctionScoreQuery[TestDocument] =
            functionScore(scriptScore).query(matches(TestDocument.stringField, "value"))
          val queryWithoutTypeShrink: FunctionScoreQuery[Any] =
            functionScore(scriptScore).query(matches("stringField", "value"))
          val queryWithNewAnyQuery: FunctionScoreQuery[TestDocument] =
            functionScore(fieldValue).query(matches("stringField", "value"))

          val anyQueryWithNewTypedFunction   = functionScore(scriptScore).withFunctions(fieldValue)
          val anyQueryWithNewAnyFunction     = functionScore(scriptScore).withFunctions(weight)
          val typedQueryWithNewTypedFunction = functionScore(fieldValue).withFunctions(typedDecay)
          val typedQueryWithNewAnyFunction   = functionScore(fieldValue).withFunctions(weight)

          assert(fullQuery)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(
                  scriptScore,
                  weight,
                  randomScore,
                  decay,
                  fieldValue
                ),
                boost = Some(2.0),
                boostMode = Some(FunctionScoreBoostMode.Avg),
                maxBoost = Some(42.0),
                minScore = Some(32.0),
                query = Some(Match("stringField", "value")),
                scoreMode = Some(FunctionScoreScoreMode.Min)
              )
            )
          ) &&
          assert(queryTypeShrink)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(scriptScore),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = Some(Match("stringField", "value")),
                scoreMode = None
              )
            )
          ) &&
          assert(queryWithType)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(fieldValue),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = Some(Match("stringField", "value")),
                scoreMode = None
              )
            )
          ) &&
          assert(queryWithoutTypeShrink)(
            equalTo(
              FunctionScore[Any](
                functionScoreFunctions = Chunk(scriptScore),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = Some(Match("stringField", "value")),
                scoreMode = None
              )
            )
          ) &&
          assert(queryWithNewAnyQuery)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(fieldValue),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = Some(Match("stringField", "value")),
                scoreMode = None
              )
            )
          ) &&
          assert(anyQueryWithNewTypedFunction)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(scriptScore, fieldValue),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = None,
                scoreMode = None
              )
            )
          ) &&
          assert(anyQueryWithNewAnyFunction)(
            equalTo(
              FunctionScore[Any](
                functionScoreFunctions = Chunk(scriptScore, weight),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = None,
                scoreMode = None
              )
            )
          ) &&
          assert(typedQueryWithNewTypedFunction)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(fieldValue, typedDecay),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = None,
                scoreMode = None
              )
            )
          ) &&
          assert(typedQueryWithNewAnyFunction)(
            equalTo(
              FunctionScore[TestDocument](
                functionScoreFunctions = Chunk(fieldValue, weight),
                boost = None,
                boostMode = None,
                maxBoost = None,
                minScore = None,
                query = None,
                scoreMode = None
              )
            )
          )
        },
        test("fuzzy") {
          val query                        = fuzzy("stringField", "test")
          val queryTs                      = fuzzy(TestDocument.stringField, "test")
          val queryWithFuzzinessAuto       = fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.Auto)
          val queryWithFuzzinessAutoLength =
            fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.AutoLength(3, 6))
          val queryWithFuzzinessEditDistance =
            fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.EditDistance.Two)
          val queryWithMaxExpansions = fuzzy(TestDocument.stringField, "test").maxExpansions(50)
          val queryWithPrefixLength  = fuzzy(TestDocument.stringField, "test").prefixLength(3)
          val queryWithAllParameters =
            fuzzy(TestDocument.stringField, "test").prefixLength(3).fuzziness(Fuzziness.Auto).maxExpansions(50)
          val queryWithSuffix = fuzzy(TestDocument.stringField.raw, "test")

          assert(query)(
            equalTo(
              Fuzzy[Any](
                field = "stringField",
                value = "test",
                fuzziness = None,
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = None,
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithFuzzinessAuto)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = Some(Fuzziness.Auto),
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithFuzzinessAutoLength)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = Some(Fuzziness.AutoLength(3, 6)),
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithFuzzinessEditDistance)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = Some(Fuzziness.EditDistance.Two),
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithMaxExpansions)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = None,
                maxExpansions = Some(50),
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithPrefixLength)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = None,
                maxExpansions = None,
                prefixLength = Some(3)
              )
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField.raw",
                value = "test",
                fuzziness = None,
                maxExpansions = None,
                prefixLength = None
              )
            )
          ) &&
          assert(queryWithAllParameters)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                fuzziness = Some(Fuzziness.Auto),
                maxExpansions = Some(50),
                prefixLength = Some(3)
              )
            )
          )
        },
        test("fuzzy with optional parameters") {
          val query = fuzzy(TestDocument.stringField, "test")
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .maxExpansions(20)
            .prefixLength(1)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)
            .transpositions(false)

          assert(query)(
            equalTo(
              Fuzzy[TestDocument](
                field = "stringField",
                value = "test",
                boost = Some(2.2),
                fuzziness = Some(Fuzziness.Auto),
                maxExpansions = Some(20),
                prefixLength = Some(1),
                queryName = Some("name"),
                rewrite = Some(RewriteMethod.ConstantScore),
                transpositions = Some(false)
              )
            )
          )
        },
        test("geoBoundingBox") {
          val queryBasic =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )

          val queryWithBoost =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .boost(1.5)

          val queryWithIgnoreUnmapped =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            ).ignoreUnmappedTrue

          val queryWithName =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .name("name")

          val queryWithValidationMethod =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .validationMethod(IgnoreMalformed)

          val queryWithAllParams =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .boost(1.5)
              .ignoreUnmappedTrue
              .name("name")
              .validationMethod(IgnoreMalformed)

          assert(queryBasic)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = None,
                ignoreUnmapped = None,
                queryName = None,
                validationMethod = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = Some(1.5),
                ignoreUnmapped = None,
                queryName = None,
                validationMethod = None
              )
            )
          ) &&
          assert(queryWithIgnoreUnmapped)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = None,
                ignoreUnmapped = Some(true),
                queryName = None,
                validationMethod = None
              )
            )
          ) &&
          assert(queryWithName)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = None,
                ignoreUnmapped = None,
                queryName = Some("name"),
                validationMethod = None
              )
            )
          ) &&
          assert(queryWithValidationMethod)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = None,
                ignoreUnmapped = None,
                queryName = None,
                validationMethod = Some(IgnoreMalformed)
              )
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              GeoBoundingBox[TestDocument](
                field = "geoPointField",
                bottomRight = GeoPoint(40.01, -71.12),
                topLeft = GeoPoint(40.73, -74.1),
                boost = Some(1.5),
                ignoreUnmapped = Some(true),
                queryName = Some("name"),
                validationMethod = Some(IgnoreMalformed)
              )
            )
          )
        },
        test("geoDistance") {
          val queryWithHash =
            geoDistance(TestDocument.geoPointField, GeoHash("drm3btev3e86"), Distance(200, Kilometers))
          val queryWithPoint =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
          val queryWithDistanceType =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).distanceType(Plane)
          val queryWithName =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).name("name")
          val queryWithValidationMethod =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).validationMethod(
              IgnoreMalformed
            )
          val queryWithAllParams =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
              .validationMethod(IgnoreMalformed)
              .distanceType(Plane)
              .name("name")

          assert(queryWithHash)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "drm3btev3e86",
                distance = Distance(200, Kilometers),
                distanceType = None,
                queryName = None,
                validationMethod = None
              )
            )
          ) &&
          assert(queryWithPoint)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = None,
                queryName = None,
                validationMethod = None
              )
            )
          ) && assert(queryWithDistanceType)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = Some(Plane),
                queryName = None,
                validationMethod = None
              )
            )
          ) && assert(queryWithName)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = None,
                queryName = Some("name"),
                validationMethod = None
              )
            )
          ) && assert(queryWithValidationMethod)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = None,
                queryName = None,
                validationMethod = Some(IgnoreMalformed)
              )
            )
          ) && assert(queryWithAllParams)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = Some(Plane),
                queryName = Some("name"),
                validationMethod = Some(IgnoreMalformed)
              )
            )
          )
        },
        test("geoDistance with optional parameters") {
          val query = geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          assert(query)(
            equalTo(
              GeoDistance[TestDocument](
                field = "geoPointField",
                point = "20.0,21.1",
                distance = Distance(200, Kilometers),
                distanceType = None,
                validationMethod = None,
                boost = Some(2.2),
                ignoreUnmapped = Some(true),
                queryName = Some("name")
              )
            )
          )
        },
        test("geoPolygon") {
          val query =
            geoPolygon("testField", Chunk("40, -70", "30, -80", "20, -90"))
          val queryTs =
            geoPolygon(TestDocument.stringField, Chunk("drm3btev3e86", "drm3btev3e87"))
          val queryWithName =
            geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90")).name("name")
          val queryWithValidationMethod =
            geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90")).validationMethod(
              IgnoreMalformed
            )
          val queryWithAllParams = geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90"))
            .validationMethod(IgnoreMalformed)
            .name("name")

          assert(query)(
            equalTo(
              GeoPolygon[Any](
                field = "testField",
                points = Chunk("40, -70", "30, -80", "20, -90"),
                queryName = None,
                validationMethod = None
              )
            )
          ) && assert(queryTs)(
            equalTo(
              GeoPolygon[TestDocument](
                field = "stringField",
                points = Chunk("drm3btev3e86", "drm3btev3e87"),
                queryName = None,
                validationMethod = None
              )
            )
          ) && assert(queryWithName)(
            equalTo(
              GeoPolygon[TestDocument](
                field = "stringField",
                points = Chunk("40, -70", "30, -80", "20, -90"),
                queryName = Some("name"),
                validationMethod = None
              )
            )
          ) && assert(queryWithValidationMethod)(
            equalTo(
              GeoPolygon[TestDocument](
                field = "stringField",
                points = Chunk("40, -70", "30, -80", "20, -90"),
                queryName = None,
                validationMethod = Some(IgnoreMalformed)
              )
            )
          ) && assert(queryWithAllParams)(
            equalTo(
              GeoPolygon[TestDocument](
                field = "stringField",
                points = Chunk("40, -70", "30, -80", "20, -90"),
                queryName = Some("name"),
                validationMethod = Some(IgnoreMalformed)
              )
            )
          )
        },
        test("geoPolygon with optional parameters") {
          val query = geoPolygon(TestDocument.geoPointField, Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          assert(query)(
            equalTo(
              GeoPolygon[TestDocument](
                field = "geoPointField",
                points = Chunk("0, 0", "0, 90", "90, 90", "90, 0"),
                validationMethod = None,
                boost = Some(2.2),
                ignoreUnmapped = Some(true),
                queryName = Some("name")
              )
            )
          )
        },
        test("geoShape") {
          val polygon            = Polygon(Chunk(GeoPoint(0, 0), GeoPoint(0, 10), GeoPoint(10, 10)))
          val indexedShape       = IndexedShape(IndexName("shapes"), DocumentId("1")).path("location")
          val query              = geoShape("testField", polygon)
          val queryTs            = geoShape(TestDocument.geoPointField, polygon)
          val queryIndexed       = geoShape("testField", indexedShape)
          val queryIndexedTs     = geoShape(TestDocument.geoPointField, indexedShape)
          val queryWithAllParams =
            geoShape(TestDocument.geoPointField, polygon).relation(Within).boost(2.0).ignoreUnmappedTrue.name("name")

          assert(query)(
            equalTo(
              GeoShapeMatch[Any](
                field = "testField",
                shape = Right(polygon),
                relation = None,
                boost = None,
                ignoreUnmapped = None,
                queryName = None
              )
            )
          ) && assert(queryTs)(
            equalTo(
              GeoShapeMatch[TestDocument](
                field = "geoPointField",
                shape = Right(polygon),
                relation = None,
                boost = None,
                ignoreUnmapped = None,
                queryName = None
              )
            )
          ) && assert(queryIndexed)(
            equalTo(
              GeoShapeMatch[Any](
                field = "testField",
                shape = Left(indexedShape),
                relation = None,
                boost = None,
                ignoreUnmapped = None,
                queryName = None
              )
            )
          ) && assert(queryIndexedTs)(
            equalTo(
              GeoShapeMatch[TestDocument](
                field = "geoPointField",
                shape = Left(indexedShape),
                relation = None,
                boost = None,
                ignoreUnmapped = None,
                queryName = None
              )
            )
          ) && assert(queryWithAllParams)(
            equalTo(
              GeoShapeMatch[TestDocument](
                field = "geoPointField",
                shape = Right(polygon),
                relation = Some(Within),
                boost = Some(2.0),
                ignoreUnmapped = Some(true),
                queryName = Some("name")
              )
            )
          )
        },
        test("hasChild") {
          val query                   = hasChild("child", matchAll)
          val queryWithIgnoreUnmapped = hasChild("child", matchAll).ignoreUnmappedTrue
          val queryWithInnerHits      = hasChild("child", matchAll).innerHits
          val queryWithMaxChildren    = hasChild("child", matchAll).maxChildren(5)
          val queryWithMinChildren    = hasChild("child", matchAll).minChildren(1)
          val queryWithScoreMode      = hasChild("child", matchAll).scoreMode(ScoreMode.Avg)
          val queryWithAllParams      = hasChild("child", matchAll)
            .scoreMode(ScoreMode.Avg)
            .ignoreUnmappedTrue
            .innerHits
            .maxChildren(5)
            .minChildren(1)

          assert(query)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = None,
                innerHitsField = None,
                maxChildren = None,
                minChildren = None,
                scoreMode = None
              )
            )
          ) && assert(queryWithIgnoreUnmapped)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = Some(true),
                innerHitsField = None,
                maxChildren = None,
                minChildren = None,
                scoreMode = None
              )
            )
          ) && assert(queryWithInnerHits)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = None,
                innerHitsField = Some(InnerHits()),
                maxChildren = None,
                minChildren = None,
                scoreMode = None
              )
            )
          ) && assert(queryWithMaxChildren)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = None,
                innerHitsField = None,
                maxChildren = Some(5),
                minChildren = None,
                scoreMode = None
              )
            )
          ) && assert(queryWithMinChildren)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = None,
                innerHitsField = None,
                maxChildren = None,
                minChildren = Some(1),
                scoreMode = None
              )
            )
          ) && assert(queryWithScoreMode)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = None,
                innerHitsField = None,
                maxChildren = None,
                minChildren = None,
                scoreMode = Some(ScoreMode.Avg)
              )
            )
          ) && assert(queryWithAllParams)(
            equalTo(
              HasChild[Any](
                childType = "child",
                query = matchAll,
                ignoreUnmapped = Some(true),
                innerHitsField = Some(InnerHits()),
                maxChildren = Some(5),
                minChildren = Some(1),
                scoreMode = Some(ScoreMode.Avg)
              )
            )
          )
        },
        test("hasChild with optional parameters") {
          val query = hasChild("child", matches(TestDocument.stringField, "test"))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          assert(query)(
            equalTo(
              HasChild[TestDocument](
                childType = "child",
                query = Match[TestDocument, String](field = "stringField", value = "test"),
                innerHitsField = None,
                maxChildren = None,
                minChildren = None,
                scoreMode = None,
                boost = Some(2.2),
                ignoreUnmapped = Some(true),
                queryName = Some("name")
              )
            )
          )
        },
        test("hasParent") {
          val query                        = hasParent("parent", matchAll)
          val queryWithBoost               = hasParent("parent", matchAll).boost(3)
          val queryWithScoreTrue           = hasParent("parent", matchAll).withScoreTrue
          val queryWithScoreFalse          = hasParent("parent", matchAll).withScoreFalse
          val queryWithIgnoreUnmappedTrue  = hasParent("parent", matchAll).ignoreUnmappedTrue
          val queryWithIgnoreUnmappedFalse = hasParent("parent", matchAll).ignoreUnmappedFalse
          val queryWithAllParams           = hasParent("parent", matchAll).boost(3).ignoreUnmappedFalse.withScoreTrue

          assert(query)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = None,
                ignoreUnmapped = None,
                innerHitsField = None,
                score = None
              )
            )
          ) && assert(queryWithBoost)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = Some(3.0),
                ignoreUnmapped = None,
                innerHitsField = None,
                score = None
              )
            )
          ) && assert(queryWithScoreTrue)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = None,
                ignoreUnmapped = None,
                innerHitsField = None,
                score = Some(true)
              )
            )
          ) && assert(queryWithScoreFalse)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = None,
                ignoreUnmapped = None,
                innerHitsField = None,
                score = Some(false)
              )
            )
          ) && assert(queryWithIgnoreUnmappedTrue)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = None,
                ignoreUnmapped = Some(true),
                innerHitsField = None,
                score = None
              )
            )
          ) && assert(queryWithIgnoreUnmappedFalse)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = None,
                ignoreUnmapped = Some(false),
                innerHitsField = None,
                score = None
              )
            )
          ) && assert(queryWithAllParams)(
            equalTo(
              HasParent[Any](
                parentType = "parent",
                query = matchAll,
                boost = Some(3.0),
                ignoreUnmapped = Some(false),
                innerHitsField = None,
                score = Some(true)
              )
            )
          )
        },
        test("ids") {
          val idsQuery = ids("1", "2", "3")

          assert(idsQuery)(
            equalTo(
              Ids[Any](
                values = Chunk("1", "2", "3")
              )
            )
          )
        },
        test("kNN") {
          val queryString         = kNN("stringField", 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryBool           = kNN("boolField", 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryInt            = kNN("intField", 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryStringTs       = kNN(TestDocument.stringField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryBoolTs         = kNN(TestDocument.booleanField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryIntTs          = kNN(TestDocument.intField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryWithSimilarity = kNN(TestDocument.stringField, 5, 10, Chunk(1.1, 2.2, 3.3)).similarity(3.14)

          assert(queryString)(
            equalTo(
              KNN[Any](
                field = "stringField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryBool)(
            equalTo(
              KNN[Any](
                field = "boolField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryInt)(
            equalTo(
              KNN[Any](
                field = "intField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryStringTs)(
            equalTo(
              KNN[TestDocument](
                field = "stringField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryBoolTs)(
            equalTo(
              KNN[TestDocument](
                field = "booleanField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryIntTs)(
            equalTo(
              KNN[TestDocument](
                field = "intField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = None
              )
            )
          ) &&
          assert(queryWithSimilarity)(
            equalTo(
              KNN[TestDocument](
                field = "stringField",
                k = 5,
                numCandidates = 10,
                queryVector = Chunk(1.1, 2.2, 3.3),
                similarity = Some(3.14)
              )
            )
          )
        },
        test("matchAll") {
          val query          = matchAll
          val queryWithBoost = matchAll.boost(3.14)

          assert(query)(equalTo(MatchAll(boost = None))) && assert(queryWithBoost)(
            equalTo(MatchAll(boost = Some(3.14)))
          )
        },
        test("matchBooleanPrefix") {
          val queryString                 = matchBooleanPrefix("stringField", "test")
          val queryBool                   = matchBooleanPrefix("booleanField", true)
          val queryInt                    = matchBooleanPrefix("intField", 1)
          val queryStringTs               = matchBooleanPrefix(TestDocument.stringField, "test")
          val queryBoolTs                 = matchBooleanPrefix(TestDocument.booleanField, true)
          val queryIntTs                  = matchBooleanPrefix(TestDocument.intField, 1)
          val queryWithSuffix             = matchBooleanPrefix(TestDocument.stringField.raw, "test")
          val queryWithMinimumShouldMatch = matchBooleanPrefix(TestDocument.stringField, "test").minimumShouldMatch(3)

          assert(queryString)(
            equalTo(MatchBooleanPrefix[Any, String](field = "stringField", value = "test", minimumShouldMatch = None))
          ) &&
          assert(queryBool)(
            equalTo(MatchBooleanPrefix[Any, Boolean](field = "booleanField", value = true, minimumShouldMatch = None))
          ) &&
          assert(queryInt)(
            equalTo(MatchBooleanPrefix[Any, Int](field = "intField", value = 1, minimumShouldMatch = None))
          ) &&
          assert(queryStringTs)(
            equalTo(
              MatchBooleanPrefix[TestDocument, String](field = "stringField", value = "test", minimumShouldMatch = None)
            )
          ) &&
          assert(queryBoolTs)(
            equalTo(
              MatchBooleanPrefix[TestDocument, Boolean](field = "booleanField", value = true, minimumShouldMatch = None)
            )
          ) &&
          assert(queryIntTs)(
            equalTo(MatchBooleanPrefix[TestDocument, Int](field = "intField", value = 1, minimumShouldMatch = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              MatchBooleanPrefix[TestDocument, String](
                field = "stringField.raw",
                value = "test",
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithMinimumShouldMatch)(
            equalTo(
              MatchBooleanPrefix[TestDocument, String](
                field = "stringField",
                value = "test",
                minimumShouldMatch = Some(MinimumShouldMatch.Count(3))
              )
            )
          )
        },
        test("matchBooleanPrefix with optional parameters") {
          val query = matchBooleanPrefix(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .operator(Operator.And)
            .prefixLength(1)
            .name("name")

          assert(query)(
            equalTo(
              MatchBooleanPrefix[TestDocument, String](
                field = "stringField",
                value = "test",
                analyzer = Some("standard"),
                boost = Some(2.2),
                fuzziness = Some(Fuzziness.Auto),
                fuzzyRewrite = Some(RewriteMethod.TopTerms(10)),
                fuzzyTranspositions = Some(false),
                maxExpansions = Some(20),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                operator = Some(Operator.And),
                prefixLength = Some(1),
                queryName = Some("name")
              )
            )
          )
        },
        test("matches") {
          val queryString        = matches("stringField", "test")
          val queryBool          = matches("booleanField", true)
          val queryInt           = matches("intField", 1)
          val queryStringTs      = matches(TestDocument.stringField, "test")
          val queryBoolTs        = matches(TestDocument.booleanField, true)
          val queryIntTs         = matches(TestDocument.intField, 1)
          val queryWithSuffix    = matches(TestDocument.stringField.raw, "test")
          val queryDoubleTs      = matches(TestDocument.doubleField, 3.14)
          val queryWithAllParams = matches(TestDocument.stringField, "this is a test")
            .analyzer("standard")
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .lenient(true)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .name("match")
            .operator(Operator.And)
            .prefixLength(1)
            .zeroTermsQuery(ZeroTermsQuery.All)

          assert(queryString)(equalTo(Match[Any, String](field = "stringField", value = "test"))) &&
          assert(queryBool)(equalTo(Match[Any, Boolean](field = "booleanField", value = true))) &&
          assert(queryInt)(equalTo(Match[Any, Int](field = "intField", value = 1))) &&
          assert(queryStringTs)(
            equalTo(Match[TestDocument, String](field = "stringField", value = "test"))
          ) &&
          assert(queryBoolTs)(
            equalTo(Match[TestDocument, Boolean](field = "booleanField", value = true))
          ) &&
          assert(queryIntTs)(equalTo(Match[TestDocument, Int](field = "intField", value = 1))) &&
          assert(queryWithSuffix)(
            equalTo(Match[TestDocument, String](field = "stringField.raw", value = "test"))
          ) &&
          assert(queryDoubleTs)(
            equalTo(Match[TestDocument, Double](field = "doubleField", value = 3.14))
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              Match[TestDocument, String](
                field = "stringField",
                value = "this is a test",
                analyzer = Some("standard"),
                autoGenerateSynonymsPhraseQuery = Some(false),
                boost = Some(2.2),
                fuzziness = Some(Fuzziness.Auto),
                fuzzyRewrite = Some(RewriteMethod.TopTerms(10)),
                fuzzyTranspositions = Some(false),
                lenient = Some(true),
                maxExpansions = Some(20),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                operator = Some(Operator.And),
                prefixLength = Some(1),
                queryName = Some("match"),
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          )
        },
        test("matchNone") {
          assert(matchNone)(equalTo(MatchNone())) && assert(matchNone.name("name"))(
            equalTo(MatchNone(queryName = Some("name")))
          )
        },
        test("matchPhrase") {
          val query           = matchPhrase("stringField", "this is a test")
          val queryTs         = matchPhrase(TestDocument.stringField, "this is a test")
          val queryWithSuffix = matchPhrase(TestDocument.stringField.raw, "this is a test")
          val queryWithBoost  = matchPhrase(TestDocument.stringField, "this is a test").boost(3)
          val withZeroTerms   = query.zeroTermsQuery(ZeroTermsQuery.All)

          assert(withZeroTerms)(
            equalTo(
              MatchPhrase[Any](
                field = "stringField",
                value = "this is a test",
                boost = None,
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          ) &&
          assert(query)(equalTo(MatchPhrase[Any](field = "stringField", value = "this is a test", boost = None))) &&
          assert(queryTs)(
            equalTo(MatchPhrase[TestDocument](field = "stringField", value = "this is a test", boost = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(MatchPhrase[TestDocument](field = "stringField.raw", value = "this is a test", boost = None))
          ) &&
          assert(queryWithBoost)(
            equalTo(MatchPhrase[TestDocument](field = "stringField", value = "this is a test", boost = Some(3)))
          )
        },
        test("matchPhrase with optional parameters") {
          val query = matchPhrase(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .name("name")
            .slop(1)
            .zeroTermsQuery(ZeroTermsQuery.All)

          assert(query)(
            equalTo(
              MatchPhrase[TestDocument](
                field = "stringField",
                value = "test",
                analyzer = Some("standard"),
                boost = Some(2.2),
                queryName = Some("name"),
                slop = Some(1),
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          )
        },
        test("matchPhrasePrefix") {
          val query   = matchPhrasePrefix("stringField", "test")
          val queryTs = matchPhrasePrefix(TestDocument.stringField, "test")

          assert(query)(equalTo(MatchPhrasePrefix[Any](field = "stringField", value = "test"))) &&
          assert(queryTs)(equalTo(MatchPhrasePrefix[TestDocument](field = "stringField", value = "test")))
        },
        test("matchPhrasePrefix with optional parameters") {
          val query = matchPhrasePrefix(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .maxExpansions(20)
            .name("name")
            .slop(1)
            .zeroTermsQuery(ZeroTermsQuery.All)

          assert(query)(
            equalTo(
              MatchPhrasePrefix[TestDocument](
                field = "stringField",
                value = "test",
                analyzer = Some("standard"),
                boost = Some(2.2),
                maxExpansions = Some(20),
                queryName = Some("name"),
                slop = Some(1),
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          )
        },
        test("multiMatch") {
          val query                       = multiMatch("this is a test")
          val queryWithFields             = multiMatch("this is a test").fields("stringField1", "stringField2")
          val queryWithFieldsTs           = multiMatch("this is a test").fields(TestDocument.stringField)
          val queryWithFieldsSuffix       = multiMatch("this is a test").fields(TestDocument.stringField.raw)
          val queryWithType               = multiMatch("this is a test").matchingType(BestFields)
          val queryWithBoost              = multiMatch("this is a test").boost(2.2)
          val queryWithMinimumShouldMatch = multiMatch("this is a test").minimumShouldMatch(2)
          val queryWithAllParams          = multiMatch("this is a test")
            .fields(TestDocument.stringField)
            .matchingType(BestFields)
            .boost(2.2)
            .minimumShouldMatch(2)

          assert(query)(
            equalTo(
              MultiMatch[Any](
                fields = Chunk.empty,
                value = "this is a test",
                matchingType = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithFields)(
            equalTo(
              MultiMatch[Any](
                fields = Chunk("stringField1", "stringField2"),
                value = "this is a test",
                matchingType = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithFieldsTs)(
            equalTo(
              MultiMatch[TestDocument](
                fields = Chunk("stringField"),
                value = "this is a test",
                matchingType = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithFieldsSuffix)(
            equalTo(
              MultiMatch[TestDocument](
                fields = Chunk("stringField.raw"),
                value = "this is a test",
                matchingType = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithType)(
            equalTo(
              MultiMatch[Any](
                fields = Chunk.empty,
                value = "this is a test",
                matchingType = Some(BestFields),
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              MultiMatch[Any](
                fields = Chunk.empty,
                value = "this is a test",
                matchingType = None,
                boost = Some(2.2),
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithMinimumShouldMatch)(
            equalTo(
              MultiMatch[Any](
                fields = Chunk.empty,
                value = "this is a test",
                matchingType = None,
                boost = None,
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
              )
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              MultiMatch[TestDocument](
                fields = Chunk("stringField"),
                value = "this is a test",
                matchingType = Some(BestFields),
                boost = Some(2.2),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
              )
            )
          )
        },
        test("multiMatch with optional parameters") {
          val query = multiMatch("test")
            .fields(TestDocument.stringField)
            .analyzer("standard")
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .lenient(true)
            .matchingType(MultiMatchType.MostFields)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .operator(Operator.And)
            .prefixLength(1)
            .name("name")
            .slop(1)
            .tieBreaker(0.3)
            .zeroTermsQuery(ZeroTermsQuery.All)

          assert(query)(
            equalTo(
              MultiMatch[TestDocument](
                fields = Chunk("stringField"),
                value = "test",
                analyzer = Some("standard"),
                autoGenerateSynonymsPhraseQuery = Some(false),
                boost = Some(2.2),
                fuzziness = Some(Fuzziness.Auto),
                fuzzyRewrite = Some(RewriteMethod.TopTerms(10)),
                fuzzyTranspositions = Some(false),
                lenient = Some(true),
                matchingType = Some(MultiMatchType.MostFields),
                maxExpansions = Some(20),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                operator = Some(Operator.And),
                prefixLength = Some(1),
                queryName = Some("name"),
                slop = Some(1),
                tieBreaker = Some(0.3),
                zeroTermsQuery = Some(ZeroTermsQuery.All)
              )
            )
          )
        },
        test("nested") {
          val query                   = nested("testField", matchAll)
          val queryTs                 = nested(TestDocument.subDocumentList, matchAll)
          val queryWithIgnoreUnmapped = nested(TestDocument.subDocumentList, matchAll).ignoreUnmappedTrue
          val queryWithInnerHits      =
            nested(TestDocument.subDocumentList, matchAll).innerHits(InnerHits().from(0).name("innerHitName").size(3))
          val queryWithInnerHitsEmpty = nested(TestDocument.subDocumentList, matchAll).innerHits
          val queryWithScoreMode      = nested(TestDocument.subDocumentList, matchAll).scoreMode(ScoreMode.Avg)
          val queryWithAllParams      = nested(TestDocument.subDocumentList, matchAll).ignoreUnmappedFalse
            .innerHits(InnerHits().name("innerHitName"))
            .scoreMode(ScoreMode.Max)

          assert(query)(
            equalTo(
              Nested[Any](
                path = "testField",
                query = MatchAll(boost = None),
                scoreMode = None,
                ignoreUnmapped = None,
                innerHitsField = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = None,
                ignoreUnmapped = None,
                innerHitsField = None
              )
            )
          ) &&
          assert(queryWithIgnoreUnmapped)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = None,
                ignoreUnmapped = Some(true),
                innerHitsField = None
              )
            )
          ) &&
          assert(queryWithInnerHits)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = None,
                ignoreUnmapped = None,
                innerHitsField = Some(
                  InnerHits(
                    excluded = Chunk(),
                    included = Chunk(),
                    from = Some(0),
                    highlights = None,
                    name = Some("innerHitName"),
                    size = Some(3)
                  )
                )
              )
            )
          ) &&
          assert(queryWithInnerHitsEmpty)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = None,
                ignoreUnmapped = None,
                innerHitsField = Some(
                  InnerHits(
                    excluded = Chunk(),
                    included = Chunk(),
                    from = None,
                    highlights = None,
                    name = None,
                    size = None
                  )
                )
              )
            )
          ) &&
          assert(queryWithScoreMode)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = Some(ScoreMode.Avg),
                ignoreUnmapped = None,
                innerHitsField = None
              )
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              Nested[TestDocument](
                path = "subDocumentList",
                query = MatchAll(boost = None),
                scoreMode = Some(ScoreMode.Max),
                ignoreUnmapped = Some(false),
                innerHitsField = Some(
                  InnerHits(
                    excluded = Chunk(),
                    included = Chunk(),
                    from = None,
                    highlights = None,
                    name = Some("innerHitName"),
                    size = None
                  )
                )
              )
            )
          )
        },
        test("parentId") {
          val query                        = parentId("answer", "1")
          val queryWithIgnoreUnmappedTrue  = parentId("answer", "1").ignoreUnmappedTrue
          val queryWithIgnoreUnmappedFalse = parentId("answer", "1").ignoreUnmappedFalse

          assert(query)(equalTo(ParentId(childType = "answer", id = "1", ignoreUnmapped = None))) &&
          assert(queryWithIgnoreUnmappedTrue)(
            equalTo(ParentId(childType = "answer", id = "1", ignoreUnmapped = Some(true)))
          ) &&
          assert(queryWithIgnoreUnmappedFalse)(
            equalTo(ParentId(childType = "answer", id = "1", ignoreUnmapped = Some(false)))
          )
        },
        test("prefix") {
          val query                    = prefix("stringField", "test")
          val queryTs                  = prefix(TestDocument.stringField, "test")
          val queryWithSuffix          = prefix(TestDocument.stringField.keyword, "test")
          val queryWithCaseInsensitive = prefix(TestDocument.stringField, "test").caseInsensitiveTrue

          assert(query)(
            equalTo(Prefix[Any](field = "stringField", value = "test", caseInsensitive = None))
          ) &&
          assert(queryTs)(
            equalTo(Prefix[TestDocument](field = "stringField", value = "test", caseInsensitive = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Prefix[TestDocument](field = "stringField.keyword", value = "test", caseInsensitive = None)
            )
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(
              Prefix[TestDocument](field = "stringField", value = "test", caseInsensitive = Some(true))
            )
          )
        },
        test("prefix with optional parameters") {
          val query = prefix(TestDocument.stringField, "test")
            .boost(2.2)
            .caseInsensitive(true)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)

          assert(query)(
            equalTo(
              Prefix[TestDocument](
                field = "stringField",
                value = "test",
                boost = Some(2.2),
                caseInsensitive = Some(true),
                queryName = Some("name"),
                rewrite = Some(RewriteMethod.ConstantScore)
              )
            )
          )
        },
        test("queryString") {
          val queryNoFields        = queryString("(new york city) OR (big apple)")
          val queryWithFields      = queryString("(new york city) OR (big apple)").fields("title", "description")
          val queryWithTypedFields =
            queryString("(new york city) OR (big apple)").fields(Chunk(TestDocument.stringField))
          val queryWithMinShouldMatch = queryNoFields.minimumShouldMatch(1)
          val queryWithDefaultField   = queryNoFields.defaultField("title")
          val queryFieldsThenDefault  = queryWithFields.defaultField("title")
          val queryDefaultThenFields  = queryWithDefaultField.fields("title", "description")
          val queryAllParams          = queryWithFields.minimumShouldMatch(1).boost(2.0)
          assert(queryNoFields)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk.empty,
                defaultField = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithFields)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk("title", "description"),
                defaultField = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithTypedFields)(
            equalTo(
              QueryString[TestDocument](
                query = "(new york city) OR (big apple)",
                fields = Chunk("stringField"),
                defaultField = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithMinShouldMatch)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk.empty,
                defaultField = None,
                boost = None,
                minimumShouldMatch = Some(MinimumShouldMatch.Count(1))
              )
            )
          ) &&
          assert(queryWithDefaultField)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk.empty,
                defaultField = Some("title"),
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryFieldsThenDefault)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk.empty,
                defaultField = Some("title"),
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryDefaultThenFields)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk("title", "description"),
                defaultField = None,
                boost = None,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              QueryString[Any](
                query = "(new york city) OR (big apple)",
                fields = Chunk("title", "description"),
                defaultField = None,
                boost = Some(2.0),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(1))
              )
            )
          )
        },
        test("queryString with optional parameters") {
          val query = queryString("test")
            .fields(TestDocument.stringField)
            .allowLeadingWildcard(false)
            .analyzer("standard")
            .analyzeWildcard(true)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .defaultOperator(Operator.And)
            .enablePositionIncrements(false)
            .fuzziness(Fuzziness.Auto)
            .fuzzyMaxExpansions(20)
            .fuzzyPrefixLength(1)
            .fuzzyTranspositions(false)
            .lenient(true)
            .matchingType(MultiMatchType.MostFields)
            .maxDeterminizedStates(5000)
            .minimumShouldMatch(2)
            .phraseSlop(1)
            .name("name")
            .quoteAnalyzer("simple")
            .quoteFieldSuffix(".exact")
            .rewrite(RewriteMethod.ConstantScore)
            .tieBreaker(0.3)
            .timeZone(ZoneId.of("+01:00"))

          assert(query)(
            equalTo(
              QueryString[TestDocument](
                defaultField = None,
                fields = Chunk("stringField"),
                query = "test",
                allowLeadingWildcard = Some(false),
                analyzer = Some("standard"),
                analyzeWildcard = Some(true),
                autoGenerateSynonymsPhraseQuery = Some(false),
                boost = Some(2.2),
                defaultOperator = Some(Operator.And),
                enablePositionIncrements = Some(false),
                fuzziness = Some(Fuzziness.Auto),
                fuzzyMaxExpansions = Some(20),
                fuzzyPrefixLength = Some(1),
                fuzzyTranspositions = Some(false),
                lenient = Some(true),
                matchingType = Some(MultiMatchType.MostFields),
                maxDeterminizedStates = Some(5000),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                phraseSlop = Some(1),
                queryName = Some("name"),
                quoteAnalyzer = Some("simple"),
                quoteFieldSuffix = Some(".exact"),
                rewrite = Some(RewriteMethod.ConstantScore),
                tieBreaker = Some(0.3),
                timeZone = Some(ZoneId.of("+01:00"))
              )
            )
          )
        },
        test("range") {
          val query                    = range("testField")
          val queryString              = range(TestDocument.stringField)
          val queryInt                 = range(TestDocument.intField)
          val queryWithSuffix          = range(TestDocument.stringField.suffix("test"))
          val queryLowerBound          = range(TestDocument.doubleField).gt(3.14)
          val queryUpperBound          = range(TestDocument.doubleField).lt(10.21)
          val queryInclusiveLowerBound = range(TestDocument.intField).gte(10)
          val queryInclusiveUpperBound = range(TestDocument.intField).lte(21)
          val queryMixedBounds         = queryLowerBound.lte(21.0)
          val queryWithBoostParam      = queryMixedBounds.boost(2.8)
          val queryWithFormatParam     = range(TestDocument.dateField).gt(LocalDate.of(2023, 5, 11)).format("yyyy-MM-dd")

          assert(query)(
            equalTo(
              Range[Any, Any, Unbounded.type, Unbounded.type](
                field = "testField",
                lower = Unbounded,
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryString)(
            equalTo(
              Range[TestDocument, String, Unbounded.type, Unbounded.type](
                field = "stringField",
                lower = Unbounded,
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryInt)(
            equalTo(
              Range[TestDocument, Int, Unbounded.type, Unbounded.type](
                field = "intField",
                lower = Unbounded,
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Range[TestDocument, String, Unbounded.type, Unbounded.type](
                field = "stringField.test",
                lower = Unbounded,
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryLowerBound)(
            equalTo(
              Range[TestDocument, Double, GreaterThan[Double], Unbounded.type](
                field = "doubleField",
                lower = GreaterThan(3.14),
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryUpperBound)(
            equalTo(
              Range[TestDocument, Double, Unbounded.type, LessThan[Double]](
                field = "doubleField",
                lower = Unbounded,
                upper = LessThan(10.21),
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryInclusiveLowerBound)(
            equalTo(
              Range[TestDocument, Int, GreaterThanOrEqualTo[Int], Unbounded.type](
                field = "intField",
                lower = GreaterThanOrEqualTo(10),
                upper = Unbounded,
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryInclusiveUpperBound)(
            equalTo(
              Range[TestDocument, Int, Unbounded.type, LessThanOrEqualTo[Int]](
                field = "intField",
                lower = Unbounded,
                upper = LessThanOrEqualTo(21),
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryMixedBounds)(
            equalTo(
              Range[TestDocument, Double, GreaterThan[Double], LessThanOrEqualTo[Double]](
                field = "doubleField",
                lower = GreaterThan(3.14),
                upper = LessThanOrEqualTo(21.0),
                boost = None,
                format = None
              )
            )
          ) &&
          assert(queryWithBoostParam)(
            equalTo(
              Range[TestDocument, Double, GreaterThan[Double], LessThanOrEqualTo[Double]](
                field = "doubleField",
                lower = GreaterThan(3.14),
                upper = LessThanOrEqualTo(21),
                boost = Some(2.8),
                format = None
              )
            )
          ) &&
          assert(queryWithFormatParam)(
            equalTo(
              Range[TestDocument, LocalDate, GreaterThan[LocalDate], Unbounded.type](
                field = "dateField",
                lower = GreaterThan(LocalDate.of(2023, 5, 11)),
                upper = Unbounded,
                boost = None,
                format = Some("yyyy-MM-dd")
              )
            )
          )
        },
        test("range with optional parameters") {
          val query = range(TestDocument.intField)
            .gte(10)
            .boost(2.2)
            .name("name")
            .relation(RangeRelation.Within)
            .timeZone(ZoneId.of("+01:00"))

          assert(query)(
            equalTo(
              Range[TestDocument, Int, GreaterThanOrEqualTo[Int], Unbounded.type](
                field = "intField",
                lower = GreaterThanOrEqualTo(10),
                upper = Unbounded,
                format = None,
                boost = Some(2.2),
                queryName = Some("name"),
                relation = Some(RangeRelation.Within),
                timeZone = Some(ZoneId.of("+01:00"))
              )
            )
          )
        },
        test("rankFeature") {
          val query                 = rankFeature("intField")
          val queryTs               = rankFeature(TestDocument.intField)
          val queryOptionalField    = rankFeature(Field[TestDocument, Option[Double]](None, "pageRank"))
          val queryWithLinear       = rankFeature(TestDocument.intField).linear
          val queryWithLog          = rankFeature(TestDocument.intField).log(4)
          val queryWithSaturation   = rankFeature(TestDocument.intField).saturation(8)
          val queryWithSigmoid      = rankFeature(TestDocument.intField).sigmoid(pivot = 7, exponent = 0.6)
          val queryWithLastFunction = rankFeature(TestDocument.intField).log(4).linear
          val queryWithAllParams    = rankFeature(TestDocument.intField).saturation(8).boost(2.2).name("popularity")

          assert(query)(
            equalTo(RankFeature[Any](field = "intField", boost = None, function = None, queryName = None))
          ) &&
          assert(queryTs)(
            equalTo(RankFeature[TestDocument](field = "intField", boost = None, function = None, queryName = None))
          ) &&
          assert(queryOptionalField)(
            equalTo(RankFeature[TestDocument](field = "pageRank", boost = None, function = None, queryName = None))
          ) &&
          assert(queryWithLinear)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = None,
                function = Some(RankFeatureFunction.Linear),
                queryName = None
              )
            )
          ) &&
          assert(queryWithLog)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = None,
                function = Some(RankFeatureFunction.Log(4)),
                queryName = None
              )
            )
          ) &&
          assert(queryWithSaturation)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = None,
                function = Some(RankFeatureFunction.Saturation(8)),
                queryName = None
              )
            )
          ) &&
          assert(queryWithSigmoid)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = None,
                function = Some(RankFeatureFunction.Sigmoid(pivot = 7, exponent = 0.6)),
                queryName = None
              )
            )
          ) &&
          assert(queryWithLastFunction)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = None,
                function = Some(RankFeatureFunction.Linear),
                queryName = None
              )
            )
          ) &&
          assert(queryWithAllParams)(
            equalTo(
              RankFeature[TestDocument](
                field = "intField",
                boost = Some(2.2),
                function = Some(RankFeatureFunction.Saturation(8)),
                queryName = Some("popularity")
              )
            )
          )
        },
        test("regexp") {
          val query                    = regexp("stringField", "t.*st")
          val queryTs                  = regexp(TestDocument.stringField, "t.*st")
          val queryWithCaseInsensitive = regexp(TestDocument.stringField, "t.*st").caseInsensitiveTrue
          val queryWithSuffix          = regexp(TestDocument.stringField.raw, "t.*st")

          assert(query)(equalTo(Regexp[Any](field = "stringField", value = "t.*st", caseInsensitive = None))) &&
          assert(queryTs)(
            equalTo(Regexp[TestDocument](field = "stringField", value = "t.*st", caseInsensitive = None))
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(Regexp[TestDocument](field = "stringField", value = "t.*st", caseInsensitive = Some(true)))
          ) &&
          assert(queryWithSuffix)(
            equalTo(Regexp[TestDocument](field = "stringField.raw", value = "t.*st", caseInsensitive = None))
          )
        },
        test("regexp with optional parameters") {
          val query = regexp(TestDocument.stringField, "test")
            .boost(2.2)
            .caseInsensitive(true)
            .flags(RegexpFlag.Intersection, RegexpFlag.Interval)
            .maxDeterminizedStates(5000)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)

          assert(query)(
            equalTo(
              Regexp[TestDocument](
                field = "stringField",
                value = "test",
                boost = Some(2.2),
                caseInsensitive = Some(true),
                flags = Chunk(RegexpFlag.Intersection, RegexpFlag.Interval),
                maxDeterminizedStates = Some(5000),
                queryName = Some("name"),
                rewrite = Some(RewriteMethod.ConstantScore)
              )
            )
          )
        },
        test("script") {
          val query =
            ElasticQuery.script(Script("doc['day_of_week'].value > params['day']").params("day" -> 2).lang(Painless))
          val queryWithBoost = ElasticQuery.script(Script("doc['day_of_week'].value > 2")).boost(2.0)

          assert(query)(
            equalTo(
              zio.elasticsearch.query.Script(
                script = Script(
                  source = "doc['day_of_week'].value > params['day']",
                  params = Map("day" -> 2),
                  lang = Some(Painless)
                ),
                boost = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              zio.elasticsearch.query.Script(
                script = Script(
                  source = "doc['day_of_week'].value > 2",
                  params = Map.empty,
                  lang = None
                ),
                boost = Some(2.0)
              )
            )
          )
        },
        test("scriptScore") {
          val query   = scriptScore(matches("stringField", "test"), Script("doc['intField'].value * 2"))
          val queryTs =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2"))
          val queryWithBoost =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2")).boost(2.0)
          val queryWithMinScore =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2")).minScore(5.0)

          assert(query)(
            equalTo(
              ScriptScore[Any](
                query = Match("stringField", "test"),
                script = Script(source = "doc['intField'].value * 2", params = Map.empty, lang = None),
                boost = None,
                minScore = None
              )
            )
          ) &&
          assert(queryTs)(
            equalTo(
              ScriptScore[TestDocument](
                query = Match("stringField", "test"),
                script = Script(source = "doc['intField'].value * 2", params = Map.empty, lang = None),
                boost = None,
                minScore = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              ScriptScore[TestDocument](
                query = Match("stringField", "test"),
                script = Script(source = "doc['intField'].value * 2", params = Map.empty, lang = None),
                boost = Some(2.0),
                minScore = None
              )
            )
          ) &&
          assert(queryWithMinScore)(
            equalTo(
              ScriptScore[TestDocument](
                query = Match("stringField", "test"),
                script = Script(source = "doc['intField'].value * 2", params = Map.empty, lang = None),
                boost = None,
                minScore = Some(5.0)
              )
            )
          )
        },
        test("simpleQueryString") {
          val queryNoFields           = simpleQueryString("test")
          val queryWithFields         = simpleQueryString("test").fields("stringField1", "stringField2")
          val queryTyped              = simpleQueryString("test").fields(Chunk(TestDocument.stringField))
          val queryWithMinShouldMatch = queryNoFields.minimumShouldMatch(2)
          val queryAllParams          = SimpleQueryString(
            query = "test",
            fields = Chunk.empty,
            minimumShouldMatch = Some(MinimumShouldMatch.Count(1))
          )

          assert(queryNoFields)(
            equalTo(
              SimpleQueryString[Any](
                query = "test",
                fields = Chunk.empty,
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithFields)(
            equalTo(
              SimpleQueryString[Any](
                query = "test",
                fields = Chunk("stringField1", "stringField2"),
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryTyped)(
            equalTo(
              SimpleQueryString[TestDocument](
                query = "test",
                fields = Chunk("stringField"),
                minimumShouldMatch = None
              )
            )
          ) &&
          assert(queryWithMinShouldMatch)(
            equalTo(
              SimpleQueryString[Any](
                query = "test",
                fields = Chunk.empty,
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2))
              )
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              SimpleQueryString(
                query = "test",
                fields = Chunk.empty,
                minimumShouldMatch = Some(MinimumShouldMatch.Count(1))
              )
            )
          )
        },
        test("simpleQueryString with optional parameters") {
          val query = simpleQueryString("test", TestDocument.stringField)
            .analyzer("standard")
            .analyzeWildcard(true)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .defaultOperator(Operator.And)
            .flags(SimpleQueryStringFlag.And, SimpleQueryStringFlag.Prefix)
            .fuzzyMaxExpansions(20)
            .fuzzyPrefixLength(1)
            .fuzzyTranspositions(false)
            .lenient(true)
            .minimumShouldMatch(2)
            .name("name")
            .quoteFieldSuffix(".exact")

          assert(query)(
            equalTo(
              SimpleQueryString[TestDocument](
                fields = Chunk("stringField"),
                query = "test",
                analyzer = Some("standard"),
                analyzeWildcard = Some(true),
                autoGenerateSynonymsPhraseQuery = Some(false),
                boost = Some(2.2),
                defaultOperator = Some(Operator.And),
                flags = Chunk(SimpleQueryStringFlag.And, SimpleQueryStringFlag.Prefix),
                fuzzyMaxExpansions = Some(20),
                fuzzyPrefixLength = Some(1),
                fuzzyTranspositions = Some(false),
                lenient = Some(true),
                minimumShouldMatch = Some(MinimumShouldMatch.Count(2)),
                queryName = Some("name"),
                quoteFieldSuffix = Some(".exact")
              )
            )
          )
        },
        test("startsWith") {
          val query                    = startsWith("testField", "test")
          val queryTs                  = startsWith(TestDocument.stringField, "test")
          val queryWithSuffix          = startsWith(TestDocument.stringField.raw, "test")
          val queryWithBoost           = startsWith(TestDocument.stringField, "test").boost(10.21)
          val queryWithCaseInsensitive = startsWith(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryAllParams           = startsWith(TestDocument.stringField, "test").boost(3.14).caseInsensitiveFalse

          assert(query)(
            equalTo(Wildcard[Any](field = "testField", value = "test*", boost = None, caseInsensitive = None))
          ) &&
          assert(queryTs)(
            equalTo(
              Wildcard[TestDocument](field = "stringField", value = "test*", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Wildcard[TestDocument](field = "stringField.raw", value = "test*", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "test*",
                boost = Some(10.21),
                caseInsensitive = None
              )
            )
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(
              Wildcard[TestDocument](field = "stringField", value = "test*", boost = None, caseInsensitive = Some(true))
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "test*",
                boost = Some(3.14),
                caseInsensitive = Some(false)
              )
            )
          )
        },
        test("term") {
          val queryString              = term("stringField", "test")
          val queryBool                = term("booleanField", true)
          val queryInt                 = term("intField", 1)
          val queryStringTs            = term(TestDocument.stringField, "test")
          val queryBoolTs              = term(TestDocument.booleanField, true)
          val queryIntTs               = term(TestDocument.intField, 1)
          val queryWithSuffix          = term(TestDocument.stringField.keyword, "test")
          val queryWithBoost           = term(TestDocument.stringField, "test").boost(10.21)
          val queryWithCaseInsensitive = term(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryAllParams           = term(TestDocument.stringField, "test").boost(3.14).caseInsensitiveFalse

          assert(queryString)(
            equalTo(Term[Any, String](field = "stringField", value = "test", boost = None, caseInsensitive = None))
          ) &&
          assert(queryBool)(
            equalTo(Term[Any, Boolean](field = "booleanField", value = true, boost = None, caseInsensitive = None))
          ) &&
          assert(queryInt)(
            equalTo(Term[Any, Int](field = "intField", value = 1, boost = None, caseInsensitive = None))
          ) &&
          assert(queryStringTs)(
            equalTo(
              Term[TestDocument, String](field = "stringField", value = "test", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryBoolTs)(
            equalTo(
              Term[TestDocument, Boolean](field = "booleanField", value = true, boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryIntTs)(
            equalTo(Term[TestDocument, Int](field = "intField", value = 1, boost = None, caseInsensitive = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Term[TestDocument, String](
                field = "stringField.keyword",
                value = "test",
                boost = None,
                caseInsensitive = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              Term[TestDocument, String](
                field = "stringField",
                value = "test",
                boost = Some(10.21),
                caseInsensitive = None
              )
            )
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(
              Term[TestDocument, String](
                field = "stringField",
                value = "test",
                boost = None,
                caseInsensitive = Some(true)
              )
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              Term[TestDocument, String](
                field = "stringField",
                value = "test",
                boost = Some(3.14),
                caseInsensitive = Some(false)
              )
            )
          )
        },
        test("terms") {
          val queryString     = terms("stringField", "a", "b", "c")
          val queryBool       = terms("booleanField", true, false)
          val queryInt        = terms("intField", 1, 2, 3)
          val queryStringTs   = terms(TestDocument.stringField, "a", "b", "c")
          val queryBoolTs     = terms(TestDocument.booleanField, true, false)
          val queryIntTs      = terms(TestDocument.intField, 1, 2, 3)
          val queryWithSuffix = terms(TestDocument.stringField.keyword, "a", "b", "c")
          val queryWithBoost  = terms(TestDocument.stringField, "a", "b", "c").boost(10.21)

          assert(queryString)(
            equalTo(Terms[Any, String](field = "stringField", values = Chunk("a", "b", "c"), boost = None))
          ) &&
          assert(queryBool)(
            equalTo(Terms[Any, Boolean](field = "booleanField", values = Chunk(true, false), boost = None))
          ) &&
          assert(queryInt)(
            equalTo(Terms[Any, Int](field = "intField", values = Chunk(1, 2, 3), boost = None))
          ) &&
          assert(queryStringTs)(
            equalTo(Terms[TestDocument, String](field = "stringField", values = Chunk("a", "b", "c"), boost = None))
          ) &&
          assert(queryBoolTs)(
            equalTo(Terms[TestDocument, Boolean](field = "booleanField", values = Chunk(true, false), boost = None))
          ) &&
          assert(queryIntTs)(
            equalTo(Terms[TestDocument, Int](field = "intField", values = Chunk(1, 2, 3), boost = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Terms[TestDocument, String](field = "stringField.keyword", values = Chunk("a", "b", "c"), boost = None)
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              Terms[TestDocument, String](field = "stringField", values = Chunk("a", "b", "c"), boost = Some(10.21))
            )
          )
        },
        test("terms with lookup") {
          val lookup        = TermsLookup(IndexName("users"), DocumentId("1"), "following")
          val query         = terms("stringField", lookup)
          val queryTs       = terms(TestDocument.stringField, lookup)
          val queryWithPath =
            terms(
              TestDocument.intField,
              TermsLookup(
                IndexName("users"),
                DocumentId("1"),
                TestDocument.vectorField
              )
            )
          val queryAllParams =
            terms(TestDocument.stringField, lookup.routing(Routing("routing"))).boost(2.0).name("name")

          assert(query)(
            equalTo(TermsByLookup[Any](field = "stringField", lookup = lookup, boost = None, queryName = None))
          ) &&
          assert(queryTs)(
            equalTo(TermsByLookup[TestDocument](field = "stringField", lookup = lookup, boost = None, queryName = None))
          ) &&
          assert(queryWithPath)(
            equalTo(
              TermsByLookup[TestDocument](
                field = "intField",
                lookup = TermsLookup(IndexName("users"), DocumentId("1"), "vectorField"),
                boost = None,
                queryName = None
              )
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              TermsByLookup[TestDocument](
                field = "stringField",
                lookup = TermsLookup(IndexName("users"), DocumentId("1"), "following", Some(Routing("routing"))),
                boost = Some(2.0),
                queryName = Some("name")
              )
            )
          )
        },
        test("termsSet") {
          val queryString =
            termsSet(field = "stringField", minimumShouldMatchField = "required_matches", terms = "a", "b", "c")
          val queryBool =
            termsSet(field = "booleanField", minimumShouldMatchField = "required_matches", terms = true, false)
          val queryInt      = termsSet(field = "intField", minimumShouldMatchField = "required_matches", terms = 1, 2, 3)
          val queryStringTs = termsSet(
            field = TestDocument.stringField,
            minimumShouldMatchField = TestDocument.stringField,
            terms = "a",
            "b",
            "c"
          )
          val queryBoolTs = termsSet(
            field = TestDocument.booleanField,
            minimumShouldMatchField = TestDocument.booleanField,
            terms = true,
            false
          )
          val queryIntTs =
            termsSet(field = TestDocument.intField, minimumShouldMatchField = TestDocument.intField, terms = 1, 2, 3)
          val queryWithSuffix =
            termsSet(
              field = TestDocument.stringField.keyword,
              minimumShouldMatchField = TestDocument.stringField,
              terms = "a",
              "b",
              "c"
            )
          val queryWithBoost =
            termsSet(field = "intField", minimumShouldMatchField = "required_matches", terms = 1, 2, 3).boost(10.0)

          assert(queryString)(
            equalTo(
              TermsSet[Any, String](
                field = "stringField",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = Some("required_matches"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryBool)(
            equalTo(
              TermsSet[Any, Boolean](
                field = "booleanField",
                terms = Chunk(true, false),
                minimumShouldMatchField = Some("required_matches"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryInt)(
            equalTo(
              TermsSet[Any, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = Some("required_matches"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryStringTs)(
            equalTo(
              TermsSet[TestDocument, String](
                field = "stringField",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = Some("stringField"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryBoolTs)(
            equalTo(
              TermsSet[TestDocument, Boolean](
                field = "booleanField",
                terms = Chunk(true, false),
                minimumShouldMatchField = Some("booleanField"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryIntTs)(
            equalTo(
              TermsSet[TestDocument, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = Some("intField"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              TermsSet[TestDocument, String](
                field = "stringField.keyword",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = Some("stringField"),
                minimumShouldMatchScript = None,
                boost = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              TermsSet[Any, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = Some("required_matches"),
                minimumShouldMatchScript = None,
                boost = Some(10.0)
              )
            )
          )
        },
        test("termsSetScript") {
          val queryString = termsSetScript(
            field = "stringField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = "a",
            "b",
            "c"
          )
          val queryBool = termsSetScript(
            field = "booleanField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = true,
            false
          )
          val queryInt = termsSetScript(
            field = "intField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3
          )
          val queryStringTs = termsSetScript(
            field = TestDocument.stringField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = "a",
            "b",
            "c"
          )
          val queryBoolTs = termsSetScript(
            field = TestDocument.booleanField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = true,
            false
          )
          val queryIntTs = termsSetScript(
            field = TestDocument.intField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3
          )
          val queryWithSuffix =
            termsSetScript(
              field = TestDocument.stringField.keyword,
              minimumShouldMatchScript = Script("doc['intField'].value"),
              terms = "a",
              "b",
              "c"
            )
          val queryWithBoost = termsSetScript(
            field = "intField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3
          ).boost(10.0)

          assert(queryString)(
            equalTo(
              TermsSet[Any, String](
                field = "stringField",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryBool)(
            equalTo(
              TermsSet[Any, Boolean](
                field = "booleanField",
                terms = Chunk(true, false),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryInt)(
            equalTo(
              TermsSet[Any, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryStringTs)(
            equalTo(
              TermsSet[TestDocument, String](
                field = "stringField",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryBoolTs)(
            equalTo(
              TermsSet[TestDocument, Boolean](
                field = "booleanField",
                terms = Chunk(true, false),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryIntTs)(
            equalTo(
              TermsSet[TestDocument, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              TermsSet[TestDocument, String](
                field = "stringField.keyword",
                terms = Chunk("a", "b", "c"),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = None
              )
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              TermsSet[Any, Int](
                field = "intField",
                terms = Chunk(1, 2, 3),
                minimumShouldMatchField = None,
                minimumShouldMatchScript = Some(Script("doc['intField'].value")),
                boost = Some(10.0)
              )
            )
          )
        },
        test("wildcard") {
          val query                    = wildcard("testField", "test")
          val queryTs                  = wildcard(TestDocument.stringField, "test")
          val queryWithSuffix          = wildcard(TestDocument.stringField.raw, "test")
          val queryWithBoost           = wildcard(TestDocument.stringField, "test").boost(10.21)
          val queryWithCaseInsensitive = wildcard(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryAllParams           = wildcard(TestDocument.stringField, "test")
            .boost(3.14)
            .caseInsensitiveFalse
            .rewrite(RewriteMethod.ConstantScore)

          assert(query)(
            equalTo(Wildcard[Any](field = "testField", value = "test", boost = None, caseInsensitive = None))
          ) &&
          assert(queryTs)(
            equalTo(Wildcard[TestDocument](field = "stringField", value = "test", boost = None, caseInsensitive = None))
          ) &&
          assert(queryWithSuffix)(
            equalTo(
              Wildcard[TestDocument](field = "stringField.raw", value = "test", boost = None, caseInsensitive = None)
            )
          ) &&
          assert(queryWithBoost)(
            equalTo(
              Wildcard[TestDocument](field = "stringField", value = "test", boost = Some(10.21), caseInsensitive = None)
            )
          ) &&
          assert(queryWithCaseInsensitive)(
            equalTo(
              Wildcard[TestDocument](field = "stringField", value = "test", boost = None, caseInsensitive = Some(true))
            )
          ) &&
          assert(queryAllParams)(
            equalTo(
              Wildcard[TestDocument](
                field = "stringField",
                value = "test",
                boost = Some(3.14),
                caseInsensitive = Some(false),
                rewrite = Some(RewriteMethod.ConstantScore)
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        suite("bool")(
          test("filter") {
            val query          = filter(matches(TestDocument.doubleField, 39.2))
            val queryWithBoost = filter(matches(TestDocument.booleanField, true)).boost(3.14)

            val expected =
              """
                |{
                |  "bool": {
                |    "filter": [
                |      {
                |        "match": {
                |          "doubleField": 39.2
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expectedWithBoost =
              """
                |{
                |  "bool": {
                |    "filter": [
                |      {
                |        "match": {
                |          "booleanField": true
                |        }
                |      }
                |    ],
                |    "boost": 3.14
                |  }
                |}
                |""".stripMargin

            assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
            assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
          },
          test("must") {
            val query          = must(matchPhrase(TestDocument.stringField, "test"))
            val queryWithBoost = must(terms(TestDocument.stringField, "a", "b", "c")).boost(3.14)

            val expected =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "match_phrase": {
                |          "stringField": "test"
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expectedWithBoost =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "terms": {
                |          "stringField": ["a", "b", "c"]
                |        }
                |      }
                |    ],
                |    "boost": 3.14
                |  }
                |}
                |""".stripMargin

            assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
            assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
          },
          test("mustNot") {
            val query          = mustNot(matches(TestDocument.stringField, "test"), matches("testField", "test field"))
            val queryWithBoost =
              mustNot(matches(TestDocument.stringField.keyword, "test"), matches(TestDocument.intField, 22))
                .boost(10.21)

            val expected =
              """
                |{
                |  "bool": {
                |    "must_not": [
                |      {
                |        "match": {
                |          "stringField": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "testField": "test field"
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expectedWithBoost =
              """
                |{
                |  "bool": {
                |    "must_not": [
                |      {
                |        "match": {
                |          "stringField.keyword": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "intField": 22
                |        }
                |      }
                |    ],
                |    "boost": 10.21
                |  }
                |}
                |""".stripMargin

            assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
            assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
          },
          test("should") {
            val query          = should(matches(TestDocument.stringField, "test"), matches("testField", "test field"))
            val queryWithBoost =
              should(matches(TestDocument.stringField.keyword, "test"), matches(TestDocument.intField, 22)).boost(10.21)
            val queryWithMinimumShouldMatch = should(
              matches(TestDocument.stringField.keyword, "test"),
              matches(TestDocument.intField, 22),
              exists(TestDocument.booleanField)
            ).minimumShouldMatch(2)
            val queryWithAllParams = should(
              matches(TestDocument.stringField.keyword, "test"),
              matches(TestDocument.intField, 22),
              exists(TestDocument.booleanField)
            ).boost(3.14).minimumShouldMatch(2)

            val expected =
              """
                |{
                |  "bool": {
                |    "should": [
                |      {
                |        "match": {
                |          "stringField": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "testField": "test field"
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expectedWithBoost =
              """
                |{
                |  "bool": {
                |    "should": [
                |      {
                |        "match": {
                |          "stringField.keyword": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "intField": 22
                |        }
                |      }
                |    ],
                |    "boost": 10.21
                |  }
                |}
                |""".stripMargin

            val expectedWithMinimumShouldMatch =
              """
                |{
                |  "bool": {
                |    "should": [
                |      {
                |        "match": {
                |          "stringField.keyword": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "intField": 22
                |        }
                |      },
                |      {
                |        "exists": {
                |          "field": "booleanField"
                |        }
                |      }
                |    ],
                |    "minimum_should_match": 2
                |  }
                |}
                |""".stripMargin

            val expectedWithAllParams =
              """
                |{
                |  "bool": {
                |    "should": [
                |      {
                |        "match": {
                |          "stringField.keyword": "test"
                |        }
                |      },
                |      {
                |        "match": {
                |          "intField": 22
                |        }
                |      },
                |      {
                |        "exists": {
                |          "field": "booleanField"
                |        }
                |      }
                |    ],
                |    "boost": 3.14,
                |    "minimum_should_match": 2
                |  }
                |}
                |""".stripMargin

            assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
            assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
            assert(queryWithMinimumShouldMatch.toJson(fieldPath = None))(
              equalTo(expectedWithMinimumShouldMatch.toJson)
            ) &&
            assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
          },
          test("filter + must + mustNot + should") {
            val query1 =
              filter(matchPhrase(TestDocument.stringField, "test")).must(matches(TestDocument.booleanField, true))
            val query2 = must(terms(TestDocument.stringField, "a", "b", "c"))
              .mustNot(matches(TestDocument.doubleField, 3.14), matches("testField", true), exists("anotherTestField"))
            val query3 = must(terms(TestDocument.stringField, "a", "b", "c"))
              .should(range(TestDocument.intField).gt(1).lte(100), matches(TestDocument.stringField, "test"))
              .mustNot(matches(TestDocument.intField, 50))
            val queryWithBoost              = query1.boost(3.14)
            val queryWithMinimumShouldMatch = query2.minimumShouldMatch(2)
            val queryWithAllParams          = query3.boost(3.14).minimumShouldMatch(3)

            val expected1 =
              """
                |{
                |  "bool": {
                |    "filter": [
                |      {
                |        "match_phrase": {
                |          "stringField": "test"
                |        }
                |      }
                |    ],
                |    "must": [
                |      {
                |        "match": {
                |          "booleanField": true
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expected2 =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "terms": {
                |          "stringField": ["a", "b", "c"]
                |        }
                |      }
                |    ],
                |    "must_not": [
                |      {
                |        "match": {
                |          "doubleField": 3.14
                |        }
                |      },
                |      {
                |        "match": {
                |          "testField": true
                |        }
                |      },
                |      {
                |        "exists": {
                |          "field": "anotherTestField"
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expected3 =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "terms": {
                |          "stringField": ["a", "b", "c"]
                |        }
                |      }
                |    ],
                |    "must_not": [
                |      {
                |        "match": {
                |          "intField": 50
                |        }
                |      }
                |    ],
                |    "should": [
                |      {
                |        "range": {
                |          "intField": {
                |            "gt": 1,
                |            "lte": 100
                |          }
                |        }
                |      },
                |      {
                |        "match": {
                |          "stringField": "test"
                |        }
                |      }
                |    ]
                |  }
                |}
                |""".stripMargin

            val expectedWithBoost =
              """
                |{
                |  "bool": {
                |    "filter": [
                |      {
                |        "match_phrase": {
                |          "stringField": "test"
                |        }
                |      }
                |    ],
                |    "must": [
                |      {
                |        "match": {
                |          "booleanField": true
                |        }
                |      }
                |    ],
                |    "boost": 3.14
                |  }
                |}
                |""".stripMargin

            val expectedWithMinimumShouldMatch =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "terms": {
                |          "stringField": ["a", "b", "c"]
                |        }
                |      }
                |    ],
                |    "must_not": [
                |      {
                |        "match": {
                |          "doubleField": 3.14
                |        }
                |      },
                |      {
                |        "match": {
                |          "testField": true
                |        }
                |      },
                |      {
                |        "exists": {
                |          "field": "anotherTestField"
                |        }
                |      }
                |    ],
                |    "minimum_should_match": 2
                |  }
                |}
                |""".stripMargin

            val expectedWithAllParams =
              """
                |{
                |  "bool": {
                |    "must": [
                |      {
                |        "terms": {
                |          "stringField": ["a", "b", "c"]
                |        }
                |      }
                |    ],
                |    "must_not": [
                |      {
                |        "match": {
                |          "intField": 50
                |        }
                |      }
                |    ],
                |    "should": [
                |      {
                |        "range": {
                |          "intField": {
                |            "gt": 1,
                |            "lte": 100
                |          }
                |        }
                |      },
                |      {
                |        "match": {
                |          "stringField": "test"
                |        }
                |      }
                |    ],
                |    "boost": 3.14,
                |    "minimum_should_match": 3
                |  }
                |}
                |""".stripMargin

            assert(query1.toJson(fieldPath = None))(equalTo(expected1.toJson)) &&
            assert(query2.toJson(fieldPath = None))(equalTo(expected2.toJson)) &&
            assert(query3.toJson(fieldPath = None))(equalTo(expected3.toJson)) &&
            assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
            assert(queryWithMinimumShouldMatch.toJson(fieldPath = None))(
              equalTo(expectedWithMinimumShouldMatch.toJson)
            ) &&
            assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
          },
          test("minimumShouldMatch") {
            val query                = should(matches(TestDocument.stringField, "test"))
            val queryWithCount       = query.minimumShouldMatch(MinimumShouldMatch.Count(-2))
            val queryWithPercentage  = query.minimumShouldMatch(MinimumShouldMatch.Percentage(75))
            val queryWithCombination = query.minimumShouldMatch(
              MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))
            )
            val queryWithCombinations = query.minimumShouldMatch(
              MinimumShouldMatch.Combination(
                MinimumShouldMatch.Condition(2, MinimumShouldMatch.Percentage(-25)),
                MinimumShouldMatch.Condition(9, MinimumShouldMatch.Count(-3))
              )
            )

            def expected(minimumShouldMatch: String): String =
              s"""
                 |{
                 |  "bool": {
                 |    "should": [
                 |      {
                 |        "match": {
                 |          "stringField": "test"
                 |        }
                 |      }
                 |    ],
                 |    "minimum_should_match": $minimumShouldMatch
                 |  }
                 |}
                 |""".stripMargin

            assert(queryWithCount.toJson(fieldPath = None))(equalTo(expected("-2").toJson)) &&
            assert(queryWithPercentage.toJson(fieldPath = None))(equalTo(expected("\"75%\"").toJson)) &&
            assert(queryWithCombination.toJson(fieldPath = None))(equalTo(expected("\"3<90%\"").toJson)) &&
            assert(queryWithCombinations.toJson(fieldPath = None))(equalTo(expected("\"2<-25% 9<-3\"").toJson))
          }
        ),
        test("boosting") {
          val query   = boosting(0.5, exists("stringField"), terms("booleanField", true, false))
          val queryTs = boosting(0.5, exists(TestDocument.stringField), terms(TestDocument.booleanField, true, false))

          val expected =
            """
              |{
              |  "boosting": {
              |    "positive": {
              |      "terms": {
              |       "booleanField": [ true, false ]
              |       }
              |    },
              |    "negative": {
              |      "exists": {
              |       "field": "stringField"
              |      }
              |    },
              |    "negative_boost": 0.5
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("combinedFields") {
          val query   = combinedFields("this is a test", "stringField1", "stringField2")
          val queryTs = combinedFields(
            "this is a test",
            TestSubDocument.stringField,
            TestSubDocument.nestedField / TestNestedField.stringField
          )
          val queryWithPercentageMinimumShouldMatch = combinedFields("this is a test", "stringField")
            .operator(Operator.Or)
            .zeroTermsQuery(ZeroTermsQuery.None)
            .minimumShouldMatch(MinimumShouldMatch.Percentage(75))
          val queryWithAllParams = combinedFields("this is a test", TestDocument.stringField)
            .operator(Operator.And)
            .minimumShouldMatch(2)
            .zeroTermsQuery(ZeroTermsQuery.All)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .name("combined")
          val queryInNested =
            nested(TestDocument.subDocumentList, combinedFields("this is a test", TestSubDocument.stringField))

          val expected =
            """
              |{
              |  "combined_fields": {
              |    "query": "this is a test",
              |    "fields": [ "stringField1", "stringField2" ]
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "combined_fields": {
              |    "query": "this is a test",
              |    "fields": [ "stringField", "nestedField.stringField" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithPercentageMinimumShouldMatch =
            """
              |{
              |  "combined_fields": {
              |    "query": "this is a test",
              |    "fields": [ "stringField" ],
              |    "operator": "or",
              |    "minimum_should_match": "75%",
              |    "zero_terms_query": "none"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "combined_fields": {
              |    "query": "this is a test",
              |    "fields": [ "stringField" ],
              |    "operator": "and",
              |    "minimum_should_match": 2,
              |    "zero_terms_query": "all",
              |    "auto_generate_synonyms_phrase_query": false,
              |    "boost": 2.2,
              |    "_name": "combined"
              |  }
              |}
              |""".stripMargin

          val expectedInNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "combined_fields": {
              |        "query": "this is a test",
              |        "fields": [ "subDocumentList.stringField" ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expectedTs.toJson)) &&
          assert(queryWithPercentageMinimumShouldMatch.toJson(fieldPath = None))(
            equalTo(expectedWithPercentageMinimumShouldMatch.toJson)
          ) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryInNested.toJson(fieldPath = None))(equalTo(expectedInNested.toJson))
        },
        test("constantScore") {
          val query          = constantScore(matchPhrase("stringField", "test"))
          val queryTs        = constantScore(matchPhrase(TestDocument.stringField, "test"))
          val queryWithBoost = constantScore(matchPhrase(TestDocument.stringField, "test")).boost(1.5)

          val expected =
            """
              |{
              |  "constant_score": {
              |    "filter": {
              |      "match_phrase": {
              |         "stringField": "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin
          val expectedWithBoost =
            """
              |{
              |  "constant_score": {
              |    "filter": {
              |      "match_phrase": {
              |         "stringField": "test"
              |      }
              |    },
              |    "boost": 1.5
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
        },
        test("contains") {
          val query                    = contains(TestDocument.stringField, "test")
          val queryWithBoost           = contains(TestDocument.stringField, "test").boost(3.14)
          val queryWithCaseInsensitive = contains(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryWithAllParams       = contains(TestDocument.stringField, "test").boost(39.2).caseInsensitiveFalse

          val expected =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "*test*"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "*test*",
              |      "boost": 3.14
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "*test*",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "*test*",
              |      "boost": 39.2,
              |      "case_insensitive": false
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("contains escapes wildcard characters") {
          assert(contains("field", "50%*?").toJson(None))(equalTo(wildcard("field", "*50%\\*\\?*").toJson(None)))
        },
        test("disjunctionMax") {
          val query               = disjunctionMax(exists("existsField"), ids("1", "2", "3"))
          val queryTs             = disjunctionMax(exists(TestDocument.stringField), ids("1", "2", "3"))
          val queryWithTieBreaker =
            disjunctionMax(exists("existsField"), ids("1", "2", "3")).tieBreaker(0.5)

          val expected =
            """
              |{
              |  "dis_max": {
              |     "queries": [
              |       { "exists": { "field": "existsField" } },
              |       { "ids": { "values": ["1", "2", "3"] } }
              |     ]
              |   }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "dis_max": {
              |     "queries": [
              |       { "exists": { "field": "stringField" } },
              |       { "ids": { "values": ["1", "2", "3"] } }
              |     ]
              |   }
              |}
              |""".stripMargin

          val expectedWithTieBreaker =
            """
              |{
              |  "dis_max": {
              |     "queries": [
              |       { "exists": { "field": "existsField" } },
              |       { "ids": { "values": ["1", "2", "3"] } }
              |     ],
              |     "tie_breaker": 0.5
              |   }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expectedTs.toJson)) &&
          assert(queryWithTieBreaker.toJson(fieldPath = None))(equalTo(expectedWithTieBreaker.toJson))
        },
        test("distanceFeature") {
          val date          = LocalDate.parse("2020-10-10")
          val query         = distanceFeature("dateField", date, 7.days)
          val queryTs       = distanceFeature(TestDocument.dateField, date, 7.days)
          val queryInstant  = distanceFeature("dateField", Instant.parse("2020-10-10T10:15:30Z"), 12.hours)
          val queryDateMath = distanceFeature(TestDocument.dateField, "now-1d", 90.minutes)
          val queryGeoPoint =
            distanceFeature(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
          val queryGeoHash =
            distanceFeature(TestDocument.geoPointField, GeoHash("drm3btev3e86"), Distance(500, Meters))
          val queryWithAllParams = distanceFeature(TestDocument.dateField, date, 7.days).boost(2.2).name("recency")
          val queryInNested      = nested(TestDocument.subDocumentList, distanceFeature("dateField", date, 7.days))

          val expected =
            """
              |{
              |  "distance_feature": {
              |    "field": "dateField",
              |    "origin": "2020-10-10",
              |    "pivot": "7d"
              |  }
              |}
              |""".stripMargin

          val expectedInstant =
            """
              |{
              |  "distance_feature": {
              |    "field": "dateField",
              |    "origin": "2020-10-10T10:15:30.000000000Z",
              |    "pivot": "12h"
              |  }
              |}
              |""".stripMargin

          val expectedDateMath =
            """
              |{
              |  "distance_feature": {
              |    "field": "dateField",
              |    "origin": "now-1d",
              |    "pivot": "90m"
              |  }
              |}
              |""".stripMargin

          val expectedGeoPoint =
            """
              |{
              |  "distance_feature": {
              |    "field": "geoPointField",
              |    "origin": "20.0,21.1",
              |    "pivot": "200.0km"
              |  }
              |}
              |""".stripMargin

          val expectedGeoHash =
            """
              |{
              |  "distance_feature": {
              |    "field": "geoPointField",
              |    "origin": "drm3btev3e86",
              |    "pivot": "500.0m"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "distance_feature": {
              |    "field": "dateField",
              |    "origin": "2020-10-10",
              |    "pivot": "7d",
              |    "boost": 2.2,
              |    "_name": "recency"
              |  }
              |}
              |""".stripMargin

          val expectedInNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "distance_feature": {
              |        "field": "subDocumentList.dateField",
              |        "origin": "2020-10-10",
              |        "pivot": "7d"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryInstant.toJson(fieldPath = None))(equalTo(expectedInstant.toJson)) &&
          assert(queryDateMath.toJson(fieldPath = None))(equalTo(expectedDateMath.toJson)) &&
          assert(queryGeoPoint.toJson(fieldPath = None))(equalTo(expectedGeoPoint.toJson)) &&
          assert(queryGeoHash.toJson(fieldPath = None))(equalTo(expectedGeoHash.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryInNested.toJson(fieldPath = None))(equalTo(expectedInNested.toJson))
        },
        test("exists") {
          val query            = exists("testField")
          val queryTs          = exists(TestDocument.dateField)
          val queryTsWithBoost = exists(TestDocument.dateField).boost(3)

          val expected =
            """
              |{
              |  "exists": {
              |    "field": "testField"
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "exists": {
              |    "field": "dateField"
              |  }
              |}
              |""".stripMargin

          val expectedTsWithBoost =
            """
              |{
              |  "exists": {
              |    "field": "dateField",
              |    "boost": 3.0
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expectedTs.toJson)) &&
          assert(queryTsWithBoost.toJson(fieldPath = None))(equalTo(expectedTsWithBoost.toJson))
        },
        test("functionScore") {
          val query = functionScore(
            scriptScoreFunction(Script("params.agg1 + params.agg2 > 10")),
            randomScoreFunction().weight(2.0),
            expDecayFunction("field", origin = "2013-09-17", scale = "10d")
              .offset("5d")
              .multiValueMode(Max)
              .weight(10.0)
          )
            .boost(2.0)
            .boostMode(FunctionScoreBoostMode.Avg)
            .maxBoost(42)
            .minScore(32)
            .query(matches("stringField", "string"))
            .scoreMode(FunctionScoreScoreMode.Min)

          val expected =
            """
              |{
              |  "function_score": {
              |    "query" : { "match": { "stringField" : "string" } },
              |    "score_mode": "min",
              |    "boost": 2.0,
              |    "boost_mode": "avg",
              |    "max_boost": 42.0,
              |    "min_score": 32.0,
              |    "functions": [
              |      {
              |        "script_score": {
              |          "script": {
              |            "source": "params.agg1 + params.agg2 > 10"
              |          }
              |        }
              |      },
              |      {
              |        "random_score": {},
              |        "weight": 2.0
              |      },
              |      {
              |        "exp": {
              |          "field": {
              |            "origin": "2013-09-17",
              |            "scale": "10d",
              |            "offset": "5d"
              |          },
              |          "multi_value_mode": "max"
              |        },
              |        "weight": 10.0
              |      }
              |    ]
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("fuzzy") {
          val query                        = fuzzy("stringField", "test")
          val queryTs                      = fuzzy(TestDocument.stringField, "test")
          val queryWithFuzzinessAuto       = fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.Auto)
          val queryWithFuzzinessAutoLength =
            fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.AutoLength(3, 6))
          val queryWithFuzzinessEditDistance =
            fuzzy(TestDocument.stringField, "test").fuzziness(Fuzziness.EditDistance.Two)
          val queryWithMaxExpansions = fuzzy(TestDocument.stringField, "test").maxExpansions(50)
          val queryWithPrefixLength  = fuzzy(TestDocument.stringField, "test").prefixLength(3)
          val queryWithAllParameters =
            fuzzy(TestDocument.stringField, "test").prefixLength(3).fuzziness(Fuzziness.Auto).maxExpansions(50)
          val queryWithSuffix = fuzzy(TestDocument.stringField.raw, "test")

          val expected =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithFuzzinessAuto =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "fuzziness": "AUTO"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithFuzzinessAutoLength =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "fuzziness": "AUTO:3,6"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithFuzzinessEditDistance =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "fuzziness": "2"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMaxExpansions =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "max_expansions": 50
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithPrefixLength =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "prefix_length": 3
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParameters =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "fuzziness": "AUTO",
              |      "max_expansions": 50,
              |      "prefix_length": 3
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSuffix =
            """
              |{
              |  "fuzzy": {
              |    "stringField.raw": {
              |      "value": "test"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithFuzzinessAuto.toJson(fieldPath = None))(equalTo(expectedWithFuzzinessAuto.toJson)) &&
          assert(queryWithFuzzinessAutoLength.toJson(fieldPath = None))(
            equalTo(expectedWithFuzzinessAutoLength.toJson)
          ) &&
          assert(queryWithFuzzinessEditDistance.toJson(fieldPath = None))(
            equalTo(expectedWithFuzzinessEditDistance.toJson)
          ) &&
          assert(queryWithMaxExpansions.toJson(fieldPath = None))(equalTo(expectedWithMaxExpansions.toJson)) &&
          assert(queryWithPrefixLength.toJson(fieldPath = None))(equalTo(expectedWithPrefixLength.toJson)) &&
          assert(queryWithAllParameters.toJson(fieldPath = None))(equalTo(expectedWithAllParameters.toJson)) &&
          assert(queryWithSuffix.toJson(fieldPath = None))(equalTo(expectedWithSuffix.toJson))
        },
        test("fuzzy with optional parameters") {
          val query = fuzzy(TestDocument.stringField, "test")
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .maxExpansions(20)
            .prefixLength(1)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)
            .transpositions(false)

          val expected =
            """
              |{
              |  "fuzzy": {
              |    "stringField": {
              |      "value": "test",
              |      "boost": 2.2,
              |      "fuzziness": "AUTO",
              |      "max_expansions": 20,
              |      "prefix_length": 1,
              |      "_name": "name",
              |      "rewrite": "constant_score",
              |      "transpositions": false
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("geoBoundingBox") {
          val query =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
          val queryWithBoost =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .boost(1.5)
          val queryWithIgnoreUnmapped =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            ).ignoreUnmappedTrue
          val queryWithName =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .name("name")
          val queryWithValidationMethod =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .validationMethod(IgnoreMalformed)
          val queryWithAllParams =
            geoBoundingBox(
              field = TestDocument.geoPointField,
              topLeft = GeoPoint(40.73, -74.1),
              bottomRight = GeoPoint(40.01, -71.12)
            )
              .boost(1.5)
              .ignoreUnmappedTrue
              .name("name")
              .validationMethod(IgnoreMalformed)

          val expected =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    },
              |    "boost": 1.5
              |  }
              |}
              |""".stripMargin

          val expectedWithIgnoreUnmapped =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    },
              |    "ignore_unmapped": true
              |  }
              |}
              |""".stripMargin

          val expectedWithName =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    },
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          val expectedWithValidationMethod =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    },
              |    "validation_method": "IGNORE_MALFORMED"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "geo_bounding_box": {
              |    "geoPointField": {
              |      "top_left": {
              |        "lat": 40.73,
              |        "lon": -74.1
              |      },
              |      "bottom_right": {
              |        "lat": 40.01,
              |        "lon": -71.12
              |      }
              |    },
              |    "boost": 1.5,
              |    "ignore_unmapped": true,
              |    "_name": "name",
              |    "validation_method": "IGNORE_MALFORMED"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithIgnoreUnmapped.toJson(fieldPath = None))(equalTo(expectedWithIgnoreUnmapped.toJson)) &&
          assert(queryWithName.toJson(fieldPath = None))(equalTo(expectedWithName.toJson)) &&
          assert(queryWithValidationMethod.toJson(fieldPath = None))(equalTo(expectedWithValidationMethod.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("geoDistance") {
          val queryWithHash =
            geoDistance(TestDocument.geoPointField, GeoHash("drm3btev3e86"), Distance(200, Kilometers))
          val queryWithPoint =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
          val queryWithDistanceType =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).distanceType(Plane)
          val queryWithName =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).name("name")
          val queryWithValidationMethod =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers)).validationMethod(
              IgnoreMalformed
            )
          val queryWithAllParams =
            geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
              .validationMethod(IgnoreMalformed)
              .distanceType(Plane)
              .name("name")

          val expectedWithHash =
            """
              |{
              |  "geo_distance": {
              |    "geoPointField": "drm3btev3e86",
              |    "distance": "200.0km"
              |  }
              |}
              |""".stripMargin

          val expectedWithDistance =
            """
              |{
              |  "geo_distance": {
              |    "distance": "200.0km",
              |    "geoPointField": "20.0,21.1"
              |  }
              |}
              |""".stripMargin

          val expectedWithDistanceType =
            """
              |{
              |  "geo_distance": {
              |    "distance_type" :  "plane",
              |    "geoPointField": "20.0,21.1",
              |    "distance": "200.0km"
              |  }
              |}
              |""".stripMargin

          val expectedWithName =
            """
              |{
              |  "geo_distance": {
              |    "_name": "name",
              |    "geoPointField": "20.0,21.1",
              |    "distance": "200.0km"
              |  }
              |}
              |""".stripMargin

          val expectedWithValidationMethod =
            """
              |{
              |  "geo_distance": {
              |    "validation_method": "IGNORE_MALFORMED",
              |    "geoPointField": "20.0,21.1",
              |    "distance": "200.0km"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "geo_distance": {
              |    "validation_method": "IGNORE_MALFORMED",
              |    "distance_type" :  "plane",
              |    "_name": "name",
              |    "distance": "200.0km",
              |    "geoPointField": "20.0,21.1"
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldPath =
            """
              |{
              |  "geo_distance": {
              |    "nested.geoPointField": "20.0,21.1",
              |    "distance": "200.0km"
              |  }
              |}
              |""".stripMargin

          assert(queryWithHash.toJson(fieldPath = None))(equalTo(expectedWithHash.toJson)) &&
          assert(queryWithPoint.toJson(fieldPath = None))(equalTo(expectedWithDistance.toJson)) &&
          assert(queryWithDistanceType.toJson(fieldPath = None))(equalTo(expectedWithDistanceType.toJson)) &&
          assert(queryWithName.toJson(fieldPath = None))(equalTo(expectedWithName.toJson)) &&
          assert(queryWithValidationMethod.toJson(fieldPath = None))(equalTo(expectedWithValidationMethod.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryWithPoint.toJson(fieldPath = Some("nested")))(equalTo(expectedWithFieldPath.toJson))
        },
        test("geoDistance with optional parameters") {
          val query = geoDistance(TestDocument.geoPointField, GeoPoint(20.0, 21.1), Distance(200, Kilometers))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          val expected =
            """
              |{
              |  "geo_distance": {
              |    "geoPointField": "20.0,21.1",
              |    "distance": "200.0km",
              |    "boost": 2.2,
              |    "ignore_unmapped": true,
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("geoPolygon") {
          val query =
            geoPolygon("testField", Chunk("40, -70", "30, -80", "20, -90"))
          val queryTs =
            geoPolygon(TestDocument.stringField, Chunk("drm3btev3e86", "drm3btev3e87"))
          val queryWithName =
            geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90")).name("name")
          val queryWithValidationMethod =
            geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90")).validationMethod(
              IgnoreMalformed
            )
          val queryWithAllParams =
            geoPolygon(TestDocument.stringField, Chunk("40, -70", "30, -80", "20, -90"))
              .validationMethod(IgnoreMalformed)
              .name("name")

          val expected =
            """
              |{
              |  "geo_polygon": {
              |    "testField": {
              |       "points": ["40, -70", "30, -80", "20, -90"]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "geo_polygon": {
              |    "stringField": {
              |       "points": ["drm3btev3e86", "drm3btev3e87"]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithName =
            """
              |{
              |  "geo_polygon": {
              |    "_name": "name",
              |    "stringField": {
              |       "points": ["40, -70", "30, -80", "20, -90"]
              |     }
              |   }
              |}
              |""".stripMargin

          val expectedWithValidationMethod =
            """
              |{
              |  "geo_polygon": {
              |    "validation_method": "IGNORE_MALFORMED",
              |    "stringField": {
              |       "points": ["40, -70", "30, -80", "20, -90"]
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "geo_polygon": {
              |    "validation_method": "IGNORE_MALFORMED",
              |    "_name": "name",
              |    "stringField": {
              |       "points": ["40, -70", "30, -80", "20, -90"]
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldPath =
            """
              |{
              |  "geo_polygon": {
              |    "nested.stringField": {
              |       "points": ["drm3btev3e86", "drm3btev3e87"]
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expectedTs.toJson)) &&
          assert(queryWithName.toJson(fieldPath = None))(equalTo(expectedWithName.toJson)) &&
          assert(queryWithValidationMethod.toJson(fieldPath = None))(equalTo(expectedWithValidationMethod.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryTs.toJson(fieldPath = Some("nested")))(equalTo(expectedWithFieldPath.toJson))
        },
        test("geoPolygon with optional parameters") {
          val query = geoPolygon(TestDocument.geoPointField, Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          val expected =
            """
              |{
              |  "geo_polygon": {
              |    "geoPointField": {
              |      "points": [ "0, 0", "0, 90", "90, 90", "90, 0" ]
              |    },
              |    "boost": 2.2,
              |    "ignore_unmapped": true,
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("geoShape") {
          val point    = geoShape("testField", Point(GeoPoint(40.5, -70.25)))
          val envelope = geoShape("testField", Envelope(GeoPoint(45, -75), GeoPoint(40, -70)))
          val line     = geoShape("testField", LineString(Chunk(GeoPoint(0, 0), GeoPoint(1, 2))))
          val circle   = geoShape("testField", Circle(GeoPoint(40, -70), Distance(100, Meters)))
          val polygon  =
            geoShape(
              TestDocument.geoPointField,
              Polygon(
                exterior = Chunk(GeoPoint(0, 0), GeoPoint(0, 10), GeoPoint(10, 10), GeoPoint(10, 0)),
                holes = Chunk(Chunk(GeoPoint(2, 2), GeoPoint(2, 4), GeoPoint(4, 4), GeoPoint(2, 2)))
              )
            )
          val multiPolygon =
            geoShape(
              "testField",
              MultiPolygon(
                Chunk(
                  Polygon(Chunk(GeoPoint(0, 0), GeoPoint(0, 1), GeoPoint(1, 1))),
                  Polygon(Chunk(GeoPoint(5, 5), GeoPoint(5, 6), GeoPoint(6, 6)))
                )
              )
            )
          val indexed =
            geoShape(
              "testField",
              IndexedShape(IndexName("shapes"), DocumentId("1")).path("location").routing(Routing("routing"))
            )
          val indexedWithoutOptions = geoShape("testField", IndexedShape(IndexName("shapes"), DocumentId("1")))
          val queryWithAllParams    =
            geoShape("testField", Point(GeoPoint(1, 2))).relation(Disjoint).boost(2.0).ignoreUnmappedTrue.name("name")

          val expectedPoint =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": { "type": "point", "coordinates": [-70.25, 40.5] }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedEnvelope =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": { "type": "envelope", "coordinates": [[-75.0, 45.0], [-70.0, 40.0]] }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedLine =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": { "type": "linestring", "coordinates": [[0.0, 0.0], [2.0, 1.0]] }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedCircle =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": { "type": "circle", "coordinates": [-70.0, 40.0], "radius": "100.0m" }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedPolygon =
            """
              |{
              |  "geo_shape": {
              |    "geoPointField": {
              |      "shape": {
              |        "type": "polygon",
              |        "coordinates": [
              |          [[0.0, 0.0], [10.0, 0.0], [10.0, 10.0], [0.0, 10.0], [0.0, 0.0]],
              |          [[2.0, 2.0], [4.0, 2.0], [4.0, 4.0], [2.0, 2.0]]
              |        ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedMultiPolygon =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": {
              |        "type": "multipolygon",
              |        "coordinates": [
              |          [[[0.0, 0.0], [1.0, 0.0], [1.0, 1.0], [0.0, 0.0]]],
              |          [[[5.0, 5.0], [6.0, 5.0], [6.0, 6.0], [5.0, 5.0]]]
              |        ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedIndexed =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "indexed_shape": { "index": "shapes", "id": "1", "path": "location", "routing": "routing" }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedIndexedWithoutOptions =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "indexed_shape": { "index": "shapes", "id": "1" }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "geo_shape": {
              |    "testField": {
              |      "shape": { "type": "point", "coordinates": [2.0, 1.0] },
              |      "relation": "disjoint"
              |    },
              |    "boost": 2.0,
              |    "ignore_unmapped": true,
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldPath =
            """
              |{
              |  "geo_shape": {
              |    "nested.testField": {
              |      "shape": { "type": "point", "coordinates": [-70.25, 40.5] }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(point.toJson(fieldPath = None))(equalTo(expectedPoint.toJson)) &&
          assert(envelope.toJson(fieldPath = None))(equalTo(expectedEnvelope.toJson)) &&
          assert(line.toJson(fieldPath = None))(equalTo(expectedLine.toJson)) &&
          assert(circle.toJson(fieldPath = None))(equalTo(expectedCircle.toJson)) &&
          assert(polygon.toJson(fieldPath = None))(equalTo(expectedPolygon.toJson)) &&
          assert(multiPolygon.toJson(fieldPath = None))(equalTo(expectedMultiPolygon.toJson)) &&
          assert(indexed.toJson(fieldPath = None))(equalTo(expectedIndexed.toJson)) &&
          assert(indexedWithoutOptions.toJson(fieldPath = None))(equalTo(expectedIndexedWithoutOptions.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(point.toJson(fieldPath = Some("nested")))(equalTo(expectedWithFieldPath.toJson))
        },
        test("hasChild") {
          val query                   = hasChild("child", matches(TestDocument.stringField, "test"))
          val queryWithIgnoreUnmapped = hasChild("child", matches("field", "value")).ignoreUnmappedTrue
          val queryWithInnerHits      = hasChild("child", matches("field", "value")).innerHits
          val queryWithMaxChildren    = hasChild("child", matches("field", "value")).maxChildren(5)
          val queryWithMinChildren    = hasChild("child", matches("field", "value")).minChildren(1)
          val queryWithScoreMode      = hasChild("child", matches("field", "value")).scoreMode(ScoreMode.Avg)
          val queryWithAllParams      = hasChild("child", matches("field", "value"))
            .scoreMode(ScoreMode.Avg)
            .ignoreUnmappedTrue
            .innerHits
            .maxChildren(5)
            .minChildren(1)

          val expected =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "query": {
              |      "match": {
              |        "stringField" : "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithIgnoreUnmapped =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "ignore_unmapped": true,
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithInnerHits =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "inner_hits": {},
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMaxChildren =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "max_children": 5,
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMinChildren =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "min_children": 1,
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithScoreMode =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "score_mode": "avg",
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "score_mode": "avg",
              |    "ignore_unmapped": true,
              |    "inner_hits": {},
              |    "max_children": 5,
              |    "min_children": 1,
              |    "query": {
              |      "match": {
              |        "field" : "value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithIgnoreUnmapped.toJson(fieldPath = None))(equalTo(expectedWithIgnoreUnmapped.toJson)) &&
          assert(queryWithInnerHits.toJson(fieldPath = None))(equalTo(expectedWithInnerHits.toJson)) &&
          assert(queryWithMaxChildren.toJson(fieldPath = None))(equalTo(expectedWithMaxChildren.toJson)) &&
          assert(queryWithMinChildren.toJson(fieldPath = None))(equalTo(expectedWithMinChildren.toJson)) &&
          assert(queryWithScoreMode.toJson(fieldPath = None))(equalTo(expectedWithScoreMode.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("hasChild with optional parameters") {
          val query = hasChild("child", matches(TestDocument.stringField, "test"))
            .boost(2.2)
            .ignoreUnmapped(true)
            .name("name")

          val expected =
            """
              |{
              |  "has_child": {
              |    "type": "child",
              |    "query": {
              |      "match": {
              |        "stringField": "test"
              |      }
              |    },
              |    "boost": 2.2,
              |    "ignore_unmapped": true,
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("hasParent") {
          val query                           = hasParent("parent", matches(TestDocument.stringField, "test"))
          val queryWithBoost                  = hasParent("parent", matches(TestDocument.stringField, "test")).boost(3)
          val queryWithScore                  = hasParent("parent", matches("field", "test")).withScoreFalse
          val queryWithIgnoreUnmapped         = hasParent("parent", matches("field", "test")).ignoreUnmappedFalse
          val queryWithScoreAndIgnoreUnmapped =
            hasParent("parent", matches("field", "test")).withScoreTrue.ignoreUnmappedTrue
          val queryWithInnerHits = hasParent("parent", matches("field", "test")).innerHits
          val queryWithAllParams = hasParent("parent", matches(TestDocument.stringField, "test"))
            .boost(3)
            .withScoreFalse
            .ignoreUnmappedFalse
            .innerHits
          val expected =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "query": {
              |      "match": {
              |        "stringField" : "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "query": {
              |      "match": {
              |        "stringField" : "test"
              |      }
              |    },
              |    "boost": 3.0
              |  }
              |}
              |""".stripMargin

          val expectedWithScore =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "score": false,
              |    "query": {
              |      "match": {
              |        "field" : "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithIgnoreUnmapped =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "ignore_unmapped": false,
              |    "query": {
              |      "match": {
              |        "field" : "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithScoreAndIgnoreUnmapped =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "score": true,
              |    "ignore_unmapped": true,
              |    "query": {
              |      "match": {
              |        "field" : "test"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithInnerHits =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "query": {
              |      "match": {
              |        "field" : "test"
              |      }
              |    },
              |    "inner_hits": {}
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "has_parent": {
              |    "parent_type": "parent",
              |    "query": {
              |      "match": {
              |        "stringField" : "test"
              |      }
              |    },
              |    "boost": 3.0,
              |    "ignore_unmapped": false,
              |    "score": false,
              |    "inner_hits": {}
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithScore.toJson(fieldPath = None))(equalTo(expectedWithScore.toJson)) &&
          assert(queryWithIgnoreUnmapped.toJson(fieldPath = None))(equalTo(expectedWithIgnoreUnmapped.toJson)) &&
          assert(queryWithScoreAndIgnoreUnmapped.toJson(fieldPath = None))(
            equalTo(expectedWithScoreAndIgnoreUnmapped.toJson)
          ) &&
          assert(queryWithInnerHits.toJson(fieldPath = None))(equalTo(expectedWithInnerHits.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("ids") {
          val query = ids("1", "2", "3")

          val expected =
            """
              |{
              |  "ids": {
              |     "values": ["1", "2", "3"]
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("kNN") {
          val queryString         = kNN(TestDocument.stringField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryBool           = kNN(TestDocument.booleanField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryInt            = kNN(TestDocument.intField, 5, 10, Chunk(1.1, 2.2, 3.3))
          val queryWithSimilarity = kNN(TestDocument.stringField, 5, 10, Chunk(1.1, 2.2, 3.3)).similarity(3.14)

          val expectedString =
            """
              |{
              |  "field": "stringField",
              |  "query_vector": [1.1, 2.2, 3.3],
              |  "k": 5,
              |  "num_candidates": 10
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "field": "booleanField",
              |  "query_vector": [1.1, 2.2, 3.3],
              |  "k": 5,
              |  "num_candidates": 10
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "field": "intField",
              |  "query_vector": [1.1, 2.2, 3.3],
              |  "k": 5,
              |  "num_candidates": 10
              |}
              |""".stripMargin

          val expectedWithSimilarity =
            """
              |{
              |  "field": "stringField",
              |  "query_vector": [1.1, 2.2, 3.3],
              |  "k": 5,
              |  "num_candidates": 10,
              |  "similarity": 3.14
              |}
              |""".stripMargin

          assert(queryString.toJson)(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson)(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson)(equalTo(expectedInt.toJson)) &&
          assert(queryWithSimilarity.toJson)(equalTo(expectedWithSimilarity.toJson))
        },
        test("matchAll") {
          val query          = matchAll
          val queryWithBoost = matchAll.boost(3.14)

          val expected =
            """
              |{
              |  "match_all": {}
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "match_all": {
              |    "boost": 3.14
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
        },
        test("matchBooleanPrefix") {
          val queryString                 = matchBooleanPrefix("stringField", "test")
          val queryBool                   = matchBooleanPrefix("booleanField", true)
          val queryInt                    = matchBooleanPrefix("intField", 1)
          val queryStringTs               = matchBooleanPrefix(TestDocument.stringField, "test")
          val queryBoolTs                 = matchBooleanPrefix(TestDocument.booleanField, true)
          val queryIntTs                  = matchBooleanPrefix(TestDocument.intField, 1)
          val queryWithSuffix             = matchBooleanPrefix(TestDocument.stringField.raw, "test")
          val queryWithMinimumShouldMatch = matchBooleanPrefix(TestDocument.stringField, "test").minimumShouldMatch(3)

          val expectedString =
            """
              |{
              |  "match_bool_prefix": {
              |    "stringField": "test"
              |  }
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "match_bool_prefix": {
              |    "booleanField": true
              |  }
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "match_bool_prefix": {
              |    "intField": 1
              |  }
              |}
              |""".stripMargin

          val expectedWithSuffix =
            """
              |{
              |  "match_bool_prefix": {
              |    "stringField.raw": "test"
              |  }
              |}
              |""".stripMargin

          val expectedWithMinimumShouldMatch =
            """
              |{
              |  "match_bool_prefix": {
              |    "stringField": {
              |      "query": "test",
              |      "minimum_should_match": 3
              |    }
              |  }
              |}
              |""".stripMargin

          assert(queryString.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryWithMinimumShouldMatch.toJson(fieldPath = None))(
            equalTo(expectedWithMinimumShouldMatch.toJson)
          ) &&
          assert(queryStringTs.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBoolTs.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryIntTs.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryWithSuffix.toJson(fieldPath = None))(equalTo(expectedWithSuffix.toJson)) &&
          assert(queryWithMinimumShouldMatch.toJson(fieldPath = None))(equalTo(expectedWithMinimumShouldMatch.toJson))
        },
        test("matchBooleanPrefix with optional parameters") {
          val query = matchBooleanPrefix(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .operator(Operator.And)
            .prefixLength(1)
            .name("name")

          val expected =
            """
              |{
              |  "match_bool_prefix": {
              |    "stringField": {
              |      "query": "test",
              |      "analyzer": "standard",
              |      "boost": 2.2,
              |      "fuzziness": "AUTO",
              |      "fuzzy_rewrite": "top_terms_10",
              |      "fuzzy_transpositions": false,
              |      "max_expansions": 20,
              |      "minimum_should_match": 2,
              |      "operator": "and",
              |      "prefix_length": 1,
              |      "_name": "name"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("matches") {
          val query                    = matches("testField", true)
          val queryTsInt               = matches(TestDocument.intField, 39)
          val queryTsString            = matches(TestDocument.stringField, "test")
          val queryWithNumberAndOption = matches(TestDocument.intField, 39).boost(2.0)
          val queryWithAllParams       = matches(TestDocument.stringField, "this is a test")
            .analyzer("standard")
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .lenient(true)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .name("match")
            .operator(Operator.And)
            .prefixLength(1)
            .zeroTermsQuery(ZeroTermsQuery.All)
          val queryInNested =
            nested(TestDocument.subDocumentList, matches(TestSubDocument.stringField, "test").operator(Operator.Or))

          val expected =
            """
              |{
              |  "match": {
              |    "testField": true
              |  }
              |}
              |""".stripMargin

          val expectedTsInt =
            """
              |{
              |  "match": {
              |    "intField": 39
              |  }
              |}
              |""".stripMargin

          val expectedTsString =
            """
              |{
              |  "match": {
              |    "stringField": "test"
              |  }
              |}
              |""".stripMargin

          val expectedWithNumberAndOption =
            """
              |{
              |  "match": {
              |    "intField": {
              |      "query": 39,
              |      "boost": 2.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "match": {
              |    "stringField": {
              |      "query": "this is a test",
              |      "analyzer": "standard",
              |      "auto_generate_synonyms_phrase_query": false,
              |      "boost": 2.2,
              |      "fuzziness": "AUTO",
              |      "fuzzy_rewrite": "top_terms_10",
              |      "fuzzy_transpositions": false,
              |      "lenient": true,
              |      "max_expansions": 20,
              |      "minimum_should_match": 2,
              |      "operator": "and",
              |      "prefix_length": 1,
              |      "_name": "match",
              |      "zero_terms_query": "all"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match": {
              |        "subDocumentList.stringField": {
              |          "query": "test",
              |          "operator": "or"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTsInt.toJson(fieldPath = None))(equalTo(expectedTsInt.toJson)) &&
          assert(queryTsString.toJson(fieldPath = None))(equalTo(expectedTsString.toJson)) &&
          assert(queryWithNumberAndOption.toJson(fieldPath = None))(equalTo(expectedWithNumberAndOption.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryInNested.toJson(fieldPath = None))(equalTo(expectedInNested.toJson))
        },
        test("matches with every rewrite method") {
          def rewriteJson(method: RewriteMethod) =
            matches("stringField", "test").fuzzyRewrite(method).toJson(fieldPath = None)

          def expected(method: String) =
            s"""{ "match": { "stringField": { "query": "test", "fuzzy_rewrite": "$method" } } }""".toJson

          assert(rewriteJson(RewriteMethod.ConstantScore))(equalTo(expected("constant_score"))) &&
          assert(rewriteJson(RewriteMethod.ConstantScoreBlended))(equalTo(expected("constant_score_blended"))) &&
          assert(rewriteJson(RewriteMethod.ConstantScoreBoolean))(equalTo(expected("constant_score_boolean"))) &&
          assert(rewriteJson(RewriteMethod.ScoringBoolean))(equalTo(expected("scoring_boolean"))) &&
          assert(rewriteJson(RewriteMethod.TopTerms(5)))(equalTo(expected("top_terms_5"))) &&
          assert(rewriteJson(RewriteMethod.TopTermsBlendedFreqs(5)))(
            equalTo(expected("top_terms_blended_freqs_5"))
          ) &&
          assert(rewriteJson(RewriteMethod.TopTermsBoost(5)))(equalTo(expected("top_terms_boost_5")))
        },
        test("matchNone") {
          val expected =
            """
              |{
              |  "match_none": {}
              |}
              |""".stripMargin

          assert(matchNone.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(matchNone.toJson(fieldPath = Some("nested")))(equalTo(expected.toJson))
        },
        test("queries with a name") {
          val queries =
            Chunk[(ElasticQueryType[_], String)](
              filter(matchAll).name("name") ->
                """{ "bool": { "filter": [ { "match_all": {} } ], "_name": "name" } }""",
              boosting(0.5, matchAll, matchNone).name("name") ->
                """{ "boosting": { "negative_boost": 0.5, "negative": { "match_all": {} }, "positive": { "match_none": {} }, "_name": "name" } }""",
              constantScore(matchAll).name("name") ->
                """{ "constant_score": { "filter": { "match_all": {} }, "_name": "name" } }""",
              disjunctionMax(matchAll).name("name") ->
                """{ "dis_max": { "queries": [ { "match_all": {} } ], "_name": "name" } }""",
              exists("stringField").name("name") ->
                """{ "exists": { "field": "stringField", "_name": "name" } }""",
              functionScore(weightFunction(2.0)).name("name") ->
                """{ "function_score": { "functions": [ { "weight": 2.0 } ], "_name": "name" } }""",
              hasParent("parent", matchAll).name("name") ->
                """{ "has_parent": { "parent_type": "parent", "query": { "match_all": {} }, "_name": "name" } }""",
              ids("1").name("name") ->
                """{ "ids": { "values": [ "1" ], "_name": "name" } }""",
              intervals("stringField", ElasticIntervalRule.intervalPrefix("te")).name("name") ->
                """{ "intervals": { "stringField": { "prefix": { "prefix": "te" }, "_name": "name" } } }""",
              matchAll.name("name") ->
                """{ "match_all": { "_name": "name" } }""",
              matchNone.name("name") ->
                """{ "match_none": { "_name": "name" } }""",
              nested("subDocumentList", matchAll).name("name") ->
                """{ "nested": { "path": "subDocumentList", "query": { "match_all": {} }, "_name": "name" } }""",
              parentId("child", "1").name("name") ->
                """{ "parent_id": { "type": "child", "id": "1", "_name": "name" } }""",
              ElasticQuery.script(Script("true")).name("name") ->
                """{ "script": { "script": { "source": "true" }, "_name": "name" } }""",
              scriptScore(matchAll, Script("1")).name("name") ->
                """{ "script_score": { "query": { "match_all": {} }, "script": { "source": "1" }, "_name": "name" } }""",
              term("stringField", "test").name("name") ->
                """{ "term": { "stringField": { "value": "test", "_name": "name" } } }""",
              terms("stringField", "a", "b").name("name") ->
                """{ "terms": { "stringField": [ "a", "b" ], "_name": "name" } }""",
              termsSet("stringField", "intField", "a", "b").name("name") ->
                """{ "terms_set": { "stringField": { "terms": [ "a", "b" ], "minimum_should_match_field": "intField", "_name": "name" } } }""",
              wildcard("stringField", "a*").name("name") ->
                """{ "wildcard": { "stringField": { "value": "a*", "_name": "name" } } }"""
            )

          assert(queries.map(_._1.toJson(fieldPath = None)))(equalTo(queries.map(_._2.toJson)))
        },
        test("matchPhrase") {
          val querySimple            = matchPhrase("stringField", "this is a test")
          val queryRaw               = matchPhrase("stringField.raw", "this is a test")
          val querySimpleTs          = matchPhrase(TestDocument.stringField, "this is a test")
          val queryRawTs             = matchPhrase(TestDocument.stringField.raw, "this is a test")
          val querySimpleTsWithBoost = matchPhrase(TestDocument.stringField, "this is a test").boost(3)

          val expectedSimple =
            """
              |{
              |  "match_phrase": {
              |    "stringField": "this is a test"
              |  }
              |}
              |""".stripMargin

          val expectedRaw =
            """
              |{
              |  "match_phrase": {
              |    "stringField.raw": "this is a test"
              |  }
              |}
              |""".stripMargin

          val expectedSimpleTsWithBoost =
            """
              |{
              |  "match_phrase": {
              |    "stringField": {
              |      "query": "this is a test",
              |      "boost": 3.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(querySimple.toJson(fieldPath = None))(equalTo(expectedSimple.toJson)) &&
          assert(querySimpleTs.toJson(fieldPath = None))(equalTo(expectedSimple.toJson)) &&
          assert(queryRaw.toJson(fieldPath = None))(equalTo(expectedRaw.toJson)) &&
          assert(queryRawTs.toJson(fieldPath = None))(equalTo(expectedRaw.toJson)) &&
          assert(querySimpleTsWithBoost.toJson(fieldPath = None))(equalTo(expectedSimpleTsWithBoost.toJson))
        },
        test("matchPhrase with optional parameters") {
          val query = matchPhrase(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .name("name")
            .slop(1)
            .zeroTermsQuery(ZeroTermsQuery.All)

          val expected =
            """
              |{
              |  "match_phrase": {
              |    "stringField": {
              |      "query": "test",
              |      "analyzer": "standard",
              |      "boost": 2.2,
              |      "_name": "name",
              |      "slop": 1,
              |      "zero_terms_query": "all"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("matchPhrase slop works alone and with boost") {
          val simple         = matchPhrase("message", "quick fox").slop(0)
          val typed          = matchPhrase(TestDocument.stringField, "quick fox").boost(2.0).slop(1)
          val expectedSimple = """{"match_phrase":{"message":{"query":"quick fox","slop":0}}}"""
          val expectedTyped  = """{"match_phrase":{"stringField":{"query":"quick fox","boost":2.0,"slop":1}}}"""

          assert(simple.toJson(None))(equalTo(expectedSimple.toJson)) &&
          assert(typed.toJson(None))(equalTo(expectedTyped.toJson))
        },
        test("matchPhrase zeroTermsQuery serializes none and all") {
          val simple = matchPhrase("message", "zero").zeroTermsQuery(ZeroTermsQuery.All)
          val typed  =
            matchPhrase(TestDocument.stringField, "zero").boost(2.0).slop(1).zeroTermsQuery(ZeroTermsQuery.None)
          val expectedSimple = """{"match_phrase":{"message":{"query":"zero","zero_terms_query":"all"}}}"""
          val expectedTyped  =
            """{"match_phrase":{"stringField":{"query":"zero","boost":2.0,"slop":1,"zero_terms_query":"none"}}}"""

          assert(simple.toJson(None))(equalTo(expectedSimple.toJson)) &&
          assert(typed.toJson(None))(equalTo(expectedTyped.toJson))
        },
        test("matchPhrasePrefix") {
          val query   = matchPhrasePrefix("stringField", "test")
          val queryTs = matchPhrasePrefix(TestDocument.stringField, "test")

          val expected =
            """
              |{
              |  "match_phrase_prefix": {
              |    "stringField": {
              |       "query" : "test"
              |    }
              |   }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("matchPhrasePrefix with optional parameters") {
          val query = matchPhrasePrefix(TestDocument.stringField, "test")
            .analyzer("standard")
            .boost(2.2)
            .maxExpansions(20)
            .name("name")
            .slop(1)
            .zeroTermsQuery(ZeroTermsQuery.All)

          val expected =
            """
              |{
              |  "match_phrase_prefix": {
              |    "stringField": {
              |      "query": "test",
              |      "analyzer": "standard",
              |      "boost": 2.2,
              |      "max_expansions": 20,
              |      "_name": "name",
              |      "slop": 1,
              |      "zero_terms_query": "all"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("multiMatch") {
          val query                                 = multiMatch("this is a test")
          val queryWithFields                       = multiMatch("this is a test").fields("stringField1", "stringField2")
          val queryWithFieldsTs                     = multiMatch("this is a test").fields(TestDocument.stringField)
          val queryWithFieldsSuffix                 = multiMatch("this is a test").fields(TestDocument.stringField.raw)
          val queryWithType                         = multiMatch("this is a test").matchingType(BestFields)
          val queryWithBoost                        = multiMatch("this is a test").boost(2.2)
          val queryWithMinimumShouldMatch           = multiMatch("this is a test").minimumShouldMatch(2)
          val queryWithPercentageMinimumShouldMatch =
            multiMatch("this is a test").minimumShouldMatch(MinimumShouldMatch.Percentage(75))
          val queryWithAllParams = multiMatch("this is a test")
            .fields(TestDocument.stringField)
            .matchingType(BestFields)
            .boost(2.2)
            .minimumShouldMatch(2)

          val expected =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test"
              |  }
              |}
              |""".stripMargin

          val expectedWithFields =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "fields": [ "stringField1", "stringField2" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldsTs =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "fields": [ "stringField" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithSuffix =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "fields": [ "stringField.raw" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithType =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "type": "best_fields"
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "boost": 2.2
              |  }
              |}
              |""".stripMargin

          val expectedWithMinimumShouldMatch =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "minimum_should_match": 2
              |  }
              |}
              |""".stripMargin

          val expectedWithPercentageMinimumShouldMatch =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "minimum_should_match": "75%"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "type": "best_fields",
              |    "fields": [ "stringField" ],
              |    "boost": 2.2,
              |    "minimum_should_match": 2
              |  }
              |}
              |""".stripMargin

          // Without `fields` there is nothing to prefix with the nested path, so Elasticsearch falls back to
          // `index.query.default_field`. The query text itself is never modified.
          val expectedWithFieldPath =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test"
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldsAndFieldPath =
            """
              |{
              |  "multi_match": {
              |    "query": "this is a test",
              |    "fields": [ "nested.stringField1", "nested.stringField2" ]
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithFields.toJson(fieldPath = None))(equalTo(expectedWithFields.toJson)) &&
          assert(queryWithFieldsTs.toJson(fieldPath = None))(equalTo(expectedWithFieldsTs.toJson)) &&
          assert(queryWithFieldsSuffix.toJson(fieldPath = None))(equalTo(expectedWithSuffix.toJson)) &&
          assert(queryWithType.toJson(fieldPath = None))(equalTo(expectedWithType.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithMinimumShouldMatch.toJson(fieldPath = None))(
            equalTo(expectedWithMinimumShouldMatch.toJson)
          ) &&
          assert(queryWithPercentageMinimumShouldMatch.toJson(fieldPath = None))(
            equalTo(expectedWithPercentageMinimumShouldMatch.toJson)
          ) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(query.toJson(fieldPath = Some("nested")))(equalTo(expectedWithFieldPath.toJson)) &&
          assert(queryWithFields.toJson(fieldPath = Some("nested")))(equalTo(expectedWithFieldsAndFieldPath.toJson))
        },
        test("multiMatch with optional parameters") {
          val query = multiMatch("test")
            .fields(TestDocument.stringField)
            .analyzer("standard")
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .fuzziness(Fuzziness.Auto)
            .fuzzyRewrite(RewriteMethod.TopTerms(10))
            .fuzzyTranspositions(false)
            .lenient(true)
            .matchingType(MultiMatchType.MostFields)
            .maxExpansions(20)
            .minimumShouldMatch(2)
            .operator(Operator.And)
            .prefixLength(1)
            .name("name")
            .slop(1)
            .tieBreaker(0.3)
            .zeroTermsQuery(ZeroTermsQuery.All)

          val expected =
            """
              |{
              |  "multi_match": {
              |    "query": "test",
              |    "fields": [ "stringField" ],
              |    "analyzer": "standard",
              |    "auto_generate_synonyms_phrase_query": false,
              |    "boost": 2.2,
              |    "fuzziness": "AUTO",
              |    "fuzzy_rewrite": "top_terms_10",
              |    "fuzzy_transpositions": false,
              |    "lenient": true,
              |    "type": "most_fields",
              |    "max_expansions": 20,
              |    "minimum_should_match": 2,
              |    "operator": "and",
              |    "prefix_length": 1,
              |    "_name": "name",
              |    "slop": 1,
              |    "tie_breaker": 0.3,
              |    "zero_terms_query": "all"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("multiMatch matchingType values") {
          val types = List[(MultiMatchType, String)](
            MultiMatchType.BestFields   -> "best_fields",
            MultiMatchType.BoolPrefix   -> "bool_prefix",
            MultiMatchType.CrossFields  -> "cross_fields",
            MultiMatchType.MostFields   -> "most_fields",
            MultiMatchType.Phrase       -> "phrase",
            MultiMatchType.PhrasePrefix -> "phrase_prefix"
          )

          assert(types.map { case (matchingType, _) => matchingType.toString })(equalTo(types.map(_._2)))
        },
        test("nested") {
          val query                   = nested(TestDocument.subDocumentList, matchAll)
          val queryWithNested         = nested(TestDocument.subDocumentList, nested("items", term("testField", "test")))
          val queryWithIgnoreUnmapped = nested(TestDocument.subDocumentList, matchAll).ignoreUnmappedTrue
          val queryWithInnerHits      =
            nested(TestDocument.subDocumentList, matchAll).innerHits(
              InnerHits()
                .from(0)
                .size(3)
                .name("innerHitName")
                .highlights(highlight("stringField"))
                .excludes("longField")
                .includes("intField")
            )
          val queryWithInnerHitsEmpty = nested(TestDocument.subDocumentList, matchAll).innerHits
          val queryWithScoreMode      = nested(TestDocument.subDocumentList, matchAll).scoreMode(ScoreMode.Avg)
          val queryWithAllParams      = nested(TestDocument.subDocumentList, matchAll).ignoreUnmappedFalse
            .innerHits(InnerHits().from(10).size(20).name("innerHitName"))
            .scoreMode(ScoreMode.Min)
          val queryWithMultiMatch =
            nested(TestDocument.subDocumentList, multiMatch("this is a test").fields(TestSubDocument.stringField))

          val expected =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "nested": {
              |        "path": "subDocumentList.items",
              |        "query": {
              |          "term": {
              |            "subDocumentList.items.testField": {
              |              "value": "test"
              |            }
              |          }
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMultiMatch =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "multi_match": {
              |        "query": "this is a test",
              |        "fields": [ "subDocumentList.stringField" ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithIgnoreUnmapped =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    },
              |    "ignore_unmapped": true
              |  }
              |}
              |""".stripMargin

          val expectedWithInnerHits =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    },
              |    "inner_hits": {
              |      "from": 0,
              |      "size": 3,
              |      "name": "innerHitName",
              |      "highlight" : {
              |        "fields" : {
              |          "subDocumentList.stringField" : {}
              |        }
              |      },
              |      "_source" : {
              |        "includes" : [
              |          "intField"
              |        ],
              |        "excludes" : [
              |          "longField"
              |        ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithInnerHitsEmpty =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    },
              |    "inner_hits": {}
              |  }
              |}
              |""".stripMargin

          val expectedWithScoreMode =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    },
              |    "score_mode": "avg"
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "match_all": {}
              |    },
              |    "ignore_unmapped": false,
              |    "score_mode": "min",
              |    "inner_hits": {
              |      "from": 10,
              |      "size": 20,
              |      "name": "innerHitName"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithNested.toJson(fieldPath = None))(equalTo(expectedWithNested.toJson)) &&
          assert(queryWithMultiMatch.toJson(fieldPath = None))(equalTo(expectedWithMultiMatch.toJson)) &&
          assert(queryWithIgnoreUnmapped.toJson(fieldPath = None))(equalTo(expectedWithIgnoreUnmapped.toJson)) &&
          assert(queryWithInnerHits.toJson(fieldPath = None))(equalTo(expectedWithInnerHits.toJson)) &&
          assert(queryWithInnerHitsEmpty.toJson(fieldPath = None))(equalTo(expectedWithInnerHitsEmpty.toJson)) &&
          assert(queryWithScoreMode.toJson(fieldPath = None))(equalTo(expectedWithScoreMode.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("nested with functionScore and termsSet") {
          val query = nested(
            "sub",
            must(
              functionScore(
                expDecayFunction("date", origin = "now", scale = "1d").filter(term("a", "1")),
                fieldValueFactor("likes"),
                randomScoreFunction(1L),
                randomScoreFunction(1L, "seed")
              ).query(term("b", "2")),
              termsSet(field = "tags", minimumShouldMatchField = "required", terms = "x")
            )
          )

          val expected =
            """
              |{
              |  "nested": {
              |    "path": "sub",
              |    "query": {
              |      "bool": {
              |        "must": [
              |          {
              |            "function_score": {
              |              "functions": [
              |                {
              |                  "exp": { "sub.date": { "origin": "now", "scale": "1d" } },
              |                  "filter": { "term": { "sub.a": { "value": "1" } } }
              |                },
              |                { "field_value_factor": { "field": "sub.likes" } },
              |                { "random_score": { "seed": 1, "field": "_seq_no" } },
              |                { "random_score": { "seed": 1, "field": "sub.seed" } }
              |              ],
              |              "query": { "term": { "sub.b": { "value": "2" } } }
              |            }
              |          },
              |          {
              |            "terms_set": { "sub.tags": { "terms": ["x"], "minimum_should_match_field": "sub.required" } }
              |          }
              |        ]
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(None))(equalTo(expected.toJson))
        },
        test("parentId") {
          val query                   = parentId("answer", "1")
          val queryWithIgnoreUnmapped = parentId("answer", "1").ignoreUnmappedTrue

          val expected =
            """
              |{
              |  "parent_id": {
              |    "type": "answer",
              |    "id": "1"
              |  }
              |}
              |""".stripMargin

          val expectedWithIgnoreUnmapped =
            """
              |{
              |  "parent_id": {
              |    "type": "answer",
              |    "id": "1",
              |    "ignore_unmapped": true
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithIgnoreUnmapped.toJson(fieldPath = None))(equalTo(expectedWithIgnoreUnmapped.toJson))
        },
        test("prefix") {
          val query                    = prefix(TestDocument.stringField, "test")
          val queryWithCaseInsensitive = prefix(TestDocument.stringField, "test").caseInsensitiveTrue

          val expected =
            """
              |{
              |  "prefix": {
              |    "stringField": {
              |      "value": "test"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "prefix": {
              |    "stringField": {
              |      "value": "test",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson))
        },
        test("prefix with optional parameters") {
          val query = prefix(TestDocument.stringField, "test")
            .boost(2.2)
            .caseInsensitive(true)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)

          val expected =
            """
              |{
              |  "prefix": {
              |    "stringField": {
              |      "value": "test",
              |      "boost": 2.2,
              |      "case_insensitive": true,
              |      "_name": "name",
              |      "rewrite": "constant_score"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("queryString") {
          val queryNoFields           = queryString("(new york city) OR (big apple)")
          val queryWithFields         = queryString("(new york city) OR (big apple)").fields("title", "description")
          val queryTyped              = queryString("(new york city) OR (big apple)").fields(Chunk(TestDocument.stringField))
          val queryWithBoost          = queryNoFields.boost(2.0)
          val queryWithMinShouldMatch = queryNoFields.minimumShouldMatch(1)
          val queryWithDefaultField   = queryNoFields.defaultField("title")
          val queryAllParams          = queryWithFields.boost(2.0).minimumShouldMatch(1)
          val queryDefaultFieldParams = queryWithDefaultField.boost(2.0).minimumShouldMatch(1)

          val expectedNoFields =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)"
              |  }
              |}
              |""".stripMargin

          val expectedWithFields =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "fields": [ "title", "description" ]
              |  }
              |}
              |""".stripMargin

          val expectedTyped =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "fields": [ "stringField" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "boost": 2.0
              |  }
              |}
              |""".stripMargin

          val expectedWithMinShouldMatch =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "minimum_should_match": 1
              |  }
              |}
              |""".stripMargin

          val expectedWithDefaultField =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "default_field": "title"
              |  }
              |}
              |""".stripMargin

          val expectedAllParams =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "fields": [ "title", "description" ],
              |    "boost": 2.0,
              |    "minimum_should_match": 1
              |  }
              |}
              |""".stripMargin

          val expectedDefaultFieldParams =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "default_field": "title",
              |    "boost": 2.0,
              |    "minimum_should_match": 1
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldsAndFieldPath =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "fields": [ "nested.title", "nested.description" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithDefaultFieldAndFieldPath =
            """
              |{
              |  "query_string": {
              |    "query": "(new york city) OR (big apple)",
              |    "default_field": "nested.title"
              |  }
              |}
              |""".stripMargin

          assert(queryNoFields.toJson(None))(equalTo(expectedNoFields.toJson)) &&
          assert(queryWithFields.toJson(None))(equalTo(expectedWithFields.toJson)) &&
          assert(queryTyped.toJson(None))(equalTo(expectedTyped.toJson)) &&
          assert(queryWithBoost.toJson(None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithMinShouldMatch.toJson(None))(equalTo(expectedWithMinShouldMatch.toJson)) &&
          assert(queryWithDefaultField.toJson(None))(equalTo(expectedWithDefaultField.toJson)) &&
          assert(queryAllParams.toJson(None))(equalTo(expectedAllParams.toJson)) &&
          assert(queryDefaultFieldParams.toJson(None))(equalTo(expectedDefaultFieldParams.toJson)) &&
          assert(queryWithFields.toJson(Some("nested")))(equalTo(expectedWithFieldsAndFieldPath.toJson)) &&
          assert(queryWithDefaultField.toJson(Some("nested")))(equalTo(expectedWithDefaultFieldAndFieldPath.toJson))
        },
        test("queryString with optional parameters") {
          val query = queryString("test")
            .fields(TestDocument.stringField)
            .allowLeadingWildcard(false)
            .analyzer("standard")
            .analyzeWildcard(true)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .defaultOperator(Operator.And)
            .enablePositionIncrements(false)
            .fuzziness(Fuzziness.Auto)
            .fuzzyMaxExpansions(20)
            .fuzzyPrefixLength(1)
            .fuzzyTranspositions(false)
            .lenient(true)
            .matchingType(MultiMatchType.MostFields)
            .maxDeterminizedStates(5000)
            .minimumShouldMatch(2)
            .phraseSlop(1)
            .name("name")
            .quoteAnalyzer("simple")
            .quoteFieldSuffix(".exact")
            .rewrite(RewriteMethod.ConstantScore)
            .tieBreaker(0.3)
            .timeZone(ZoneId.of("+01:00"))

          val expected =
            """
              |{
              |  "query_string": {
              |    "query": "test",
              |    "fields": [ "stringField" ],
              |    "allow_leading_wildcard": false,
              |    "analyzer": "standard",
              |    "analyze_wildcard": true,
              |    "auto_generate_synonyms_phrase_query": false,
              |    "boost": 2.2,
              |    "default_operator": "and",
              |    "enable_position_increments": false,
              |    "fuzziness": "AUTO",
              |    "fuzzy_max_expansions": 20,
              |    "fuzzy_prefix_length": 1,
              |    "fuzzy_transpositions": false,
              |    "lenient": true,
              |    "type": "most_fields",
              |    "max_determinized_states": 5000,
              |    "minimum_should_match": 2,
              |    "phrase_slop": 1,
              |    "_name": "name",
              |    "quote_analyzer": "simple",
              |    "quote_field_suffix": ".exact",
              |    "rewrite": "constant_score",
              |    "tie_breaker": 0.3,
              |    "time_zone": "+01:00"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("range") {
          val queryEmpty                = range(TestDocument.intField)
          val queryEmptyWithBoost       = range(TestDocument.intField).boost(3.14)
          val queryLowerBound           = range(TestDocument.intField).gt(23)
          val queryUpperBound           = range(TestDocument.intField).lt(45)
          val queryInclusiveLowerBound  = range(TestDocument.intField).gte(23)
          val queryInclusiveUpperBound  = range(TestDocument.intField).lte(45)
          val queryMixedBounds          = range(TestDocument.intField).gt(10).lte(99)
          val queryMixedBoundsWithBoost = range(TestDocument.intField).gt(10).lte(99).boost(3.14)
          val queryWithFormat           = range(TestDocument.dateField).gt(LocalDate.of(2020, 1, 10)).format("yyyy-MM-dd")

          val expectedEmpty =
            """
              |{
              |  "range": {
              |    "intField": {
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "boost": 3.14
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedLowerBound =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "gt": 23
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedUpperBound =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "lt": 45
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInclusiveLowerBound =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "gte": 23
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInclusiveUpperBound =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "lte": 45
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedMixedBounds =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "gt": 10,
              |      "lte": 99
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedMixedBoundsWithBoost =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "gt": 10,
              |      "lte": 99,
              |      "boost": 3.14
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithFormat =
            """
              |{
              |  "range": {
              |    "dateField": {
              |      "gt": "2020-01-10",
              |      "format": "yyyy-MM-dd"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(queryEmpty.toJson(fieldPath = None))(equalTo(expectedEmpty.toJson)) &&
          assert(queryEmptyWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryLowerBound.toJson(fieldPath = None))(equalTo(expectedLowerBound.toJson)) &&
          assert(queryUpperBound.toJson(fieldPath = None))(equalTo(expectedUpperBound.toJson)) &&
          assert(queryInclusiveLowerBound.toJson(fieldPath = None))(equalTo(expectedInclusiveLowerBound.toJson)) &&
          assert(queryInclusiveUpperBound.toJson(fieldPath = None))(equalTo(expectedInclusiveUpperBound.toJson)) &&
          assert(queryMixedBounds.toJson(fieldPath = None))(equalTo(expectedMixedBounds.toJson)) &&
          assert(queryMixedBoundsWithBoost.toJson(fieldPath = None))(equalTo(expectedMixedBoundsWithBoost.toJson)) &&
          assert(queryWithFormat.toJson(fieldPath = None))(equalTo(expectedWithFormat.toJson))
        },
        test("range relation values") {
          val values = List[(RangeRelation, String)](
            RangeRelation.Contains   -> "CONTAINS",
            RangeRelation.Intersects -> "INTERSECTS",
            RangeRelation.Within     -> "WITHIN"
          )

          assert(values.map { case (value, _) => range("testField").gte(1).relation(value).toJson(fieldPath = None) })(
            equalTo(values.map { case (_, value) =>
              s"""{ "range": { "testField": { "gte": 1, "relation": "$value" } } }""".toJson
            })
          )
        },
        test("range with optional parameters") {
          val query = range(TestDocument.intField)
            .gte(10)
            .boost(2.2)
            .name("name")
            .relation(RangeRelation.Within)
            .timeZone(ZoneId.of("+01:00"))

          val expected =
            """
              |{
              |  "range": {
              |    "intField": {
              |      "gte": 10,
              |      "boost": 2.2,
              |      "_name": "name",
              |      "relation": "WITHIN",
              |      "time_zone": "+01:00"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("rankFeature") {
          val query              = rankFeature("topics.sports")
          val queryTs            = rankFeature(TestDocument.intField)
          val queryWithLinear    = rankFeature(TestDocument.intField).linear
          val queryWithLog       = rankFeature(TestDocument.intField).log(4)
          val queryWithSigmoid   = rankFeature(TestDocument.intField).sigmoid(pivot = 7, exponent = 0.6)
          val queryWithAllParams = rankFeature(TestDocument.intField).saturation(8).boost(2.2).name("popularity")
          val queryInNested      = nested(TestDocument.subDocumentList, rankFeature(TestSubDocument.intField))

          val expected =
            """
              |{
              |  "rank_feature": {
              |    "field": "topics.sports"
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "rank_feature": {
              |    "field": "intField"
              |  }
              |}
              |""".stripMargin

          val expectedWithLinear =
            """
              |{
              |  "rank_feature": {
              |    "field": "intField",
              |    "linear": {}
              |  }
              |}
              |""".stripMargin

          val expectedWithLog =
            """
              |{
              |  "rank_feature": {
              |    "field": "intField",
              |    "log": {
              |      "scaling_factor": 4.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSigmoid =
            """
              |{
              |  "rank_feature": {
              |    "field": "intField",
              |    "sigmoid": {
              |      "pivot": 7.0,
              |      "exponent": 0.6
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "rank_feature": {
              |    "field": "intField",
              |    "saturation": {
              |      "pivot": 8.0
              |    },
              |    "boost": 2.2,
              |    "_name": "popularity"
              |  }
              |}
              |""".stripMargin

          val expectedInNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "rank_feature": {
              |        "field": "subDocumentList.intField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expectedTs.toJson)) &&
          assert(queryWithLinear.toJson(fieldPath = None))(equalTo(expectedWithLinear.toJson)) &&
          assert(queryWithLog.toJson(fieldPath = None))(equalTo(expectedWithLog.toJson)) &&
          assert(queryWithSigmoid.toJson(fieldPath = None))(equalTo(expectedWithSigmoid.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson)) &&
          assert(queryInNested.toJson(fieldPath = None))(equalTo(expectedInNested.toJson))
        },
        test("regexp") {
          val query                    = regexp("stringField", "t.*st")
          val queryTs                  = regexp(TestDocument.stringField, "t.*st")
          val queryWithCaseInsensitive = regexp(TestDocument.stringField, "t.*st").caseInsensitiveTrue
          val queryWithSuffix          = regexp(TestDocument.stringField.raw, "t.*st")

          val expected =
            """
              |{
              |  "regexp": {
              |    "stringField": {
              |      "value": "t.*st"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "regexp": {
              |    "stringField": {
              |      "value": "t.*st",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSuffix =
            """
              |{
              |  "regexp": {
              |    "stringField.raw": {
              |      "value": "t.*st"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson)) &&
          assert(queryWithSuffix.toJson(fieldPath = None))(equalTo(expectedWithSuffix.toJson))
        },
        test("regexp flags values") {
          val values = List[(RegexpFlag, String)](
            RegexpFlag.All          -> "ALL",
            RegexpFlag.AnyString    -> "ANYSTRING",
            RegexpFlag.Complement   -> "COMPLEMENT",
            RegexpFlag.Empty        -> "EMPTY",
            RegexpFlag.Intersection -> "INTERSECTION",
            RegexpFlag.Interval     -> "INTERVAL",
            RegexpFlag.None         -> "NONE"
          )

          assert(values.map { case (value, _) => regexp("testField", "test").flags(value).toJson(fieldPath = None) })(
            equalTo(values.map { case (_, value) =>
              s"""{ "regexp": { "testField": { "value": "test", "flags": "$value" } } }""".toJson
            })
          )
        },
        test("regexp with optional parameters") {
          val query = regexp(TestDocument.stringField, "test")
            .boost(2.2)
            .caseInsensitive(true)
            .flags(RegexpFlag.Intersection, RegexpFlag.Interval)
            .maxDeterminizedStates(5000)
            .name("name")
            .rewrite(RewriteMethod.ConstantScore)

          val expected =
            """
              |{
              |  "regexp": {
              |    "stringField": {
              |      "value": "test",
              |      "boost": 2.2,
              |      "case_insensitive": true,
              |      "flags": "INTERSECTION|INTERVAL",
              |      "max_determinized_states": 5000,
              |      "_name": "name",
              |      "rewrite": "constant_score"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("script") {
          val query =
            ElasticQuery.script(Script("doc['day_of_week'].value > params['day']").params("day" -> 2).lang(Painless))
          val queryWithBoost = ElasticQuery.script(Script("doc['day_of_week'].value > 2")).boost(2.0)

          val expected =
            """
              |{
              |  "script": {
              |    "script": {
              |      "lang": "painless",
              |      "source": "doc['day_of_week'].value > params['day']",
              |      "params": {
              |        "day": 2
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "script": {
              |    "script": {
              |      "source": "doc['day_of_week'].value > 2"
              |    },
              |    "boost": 2.0
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
        },
        test("scriptScore") {
          val query =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2"))
          val queryWithBoost =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2")).boost(2.0)
          val queryWithMinScore =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2")).minScore(5.0)
          val queryWithBoostAndMinScore =
            scriptScore(matches(TestDocument.stringField, "test"), Script("doc['intField'].value * 2"))
              .boost(2.0)
              .minScore(5.0)

          val expected =
            """
              |{
              |  "script_score": {
              |    "query": {
              |      "match": {
              |        "stringField": "test"
              |      }
              |    },
              |    "script": {
              |      "source": "doc['intField'].value * 2"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "script_score": {
              |    "query": {
              |      "match": {
              |        "stringField": "test"
              |      }
              |    },
              |    "script": {
              |      "source": "doc['intField'].value * 2"
              |    },
              |    "boost": 2.0
              |  }
              |}
              |""".stripMargin

          val expectedWithMinScore =
            """
              |{
              |  "script_score": {
              |    "query": {
              |      "match": {
              |        "stringField": "test"
              |      }
              |    },
              |    "script": {
              |      "source": "doc['intField'].value * 2"
              |    },
              |    "min_score": 5.0
              |  }
              |}
              |""".stripMargin

          val expectedWithBoostAndMinScore =
            """
              |{
              |  "script_score": {
              |    "query": {
              |      "match": {
              |        "stringField": "test"
              |      }
              |    },
              |    "script": {
              |      "source": "doc['intField'].value * 2"
              |    },
              |    "boost": 2.0,
              |    "min_score": 5.0
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithMinScore.toJson(fieldPath = None))(equalTo(expectedWithMinScore.toJson)) &&
          assert(queryWithBoostAndMinScore.toJson(fieldPath = None))(equalTo(expectedWithBoostAndMinScore.toJson))
        },
        test("simpleQueryString") {
          val queryNoFields                     = simpleQueryString("test")
          val queryWithFields                   = simpleQueryString("test").fields("stringField1", "stringField2")
          val queryTyped                        = simpleQueryString("test").fields(Chunk(TestDocument.stringField))
          val queryWithMinShouldMatch           = queryNoFields.minimumShouldMatch(2)
          val queryWithPercentageMinShouldMatch =
            queryNoFields.minimumShouldMatch(MinimumShouldMatch.Percentage(75))
          val queryAllParams = SimpleQueryString(
            query = "test",
            fields = Chunk.empty,
            minimumShouldMatch = Some(MinimumShouldMatch.Count(1))
          )

          val expectedNoFields =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test"
              |  }
              |}
              |""".stripMargin

          val expectedWithFields =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "fields": [ "stringField1", "stringField2" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithTypedField =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "fields": [ "stringField" ]
              |  }
              |}
              |""".stripMargin

          val expectedWithMinShouldMatch =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "minimum_should_match": 2
              |  }
              |}
              |""".stripMargin

          val expectedWithPercentageMinShouldMatch =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "minimum_should_match": "75%"
              |  }
              |}
              |""".stripMargin

          val expectedAllParams =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "minimum_should_match": 1
              |  }
              |}
              |""".stripMargin

          val expectedWithFieldsAndFieldPath =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "fields": [ "nested.stringField1", "nested.stringField2" ]
              |  }
              |}
              |""".stripMargin

          assert(queryNoFields.toJson(None))(equalTo(expectedNoFields.toJson)) &&
          assert(queryWithFields.toJson(None))(equalTo(expectedWithFields.toJson)) &&
          assert(queryTyped.toJson(None))(equalTo(expectedWithTypedField.toJson)) &&
          assert(queryWithMinShouldMatch.toJson(None))(equalTo(expectedWithMinShouldMatch.toJson)) &&
          assert(queryWithPercentageMinShouldMatch.toJson(None))(
            equalTo(expectedWithPercentageMinShouldMatch.toJson)
          ) &&
          assert(queryAllParams.toJson(None))(equalTo(expectedAllParams.toJson)) &&
          assert(queryWithFields.toJson(Some("nested")))(equalTo(expectedWithFieldsAndFieldPath.toJson))

        },
        test("simpleQueryString flags values") {
          val flags = List[(SimpleQueryStringFlag, String)](
            SimpleQueryStringFlag.All        -> "ALL",
            SimpleQueryStringFlag.And        -> "AND",
            SimpleQueryStringFlag.Escape     -> "ESCAPE",
            SimpleQueryStringFlag.Fuzzy      -> "FUZZY",
            SimpleQueryStringFlag.Near       -> "NEAR",
            SimpleQueryStringFlag.None       -> "NONE",
            SimpleQueryStringFlag.Not        -> "NOT",
            SimpleQueryStringFlag.Or         -> "OR",
            SimpleQueryStringFlag.Phrase     -> "PHRASE",
            SimpleQueryStringFlag.Precedence -> "PRECEDENCE",
            SimpleQueryStringFlag.Prefix     -> "PREFIX",
            SimpleQueryStringFlag.Slop       -> "SLOP",
            SimpleQueryStringFlag.Whitespace -> "WHITESPACE"
          )

          assert(flags.map { case (flag, _) => simpleQueryString("test").flags(flag).toJson(fieldPath = None) })(
            equalTo(flags.map { case (_, value) =>
              s"""{ "simple_query_string": { "query": "test", "flags": "$value" } }""".toJson
            })
          )
        },
        test("simpleQueryString with optional parameters") {
          val query = simpleQueryString("test", TestDocument.stringField)
            .analyzer("standard")
            .analyzeWildcard(true)
            .autoGenerateSynonymsPhraseQuery(false)
            .boost(2.2)
            .defaultOperator(Operator.And)
            .flags(SimpleQueryStringFlag.And, SimpleQueryStringFlag.Prefix)
            .fuzzyMaxExpansions(20)
            .fuzzyPrefixLength(1)
            .fuzzyTranspositions(false)
            .lenient(true)
            .minimumShouldMatch(2)
            .name("name")
            .quoteFieldSuffix(".exact")

          val expected =
            """
              |{
              |  "simple_query_string": {
              |    "query": "test",
              |    "fields": [ "stringField" ],
              |    "analyzer": "standard",
              |    "analyze_wildcard": true,
              |    "auto_generate_synonyms_phrase_query": false,
              |    "boost": 2.2,
              |    "default_operator": "and",
              |    "flags": "AND|PREFIX",
              |    "fuzzy_max_expansions": 20,
              |    "fuzzy_prefix_length": 1,
              |    "fuzzy_transpositions": false,
              |    "lenient": true,
              |    "minimum_should_match": 2,
              |    "_name": "name",
              |    "quote_field_suffix": ".exact"
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson))
        },
        test("startsWith") {
          val query                    = startsWith(TestDocument.stringField, "test")
          val queryWithBoost           = startsWith(TestDocument.stringField, "test").boost(3.14)
          val queryWithCaseInsensitive = startsWith(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryWithAllParams       = startsWith(TestDocument.stringField, "test").boost(39.2).caseInsensitiveFalse

          val expected =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "test*"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "test*",
              |      "boost": 3.14
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "test*",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "test*",
              |      "boost": 39.2,
              |      "case_insensitive": false
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("startsWith escapes wildcard characters") {
          assert(startsWith("field", "50%*?").toJson(None))(equalTo(wildcard("field", "50%\\*\\?*").toJson(None)))
        },
        test("term") {
          val queryString              = term(TestDocument.stringField, "test")
          val queryBool                = term(TestDocument.booleanField, true)
          val queryInt                 = term(TestDocument.intField, 21)
          val queryWithBoost           = term(TestDocument.stringField, "test").boost(10.21)
          val queryWithCaseInsensitive = term(TestDocument.stringField, "test").caseInsensitiveTrue
          val queryWithAllParams       = term(TestDocument.stringField, "test").boost(3.14).caseInsensitiveFalse

          val expectedString =
            """
              |{
              |  "term": {
              |    "stringField": {
              |      "value": "test"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "term": {
              |    "booleanField": {
              |      "value": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "term": {
              |    "intField": {
              |      "value": 21
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "term": {
              |    "stringField": {
              |      "value": "test",
              |      "boost": 10.21
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "term": {
              |    "stringField": {
              |      "value": "test",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "term": {
              |    "stringField": {
              |      "value": "test",
              |      "boost": 3.14,
              |      "case_insensitive": false
              |    }
              |  }
              |}
              |""".stripMargin

          assert(queryString.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        },
        test("terms") {
          val queryString    = terms(TestDocument.stringField, "a", "b", "c")
          val queryBool      = terms(TestDocument.booleanField, true, false)
          val queryInt       = terms(TestDocument.intField, 1, 2, 3, 4)
          val queryWithBoost = terms(TestDocument.stringField, "a", "b", "c").boost(10.21)

          val expectedString =
            """
              |{
              |  "terms": {
              |    "stringField": [ "a", "b", "c" ]
              |  }
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "terms": {
              |    "booleanField": [ true, false ]
              |  }
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "terms": {
              |    "intField": [ 1, 2, 3, 4 ]
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "terms": {
              |    "stringField": [ "a", "b", "c" ],
              |    "boost": 10.21
              |  }
              |}
              |""".stripMargin

          assert(queryString.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
        },
        test("terms with lookup") {
          val lookup        = TermsLookup(IndexName("users"), DocumentId("1"), "following")
          val query         = terms("stringField", lookup)
          val queryTs       = terms(TestDocument.stringField, lookup)
          val queryWithPath =
            terms(
              TestDocument.intField,
              TermsLookup(
                IndexName("users"),
                DocumentId("1"),
                TestDocument.vectorField
              )
            )
          val queryAllParams =
            terms(TestDocument.stringField, lookup.routing(Routing("routing"))).boost(2.0).name("name")
          val queryNested = nested("subDocumentList", terms("intField", lookup))

          val expected =
            """
              |{
              |  "terms": {
              |    "stringField": {
              |      "index": "users",
              |      "id": "1",
              |      "path": "following"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithPath =
            """
              |{
              |  "terms": {
              |    "intField": {
              |      "index": "users",
              |      "id": "1",
              |      "path": "vectorField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAllParams =
            """
              |{
              |  "terms": {
              |    "stringField": {
              |      "index": "users",
              |      "id": "1",
              |      "path": "following",
              |      "routing": "routing"
              |    },
              |    "boost": 2.0,
              |    "_name": "name"
              |  }
              |}
              |""".stripMargin

          val expectedNested =
            """
              |{
              |  "nested": {
              |    "path": "subDocumentList",
              |    "query": {
              |      "terms": {
              |        "subDocumentList.intField": {
              |          "index": "users",
              |          "id": "1",
              |          "path": "following"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryTs.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithPath.toJson(fieldPath = None))(equalTo(expectedWithPath.toJson)) &&
          assert(queryAllParams.toJson(fieldPath = None))(equalTo(expectedAllParams.toJson)) &&
          assert(queryNested.toJson(fieldPath = None))(equalTo(expectedNested.toJson))
        },
        test("termsSet") {
          val queryString =
            termsSet(field = "stringField", minimumShouldMatchField = "required_matches", terms = "a", "b", "c")
          val queryBool =
            termsSet(field = "booleanField", minimumShouldMatchField = "required_matches", terms = true, false)
          val queryInt      = termsSet(field = "intField", minimumShouldMatchField = "required_matches", terms = 1, 2, 3)
          val queryStringTs = termsSet(
            field = TestDocument.stringField,
            minimumShouldMatchField = TestDocument.stringField,
            terms = "a",
            "b",
            "c"
          )
          val queryBoolTs = termsSet(
            field = TestDocument.booleanField,
            minimumShouldMatchField = TestDocument.booleanField,
            terms = true,
            false
          )
          val queryIntTs =
            termsSet(field = TestDocument.intField, minimumShouldMatchField = TestDocument.intField, terms = 1, 2, 3)
          val queryWithBoost =
            termsSet(field = "intField", minimumShouldMatchField = "required_matches", terms = 1, 2, 3).boost(10.0)

          val expectedString =
            """
              |{
              |  "terms_set": {
              |    "stringField": {
              |      "terms": [ "a", "b", "c" ],
              |      "minimum_should_match_field": "required_matches"
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "terms_set": {
              |    "booleanField": {
              |     "terms": [ true, false ],
              |      "minimum_should_match_field": "required_matches"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |     "terms": [ 1, 2, 3],
              |     "minimum_should_match_field": "required_matches"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedStringTs =
            """
              |{
              |  "terms_set": {
              |    "stringField": {
              |      "terms": [ "a", "b", "c" ],
              |      "minimum_should_match_field": "stringField"
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedBoolTs =
            """
              |{
              |  "terms_set": {
              |    "booleanField": {
              |     "terms": [ true, false ],
              |      "minimum_should_match_field": "booleanField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedIntTs =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |     "terms": [ 1, 2, 3 ],
              |     "minimum_should_match_field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |      "terms": [ 1, 2, 3 ],
              |      "minimum_should_match_field": "required_matches",
              |       "boost": 10.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(queryString.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryStringTs.toJson(fieldPath = None))(equalTo(expectedStringTs.toJson)) &&
          assert(queryBoolTs.toJson(fieldPath = None))(equalTo(expectedBoolTs.toJson)) &&
          assert(queryIntTs.toJson(fieldPath = None))(equalTo(expectedIntTs.toJson))
        },
        test("termsSetScript") {
          val queryString = termsSetScript(
            field = "stringField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = "a",
            "b",
            "c"
          )
          val queryBool = termsSetScript(
            field = "booleanField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = true,
            false
          )
          val queryInt = termsSetScript(
            field = "intField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3,
            4
          )
          val queryStringTs = termsSetScript(
            field = TestDocument.stringField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = "a",
            "b",
            "c"
          )
          val queryBoolTs = termsSetScript(
            field = TestDocument.booleanField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = true,
            false
          )
          val queryIntTs = termsSetScript(
            field = TestDocument.intField,
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3,
            4
          )
          val queryWithBoost = termsSetScript(
            field = "intField",
            minimumShouldMatchScript = Script("doc['intField'].value"),
            terms = 1,
            2,
            3,
            4
          ).boost(10.0)

          val expectedString =
            """
              |{
              |  "terms_set": {
              |    "stringField": {
              |      "terms": [ "a", "b", "c" ],
              |      "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedBool =
            """
              |{
              |  "terms_set": {
              |    "booleanField": {
              |     "terms": [ true, false ],
              |      "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedInt =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |     "terms": [ 1, 2, 3, 4 ],
              |     "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedStringTs =
            """
              |{
              |  "terms_set": {
              |    "stringField": {
              |      "terms": [ "a", "b", "c" ],
              |      "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedBoolTs =
            """
              |{
              |  "terms_set": {
              |    "booleanField": {
              |     "terms": [ true, false ],
              |      "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedIntTs =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |     "terms": [ 1, 2, 3, 4 ],
              |     "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "terms_set": {
              |    "intField": {
              |      "terms": [ 1, 2, 3, 4 ],
              |      "minimum_should_match_script": {
              |          "source": "doc['intField'].value"
              |        },
              |       "boost": 10.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(queryString.toJson(fieldPath = None))(equalTo(expectedString.toJson)) &&
          assert(queryBool.toJson(fieldPath = None))(equalTo(expectedBool.toJson)) &&
          assert(queryInt.toJson(fieldPath = None))(equalTo(expectedInt.toJson)) &&
          assert(queryStringTs.toJson(fieldPath = None))(equalTo(expectedStringTs.toJson)) &&
          assert(queryBoolTs.toJson(fieldPath = None))(equalTo(expectedBoolTs.toJson)) &&
          assert(queryIntTs.toJson(fieldPath = None))(equalTo(expectedIntTs.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson))
        },
        test("wildcard") {
          val query                    = wildcard(TestDocument.stringField, "[a-zA-Z]+")
          val queryWithBoost           = wildcard(TestDocument.stringField, "[a-zA-Z]+").boost(3.14)
          val queryWithCaseInsensitive = wildcard(TestDocument.stringField, "[a-zA-Z]+").caseInsensitiveTrue
          val queryWithAllParams       = wildcard(TestDocument.stringField, "[a-zA-Z]+")
            .boost(39.2)
            .caseInsensitiveFalse
            .rewrite(RewriteMethod.ConstantScore)

          val expected =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "[a-zA-Z]+"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithBoost =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "[a-zA-Z]+",
              |      "boost": 3.14
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithCaseInsensitive =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "[a-zA-Z]+",
              |      "case_insensitive": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "wildcard": {
              |    "stringField": {
              |      "value": "[a-zA-Z]+",
              |      "boost": 39.2,
              |      "case_insensitive": false,
              |      "rewrite": "constant_score"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(query.toJson(fieldPath = None))(equalTo(expected.toJson)) &&
          assert(queryWithBoost.toJson(fieldPath = None))(equalTo(expectedWithBoost.toJson)) &&
          assert(queryWithCaseInsensitive.toJson(fieldPath = None))(equalTo(expectedWithCaseInsensitive.toJson)) &&
          assert(queryWithAllParams.toJson(fieldPath = None))(equalTo(expectedWithAllParams.toJson))
        }
      ),
      suite("type checking")(
        test("type-safe combinedFields accepts only fields of the same document type") {
          assertZIO(
            typeCheck(
              """combinedFields("test", TestSubDocument.stringField, TestSubDocument.nestedField / TestNestedField.stringField)"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck("""combinedFields("test", TestDocument.stringField, TestSubDocument.stringField)""")
          )(isLeft)
        },
        test("distanceFeature accepts only a pivot that matches the origin") {
          assertZIO(typeCheck("""distanceFeature("dateField", "now", 7.days)"""))(isRight) &&
          assertZIO(typeCheck("""distanceFeature("dateField", "now", Distance(200, Kilometers))"""))(isLeft) &&
          assertZIO(typeCheck("""distanceFeature("geoPointField", GeoPoint(20.0, 21.1), 7.days)"""))(isLeft)
        }
      )
    )
}
