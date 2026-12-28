package zio.elasticsearch

import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticQuery.term
import zio.elasticsearch.aggregation._
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.domain.{TestDocument, TestSubDocument}
import zio.elasticsearch.query.sort.SortOrder.{Asc, Desc}
import zio.elasticsearch.query.sort.{Missing => SortMissing, SortByFieldOptions, SortOrder}
import zio.elasticsearch.script.Script
import zio.elasticsearch.utils._
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Num, Obj, Str}
import zio.test.Assertion.{equalTo, isLeft, isRight}
import zio.test._
import zio.{Chunk, NonEmptyChunk}

import java.time.{Duration, LocalDate, ZoneId, ZoneOffset}

object ElasticAggregationSpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticAggregation")(
      suite("constructing")(
        test("avg") {
          val aggregation              = avgAggregation("aggregation", "testField")
          val aggregationTs            = avgAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw         = avgAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing   = avgAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationTsDate        = avgAggregation("aggregation", TestDocument.dateField)
          val aggregationWithAllParams = avgAggregation("aggregation", TestDocument.intField)
            .format("0.00")
            .meta("unit", "ms")
            .missing(20)
            .script(Script("_value * 2"))
          val aggregationWithReplacedMeta =
            avgAggregation("aggregation", TestDocument.intField).meta("a", 1).meta("b", "two").meta("a", 3)

          assert(aggregation)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None
              )
            )
          ) &&
          assert(aggregationTsDate)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "dateField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "intField",
                format = Some("0.00"),
                meta = Chunk("unit" -> Str("ms")),
                missing = Some(Num(20)),
                script = Some(Script("_value * 2"))
              )
            )
          ) &&
          assert(aggregationWithReplacedMeta)(
            equalTo(
              Avg(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk("b" -> Str("two"), "a" -> Num(3)),
                missing = None,
                script = None
              )
            )
          )
        },
        test("avgBucket") {
          val aggregation              = avgBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            avgBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              AvgBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              AvgBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("bucketScript") {
          val aggregation = bucketScriptAggregation(
            name = "aggregation",
            script = Script("params.a / params.b"),
            bucketsPath = Map("a" -> "sumA", "b" -> "sumB")
          )
          val aggregationWithAllParams = bucketScriptAggregation(
            name = "aggregation",
            script = Script("params.a / params.b"),
            bucketsPath = Map("a" -> "sumA", "b" -> "sumB")
          ).format("0.00").gapPolicy(GapPolicy.KeepValues).meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              BucketScript(
                name = "aggregation",
                script = Script("params.a / params.b"),
                bucketsPath = Map("a" -> "sumA", "b" -> "sumB"),
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              BucketScript(
                name = "aggregation",
                script = Script("params.a / params.b"),
                bucketsPath = Map("a" -> "sumA", "b" -> "sumB"),
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.KeepValues),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("bucketSelector") {
          val aggregation1 = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1")
          )
          val aggregation2 = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 + params.agg2 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1", "agg2" -> "aggregation2")
          )
          val aggregationWithAllParams = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1")
          ).gapPolicy(GapPolicy.InsertZeros).meta("unit", "ms")

          assert(aggregation1)(
            equalTo(
              BucketSelector(
                name = "aggregation",
                script = Script(source = "params.agg1 > 10", params = Map.empty, lang = None),
                bucketsPath = Map("agg1" -> "aggregation1"),
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregation2)(
            equalTo(
              BucketSelector(
                name = "aggregation",
                script = Script(source = "params.agg1 + params.agg2 > 10", params = Map.empty, lang = None),
                bucketsPath = Map("agg1" -> "aggregation1", "agg2" -> "aggregation2"),
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              BucketSelector(
                name = "aggregation",
                script = Script("params.agg1 > 10"),
                bucketsPath = Map("agg1" -> "aggregation1"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("bucketSort") {
          val aggregationWithFrom      = bucketSortAggregation("aggregation").from(5)
          val aggregationWithSize      = bucketSortAggregation("aggregation").size(5)
          val aggregationWithSort      = bucketSortAggregation("aggregation").sort(ElasticSort.sortBy("aggregation2"))
          val aggregationWithAllParams =
            bucketSortAggregation("aggregation").sort(ElasticSort.sortBy("aggregation2")).from(5).size(7)
          val aggregationWithGapPolicyAndMeta =
            bucketSortAggregation("aggregation").gapPolicy(GapPolicy.Skip).meta("unit", "ms")

          assert(aggregationWithFrom)(
            equalTo(
              BucketSort(
                name = "aggregation",
                from = Some(5),
                gapPolicy = None,
                meta = Chunk.empty,
                size = None,
                sortBy = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithSize)(
            equalTo(
              BucketSort(
                name = "aggregation",
                from = None,
                gapPolicy = None,
                meta = Chunk.empty,
                size = Some(5),
                sortBy = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithSort)(
            equalTo(
              BucketSort(
                name = "aggregation",
                from = None,
                gapPolicy = None,
                meta = Chunk.empty,
                size = None,
                sortBy = Chunk(
                  SortByFieldOptions(
                    field = "aggregation2",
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
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              BucketSort(
                name = "aggregation",
                from = Some(5),
                gapPolicy = None,
                meta = Chunk.empty,
                size = Some(7),
                sortBy = Chunk(
                  SortByFieldOptions(
                    field = "aggregation2",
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
          ) &&
          assert(aggregationWithGapPolicyAndMeta)(
            equalTo(
              BucketSort(
                name = "aggregation",
                from = None,
                gapPolicy = Some(GapPolicy.Skip),
                meta = Chunk("unit" -> Str("ms")),
                size = None,
                sortBy = Chunk.empty
              )
            )
          )
        },
        test("cardinality") {
          val aggregation              = cardinalityAggregation("aggregation", "testField")
          val aggregationTs            = cardinalityAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw         = cardinalityAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing   = cardinalityAggregation("aggregation", TestSubDocument.intField).missing(20)
          val aggregationWithAllParams = cardinalityAggregation("aggregation", TestDocument.stringField)
            .meta("unit", "users")
            .missing("N/A")
            .precisionThreshold(100)
            .script(Script("_value.toLowerCase()"))

          assert(aggregation)(
            equalTo(
              Cardinality(
                name = "aggregation",
                field = "testField",
                meta = Chunk.empty,
                missing = None,
                precisionThreshold = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Cardinality(
                name = "aggregation",
                field = "intField",
                meta = Chunk.empty,
                missing = None,
                precisionThreshold = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Cardinality(
                name = "aggregation",
                field = "intField.raw",
                meta = Chunk.empty,
                missing = None,
                precisionThreshold = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Cardinality(
                name = "aggregation",
                field = "intField",
                meta = Chunk.empty,
                missing = Some(Num(20)),
                precisionThreshold = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Cardinality(
                name = "aggregation",
                field = "stringField",
                meta = Chunk("unit" -> Str("users")),
                missing = Some(Str("N/A")),
                precisionThreshold = Some(100),
                script = Some(Script("_value.toLowerCase()"))
              )
            )
          )
        },
        test("composite") {
          val aggregation   = compositeAggregation("aggregation", CompositeSource.terms("name", "stringField"))
          val aggregationTs =
            compositeAggregation(
              "aggregation",
              CompositeSource.terms("name", TestDocument.stringField.keyword),
              CompositeSource.histogram("price", TestDocument.intField, 10),
              CompositeSource.dateHistogram("date", TestDocument.dateField, CalendarInterval.Day),
              CompositeSource.geotileGrid("tile", TestDocument.geoPointField)
            )
          val aggregationWithAllParams =
            compositeAggregation("aggregation", CompositeSource.terms("name", "stringField"))
              .after(Map("name" -> Str("a")))
              .after(Map("name" -> Str("b")))
              .meta("color", "blue")
              .size(100)
              .withSubAgg(maxAggregation("subAggregation", "intField"))

          assert(aggregation)(
            equalTo(
              Composite(
                name = "aggregation",
                sources = NonEmptyChunk(CompositeSource.terms("name", "stringField")),
                afterKey = None,
                meta = Chunk.empty,
                size = None,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              compositeAggregation(
                "aggregation",
                CompositeSource.terms("name", "stringField.keyword"),
                CompositeSource.histogram("price", "intField", 10),
                CompositeSource.dateHistogram("date", "dateField", CalendarInterval.Day),
                CompositeSource.geotileGrid("tile", "geoPointField")
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Composite(
                name = "aggregation",
                sources = NonEmptyChunk(CompositeSource.terms("name", "stringField")),
                afterKey = Some(Map("name" -> Str("b"))),
                meta = Chunk("color" -> Str("blue")),
                size = Some(100),
                subAggregations = Chunk(maxAggregation("subAggregation", "intField"))
              )
            )
          )
        },
        test("cumulativeSum") {
          val aggregation              = cumulativeSumAggregation("aggregation", "sumAggregation")
          val aggregationWithAllParams =
            cumulativeSumAggregation("aggregation", "sumAggregation").format("0.00").meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              CumulativeSum(name = "aggregation", bucketsPath = "sumAggregation", format = None, meta = Chunk.empty)
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              CumulativeSum(
                name = "aggregation",
                bucketsPath = "sumAggregation",
                format = Some("0.00"),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("dateHistogram") {
          val aggregation              = dateHistogramAggregation("aggregation", "testField", CalendarInterval.Month)
          val aggregationTs            = dateHistogramAggregation("aggregation", TestDocument.dateField, FixedInterval.days(30))
          val aggregationWithAllParams =
            dateHistogramAggregation("aggregation", TestDocument.dateField, CalendarInterval.Day)
              .extendedBounds(DateHistogramBounds().min(LocalDate.of(2024, 1, 1)).max(LocalDate.of(2024, 1, 31)))
              .format("yyyy-MM-dd")
              .hardBounds(DateHistogramBounds().min(0L))
              .keyed
              .meta("unit", "ms")
              .minDocCount(0)
              .missing(LocalDate.of(2000, 1, 1))
              .offset(Duration.ofHours(6))
              .orderByKeyDesc
              .timeZone(ZoneId.of("Europe/Belgrade"))
              .withSubAgg(maxAggregation("maxAggregation", TestDocument.intField))

          assert(aggregation)(
            equalTo(
              DateHistogram(
                name = "aggregation",
                field = "testField",
                interval = CalendarInterval.Month,
                extendedBounds = None,
                format = None,
                hardBounds = None,
                isKeyed = false,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                offset = None,
                order = Chunk.empty,
                subAggregations = Chunk.empty,
                timeZone = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              DateHistogram(
                name = "aggregation",
                field = "dateField",
                interval = FixedInterval.days(30),
                extendedBounds = None,
                format = None,
                hardBounds = None,
                isKeyed = false,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                offset = None,
                order = Chunk.empty,
                subAggregations = Chunk.empty,
                timeZone = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              DateHistogram(
                name = "aggregation",
                field = "dateField",
                interval = CalendarInterval.Day,
                extendedBounds =
                  Some(DateHistogramBounds(min = Some(Str("2024-01-01")), max = Some(Str("2024-01-31")))),
                format = Some("yyyy-MM-dd"),
                hardBounds = Some(DateHistogramBounds(min = Some(Num(0)), max = None)),
                isKeyed = true,
                meta = Chunk("unit" -> Str("ms")),
                minDocCount = Some(0),
                missing = Some(Str("2000-01-01")),
                offset = Some(Duration.ofHours(6)),
                order = Chunk(AggregationOrder("_key", Desc)),
                subAggregations = Chunk(maxAggregation("maxAggregation", TestDocument.intField)),
                timeZone = Some(ZoneId.of("Europe/Belgrade"))
              )
            )
          )
        },
        test("dateRange") {
          val aggregation =
            dateRangeAggregation(
              name = "aggregation",
              field = "dateField",
              range = DateRangeBound().to("now-10d/d"),
              ranges = DateRangeBound().from("now-10d/d")
            )
          val aggregationTs =
            dateRangeAggregation(
              name = "aggregation",
              field = TestDocument.dateField,
              range = DateRangeBound().from(LocalDate.of(2024, 1, 1)).to(LocalDate.of(2025, 1, 1))
            )
          val aggregationWithAllParams =
            dateRangeAggregation(
              name = "aggregation",
              field = "dateField",
              range = DateRangeBound().to("now-10d/d").key("old")
            ).format("yyyy-MM-dd")
              .keyed
              .meta("unit", "day")
              .missing(LocalDate.of(2000, 1, 1))
              .timeZone(ZoneId.of("Europe/Belgrade"))
              .withSubAgg(maxAggregation("subAggregation", "intField"))

          assert(aggregation)(
            equalTo(
              DateRange(
                name = "aggregation",
                field = "dateField",
                format = None,
                isKeyed = false,
                meta = Chunk.empty,
                missing = None,
                ranges = NonEmptyChunk(DateRangeBound().to("now-10d/d"), DateRangeBound().from("now-10d/d")),
                subAggregations = Chunk.empty,
                timeZone = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              DateRange(
                name = "aggregation",
                field = "dateField",
                format = None,
                isKeyed = false,
                meta = Chunk.empty,
                missing = None,
                ranges = NonEmptyChunk(DateRangeBound(Some(Str("2024-01-01")), None, Some(Str("2025-01-01")))),
                subAggregations = Chunk.empty,
                timeZone = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              DateRange(
                name = "aggregation",
                field = "dateField",
                format = Some("yyyy-MM-dd"),
                isKeyed = true,
                meta = Chunk("unit" -> Str("day")),
                missing = Some(Str("2000-01-01")),
                ranges = NonEmptyChunk(DateRangeBound(None, Some("old"), Some(Str("now-10d/d")))),
                subAggregations = Chunk(
                  Max(
                    name = "subAggregation",
                    field = "intField",
                    format = None,
                    meta = Chunk.empty,
                    missing = None,
                    script = None
                  )
                ),
                timeZone = Some(ZoneId.of("Europe/Belgrade"))
              )
            )
          )
        },
        test("derivative") {
          val aggregation              = derivativeAggregation("aggregation", "sumAggregation")
          val aggregationWithAllParams =
            derivativeAggregation("aggregation", "sumAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")
              .unit(CalendarInterval.Day)

          assert(aggregation)(
            equalTo(
              Derivative(
                name = "aggregation",
                bucketsPath = "sumAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty,
                unit = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Derivative(
                name = "aggregation",
                bucketsPath = "sumAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms")),
                unit = Some(CalendarInterval.Day)
              )
            )
          )
        },
        test("extendedStats") {
          val aggregation                    = extendedStatsAggregation("aggregation", "testField")
          val aggregationTs                  = extendedStatsAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw               = extendedStatsAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing         = extendedStatsAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationWithSigma           = extendedStatsAggregation("aggregation", TestSubDocument.intField).sigma(3.0)
          val aggregationWithMissingAndSigma =
            extendedStatsAggregation("aggregation", TestSubDocument.intField).missing(20.0).sigma(3.0)
          val aggregationWithAllParams = extendedStatsAggregation("aggregation", TestDocument.intField)
            .format("0.00")
            .meta("unit", "ms")
            .missing(20)
            .script(Script("_value * 2"))
            .sigma(3.0)

          assert(aggregation)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None,
                sigma = None
              )
            )
          ) && assert(aggregationTs)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None,
                sigma = None
              )
            )
          ) && assert(aggregationTsRaw)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None,
                sigma = None
              )
            )
          ) && assert(aggregationWithMissing)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None,
                sigma = None
              )
            )
          ) && assert(aggregationWithSigma)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None,
                sigma = Some(3.0)
              )
            )
          ) && assert(aggregationWithMissingAndSigma)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None,
                sigma = Some(3.0)
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              ExtendedStats(
                name = "aggregation",
                field = "intField",
                format = Some("0.00"),
                meta = Chunk("unit" -> Str("ms")),
                missing = Some(Num(20)),
                script = Some(Script("_value * 2")),
                sigma = Some(3.0)
              )
            )
          )
        },
        test("filter") {
          val query                         = term(TestDocument.stringField, "test")
          val aggregation                   = filterAggregation("aggregation", query)
          val aggregationWithSubAggregation =
            filterAggregation("aggregation", query).withSubAgg(minAggregation("subAggregation", TestDocument.intField))
          val aggregationWithMultipleSubAggregations = filterAggregation("aggregation", query)
            .withSubAgg(maxAggregation("maxSubAggregation", TestDocument.intField))
            .withSubAgg(minAggregation("minSubAggregation", TestDocument.doubleField))
          val aggregationWithMeta = filterAggregation("aggregation", query).meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              Filter(name = "aggregation", query = query, meta = Chunk.empty, subAggregations = Chunk.empty)
            )
          ) &&
          assert(aggregationWithSubAggregation)(
            equalTo(
              Filter(
                name = "aggregation",
                query = query,
                meta = Chunk.empty,
                subAggregations = Chunk(minAggregation("subAggregation", TestDocument.intField))
              )
            )
          ) &&
          assert(aggregationWithMultipleSubAggregations)(
            equalTo(
              Filter(
                name = "aggregation",
                query = query,
                meta = Chunk.empty,
                subAggregations = Chunk(
                  maxAggregation("maxSubAggregation", TestDocument.intField),
                  minAggregation("minSubAggregation", TestDocument.doubleField)
                )
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              Filter(
                name = "aggregation",
                query = query,
                meta = Chunk("unit" -> Str("ms")),
                subAggregations = Chunk.empty
              )
            )
          )
        },
        test("filters") {
          val aggregationNamed =
            filtersAggregation("aggregation", "a" -> term("stringField", "a"), "b" -> term("stringField", "b"))
          val aggregationAnonymous =
            filtersAggregation("aggregation", term("stringField", "a"), term("stringField", "b"))
          val aggregationWithAllParams =
            filtersAggregation("aggregation", "a" -> term(TestDocument.stringField, "a"))
              .meta("unit", "ms")
              .otherBucket
              .otherBucketKey("other")
              .withSubAgg(maxAggregation("maxAggregation", TestDocument.intField))

          assert(aggregationNamed)(
            equalTo(
              Filters(
                name = "aggregation",
                filters =
                  Filters.Named(NonEmptyChunk("a" -> term("stringField", "a"), "b" -> term("stringField", "b"))),
                hasOtherBucket = false,
                meta = Chunk.empty,
                otherBucketKey = None,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationAnonymous)(
            equalTo(
              Filters(
                name = "aggregation",
                filters = Filters.Anonymous(NonEmptyChunk(term("stringField", "a"), term("stringField", "b"))),
                hasOtherBucket = false,
                meta = Chunk.empty,
                otherBucketKey = None,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Filters(
                name = "aggregation",
                filters = Filters.Named(NonEmptyChunk("a" -> term(TestDocument.stringField, "a"))),
                hasOtherBucket = true,
                meta = Chunk("unit" -> Str("ms")),
                otherBucketKey = Some("other"),
                subAggregations = Chunk(maxAggregation("maxAggregation", TestDocument.intField))
              )
            )
          )
        },
        test("histogram") {
          val aggregation              = histogramAggregation("aggregation", "testField", 10)
          val aggregationTs            = histogramAggregation("aggregation", TestDocument.doubleField, 2.5)
          val aggregationWithAllParams =
            histogramAggregation("aggregation", TestDocument.intField, 10)
              .extendedBounds(HistogramBounds().min(0).max(100))
              .hardBounds(HistogramBounds().max(50))
              .keyed
              .meta("unit", "ms")
              .minDocCount(1)
              .missing(0)
              .offset(5)
              .orderByCountDesc
              .withSubAgg(maxAggregation("maxAggregation", TestDocument.intField))

          assert(aggregation)(
            equalTo(
              Histogram(
                name = "aggregation",
                field = "testField",
                interval = 10,
                extendedBounds = None,
                hardBounds = None,
                isKeyed = false,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                offset = None,
                order = Chunk.empty,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Histogram(
                name = "aggregation",
                field = "doubleField",
                interval = 2.5,
                extendedBounds = None,
                hardBounds = None,
                isKeyed = false,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                offset = None,
                order = Chunk.empty,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Histogram(
                name = "aggregation",
                field = "intField",
                interval = 10,
                extendedBounds = Some(HistogramBounds(min = Some(0), max = Some(100))),
                hardBounds = Some(HistogramBounds(min = None, max = Some(50))),
                isKeyed = true,
                meta = Chunk("unit" -> Str("ms")),
                minDocCount = Some(1),
                missing = Some(Num(0)),
                offset = Some(5),
                order = Chunk(AggregationOrder("_count", Desc)),
                subAggregations = Chunk(maxAggregation("maxAggregation", TestDocument.intField))
              )
            )
          )
        },
        test("ipRange") {
          val aggregation =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().to("10.0.0.5"),
              ranges = IpRangeBound().from("10.0.0.5")
            )
          val aggregationTs =
            ipRangeAggregation(
              name = "aggregation",
              field = TestDocument.stringField,
              range = IpRangeBound().to("10.0.0.5"),
              ranges = IpRangeBound().from("10.0.0.5")
            )
          val aggregationWithKeyed =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().mask("10.0.0.0/25").key("low")
            ).keyed
          val aggregationWithSubAggregation =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().mask("10.0.0.0/25")
            ).withSubAgg(maxAggregation("subAggregation", "intField"))
          val aggregationWithMeta =
            ipRangeAggregation(name = "aggregation", field = "ipField", range = IpRangeBound().mask("10.0.0.0/25"))
              .meta("unit", "ip")

          assert(aggregation)(
            equalTo(
              IpRange(
                name = "aggregation",
                field = "ipField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(IpRangeBound().to("10.0.0.5"), IpRangeBound().from("10.0.0.5")),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              IpRange(
                name = "aggregation",
                field = "stringField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(IpRangeBound().to("10.0.0.5"), IpRangeBound().from("10.0.0.5")),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithKeyed)(
            equalTo(
              IpRange(
                name = "aggregation",
                field = "ipField",
                isKeyed = true,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(IpRangeBound().mask("10.0.0.0/25").key("low")),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithSubAggregation)(
            equalTo(
              IpRange(
                name = "aggregation",
                field = "ipField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(IpRangeBound().mask("10.0.0.0/25")),
                subAggregations = Chunk(
                  Max(
                    name = "subAggregation",
                    field = "intField",
                    format = None,
                    meta = Chunk.empty,
                    missing = None,
                    script = None
                  )
                )
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              IpRange(
                name = "aggregation",
                field = "ipField",
                isKeyed = false,
                meta = Chunk("unit" -> Str("ip")),
                ranges = NonEmptyChunk(IpRangeBound(mask = Some("10.0.0.0/25"))),
                subAggregations = Chunk.empty
              )
            )
          )
        },
        test("max") {
          val aggregation              = maxAggregation("aggregation", "testField")
          val aggregationTs            = maxAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw         = maxAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing   = maxAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationTsDate        = maxAggregation("aggregation", TestDocument.dateField)
          val aggregationWithAllParams = maxAggregation("aggregation", TestDocument.dateField)
            .format("yyyy-MM-dd")
            .meta("unit", "day")
            .missing(LocalDate.of(2024, 1, 1))
            .script(Script("_value"))

          assert(aggregation)(
            equalTo(
              Max(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Max(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Max(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Max(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None
              )
            )
          ) &&
          assert(aggregationTsDate)(
            equalTo(
              Max(
                name = "aggregation",
                field = "dateField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Max(
                name = "aggregation",
                field = "dateField",
                format = Some("yyyy-MM-dd"),
                meta = Chunk("unit" -> Str("day")),
                missing = Some(Str("2024-01-01")),
                script = Some(Script("_value"))
              )
            )
          )
        },
        test("maxBucket") {
          val aggregation              = maxBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            maxBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              MaxBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              MaxBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("min") {
          val aggregation              = minAggregation("aggregation", "testField")
          val aggregationTs            = minAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw         = minAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing   = minAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationTsDate        = minAggregation("aggregation", TestDocument.dateField)
          val aggregationWithAllParams = minAggregation("aggregation", TestDocument.dateField)
            .format("yyyy-MM-dd")
            .meta("unit", "day")
            .missing(LocalDate.of(2024, 1, 1))
            .script(Script("_value"))

          assert(aggregation)(
            equalTo(
              Min(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Min(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Min(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Min(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None
              )
            )
          ) &&
          assert(aggregationTsDate)(
            equalTo(
              Min(
                name = "aggregation",
                field = "dateField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Min(
                name = "aggregation",
                field = "dateField",
                format = Some("yyyy-MM-dd"),
                meta = Chunk("unit" -> Str("day")),
                missing = Some(Str("2024-01-01")),
                script = Some(Script("_value"))
              )
            )
          )
        },
        test("minBucket") {
          val aggregation              = minBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            minBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              MinBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              MinBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("missing") {
          val aggregation              = missingAggregation("aggregation", "testField")
          val aggregationTs            = missingAggregation("aggregation", TestSubDocument.stringField)
          val aggregationTsRaw         = missingAggregation("aggregation", TestSubDocument.stringField.raw)
          val aggregationTsInt         = missingAggregation("aggregation", TestDocument.intField)
          val aggregationWithAllParams = missingAggregation("aggregation", "testField")
            .meta("unit", "docs")
            .withSubAgg(maxAggregation("maxAggregation", "intField"))
            .withSubAgg(minAggregation("minAggregation", "intField"))

          assert(aggregation)(
            equalTo(
              Missing(name = "aggregation", field = "testField", meta = Chunk.empty, subAggregations = Chunk.empty)
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Missing(name = "aggregation", field = "stringField", meta = Chunk.empty, subAggregations = Chunk.empty)
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Missing(
                name = "aggregation",
                field = "stringField.raw",
                meta = Chunk.empty,
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTsInt)(
            equalTo(
              Missing(name = "aggregation", field = "intField", meta = Chunk.empty, subAggregations = Chunk.empty)
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Missing(
                name = "aggregation",
                field = "testField",
                meta = Chunk("unit" -> Str("docs")),
                subAggregations =
                  Chunk(maxAggregation("maxAggregation", "intField"), minAggregation("minAggregation", "intField"))
              )
            )
          )
        },
        test("multiple") {
          val aggregation =
            multipleAggregations.aggregations(
              termsAggregation("first", TestDocument.stringField).orderByKeyDesc,
              maxAggregation("second", "testField").missing(20),
              cardinalityAggregation("third", TestDocument.intField)
            )
          val aggregationWithSubAggregation =
            termsAggregation("first", "testField")
              .withSubAgg(maxAggregation("second", TestSubDocument.intField.raw))
              .withAgg(termsAggregation("third", TestDocument.stringField))
          val aggregationWithNestedMultiple =
            maxAggregation("first", "testField")
              .withAgg(minAggregation("second", "testField").withAgg(avgAggregation("third", "testField")))
              .withAgg(sumAggregation("fourth", "testField"))

          assert(aggregation)(
            equalTo(
              Multiple(
                Chunk(
                  Terms(
                    name = "first",
                    field = "stringField",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk(AggregationOrder(value = "_key", order = Desc)),
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  ),
                  Max(
                    name = "second",
                    field = "testField",
                    format = None,
                    meta = Chunk.empty,
                    missing = Some(Num(20)),
                    script = None
                  ),
                  Cardinality(
                    name = "third",
                    field = "intField",
                    meta = Chunk.empty,
                    missing = None,
                    precisionThreshold = None,
                    script = None
                  )
                )
              )
            )
          ) &&
          assert(aggregationWithSubAggregation)(
            equalTo(
              Multiple(
                Chunk(
                  Terms(
                    name = "first",
                    field = "testField",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk(
                      Max(
                        name = "second",
                        field = "intField.raw",
                        format = None,
                        meta = Chunk.empty,
                        missing = None,
                        script = None
                      )
                    ),
                    valueType = None
                  ),
                  Terms(
                    name = "third",
                    field = "stringField",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  )
                )
              )
            )
          ) &&
          assert(aggregationWithNestedMultiple)(
            equalTo(
              Multiple(
                Chunk(
                  maxAggregation("first", "testField"),
                  minAggregation("second", "testField"),
                  avgAggregation("third", "testField"),
                  sumAggregation("fourth", "testField")
                )
              )
            )
          )
        },
        test("nested") {
          val parents = reverseNestedAggregation("parents")
          val items   = nestedAggregation("items", TestDocument.subDocumentList)
          assert(items)(equalTo(Nested("items", "subDocumentList", Chunk.empty, Chunk.empty))) &&
          assert(items.meta("scope", "children").withSubAgg(parents))(
            equalTo(Nested("items", "subDocumentList", Chunk("scope" -> Str("children")), Chunk(parents)))
          )
        },
        test("percentileRanks") {
          val aggregation            = percentileRanksAggregation("aggregation", "testField", 5, 6)
          val aggregationTs          = percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6)
          val aggregationTsRaw       = percentileRanksAggregation("aggregation", TestSubDocument.intField.raw, 5, 6)
          val aggregationWithMissing =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6).missing(20.0)
          val aggregationWithMeta =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6).meta("unit", "ms")
          val aggregationWithHdr =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6)
              .tdigest(200)
              .hdr(3)
              .keyed(false)
              .script(Script("_value * 2"))
          val aggregationWithTDigest =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6).hdr(3).tdigest(200)

          assert(aggregation)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "testField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField.raw",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = Some(Num(20.0)),
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk("unit" -> Str("ms")),
                method = None,
                missing = None,
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationWithHdr)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField",
                keyed = Some(false),
                meta = Chunk.empty,
                method = Some(PercentilesMethod.Hdr(3)),
                missing = None,
                script = Some(Script("_value * 2")),
                values = Chunk(5.0, 6.0)
              )
            )
          ) &&
          assert(aggregationWithTDigest)(
            equalTo(
              PercentileRanks(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = Some(PercentilesMethod.TDigest(200)),
                missing = None,
                script = None,
                values = Chunk(5.0, 6.0)
              )
            )
          )
        },
        test("percentiles") {
          val aggregation             = percentilesAggregation("aggregation", "testField")
          val aggregationTs           = percentilesAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw        = percentilesAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing  = percentilesAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationWithPercents =
            percentilesAggregation("aggregation", TestSubDocument.intField).percents(75, 90, 99)
          val aggregationWithAllParams =
            percentilesAggregation("aggregation", TestDocument.intField).percents(75, 90, 99).missing(20.0)
          val aggregationWithMeta = percentilesAggregation("aggregation", TestSubDocument.intField).meta("unit", "ms")
          val aggregationWithHdr  =
            percentilesAggregation("aggregation", TestSubDocument.intField)
              .tdigest(200)
              .hdr(3)
              .keyed(false)
              .script(Script("_value * 2"))
          val aggregationWithTDigest =
            percentilesAggregation("aggregation", TestSubDocument.intField).hdr(3).tdigest(200)

          assert(aggregation)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "testField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                percents = Chunk.empty,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                percents = Chunk.empty,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField.raw",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                percents = Chunk.empty,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = Some(Num(20.0)),
                percents = Chunk.empty,
                script = None
              )
            )
          ) &&
          assert(aggregationWithPercents)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = None,
                percents = Chunk(75, 90, 99),
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = None,
                missing = Some(Num(20.0)),
                percents = Chunk(75, 90, 99),
                script = None
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk("unit" -> Str("ms")),
                method = None,
                missing = None,
                percents = Chunk.empty,
                script = None
              )
            )
          ) &&
          assert(aggregationWithHdr)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = Some(false),
                meta = Chunk.empty,
                method = Some(PercentilesMethod.Hdr(3)),
                missing = None,
                percents = Chunk.empty,
                script = Some(Script("_value * 2"))
              )
            )
          ) &&
          assert(aggregationWithTDigest)(
            equalTo(
              Percentiles(
                name = "aggregation",
                field = "intField",
                keyed = None,
                meta = Chunk.empty,
                method = Some(PercentilesMethod.TDigest(200)),
                missing = None,
                percents = Chunk.empty,
                script = None
              )
            )
          )
        },
        test("range") {
          val aggregation =
            rangeAggregation(
              "aggregation",
              "testField",
              RangeBound().to(50),
              RangeBound().from(50).to(100),
              RangeBound().from(100)
            )
          val aggregationTs =
            rangeAggregation(
              name = "aggregation",
              field = TestDocument.intField,
              range = RangeBound().to(50),
              ranges = RangeBound().from(50)
            )
          val aggregationTsRaw =
            rangeAggregation(name = "aggregation", field = TestSubDocument.intField.raw, range = RangeBound().to(50))
          val aggregationWithKeyed =
            rangeAggregation(
              name = "aggregation",
              field = TestDocument.doubleField,
              range = RangeBound().to(50).key("low"),
              ranges = RangeBound().from(50).key("high")
            ).keyed
          val aggregationWithSubAggregation =
            rangeAggregation(name = "aggregation", field = TestDocument.intField, range = RangeBound().to(50))
              .withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
          val aggregationWithMeta = rangeAggregation(
            name = "aggregation",
            field = TestDocument.doubleField,
            range = RangeBound().to(23.9),
            ranges = RangeBound().from(23.9)
          ).meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              Range(
                name = "aggregation",
                field = "testField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(
                  RangeBound(to = Some(50.0)),
                  RangeBound(from = Some(50.0), to = Some(100.0)),
                  RangeBound(from = Some(100.0))
                ),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Range(
                name = "aggregation",
                field = "intField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(RangeBound(to = Some(50.0)), RangeBound(from = Some(50.0))),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Range(
                name = "aggregation",
                field = "intField.raw",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(RangeBound(to = Some(50.0))),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithKeyed)(
            equalTo(
              Range(
                name = "aggregation",
                field = "doubleField",
                isKeyed = true,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(
                  RangeBound(key = Some("low"), to = Some(50.0)),
                  RangeBound(from = Some(50.0), key = Some("high"))
                ),
                subAggregations = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithSubAggregation)(
            equalTo(
              Range(
                name = "aggregation",
                field = "intField",
                isKeyed = false,
                meta = Chunk.empty,
                ranges = NonEmptyChunk(RangeBound(to = Some(50.0))),
                subAggregations = Chunk(
                  Max(
                    name = "subAggregation",
                    field = "intField",
                    format = None,
                    meta = Chunk.empty,
                    missing = None,
                    script = None
                  )
                )
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              Range(
                name = "aggregation",
                field = "doubleField",
                isKeyed = false,
                meta = Chunk("unit" -> Str("ms")),
                ranges = NonEmptyChunk(RangeBound(to = Some(23.9)), RangeBound(from = Some(23.9))),
                subAggregations = Chunk.empty
              )
            )
          )
        },
        test("reverse nested") {
          val tags    = termsAggregation("tags", "tags")
          val parents = reverseNestedAggregation("parents")
          assert(parents)(equalTo(ReverseNested("parents", None, Chunk.empty, Chunk.empty))) &&
          assert(reverseNestedAggregation("parents", "items").meta("scope", "ancestor").withSubAgg(tags))(
            equalTo(ReverseNested("parents", Some("items"), Chunk("scope" -> Str("ancestor")), Chunk(tags)))
          )
        },
        test("reverse nested under terms") {
          val tags    = termsAggregation("tags", "tags")
          val parents = reverseNestedAggregation("parents").withSubAgg(tags)
          val users   = termsAggregation("users", "comments.username").withSubAgg(parents)
          assert(nestedAggregation("comments", "comments").withSubAgg(users))(
            equalTo(Nested("comments", "comments", Chunk.empty, Chunk(users)))
          )
        },
        test("sampler") {
          val aggWithSubAgg =
            samplerAggregation("aggregation2", ElasticAggregation.termsAggregation("keywords", "text"))
          val aggWithSubAggsAndMaxDocumentsPerShardParam =
            samplerAggregation("aggregation2", ElasticAggregation.termsAggregation("keywords", "text"))
              .maxDocumentsPerShard(50)
              .withSubAgg(ElasticAggregation.avgAggregation("avg_length", "length"))
          val aggWithMeta =
            samplerAggregation("aggregation", maxAggregation("maxAggregation", "intField")).meta("unit", "ms")
          val aggWithAgg = samplerAggregation("aggregation", maxAggregation("maxAggregation", "intField")).withAgg(
            minAggregation("minAggregation", "intField")
          )

          assert(aggWithSubAgg)(
            equalTo(
              Sampler(
                name = "aggregation2",
                meta = Chunk.empty,
                shardSize = 100,
                subAggregations = Chunk(
                  Terms(
                    name = "keywords",
                    field = "text",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  )
                )
              )
            )
          ) &&
          assert(aggWithSubAggsAndMaxDocumentsPerShardParam)(
            equalTo(
              Sampler(
                name = "aggregation2",
                meta = Chunk.empty,
                shardSize = 50,
                subAggregations = Chunk(
                  Terms(
                    name = "keywords",
                    field = "text",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  ),
                  Avg(
                    name = "avg_length",
                    field = "length",
                    format = None,
                    meta = Chunk.empty,
                    missing = None,
                    script = None
                  )
                )
              )
            )
          ) &&
          assert(aggWithMeta)(
            equalTo(
              Sampler(
                name = "aggregation",
                meta = Chunk("unit" -> Str("ms")),
                shardSize = 100,
                subAggregations = Chunk(maxAggregation("maxAggregation", "intField"))
              )
            )
          ) &&
          assert(aggWithAgg)(
            equalTo(
              Multiple(
                Chunk(
                  samplerAggregation("aggregation", maxAggregation("maxAggregation", "intField")),
                  minAggregation("minAggregation", "intField")
                )
              )
            )
          )
        },
        test("stats") {
          val aggregation              = statsAggregation("aggregation", "testField")
          val aggregationTs            = statsAggregation("aggregation", TestDocument.intField)
          val aggregationTsRaw         = statsAggregation("aggregation", TestDocument.intField.raw)
          val aggregationWithMissing   = statsAggregation("aggregation", TestDocument.intField).missing(20.0)
          val aggregationTsDate        = statsAggregation("aggregation", TestDocument.dateField)
          val aggregationWithAllParams = statsAggregation("aggregation", TestDocument.dateField)
            .format("yyyy-MM-dd")
            .meta("unit", "day")
            .missing(LocalDate.of(2024, 1, 1))
            .script(Script("_value"))

          assert(aggregation)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None
              )
            )
          ) &&
          assert(aggregationTsDate)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "dateField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Stats(
                name = "aggregation",
                field = "dateField",
                format = Some("yyyy-MM-dd"),
                meta = Chunk("unit" -> Str("day")),
                missing = Some(Str("2024-01-01")),
                script = Some(Script("_value"))
              )
            )
          )
        },
        test("statsBucket") {
          val aggregation              = statsBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            statsBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              StatsBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              StatsBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("subAggregation") {
          val aggregation1 = termsAggregation(name = "first", field = TestDocument.stringField).withSubAgg(
            termsAggregation(name = "second", field = TestSubDocument.stringField.raw)
          )
          val aggregation2 = termsAggregation(name = "first", field = TestDocument.stringField).withAgg(
            termsAggregation(name = "second", field = "testField").withSubAgg(
              maxAggregation("third", "anotherTestField")
            )
          )
          val aggregation3 = termsAggregation(name = "first", field = TestDocument.stringField).withSubAgg(
            percentilesAggregation("second", field = TestDocument.intField).percents(75, 90, 99)
          )

          assert(aggregation1)(
            equalTo(
              Terms(
                name = "first",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk(
                  Terms(
                    name = "second",
                    field = "stringField.raw",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  )
                ),
                valueType = None
              )
            )
          ) && assert(aggregation2)(
            equalTo(
              Multiple(
                Chunk(
                  Terms(
                    name = "first",
                    field = "stringField",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk.empty,
                    valueType = None
                  ),
                  Terms(
                    name = "second",
                    field = "testField",
                    collectMode = None,
                    exclude = None,
                    executionHint = None,
                    include = None,
                    meta = Chunk.empty,
                    minDocCount = None,
                    missing = None,
                    order = Chunk.empty,
                    script = None,
                    shardMinDocCount = None,
                    shardSize = None,
                    isTermDocCountErrorShown = false,
                    size = None,
                    subAggregations = Chunk(
                      Max(
                        name = "third",
                        field = "anotherTestField",
                        format = None,
                        meta = Chunk.empty,
                        missing = None,
                        script = None
                      )
                    ),
                    valueType = None
                  )
                )
              )
            )
          ) &&
          assert(aggregation3)(
            equalTo(
              Terms(
                name = "first",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk(
                  Percentiles(
                    name = "second",
                    field = "intField",
                    keyed = None,
                    meta = Chunk.empty,
                    method = None,
                    missing = None,
                    percents = Chunk(75, 90, 99),
                    script = None
                  )
                ),
                valueType = None
              )
            )
          )
        },
        test("sum") {
          val aggregation              = sumAggregation("aggregation", "testField")
          val aggregationTs            = sumAggregation("aggregation", TestSubDocument.intField)
          val aggregationTsRaw         = sumAggregation("aggregation", TestSubDocument.intField.raw)
          val aggregationWithMissing   = sumAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationTsDate        = sumAggregation("aggregation", TestDocument.dateField)
          val aggregationWithAllParams = sumAggregation("aggregation", TestDocument.dateField)
            .format("yyyy-MM-dd")
            .meta("unit", "day")
            .missing(LocalDate.of(2024, 1, 1))
            .script(Script("_value"))

          assert(aggregation)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "testField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "intField.raw",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithMissing)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "intField",
                format = None,
                meta = Chunk.empty,
                missing = Some(Num(20.0)),
                script = None
              )
            )
          ) &&
          assert(aggregationTsDate)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "dateField",
                format = None,
                meta = Chunk.empty,
                missing = None,
                script = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Sum(
                name = "aggregation",
                field = "dateField",
                format = Some("yyyy-MM-dd"),
                meta = Chunk("unit" -> Str("day")),
                missing = Some(Str("2024-01-01")),
                script = Some(Script("_value"))
              )
            )
          )
        },
        test("sumBucket") {
          val aggregation              = sumBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            sumBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")

          assert(aggregation)(
            equalTo(
              SumBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = None,
                gapPolicy = None,
                meta = Chunk.empty
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              SumBucket(
                name = "aggregation",
                bucketsPath = "termsAggregation>maxAggregation",
                format = Some("0.00"),
                gapPolicy = Some(GapPolicy.InsertZeros),
                meta = Chunk("unit" -> Str("ms"))
              )
            )
          )
        },
        test("terms") {
          val aggregation           = termsAggregation("aggregation", "testField")
          val aggregationTs         = termsAggregation("aggregation", TestSubDocument.stringField)
          val aggregationTsRaw      = termsAggregation("aggregation", TestSubDocument.stringField.raw)
          val aggregationWithOrders =
            termsAggregation("aggregation", TestSubDocument.stringField).orderByKeyDesc
              .orderBy(AggregationOrder("test", Desc))
              .orderByCountAsc
          val aggregationWithSize      = termsAggregation("aggregation", TestSubDocument.stringField).size(10)
          val aggregationWithAllParams =
            termsAggregation("aggregation", TestSubDocument.stringField.suffix("test")).orderByCountDesc.orderByKeyAsc
              .size(5)
          val aggregationTsInt                  = termsAggregation("aggregation", TestDocument.intField)
          val aggregationTsBoolean              = termsAggregation("aggregation", TestDocument.booleanField)
          val aggregationWithMinDocCountAndMeta =
            termsAggregation("aggregation", TestDocument.stringField).minDocCount(2).meta("unit", "docs")
          val aggregationWithOptionalParams =
            termsAggregation("aggregation", TestDocument.stringField)
              .collectMode(CollectMode.BreadthFirst)
              .exclude("a", "b")
              .executionHint(ExecutionHint.Map)
              .includeRegex("a.*")
              .missing("N/A")
              .script(Script("_value.toLowerCase()"))
              .shardMinDocCount(1)
              .shardSize(50)
              .showTermDocCountError
              .valueType(ValueType.String)
          val aggregationWithPartition =
            termsAggregation("aggregation", TestDocument.intField).include(1, 2).includePartition(0, 10)
          val aggregationWithNumbers =
            termsAggregation("aggregation", TestDocument.intField)
              .collectMode(CollectMode.DepthFirst)
              .excludeRegex("1.*")
              .exclude(3)
              .executionHint(ExecutionHint.GlobalOrdinals)
              .include(1, 2)

          assert(aggregation)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "testField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField.raw",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithOrders)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk(
                  AggregationOrder("_key", Desc),
                  AggregationOrder("test", Desc),
                  AggregationOrder("_count", Asc)
                ),
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithSize)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = Some(10),
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField.test",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk(AggregationOrder("_count", Desc), AggregationOrder("_key", Asc)),
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = Some(5),
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationTsInt)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "intField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationTsBoolean)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "booleanField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithMinDocCountAndMeta)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = None,
                meta = Chunk("unit" -> Str("docs")),
                minDocCount = Some(2),
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithOptionalParams)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "stringField",
                collectMode = Some(CollectMode.BreadthFirst),
                exclude = Some(Arr(Str("a"), Str("b"))),
                executionHint = Some(ExecutionHint.Map),
                include = Some(Str("a.*")),
                meta = Chunk.empty,
                minDocCount = None,
                missing = Some(Str("N/A")),
                order = Chunk.empty,
                script = Some(Script("_value.toLowerCase()")),
                shardMinDocCount = Some(1),
                shardSize = Some(50),
                isTermDocCountErrorShown = true,
                size = None,
                subAggregations = Chunk.empty,
                valueType = Some(ValueType.String)
              )
            )
          ) &&
          assert(aggregationWithPartition)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "intField",
                collectMode = None,
                exclude = None,
                executionHint = None,
                include = Some(Obj("partition" -> Num(0), "num_partitions" -> Num(10))),
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          ) &&
          assert(aggregationWithNumbers)(
            equalTo(
              Terms(
                name = "aggregation",
                field = "intField",
                collectMode = Some(CollectMode.DepthFirst),
                exclude = Some(Arr(Num(3))),
                executionHint = Some(ExecutionHint.GlobalOrdinals),
                include = Some(Arr(Num(1), Num(2))),
                meta = Chunk.empty,
                minDocCount = None,
                missing = None,
                order = Chunk.empty,
                script = None,
                shardMinDocCount = None,
                shardSize = None,
                isTermDocCountErrorShown = false,
                size = None,
                subAggregations = Chunk.empty,
                valueType = None
              )
            )
          )
        },
        test("valueCount") {
          val aggregation              = valueCountAggregation("aggregation", "testField")
          val aggregationTs            = valueCountAggregation("aggregation", TestDocument.stringField)
          val aggregationTsRaw         = valueCountAggregation("aggregation", TestDocument.stringField.raw)
          val aggregationWithAllParams =
            valueCountAggregation("aggregation", TestDocument.stringField).meta("unit", "docs").script(Script("_value"))

          assert(aggregation)(
            equalTo(ValueCount(name = "aggregation", field = "testField", meta = Chunk.empty, script = None))
          ) &&
          assert(aggregationTs)(
            equalTo(ValueCount(name = "aggregation", field = "stringField", meta = Chunk.empty, script = None))
          ) &&
          assert(aggregationTsRaw)(
            equalTo(ValueCount(name = "aggregation", field = "stringField.raw", meta = Chunk.empty, script = None))
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              ValueCount(
                name = "aggregation",
                field = "stringField",
                meta = Chunk("unit" -> Str("docs")),
                script = Some(Script("_value"))
              )
            )
          )
        },
        test("weightedAvg") {
          val aggregation      = weightedAvgAggregation("aggregation", "valueField", "weightField")
          val aggregationTs    = weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.intField)
          val aggregationTsRaw =
            weightedAvgAggregation("aggregation", TestDocument.stringField.raw, TestDocument.intField.raw)
          val aggregationWithValueMissing =
            weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.intField).valueMissing(2.0)
          val aggregationWithWeightMissing =
            weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.intField).weightMissing(3.0)
          val aggregationWithValueAndWeightMissing = weightedAvgAggregation(
            "aggregation",
            TestDocument.stringField,
            TestDocument.intField
          ).valueMissing(4.0).weightMissing(5.0)
          val aggregationWithMeta =
            weightedAvgAggregation(name = "aggregation", valueField = "valueField", weightField = "weightField")
              .meta("unit", "ms")
          val aggregationWithAllParams =
            weightedAvgAggregation("aggregation", TestDocument.doubleField, TestDocument.intField)
              .format("0.00")
              .valueMissing(4.0)
              .valueScript(Script("doc['doubleField'].value * 2"))
              .valueType(ValueType.Double)
              .weightMissing(5.0)
              .weightScript(Script("doc['intField'].value + 1"))

          assert(aggregation)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "valueField",
                weightField = "weightField",
                format = None,
                meta = Chunk.empty,
                valueMissing = None,
                valueScript = None,
                valueType = None,
                weightMissing = None,
                weightScript = None
              )
            )
          ) &&
          assert(aggregationTs)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "stringField",
                weightField = "intField",
                format = None,
                meta = Chunk.empty,
                valueMissing = None,
                valueScript = None,
                valueType = None,
                weightMissing = None,
                weightScript = None
              )
            )
          ) &&
          assert(aggregationTsRaw)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "stringField.raw",
                weightField = "intField.raw",
                format = None,
                meta = Chunk.empty,
                valueMissing = None,
                valueScript = None,
                valueType = None,
                weightMissing = None,
                weightScript = None
              )
            )
          ) &&
          assert(aggregationWithValueMissing)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "stringField",
                weightField = "intField",
                format = None,
                meta = Chunk.empty,
                valueMissing = Some(2.0),
                valueScript = None,
                valueType = None,
                weightMissing = None,
                weightScript = None
              )
            )
          ) &&
          assert(aggregationWithWeightMissing)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "stringField",
                weightField = "intField",
                format = None,
                meta = Chunk.empty,
                valueMissing = None,
                valueScript = None,
                valueType = None,
                weightMissing = Some(3.0),
                weightScript = None
              )
            )
          ) &&
          assert(aggregationWithValueAndWeightMissing)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "stringField",
                weightField = "intField",
                format = None,
                meta = Chunk.empty,
                valueMissing = Some(4.0),
                valueScript = None,
                valueType = None,
                weightMissing = Some(5.0),
                weightScript = None
              )
            )
          ) &&
          assert(aggregationWithMeta)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "valueField",
                weightField = "weightField",
                format = None,
                meta = Chunk("unit" -> Str("ms")),
                valueMissing = None,
                valueScript = None,
                valueType = None,
                weightMissing = None,
                weightScript = None
              )
            )
          ) &&
          assert(aggregationWithAllParams)(
            equalTo(
              WeightedAvg(
                name = "aggregation",
                valueField = "doubleField",
                weightField = "intField",
                format = Some("0.00"),
                meta = Chunk.empty,
                valueMissing = Some(4.0),
                valueScript = Some(Script("doc['doubleField'].value * 2")),
                valueType = Some(ValueType.Double),
                weightMissing = Some(5.0),
                weightScript = Some(Script("doc['intField'].value + 1"))
              )
            )
          )
        }
      ),
      suite("encoding as JSON")(
        test("avg") {
          val aggregation              = avgAggregation("aggregation", "testField")
          val aggregationTs            = avgAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing   = avgAggregation("aggregation", TestDocument.intField).missing(20.0)
          val aggregationWithAllParams = avgAggregation("aggregation", TestDocument.intField)
            .format("0.00")
            .meta("unit", "ms")
            .missing(20)
            .script(Script("_value * 2"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "avg": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "avg": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "avg": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "avg": {
              |      "field": "intField",
              |      "format": "0.00",
              |      "missing": 20,
              |      "script": {
              |        "source": "_value * 2"
              |      }
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedAggregationWithAllParams.toJson))
        },
        test("avgBucket") {
          val aggregation              = avgBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            avgBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.Skip)
              .meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "avg_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "avg_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation",
              |      "format": "0.00",
              |      "gap_policy": "skip"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("bucketScript") {
          val aggregation = bucketScriptAggregation(
            name = "aggregation",
            script = Script("params.a / params.b"),
            bucketsPath = Map("a" -> "sumA", "b" -> "sumB")
          )
          val aggregationWithAllParams = bucketScriptAggregation(
            name = "aggregation",
            script = Script("params.a / params.b"),
            bucketsPath = Map("a" -> "sumA")
          ).format("0.00").gapPolicy(GapPolicy.KeepValues).meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "bucket_script": {
              |      "buckets_path": {
              |        "a": "sumA",
              |        "b": "sumB"
              |      },
              |      "script": {
              |        "source": "params.a / params.b"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "bucket_script": {
              |      "buckets_path": {
              |        "a": "sumA"
              |      },
              |      "format": "0.00",
              |      "gap_policy": "keep_values",
              |      "script": {
              |        "source": "params.a / params.b"
              |      }
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("bucketSelector") {
          val aggregation1 = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1")
          )
          val aggregation2 = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 + params.agg2 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1", "agg2" -> "aggregation2")
          )
          val aggregationWithEmptyBucketsPath = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("1 > 0"),
            bucketsPath = Map.empty
          )
          val aggregationWithAllParams = bucketSelectorAggregation(
            name = "aggregation",
            script = Script("params.agg1 > 10"),
            bucketsPath = Map("agg1" -> "aggregation1")
          ).gapPolicy(GapPolicy.InsertZeros).meta("unit", "ms")

          val expected1 =
            """
              |{
              |  "aggregation": {
              |    "bucket_selector": {
              |      "buckets_path": {
              |        "agg1": "aggregation1"
              |      },
              |      "script": {
              |        "source": "params.agg1 > 10"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expected2 =
            """
              |{
              |  "aggregation": {
              |    "bucket_selector": {
              |      "buckets_path": {
              |        "agg1": "aggregation1",
              |        "agg2": "aggregation2"
              |      },
              |      "script": {
              |        "source": "params.agg1 + params.agg2 > 10"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithEmptyBucketsPath =
            """
              |{
              |  "aggregation": {
              |    "bucket_selector": {
              |      "buckets_path": {},
              |      "script": {
              |        "source": "1 > 0"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "bucket_selector": {
              |      "buckets_path": {
              |        "agg1": "aggregation1"
              |      },
              |      "gap_policy": "insert_zeros",
              |      "script": {
              |        "source": "params.agg1 > 10"
              |      }
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation1.toJson)(equalTo(expected1.toJson)) &&
          assert(aggregation2.toJson)(equalTo(expected2.toJson)) &&
          assert(aggregationWithEmptyBucketsPath.toJson)(equalTo(expectedWithEmptyBucketsPath.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedAggregationWithAllParams.toJson))
        },
        test("bucketSort") {
          val aggregationWithFrom      = bucketSortAggregation("aggregation").from(5)
          val aggregationWithSize      = bucketSortAggregation("aggregation").size(5)
          val aggregationWithSort      = bucketSortAggregation("aggregation").sort(ElasticSort.sortBy("aggregation2"))
          val aggregationWithAllParams =
            bucketSortAggregation("aggregation").sort(ElasticSort.sortBy("aggregation2")).from(5).size(7)
          val aggregationWithGapPolicy = bucketSortAggregation("aggregation").gapPolicy(GapPolicy.KeepValues)

          val expectedWithFrom =
            """
              |{
              |  "aggregation": {
              |    "bucket_sort": {
              |      "from": 5
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSize =
            """
              |{
              |  "aggregation": {
              |    "bucket_sort": {
              |      "size": 5
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSort =
            """
              |{
              |  "aggregation": {
              |    "bucket_sort": {
              |      "sort": [
              |        "aggregation2"
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "bucket_sort": {
              |      "sort": [
              |        "aggregation2"
              |      ],
              |      "from": 5,
              |      "size": 7
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithGapPolicy =
            """
              |{
              |  "aggregation": {
              |    "bucket_sort": {
              |      "gap_policy": "keep_values"
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregationWithFrom.toJson)(equalTo(expectedWithFrom.toJson)) &&
          assert(aggregationWithSize.toJson)(equalTo(expectedWithSize.toJson)) &&
          assert(aggregationWithSort.toJson)(equalTo(expectedWithSort.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson)) &&
          assert(aggregationWithGapPolicy.toJson)(equalTo(expectedAggregationWithGapPolicy.toJson))
        },
        test("cardinality") {
          val aggregation              = cardinalityAggregation("aggregation", "testField")
          val aggregationTs            = cardinalityAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing   = cardinalityAggregation("aggregation", TestDocument.intField).missing(20)
          val aggregationWithAllParams = cardinalityAggregation("aggregation", TestDocument.stringField)
            .meta("unit", "users")
            .missing("N/A")
            .precisionThreshold(100)
            .script(Script("_value.toLowerCase()"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "cardinality": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "cardinality": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "cardinality": {
              |      "field": "intField",
              |      "missing": 20
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "cardinality": {
              |      "field": "stringField",
              |      "missing": "N/A",
              |      "precision_threshold": 100,
              |      "script": {
              |        "source": "_value.toLowerCase()"
              |      }
              |    },
              |    "meta": {
              |      "unit": "users"
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedAggregationWithAllParams.toJson))
        },
        test("composite") {
          val aggregation =
            compositeAggregation(
              "aggregation",
              CompositeSource.terms("name", "stringField"),
              CompositeSource.histogram("price", "intField", 10),
              CompositeSource.dateHistogram("date", "dateField", FixedInterval.days(7)),
              CompositeSource.geotileGrid("tile", "geoPointField")
            )
          val aggregationWithAllParams =
            compositeAggregation(
              "aggregation",
              CompositeSource.terms("name", "stringField").missingBucket.missingOrder(SortMissing.First).order(Desc),
              CompositeSource
                .histogram("price", "intField", 2.5)
                .missingBucket
                .missingOrder(SortMissing.Last)
                .order(Asc),
              CompositeSource
                .dateHistogram("date", "dateField", CalendarInterval.Month)
                .format("yyyy-MM-dd")
                .missingBucket
                .missingOrder(SortMissing.First)
                .offset(Duration.ofHours(-6))
                .order(Desc)
                .timeZone(ZoneId.of("Europe/Belgrade")),
              CompositeSource
                .geotileGrid("tile", "geoPointField")
                .bounds(topLeft = GeoPoint(52.4, 4.9), bottomRight = GeoPoint(52.3, 5.0))
                .missingBucket
                .missingOrder(SortMissing.Last)
                .order(Asc)
                .precision(8)
            ).after(Map("name" -> Str("a"), "price" -> Num(10), "date" -> Json.Null, "tile" -> Str("8/131/84")))
              .meta("color", "blue")
              .size(100)
              .withSubAgg(maxAggregation("subAggregation", "intField"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "composite": {
              |      "sources": [
              |        { "name": { "terms": { "field": "stringField" } } },
              |        { "price": { "histogram": { "field": "intField", "interval": 10.0 } } },
              |        { "date": { "date_histogram": { "field": "dateField", "fixed_interval": "7d" } } },
              |        { "tile": { "geotile_grid": { "field": "geoPointField" } } }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "composite": {
              |      "sources": [
              |        {
              |          "name": {
              |            "terms": {
              |              "field": "stringField",
              |              "missing_bucket": true,
              |              "missing_order": "first",
              |              "order": "desc"
              |            }
              |          }
              |        },
              |        {
              |          "price": {
              |            "histogram": {
              |              "field": "intField",
              |              "interval": 2.5,
              |              "missing_bucket": true,
              |              "missing_order": "last",
              |              "order": "asc"
              |            }
              |          }
              |        },
              |        {
              |          "date": {
              |            "date_histogram": {
              |              "field": "dateField",
              |              "calendar_interval": "month",
              |              "format": "yyyy-MM-dd",
              |              "offset": "-21600000ms",
              |              "time_zone": "Europe/Belgrade",
              |              "missing_bucket": true,
              |              "missing_order": "first",
              |              "order": "desc"
              |            }
              |          }
              |        },
              |        {
              |          "tile": {
              |            "geotile_grid": {
              |              "field": "geoPointField",
              |              "bounds": {
              |                "top_left": { "lat": 52.4, "lon": 4.9 },
              |                "bottom_right": { "lat": 52.3, "lon": 5.0 }
              |              },
              |              "precision": 8,
              |              "missing_bucket": true,
              |              "missing_order": "last",
              |              "order": "asc"
              |            }
              |          }
              |        }
              |      ],
              |      "after": { "name": "a", "price": 10, "date": null, "tile": "8/131/84" },
              |      "size": 100
              |    },
              |    "meta": { "color": "blue" },
              |    "aggs": { "subAggregation": { "max": { "field": "intField" } } }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("cumulativeSum") {
          val aggregation              = cumulativeSumAggregation("aggregation", "sumAggregation")
          val aggregationWithAllParams =
            cumulativeSumAggregation("aggregation", "sumAggregation").format("0.00").meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "cumulative_sum": {
              |      "buckets_path": "sumAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "cumulative_sum": {
              |      "buckets_path": "sumAggregation",
              |      "format": "0.00"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("dateHistogram") {
          val aggregationCalendar = dateHistogramAggregation("aggregation", "testField", CalendarInterval.Quarter)
          val aggregationFixed    =
            Chunk(
              FixedInterval.milliseconds(500) -> "500ms",
              FixedInterval.seconds(30)       -> "30s",
              FixedInterval.minutes(15)       -> "15m",
              FixedInterval.hours(12)         -> "12h",
              FixedInterval.days(7)           -> "7d"
            )
          val aggregationWithAllParams =
            dateHistogramAggregation("aggregation", TestDocument.dateField, CalendarInterval.Day)
              .extendedBounds(DateHistogramBounds().min(LocalDate.of(2024, 1, 1)).max(LocalDate.of(2024, 1, 31)))
              .format("yyyy-MM-dd")
              .hardBounds(DateHistogramBounds().min(0L))
              .keyed
              .meta("unit", "ms")
              .minDocCount(0)
              .missing(LocalDate.of(2000, 1, 1))
              .offset(Duration.ofHours(-6))
              .orderByKeyDesc
              .timeZone(ZoneOffset.ofHours(1))
              .withSubAgg(maxAggregation("maxAggregation", TestDocument.intField))

          val expectedCalendar =
            """
              |{
              |  "aggregation": {
              |    "date_histogram": {
              |      "field": "testField",
              |      "calendar_interval": "quarter"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "date_histogram": {
              |      "field": "dateField",
              |      "calendar_interval": "day",
              |      "extended_bounds": {
              |        "min": "2024-01-01",
              |        "max": "2024-01-31"
              |      },
              |      "format": "yyyy-MM-dd",
              |      "hard_bounds": {
              |        "min": 0
              |      },
              |      "keyed": true,
              |      "min_doc_count": 0,
              |      "missing": "2000-01-01",
              |      "offset": "-21600000ms",
              |      "order": {
              |        "_key": "desc"
              |      },
              |      "time_zone": "+01:00"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    },
              |    "aggs": {
              |      "maxAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregationCalendar.toJson)(equalTo(expectedCalendar.toJson)) &&
          assert(aggregationFixed.map { case (interval, _) =>
            dateHistogramAggregation("aggregation", "testField", interval).toJson
          })(
            equalTo(aggregationFixed.map { case (_, value) =>
              Obj(
                "aggregation" -> Obj(
                  "date_histogram" -> Obj("field" -> Str("testField"), "fixed_interval" -> Str(value))
                )
              )
            })
          ) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("dateRange") {
          val aggregation =
            dateRangeAggregation(
              name = "aggregation",
              field = "dateField",
              range = DateRangeBound().to("now-10d/d"),
              ranges = DateRangeBound().from(LocalDate.of(2024, 1, 1)).to(1735689600000L)
            )
          val aggregationWithAllParams =
            dateRangeAggregation(
              name = "aggregation",
              field = "dateField",
              range = DateRangeBound().to("2024-01-01").key("old"),
              ranges = DateRangeBound().from("2024-01-01").key("new")
            ).format("yyyy-MM-dd")
              .keyed
              .missing(LocalDate.of(2000, 1, 1))
              .timeZone(ZoneOffset.ofHours(1))
              .withSubAgg(maxAggregation("subAggregation", "intField"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "date_range": {
              |      "field": "dateField",
              |      "ranges": [
              |        {
              |          "to": "now-10d/d"
              |        },
              |        {
              |          "from": "2024-01-01",
              |          "to": 1735689600000
              |        }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "date_range": {
              |      "field": "dateField",
              |      "keyed": true,
              |      "ranges": [
              |        {
              |          "key": "old",
              |          "to": "2024-01-01"
              |        },
              |        {
              |          "from": "2024-01-01",
              |          "key": "new"
              |        }
              |      ],
              |      "format": "yyyy-MM-dd",
              |      "missing": "2000-01-01",
              |      "time_zone": "+01:00"
              |    },
              |    "aggs": {
              |      "subAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("derivative") {
          val aggregation              = derivativeAggregation("aggregation", "sumAggregation")
          val aggregationWithAllParams =
            derivativeAggregation("aggregation", "sumAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.InsertZeros)
              .meta("unit", "ms")
              .unit(FixedInterval.days(1))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "derivative": {
              |      "buckets_path": "sumAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "derivative": {
              |      "buckets_path": "sumAggregation",
              |      "format": "0.00",
              |      "gap_policy": "insert_zeros",
              |      "unit": "1d"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("extendedStats") {
          val aggregation                    = extendedStatsAggregation("aggregation", "testField")
          val aggregationTs                  = extendedStatsAggregation("aggregation", TestSubDocument.intField)
          val aggregationWithMissing         = extendedStatsAggregation("aggregation", TestSubDocument.intField).missing(20.0)
          val aggregationWithSigma           = extendedStatsAggregation("aggregation", TestSubDocument.intField).sigma(3.0)
          val aggregationWithMissingAndSigma =
            extendedStatsAggregation("aggregation", TestSubDocument.intField).missing(20.0).sigma(3.0)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "extended_stats": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "extended_stats": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "extended_stats": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSigma =
            """
              |{
              |  "aggregation": {
              |    "extended_stats": {
              |      "field": "intField",
              |       "sigma": 3.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissingAndSigma =
            """
              |{
              |  "aggregation": {
              |    "extended_stats": {
              |      "field": "intField",
              |       "missing": 20.0,
              |       "sigma": 3.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithSigma.toJson)(equalTo(expectedWithSigma.toJson)) &&
          assert(aggregationWithMissingAndSigma.toJson)(equalTo(expectedWithMissingAndSigma.toJson))
        },
        test("filter") {
          val query                         = term(TestDocument.stringField, "test")
          val aggregation                   = filterAggregation("aggregation", query)
          val aggregationWithSubAggregation =
            filterAggregation("aggregation", query).withSubAgg(minAggregation("subAggregation", TestDocument.intField))
          val aggregationWithMultipleSubAggregations = filterAggregation("aggregation", query)
            .withSubAgg(maxAggregation("maxSubAggregation", TestDocument.intField))
            .withSubAgg(minAggregation("minSubAggregation", TestDocument.doubleField))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "filter": {
              |      "term": {
              |        "stringField": {
              |          "value": "test"
              |         }
              |       }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSubAggregation =
            """
              |{
              |  "aggregation": {
              |    "filter": {
              |      "term": {
              |        "stringField": {
              |          "value": "test"
              |         }
              |       }
              |    },
              |     "aggs": {
              |       "subAggregation": {
              |         "min": {
              |           "field": "intField"
              |         }
              |       }
              |     }
              |  }
              |}
              |""".stripMargin

          val expectedWithMultipleSubAggregations =
            """
              |{
              |  "aggregation": {
              |    "filter": {
              |      "term": {
              |        "stringField": {
              |          "value": "test"
              |         }
              |       }
              |    },
              |     "aggs": {
              |       "maxSubAggregation": {
              |         "max": {
              |           "field": "intField"
              |         }
              |       },
              |       "minSubAggregation": {
              |         "min": {
              |           "field": "doubleField"
              |         }
              |       }
              |     }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithSubAggregation.toJson)(equalTo(expectedWithSubAggregation.toJson)) &&
          assert(aggregationWithMultipleSubAggregations.toJson)(equalTo(expectedWithMultipleSubAggregations.toJson))
        },
        test("filters") {
          val aggregationNamed =
            filtersAggregation("aggregation", "a" -> term("stringField", "a"), "b" -> term("stringField", "b"))
          val aggregationAnonymous =
            filtersAggregation("aggregation", term("stringField", "a"), term("stringField", "b")).otherBucket
          val aggregationWithAllParams =
            filtersAggregation("aggregation", "a" -> term(TestDocument.stringField, "a"))
              .meta("unit", "ms")
              .otherBucketKey("other")
              .withSubAgg(maxAggregation("maxAggregation", TestDocument.intField))

          val expectedNamed =
            """
              |{
              |  "aggregation": {
              |    "filters": {
              |      "filters": {
              |        "a": {
              |          "term": {
              |            "stringField": {
              |              "value": "a"
              |            }
              |          }
              |        },
              |        "b": {
              |          "term": {
              |            "stringField": {
              |              "value": "b"
              |            }
              |          }
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAnonymous =
            """
              |{
              |  "aggregation": {
              |    "filters": {
              |      "filters": [
              |        {
              |          "term": {
              |            "stringField": {
              |              "value": "a"
              |            }
              |          }
              |        },
              |        {
              |          "term": {
              |            "stringField": {
              |              "value": "b"
              |            }
              |          }
              |        }
              |      ],
              |      "other_bucket": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "filters": {
              |      "filters": {
              |        "a": {
              |          "term": {
              |            "stringField": {
              |              "value": "a"
              |            }
              |          }
              |        }
              |      },
              |      "other_bucket_key": "other"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    },
              |    "aggs": {
              |      "maxAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregationNamed.toJson)(equalTo(expectedNamed.toJson)) &&
          assert(aggregationAnonymous.toJson)(equalTo(expectedAnonymous.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("histogram") {
          val aggregation              = histogramAggregation("aggregation", "testField", 10)
          val aggregationWithAllParams =
            histogramAggregation("aggregation", TestDocument.doubleField, 2.5)
              .extendedBounds(HistogramBounds().min(0).max(100))
              .hardBounds(HistogramBounds().max(50))
              .keyed
              .meta("unit", "ms")
              .minDocCount(1)
              .missing(0)
              .offset(0.5)
              .orderBy(AggregationOrder("_count", Desc), AggregationOrder("_key", Asc))
              .withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "histogram": {
              |      "field": "testField",
              |      "interval": 10.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "histogram": {
              |      "field": "doubleField",
              |      "interval": 2.5,
              |      "extended_bounds": {
              |        "min": 0.0,
              |        "max": 100.0
              |      },
              |      "hard_bounds": {
              |        "max": 50.0
              |      },
              |      "keyed": true,
              |      "min_doc_count": 1,
              |      "missing": 0,
              |      "offset": 0.5,
              |      "order": [
              |        {
              |          "_count": "desc"
              |        },
              |        {
              |          "_key": "asc"
              |        }
              |      ]
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    },
              |    "aggs": {
              |      "cumulativeSum": {
              |        "cumulative_sum": {
              |          "buckets_path": "_count"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("ipRange") {
          val aggregation =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().to("10.0.0.5"),
              ranges = IpRangeBound().from("10.0.0.5")
            )
          val aggregationWithKeyed =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().mask("10.0.0.0/25").key("low"),
              ranges = IpRangeBound().mask("10.0.0.128/25").key("high")
            ).keyed
          val aggregationWithSubAggregation =
            ipRangeAggregation(
              name = "aggregation",
              field = "ipField",
              range = IpRangeBound().mask("10.0.0.0/25")
            ).withSubAgg(maxAggregation("subAggregation", "intField"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "ip_range": {
              |      "field": "ipField",
              |      "ranges": [
              |        {
              |          "to": "10.0.0.5"
              |        },
              |        {
              |          "from": "10.0.0.5"
              |        }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithKeyed =
            """
              |{
              |  "aggregation": {
              |    "ip_range": {
              |      "field": "ipField",
              |      "ranges": [
              |        {
              |          "key": "low",
              |          "mask": "10.0.0.0/25"
              |        },
              |        {
              |          "key": "high",
              |          "mask": "10.0.0.128/25"
              |        }
              |      ],
              |      "keyed": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSubAggregation =
            """
              |{
              |  "aggregation": {
              |    "ip_range": {
              |      "field": "ipField",
              |      "ranges": [
              |        {
              |          "mask": "10.0.0.0/25"
              |        }
              |      ]
              |    },
              |    "aggs": {
              |      "subAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithKeyed.toJson)(equalTo(expectedWithKeyed.toJson)) &&
          assert(aggregationWithSubAggregation.toJson)(equalTo(expectedWithSubAggregation.toJson))
        },
        test("max") {
          val aggregation                = maxAggregation("aggregation", "testField")
          val aggregationTs              = maxAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing     = maxAggregation("aggregation", TestDocument.intField).missing(20.0)
          val aggregationWithDateMissing =
            maxAggregation("aggregation", TestDocument.dateField).format("yyyy-MM-dd").missing(LocalDate.of(2024, 1, 1))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "max": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "max": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "max": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithDateMissing =
            """
              |{
              |  "aggregation": {
              |    "max": {
              |      "field": "dateField",
              |      "format": "yyyy-MM-dd",
              |      "missing": "2024-01-01"
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithDateMissing.toJson)(equalTo(expectedAggregationWithDateMissing.toJson))
        },
        test("maxBucket") {
          val aggregation              = maxBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            maxBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.Skip)
              .meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "max_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "max_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation",
              |      "format": "0.00",
              |      "gap_policy": "skip"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("min") {
          val aggregation            = minAggregation("aggregation", "testField")
          val aggregationTs          = minAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing = minAggregation("aggregation", TestDocument.intField).missing(20.0)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "min": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "min": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "min": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson))
        },
        test("minBucket") {
          val aggregation              = minBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            minBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.Skip)
              .meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "min_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "min_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation",
              |      "format": "0.00",
              |      "gap_policy": "skip"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("missing") {
          val aggregation              = missingAggregation("aggregation", "testField")
          val aggregationTs            = missingAggregation("aggregation", TestDocument.stringField)
          val aggregationWithAllParams = missingAggregation("aggregation", "testField")
            .meta("unit", "docs")
            .withSubAgg(maxAggregation("maxAggregation", "intField"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "missing": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "missing": {
              |      "field": "stringField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "missing": {
              |      "field": "testField"
              |    },
              |    "meta": {
              |      "unit": "docs"
              |    },
              |    "aggs": {
              |      "maxAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedAggregationWithAllParams.toJson))
        },
        test("multiple") {
          val aggregation =
            multipleAggregations.aggregations(
              termsAggregation("first", TestDocument.stringField).orderByKeyDesc,
              maxAggregation("second", "testField").missing(20.0),
              cardinalityAggregation("third", TestDocument.intField)
            )
          val aggregationWithSubAggregation =
            termsAggregation("first", "testField")
              .withSubAgg(maxAggregation("second", TestSubDocument.intField.raw))
              .withAgg(termsAggregation("third", TestDocument.stringField))

          val expected =
            """
              |{
              |  "first": {
              |    "terms": {
              |      "field": "stringField",
              |      "order": {
              |        "_key": "desc"
              |      }
              |    }
              |  },
              |  "second": {
              |    "max": {
              |      "field": "testField",
              |      "missing": 20.0
              |    }
              |  },
              |  "third": {
              |    "cardinality": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSubAggregation =
            """
              |{
              |  "first": {
              |    "terms": {
              |      "field": "testField"
              |    },
              |    "aggs": {
              |      "second": {
              |        "max": {
              |          "field": "intField.raw"
              |        }
              |      }
              |    }
              |  },
              |  "third": {
              |    "terms": {
              |      "field": "stringField"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithSubAggregation.toJson)(equalTo(expectedWithSubAggregation.toJson)) &&
          assert(multipleAggregations.toJson)(equalTo("{}".toJson))
        },
        test("nested") {
          val items = nestedAggregation("items", TestDocument.subDocumentList)
            .meta("scope", "children")
            .withSubAgg(reverseNestedAggregation("parents"))
          assert(items.toJson)(
            equalTo(
              Obj(
                "items" -> Obj(
                  "nested" -> Obj("path" -> Str("subDocumentList")),
                  "meta"   -> Obj("scope" -> Str("children")),
                  "aggs"   -> Obj("parents" -> Obj("reverse_nested" -> Obj()))
                )
              )
            )
          )
        },
        test("percentileRanks") {
          val aggregation            = percentileRanksAggregation("aggregation", "testField", 5, 6)
          val aggregationTs          = percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6)
          val aggregationWithMissing =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6).missing(20.0)
          val aggregationWithHdr =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6)
              .tdigest(200)
              .hdr(3)
              .keyed(false)
              .script(Script("_value * 2"))
          val aggregationWithTDigest =
            percentileRanksAggregation("aggregation", TestSubDocument.intField, 5, 6).hdr(3).tdigest(200)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "percentile_ranks": {
              |      "field": "testField",
              |      "values": [5, 6]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "percentile_ranks": {
              |      "field": "intField",
              |      "values": [5, 6]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "percentile_ranks": {
              |      "field": "intField",
              |      "values": [5, 6],
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithHdr =
            """
              |{
              |  "aggregation": {
              |    "percentile_ranks": {
              |      "field": "intField",
              |      "keyed": false,
              |      "hdr": {
              |        "number_of_significant_value_digits": 3
              |      },
              |      "script": {
              |        "source": "_value * 2"
              |      },
              |      "values": [5, 6]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithTDigest =
            """
              |{
              |  "aggregation": {
              |    "percentile_ranks": {
              |      "field": "intField",
              |      "tdigest": {
              |        "compression": 200.0
              |      },
              |      "values": [5, 6]
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithHdr.toJson)(equalTo(expectedWithHdr.toJson)) &&
          assert(aggregationWithTDigest.toJson)(equalTo(expectedWithTDigest.toJson))
        },
        test("percentiles") {
          val aggregation             = percentilesAggregation("aggregation", "testField")
          val aggregationTs           = percentilesAggregation("aggregation", TestDocument.intField)
          val aggregationWithPercents =
            percentilesAggregation("aggregation", TestDocument.intField).percents(75, 90, 99)
          val aggregationWithMissing   = percentilesAggregation("aggregation", TestDocument.intField).missing(20.0)
          val aggregationWithAllParams =
            percentilesAggregation("aggregation", TestDocument.intField).percents(75, 90, 99).missing(20.0)
          val aggregationWithHdr =
            percentilesAggregation("aggregation", TestSubDocument.intField)
              .tdigest(200)
              .hdr(3)
              .keyed(false)
              .script(Script("_value * 2"))
          val aggregationWithTDigest =
            percentilesAggregation("aggregation", TestSubDocument.intField).hdr(3).tdigest(200)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithPercents =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField",
              |      "percents": [75.0, 90.0, 99.0]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField",
              |      "percents": [75.0, 90.0, 99.0],
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithHdr =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField",
              |      "keyed": false,
              |      "hdr": {
              |        "number_of_significant_value_digits": 3
              |      },
              |      "script": {
              |        "source": "_value * 2"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithTDigest =
            """
              |{
              |  "aggregation": {
              |    "percentiles": {
              |      "field": "intField",
              |      "tdigest": {
              |        "compression": 200.0
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithPercents.toJson)(equalTo(expectedWithPercents.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson)) &&
          assert(aggregationWithHdr.toJson)(equalTo(expectedWithHdr.toJson)) &&
          assert(aggregationWithTDigest.toJson)(equalTo(expectedWithTDigest.toJson))
        },
        test("range") {
          val aggregation =
            rangeAggregation(
              "aggregation",
              "testField",
              RangeBound().to(50),
              RangeBound().from(50).to(100),
              RangeBound().from(100)
            )
          val aggregationTs =
            rangeAggregation(name = "aggregation", field = TestDocument.intField, range = RangeBound().to(23.9))
          val aggregationWithKeyed =
            rangeAggregation(
              name = "aggregation",
              field = TestDocument.intField,
              range = RangeBound().to(50).key("low"),
              ranges = RangeBound().from(50).key("high")
            ).keyed
          val aggregationWithSubAggregation =
            rangeAggregation(name = "aggregation", field = TestDocument.intField, range = RangeBound().from(50))
              .withSubAgg(maxAggregation("subAggregation", TestDocument.intField))
          val aggregationWithMixedTypes =
            rangeAggregation(
              name = "aggregation",
              field = TestDocument.doubleField,
              range = RangeBound().from(0).to(99.5),
              ranges = RangeBound().from(99.5f).to(Long.MaxValue),
              RangeBound().from(1.toShort).to(BigDecimal("1.25")),
              RangeBound(key = Some("all"))
            )

          val expected =
            """
              |{
              |  "aggregation": {
              |    "range": {
              |      "field": "testField",
              |      "ranges": [
              |        {
              |          "to": 50
              |        },
              |        {
              |          "from": 50,
              |          "to": 100
              |        },
              |        {
              |          "from": 100
              |        }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "range": {
              |      "field": "intField",
              |      "ranges": [
              |        {
              |          "to": 23.9
              |        }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithKeyed =
            """
              |{
              |  "aggregation": {
              |    "range": {
              |      "field": "intField",
              |      "ranges": [
              |        {
              |          "key": "low",
              |          "to": 50
              |        },
              |        {
              |          "from": 50,
              |          "key": "high"
              |        }
              |      ],
              |      "keyed": true
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSubAggregation =
            """
              |{
              |  "aggregation": {
              |    "range": {
              |      "field": "intField",
              |      "ranges": [
              |        {
              |          "from": 50
              |        }
              |      ]
              |    },
              |    "aggs": {
              |      "subAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMixedTypes =
            """
              |{
              |  "aggregation": {
              |    "range": {
              |      "field": "doubleField",
              |      "ranges": [
              |        {
              |          "from": 0,
              |          "to": 99.5
              |        },
              |        {
              |          "from": 99.5,
              |          "to": 9223372036854775807
              |        },
              |        {
              |          "from": 1,
              |          "to": 1.25
              |        },
              |        {
              |          "key": "all"
              |        }
              |      ]
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithKeyed.toJson)(equalTo(expectedWithKeyed.toJson)) &&
          assert(aggregationWithSubAggregation.toJson)(equalTo(expectedWithSubAggregation.toJson)) &&
          assert(aggregationWithMixedTypes.toJson)(equalTo(expectedWithMixedTypes.toJson))
        },
        test("reverse nested") {
          val parents = reverseNestedAggregation("parents", TestDocument.subDocumentList)
            .meta("scope", "ancestor")
            .withSubAgg(minAggregation("lowest", "price"))
          assert(parents.toJson)(
            equalTo(
              Obj(
                "parents" -> Obj(
                  "reverse_nested" -> Obj("path" -> Str("subDocumentList")),
                  "meta"           -> Obj("scope" -> Str("ancestor")),
                  "aggs"           -> Obj("lowest" -> Obj("min" -> Obj("field" -> Str("price"))))
                )
              )
            )
          )
        },
        test("sampler") {
          val aggWithSubAgg = ElasticAggregation.samplerAggregation(
            "sample_with_sub_agg",
            ElasticAggregation.termsAggregation("keywords", "text")
          )
          val aggWithSubAggsAndMaxDocumentsPerShardParam = ElasticAggregation
            .samplerAggregation("sample_with_multiple_aggs", ElasticAggregation.avgAggregation("avg_length", "length"))
            .maxDocumentsPerShard(50)
            .withSubAgg(ElasticAggregation.termsAggregation("keywords", "text"))
          val aggregationWithMeta =
            samplerAggregation("aggregation", maxAggregation("maxAggregation", "intField")).meta("unit", "ms")

          val expectedWithSubAgg =
            """
              |{
              |  "sample_with_sub_agg": {
              |    "sampler": {
              |      "shard_size": 100
              |    },
              |    "aggs": {
              |      "keywords": {
              |        "terms": {
              |          "field": "text"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMultipleSubAggs =
            """
              |{
              |  "sample_with_multiple_aggs": {
              |    "sampler": {
              |      "shard_size": 50
              |    },
              |    "aggs": {
              |      "avg_length": {
              |        "avg": {
              |          "field": "length"
              |        }
              |      },
              |      "keywords": {
              |        "terms": {
              |          "field": "text"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithMeta =
            """
              |{
              |  "aggregation": {
              |    "sampler": {
              |      "shard_size": 100
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    },
              |    "aggs": {
              |      "maxAggregation": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggWithSubAgg.toJson)(equalTo(expectedWithSubAgg.toJson)) &&
          assert(aggWithSubAggsAndMaxDocumentsPerShardParam.toJson)(equalTo(expectedWithMultipleSubAggs.toJson)) &&
          assert(aggregationWithMeta.toJson)(equalTo(expectedAggregationWithMeta.toJson))
        },
        test("stats") {
          val aggregation            = statsAggregation("aggregation", "testField")
          val aggregationTs          = statsAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing = statsAggregation("aggregation", TestDocument.intField).missing(20.0)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "stats": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "stats": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "stats": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson))
        },
        test("statsBucket") {
          val aggregation              = statsBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            statsBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.Skip)
              .meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "stats_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "stats_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation",
              |      "format": "0.00",
              |      "gap_policy": "skip"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("subAggregation") {
          val aggregation =
            termsAggregation("first", TestDocument.stringField)
              .withSubAgg(maxAggregation("second", TestSubDocument.intField))

          val aggregationWithPercentilesAgg = termsAggregation("first", TestDocument.stringField)
            .withSubAgg(percentilesAggregation("second", TestSubDocument.intField).percents(75, 90, 99))

          val expected =
            """
              |{
              |  "first": {
              |    "terms": {
              |      "field": "stringField"
              |    },
              |    "aggs": {
              |      "second": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithPercentilesAgg =
            """
              |{
              |  "first": {
              |    "terms": {
              |      "field": "stringField"
              |    },
              |    "aggs": {
              |      "second": {
              |        "percentiles": {
              |          "field": "intField",
              |          "percents" : [75.0, 90.0, 99.0]
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithPercentilesAgg.toJson)(equalTo(expectedWithPercentilesAgg.toJson))
        },
        test("sum") {
          val aggregation            = sumAggregation("aggregation", "testField")
          val aggregationTs          = sumAggregation("aggregation", TestDocument.intField)
          val aggregationWithMissing = sumAggregation("aggregation", TestDocument.intField).missing(20.0)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "sum": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "sum": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithMissing =
            """
              |{
              |  "aggregation": {
              |    "sum": {
              |      "field": "intField",
              |      "missing": 20.0
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithMissing.toJson)(equalTo(expectedWithMissing.toJson))
        },
        test("sumBucket") {
          val aggregation              = sumBucketAggregation("aggregation", "termsAggregation>maxAggregation")
          val aggregationWithAllParams =
            sumBucketAggregation("aggregation", "termsAggregation>maxAggregation")
              .format("0.00")
              .gapPolicy(GapPolicy.Skip)
              .meta("unit", "ms")

          val expected =
            """
              |{
              |  "aggregation": {
              |    "sum_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "sum_bucket": {
              |      "buckets_path": "termsAggregation>maxAggregation",
              |      "format": "0.00",
              |      "gap_policy": "skip"
              |    },
              |    "meta": {
              |      "unit": "ms"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson))
        },
        test("terms") {
          val aggregation              = termsAggregation("aggregation", "testField")
          val aggregationTs            = termsAggregation("aggregation", TestDocument.stringField)
          val aggregationWithOrder     = termsAggregation("aggregation", TestDocument.stringField).orderByKeyDesc
          val aggregationWithSize      = termsAggregation("aggregation", TestDocument.stringField).size(10)
          val aggregationWithAllParams = termsAggregation("aggregation", TestDocument.stringField)
            .orderBy(AggregationOrder("test", SortOrder.Asc))
            .size(20)
          val aggregationWithMinDocCountAndMeta =
            termsAggregation("aggregation", TestDocument.intField).minDocCount(2).meta("unit", "docs")
          val aggregationWithOptionalParams =
            termsAggregation("aggregation", TestDocument.stringField)
              .collectMode(CollectMode.BreadthFirst)
              .exclude("a", "b")
              .executionHint(ExecutionHint.Map)
              .includeRegex("a.*")
              .missing("N/A")
              .script(Script("_value.toLowerCase()"))
              .shardMinDocCount(1)
              .shardSize(50)
              .showTermDocCountError
              .valueType(ValueType.String)
          val aggregationWithPartition =
            termsAggregation("aggregation", TestDocument.intField).include(1, 2).includePartition(0, 10)
          val aggregationWithNumbers =
            termsAggregation("aggregation", TestDocument.intField)
              .collectMode(CollectMode.DepthFirst)
              .excludeRegex("1.*")
              .exclude(3)
              .executionHint(ExecutionHint.GlobalOrdinals)
              .include(1, 2)

          val expected =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "stringField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithOrder =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "stringField",
              |      "order": {
              |        "_key": "desc"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithSize =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "stringField",
              |      "size": 10
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "stringField",
              |      "order": {
              |        "test": "asc"
              |      },
              |      "size": 20
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithMinDocCountAndMeta =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "intField",
              |      "min_doc_count": 2
              |    },
              |    "meta": {
              |      "unit": "docs"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithOptionalParams =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "stringField",
              |      "collect_mode": "breadth_first",
              |      "exclude": ["a", "b"],
              |      "execution_hint": "map",
              |      "include": "a.*",
              |      "missing": "N/A",
              |      "script": {
              |        "source": "_value.toLowerCase()"
              |      },
              |      "shard_min_doc_count": 1,
              |      "shard_size": 50,
              |      "show_term_doc_count_error": true,
              |      "value_type": "string"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithPartition =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "intField",
              |      "include": {
              |        "partition": 0,
              |        "num_partitions": 10
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithNumbers =
            """
              |{
              |  "aggregation": {
              |    "terms": {
              |      "field": "intField",
              |      "collect_mode": "depth_first",
              |      "exclude": [3],
              |      "execution_hint": "global_ordinals",
              |      "include": [1, 2]
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithOrder.toJson)(equalTo(expectedWithOrder.toJson)) &&
          assert(aggregationWithSize.toJson)(equalTo(expectedWithSize.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson)) &&
          assert(aggregationWithMinDocCountAndMeta.toJson)(equalTo(expectedAggregationWithMinDocCountAndMeta.toJson)) &&
          assert(aggregationWithOptionalParams.toJson)(equalTo(expectedWithOptionalParams.toJson)) &&
          assert(aggregationWithPartition.toJson)(equalTo(expectedWithPartition.toJson)) &&
          assert(aggregationWithNumbers.toJson)(equalTo(expectedWithNumbers.toJson))
        },
        test("valueCount") {
          val aggregation           = valueCountAggregation("aggregation", "testField")
          val aggregationTs         = valueCountAggregation("aggregation", TestDocument.stringField)
          val aggregationWithScript =
            valueCountAggregation("aggregation", TestDocument.stringField).script(Script("_value"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "value_count": {
              |      "field": "testField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "value_count": {
              |      "field": "stringField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedAggregationWithScript =
            """
              |{
              |  "aggregation": {
              |    "value_count": {
              |      "field": "stringField",
              |      "script": {
              |        "source": "_value"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin
          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithScript.toJson)(equalTo(expectedAggregationWithScript.toJson))
        },
        test("weightedAvg") {
          val aggregation                 = weightedAvgAggregation("aggregation", "valueField", "weightField")
          val aggregationTs               = weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.stringField)
          val aggregationWithValueMissing =
            weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.intField).valueMissing(2.0)
          val aggregationWithWeightMissing =
            weightedAvgAggregation("aggregation", TestDocument.stringField, TestDocument.intField).weightMissing(3.0)
          val aggregationWithValueAndWeightMissing = weightedAvgAggregation(
            "aggregation",
            TestDocument.stringField,
            TestDocument.intField
          ).valueMissing(4.0).weightMissing(5.0)
          val aggregationWithAllParams =
            weightedAvgAggregation("aggregation", TestDocument.doubleField, TestDocument.intField)
              .format("0.00")
              .valueMissing(4.0)
              .valueScript(Script("doc['doubleField'].value * 2"))
              .valueType(ValueType.Double)
              .weightMissing(5.0)
              .weightScript(Script("doc['intField'].value + 1"))
          val aggregationWithWeightScript =
            weightedAvgAggregation("aggregation", TestDocument.doubleField, TestDocument.intField)
              .weightScript(Script("2"))

          val expected =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |       "field": "valueField"
              |      },
              |      "weight": {
              |       "field": "weightField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedTs =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |       "field": "stringField"
              |      },
              |      "weight": {
              |       "field": "stringField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithValueMissing =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |       "field": "stringField",
              |       "missing": 2.0
              |      },
              |      "weight": {
              |       "field": "intField"
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithWeightMissing =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |       "field": "stringField"
              |      },
              |      "weight": {
              |       "field": "intField",
              |       "missing": 3.0
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithValueAndWeightMissing =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |       "field": "stringField",
              |       "missing": 4.0
              |      },
              |      "weight": {
              |       "field": "intField",
              |       "missing": 5.0
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithAllParams =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "format": "0.00",
              |      "value": {
              |        "script": {
              |          "source": "doc['doubleField'].value * 2"
              |        },
              |        "missing": 4.0
              |      },
              |      "value_type": "double",
              |      "weight": {
              |        "script": {
              |          "source": "doc['intField'].value + 1"
              |        },
              |        "missing": 5.0
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedWithWeightScript =
            """
              |{
              |  "aggregation": {
              |    "weighted_avg": {
              |      "value": {
              |        "field": "doubleField"
              |      },
              |      "weight": {
              |        "script": {
              |          "source": "2"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(aggregation.toJson)(equalTo(expected.toJson)) &&
          assert(aggregationTs.toJson)(equalTo(expectedTs.toJson)) &&
          assert(aggregationWithValueMissing.toJson)(equalTo(expectedWithValueMissing.toJson)) &&
          assert(aggregationWithWeightMissing.toJson)(equalTo(expectedWithWeightMissing.toJson)) &&
          assert(aggregationWithValueAndWeightMissing.toJson)(equalTo(expectedWithValueAndWeightMissing.toJson)) &&
          assert(aggregationWithAllParams.toJson)(equalTo(expectedWithAllParams.toJson)) &&
          assert(aggregationWithWeightScript.toJson)(equalTo(expectedWithWeightScript.toJson))
        },
        test("single bucket aggregations with multiple aggregations as sub-aggregations") {
          val aggregations = maxAggregation("max", "intField").withAgg(minAggregation("min", "intField"))
          val filter       = filterAggregation("filter", term("stringField", "test")).withSubAgg(aggregations)
          val missing      = missingAggregation("missing", "stringField").withSubAgg(aggregations)
          val sampler      = samplerAggregation("sampler", aggregations, avgAggregation("avg", "intField"))

          val expectedSubAggregations =
            """
              |{
              |  "max": {
              |    "max": {
              |      "field": "intField"
              |    }
              |  },
              |  "min": {
              |    "min": {
              |      "field": "intField"
              |    }
              |  }
              |}
              |""".stripMargin

          val expectedSampler =
            """
              |{
              |  "sampler": {
              |    "sampler": {
              |      "shard_size": 100
              |    },
              |    "aggs": {
              |      "max": {
              |        "max": {
              |          "field": "intField"
              |        }
              |      },
              |      "min": {
              |        "min": {
              |          "field": "intField"
              |        }
              |      },
              |      "avg": {
              |        "avg": {
              |          "field": "intField"
              |        }
              |      }
              |    }
              |  }
              |}
              |""".stripMargin

          assert(filter.subAggregations.map(_.name))(equalTo(Chunk("max", "min"))) &&
          assert(missing.subAggregations.map(_.name))(equalTo(Chunk("max", "min"))) &&
          assert(filter.toJson)(
            equalTo(
              Obj(
                "filter" -> Obj(
                  "filter" -> term("stringField", "test").toJson(None),
                  "aggs"   -> expectedSubAggregations.toJson
                )
              )
            )
          ) &&
          assert(sampler.toJson)(equalTo(expectedSampler.toJson))
        }
      ),
      suite("type checking")(
        test("parent pipeline aggregations are accepted as sub-aggregations of multi-bucket aggregations") {
          assertZIO(
            typeCheck(
              """termsAggregation("aggregation", "testField").withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """rangeAggregation("aggregation", "testField", RangeBound().to(1)).withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """ipRangeAggregation("aggregation", "testField", IpRangeBound().to("10.0.0.5")).withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """histogramAggregation("aggregation", "testField", 10).withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """dateHistogramAggregation("aggregation", "testField", CalendarInterval.Month).withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """filtersAggregation("aggregation", term("testField", "a")).withSubAgg(bucketScriptAggregation("bucketScript", Script("params.a"), Map("a" -> "_count")))"""
            )
          )(isRight)
        },
        test("sequential pipeline aggregations are accepted only as sub-aggregations of histogram aggregations") {
          assertZIO(
            typeCheck(
              """histogramAggregation("aggregation", "testField", 10).withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """dateHistogramAggregation("aggregation", "testField", CalendarInterval.Month).withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """termsAggregation("aggregation", "testField").withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """termsAggregation("aggregation", "testField").withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """rangeAggregation("aggregation", "testField", RangeBound().to(1)).withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """ipRangeAggregation("aggregation", "testField", IpRangeBound().to("10.0.0.5")).withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """filtersAggregation("aggregation", term("testField", "a")).withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """filtersAggregation("aggregation", "a" -> term("testField", "a")).withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isLeft)
        },
        test("parent pipeline aggregations are rejected as sub-aggregations of single bucket aggregations") {
          assertZIO(
            typeCheck(
              """filterAggregation("aggregation", term("testField", "a")).withSubAgg(maxAggregation("max", "testField"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """samplerAggregation("aggregation", bucketSelectorAggregation("bucketSelector", Script("params.agg > 10"), Map("agg" -> "agg")))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """samplerAggregation("aggregation", maxAggregation("max", "testField")).withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """filterAggregation("aggregation", term("testField", "a")).withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """missingAggregation("aggregation", "testField").withSubAgg(bucketSortAggregation("bucketSort"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """filterAggregation("aggregation", term("testField", "a")).withSubAgg(cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """missingAggregation("aggregation", "testField").withSubAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """samplerAggregation("aggregation", bucketScriptAggregation("bucketScript", Script("params.a"), Map("a" -> "_count")))"""
            )
          )(isLeft)
        },
        test("parent pipeline aggregations are rejected at the top level") {
          assertZIO(
            typeCheck(
              """maxAggregation("aggregation", "testField").withAgg(minAggregation("aggregation2", "testField"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck("""ElasticRequest.aggregate(IndexName("index"), maxAggregation("aggregation", "testField"))""")
          )(isRight) &&
          assertZIO(
            typeCheck("""maxAggregation("aggregation", "testField").withAgg(bucketSortAggregation("bucketSort"))""")
          )(isLeft) &&
          assertZIO(
            typeCheck("""bucketSortAggregation("bucketSort").withAgg(maxAggregation("aggregation", "testField"))""")
          )(isLeft) &&
          assertZIO(typeCheck("""multipleAggregations.aggregations(bucketSortAggregation("bucketSort"))"""))(isLeft) &&
          assertZIO(
            typeCheck(
              """ElasticRequest.aggregate(IndexName("index"), bucketSortAggregation("bucketSort"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """ElasticRequest.aggregate(IndexName("index"), cumulativeSumAggregation("cumulativeSum", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """maxAggregation("aggregation", "testField").withAgg(derivativeAggregation("derivative", "_count"))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """multipleAggregations.aggregations(bucketScriptAggregation("bucketScript", Script("params.a"), Map("a" -> "_count")))"""
            )
          )(isLeft)
        },
        test("sibling pipeline aggregations are accepted at the top level and as sub-aggregations") {
          assertZIO(
            typeCheck(
              """dateHistogramAggregation("histogram", "testField", CalendarInterval.Month).withAgg(avgBucketAggregation("avgBucket", "histogram>_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """ElasticRequest.aggregate(IndexName("index"), statsBucketAggregation("statsBucket", "histogram>_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """multipleAggregations.aggregations(maxBucketAggregation("maxBucket", "histogram>_count"), minBucketAggregation("minBucket", "histogram>_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """filterAggregation("aggregation", term("testField", "a")).withSubAgg(sumBucketAggregation("sumBucket", "histogram>_count"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """termsAggregation("aggregation", "testField").withSubAgg(sumBucketAggregation("sumBucket", "histogram>_count"))"""
            )
          )(isRight)
        },
        test("type-safe constructors accept supported field types") {
          assertZIO(typeCheck("""avgAggregation("aggregation", TestDocument.dateField)"""))(isRight) &&
          assertZIO(typeCheck("""termsAggregation("aggregation", TestDocument.intField)"""))(isRight) &&
          assertZIO(typeCheck("""rangeAggregation("aggregation", "testField", RangeBound().to(1))"""))(isRight) &&
          assertZIO(typeCheck("""histogramAggregation("aggregation", TestDocument.intField, 10)"""))(isRight) &&
          assertZIO(
            typeCheck("""dateHistogramAggregation("aggregation", TestDocument.dateField, CalendarInterval.Day)""")
          )(isRight) &&
          assertZIO(
            typeCheck("""dateRangeAggregation("aggregation", TestDocument.dateField, DateRangeBound().to("now"))""")
          )(isRight)
        },
        test("type-safe constructors reject unsupported field types") {
          assertZIO(typeCheck("""avgAggregation("aggregation", TestDocument.stringField)"""))(isLeft) &&
          assertZIO(typeCheck("""termsAggregation("aggregation", TestDocument.geoPointField)"""))(isLeft) &&
          assertZIO(
            typeCheck("""rangeAggregation("aggregation", "testField", RangeBound().to("a"))""")
          )(isLeft) &&
          assertZIO(typeCheck("""histogramAggregation("aggregation", TestDocument.dateField, 10)"""))(isLeft) &&
          assertZIO(
            typeCheck("""dateHistogramAggregation("aggregation", TestDocument.stringField, CalendarInterval.Day)""")
          )(isLeft) &&
          assertZIO(
            typeCheck("""dateRangeAggregation("aggregation", TestDocument.stringField, DateRangeBound().to("now"))""")
          )(isLeft)
        },
        test("composite sources accept only supported field types") {
          assertZIO(typeCheck("""CompositeSource.terms("a", TestDocument.intField)"""))(isRight) &&
          assertZIO(typeCheck("""CompositeSource.terms("a", TestDocument.geoPointField)"""))(isLeft) &&
          assertZIO(typeCheck("""CompositeSource.histogram("a", TestDocument.dateField, 10)"""))(isLeft) &&
          assertZIO(
            typeCheck("""CompositeSource.dateHistogram("a", TestDocument.stringField, CalendarInterval.Day)""")
          )(isLeft) &&
          assertZIO(typeCheck("""CompositeSource.geotileGrid("a", TestDocument.stringField)"""))(isLeft)
        },
        test("composite aggregation is accepted only where Elasticsearch allows it") {
          assertZIO(
            typeCheck(
              """nestedAggregation("n", "path").withSubAgg(compositeAggregation("c", CompositeSource.terms("a", "a")))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """compositeAggregation("c", CompositeSource.terms("a", "a")).withAgg(maxAggregation("max", "a"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """compositeAggregation("c", CompositeSource.terms("a", "a")).withSubAgg(bucketSortAggregation("sort"))"""
            )
          )(isRight) &&
          assertZIO(
            typeCheck(
              """termsAggregation("t", "a").withSubAgg(compositeAggregation("c", CompositeSource.terms("a", "a")))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """histogramAggregation("h", "a", 1).withSubAgg(compositeAggregation("c", CompositeSource.terms("a", "a")))"""
            )
          )(isLeft) &&
          assertZIO(
            typeCheck(
              """compositeAggregation("c", CompositeSource.terms("a", "a")).withSubAgg(cumulativeSumAggregation("sum", "_count"))"""
            )
          )(isLeft)
        },
        test("date histogram intervals and bounds are typed") {
          assertZIO(typeCheck("""dateHistogramAggregation("aggregation", "testField", "1d")"""))(isLeft) &&
          assertZIO(typeCheck("""derivativeAggregation("derivative", "_count").unit("1d")"""))(isLeft) &&
          assertZIO(typeCheck("""DateHistogramBounds().min(java.time.Instant.EPOCH).max(1L)"""))(isRight) &&
          assertZIO(typeCheck("""DateHistogramBounds().min("2024-01-01").max("now-1M")"""))(isRight) &&
          assertZIO(typeCheck("""DateHistogramBounds().min(true)"""))(isLeft) &&
          assertZIO(typeCheck("""DateRangeBound().from(java.time.Instant.EPOCH).to(1L)"""))(isRight) &&
          assertZIO(typeCheck("""DateRangeBound().from("2024-01-01").to("now-1M")"""))(isRight) &&
          assertZIO(typeCheck("""DateRangeBound().from(true)"""))(isLeft) &&
          assertZIO(typeCheck("""DateRangeBound().from(1)"""))(isLeft) &&
          assertZIO(typeCheck("""DateRangeBound().to(1704067200000f)"""))(isLeft) &&
          assert(DateHistogramBounds().min("now-1M/M").max(LocalDate.of(2024, 1, 31)).toJson)(
            equalTo(Obj("min" -> Str("now-1M/M"), "max" -> Str("2024-01-31")))
          )
        },
        test("missing accepts values supported by the aggregation") {
          assertZIO(typeCheck("""cardinalityAggregation("aggregation", "testField").missing(true)"""))(isRight) &&
          assertZIO(typeCheck("""avgAggregation("aggregation", "testField").missing(1)"""))(isRight) &&
          assertZIO(
            typeCheck("""maxAggregation("aggregation", "testField").missing(java.time.Instant.EPOCH)""")
          )(isRight) &&
          assertZIO(
            typeCheck("""statsAggregation("aggregation", "testField").missing(java.time.LocalDateTime.MIN)""")
          )(isRight) &&
          assertZIO(typeCheck("""percentilesAggregation("aggregation", "testField").missing(1.5)"""))(isRight) &&
          assertZIO(typeCheck("""histogramAggregation("aggregation", "testField", 10).missing(0)"""))(isRight) &&
          assertZIO(
            typeCheck(
              """dateHistogramAggregation("aggregation", "testField", CalendarInterval.Day).missing(LocalDate.MIN)"""
            )
          )(isRight)
        },
        test("missing rejects values not supported by the aggregation") {
          assertZIO(typeCheck("""avgAggregation("aggregation", "testField").missing(true)"""))(isLeft) &&
          assertZIO(typeCheck("""sumAggregation("aggregation", "testField").missing("a")"""))(isLeft) &&
          assertZIO(
            typeCheck("""percentilesAggregation("aggregation", "testField").missing(java.util.UUID.randomUUID())""")
          )(isLeft) &&
          assertZIO(typeCheck("""percentilesAggregation("aggregation", "testField").missing(true)"""))(isLeft) &&
          assertZIO(
            typeCheck("""percentileRanksAggregation("aggregation", "testField", 1.0).missing(LocalDate.MIN)""")
          )(isLeft) &&
          assertZIO(typeCheck("""extendedStatsAggregation("aggregation", "testField").missing("a")"""))(isLeft) &&
          assertZIO(typeCheck("""histogramAggregation("aggregation", "testField", 10).missing(LocalDate.MIN)"""))(
            isLeft
          ) &&
          assertZIO(
            typeCheck("""dateHistogramAggregation("aggregation", "testField", CalendarInterval.Day).missing("a")""")
          )(isLeft)
        }
      )
    )
}
