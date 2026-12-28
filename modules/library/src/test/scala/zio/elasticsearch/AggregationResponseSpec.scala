package zio.elasticsearch

import zio.Chunk
import zio.elasticsearch.executor.response.SearchWithAggregationsResponse
import zio.elasticsearch.result._
import zio.json.ast.Json
import zio.json.ast.Json.{Bool, Num, Obj, Str}
import zio.test.Assertion.{containsString, equalTo, isLeft, isRight}
import zio.test.{Gen, Spec, TestEnvironment, ZIOSpecDefault, assert, check}

object AggregationResponseSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("AggregationResponse")(
      suite("decoding null metric values")(
        test("avg, max, min and weighted avg") {
          val aggregations =
            """{
              |  "avg#avgAggregation": { "value": null },
              |  "max#maxAggregation": { "value": null },
              |  "min#minAggregation": { "value": null },
              |  "weighted_avg#weightedAvgAggregation": { "value": null }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "avgAggregation"         -> AvgAggregationResult(value = None),
                  "maxAggregation"         -> MaxAggregationResult(value = None),
                  "minAggregation"         -> MinAggregationResult(value = None),
                  "weightedAvgAggregation" -> WeightedAvgAggregationResult(value = None)
                )
              )
            )
          )
        },
        test("weighted avg with a formatted value") {
          val aggregations =
            """{ "weighted_avg#weightedAvgAggregation": { "value": 8.75, "value_as_string": "8.750" } }"""

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "weightedAvgAggregation" -> WeightedAvgAggregationResult(
                    value = Some(8.75),
                    valueAsString = Some("8.750")
                  )
                )
              )
            )
          )
        },
        test("stats") {
          val aggregations =
            """{
              |  "stats#statsAggregation": { "count": 0, "min": null, "max": null, "avg": null, "sum": 0.0 }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "statsAggregation" -> StatsAggregationResult(count = 0, min = None, max = None, avg = None, sum = 0.0)
                )
              )
            )
          )
        },
        test("extended stats") {
          val aggregations = s"""{ "extended_stats#extendedStatsAggregation": ${extendedStats(count = 0)} }"""

          assert(results(aggregations))(
            isRight(equalTo(Map("extendedStatsAggregation" -> emptyExtendedStatsResult)))
          )
        },
        test("percentiles and percentile ranks") {
          val aggregations =
            """{
              |  "tdigest_percentiles#percentilesAggregation": { "values": { "50.0": null, "99.0": null } },
              |  "tdigest_percentile_ranks#percentileRanksAggregation": { "values": { "500.0": null } }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "percentilesAggregation" -> PercentilesAggregationResult(values =
                    Map("50.0" -> None, "99.0" -> None)
                  ),
                  "percentileRanksAggregation" -> PercentileRanksAggregationResult(values = Map("500.0" -> None))
                )
              )
            )
          )
        },
        test("sub aggregations inside a bucket") {
          val aggregations =
            s"""{
               |  "sterms#termsAggregation": {
               |    "doc_count_error_upper_bound": 0,
               |    "sum_other_doc_count": 0,
               |    "buckets": [
               |      {
               |        "key": "name",
               |        "doc_count": 1,
               |        "avg#avgAggregation": { "value": null },
               |        "extended_stats#extendedStatsAggregation": ${extendedStats(count = 0)}
               |      }
               |    ]
               |  }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 1,
                        key = "name",
                        keyAsString = None,
                        subAggregations = Map(
                          "avgAggregation"           -> AvgAggregationResult(value = None),
                          "extendedStatsAggregation" -> emptyExtendedStatsResult
                        )
                      )
                    )
                  )
                )
              )
            )
          )
        }
      ),
      suite("decoding counts above Int.MaxValue")(
        test("cardinality and value count") {
          val aggregations =
            s"""{
               |  "cardinality#cardinalityAggregation": { "value": $largeCount },
               |  "value_count#valueCountAggregation": { "value": $largeCount }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "cardinalityAggregation" -> CardinalityAggregationResult(value = largeCount),
                  "valueCountAggregation"  -> ValueCountAggregationResult(value = largeCount)
                )
              )
            )
          )
        },
        test("stats and extended stats") {
          val aggregations =
            s"""{
               |  "stats#statsAggregation": { "count": $largeCount, "min": null, "max": null, "avg": null, "sum": 0.0 },
               |  "extended_stats#extendedStatsAggregation": ${extendedStats(count = largeCount)}
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "statsAggregation" -> StatsAggregationResult(
                    count = largeCount,
                    min = None,
                    max = None,
                    avg = None,
                    sum = 0.0
                  ),
                  "extendedStatsAggregation" -> emptyExtendedStatsResult.copy(count = largeCount)
                )
              )
            )
          )
        },
        test("filter, missing and sampler") {
          val aggregations =
            s"""{
               |  "filter#filterAggregation": { "doc_count": $largeCount },
               |  "missing#missingAggregation": { "doc_count": $largeCount },
               |  "sampler#samplerAggregation": { "doc_count": $largeCount }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "filterAggregation"  -> FilterAggregationResult(docCount = largeCount, subAggregations = Map.empty),
                  "missingAggregation" -> MissingAggregationResult(docCount = largeCount, subAggregations = Map.empty),
                  "samplerAggregation" -> SamplerAggregationResult(docCount = largeCount, subAggregations = Map.empty)
                )
              )
            )
          )
        },
        test("terms") {
          val aggregations =
            s"""{
               |  "sterms#termsAggregation": {
               |    "doc_count_error_upper_bound": $largeCount,
               |    "sum_other_doc_count": $largeCount,
               |    "buckets": [{ "key": "name", "doc_count": $largeCount }]
               |  }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = largeCount,
                    sumOtherDocCount = largeCount,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = largeCount,
                        key = "name",
                        keyAsString = None,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("terms with document count error of each bucket") {
          val aggregations =
            """{
              |  "sterms#termsAggregation": {
              |    "doc_count_error_upper_bound": 5,
              |    "sum_other_doc_count": 0,
              |    "buckets": [{ "key": "name", "doc_count": 10, "doc_count_error_upper_bound": 3 }]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = 5,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        key = "name",
                        keyAsString = None,
                        docCount = 10,
                        subAggregations = Map.empty,
                        docCountErrorUpperBound = Some(3)
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("ip range") {
          val aggregations =
            s"""{
               |  "ip_range#ipRangeAggregation": {
               |    "buckets": [{ "key": "*-10.0.0.5", "to": "10.0.0.5", "doc_count": $largeCount }]
               |  }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "ipRangeAggregation" -> IpRangeAggregationResult(
                    buckets = Chunk(
                      IpRangeAggregationBucketResult(
                        key = "*-10.0.0.5",
                        from = None,
                        to = Some("10.0.0.5"),
                        docCount = largeCount,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("range") {
          val aggregations =
            s"""{
               |  "range#rangeAggregation": {
               |    "buckets": [
               |      { "key": "*-50.0", "to": 50.0, "doc_count": $largeCount },
               |      { "key": "50.0-*", "from": 50.0, "doc_count": 0 }
               |    ]
               |  }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "rangeAggregation" -> RangeAggregationResult(
                    buckets = Chunk(
                      RangeAggregationBucketResult(
                        key = "*-50.0",
                        from = None,
                        to = Some(50.0),
                        docCount = largeCount,
                        subAggregations = Map.empty
                      ),
                      RangeAggregationBucketResult(
                        key = "50.0-*",
                        from = Some(50.0),
                        to = None,
                        docCount = 0,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("sub aggregations") {
          val aggregations =
            s"""{
               |  "filter#filterAggregation": {
               |    "doc_count": 1,
               |    "sterms#termsAggregation": {
               |      "doc_count_error_upper_bound": 0,
               |      "sum_other_doc_count": 0,
               |      "buckets": [{ "key": "name", "doc_count": $largeCount }]
               |    }
               |  }
               |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "filterAggregation" -> FilterAggregationResult(
                    docCount = 1,
                    subAggregations = Map(
                      "termsAggregation" -> TermsAggregationResult(
                        docErrorCount = 0,
                        sumOtherDocCount = 0,
                        buckets = Chunk(
                          TermsAggregationBucketResult(
                            docCount = largeCount,
                            key = "name",
                            keyAsString = None,
                            subAggregations = Map.empty
                          )
                        )
                      )
                    )
                  )
                )
              )
            )
          )
        }
      ),
      suite("decoding aggregation keys")(
        test("keep everything after the first '#' as the aggregation name") {
          val aggregations = """{ "max#max#aggregation": { "value": 1.0 } }"""

          assert(results(aggregations))(
            isRight(equalTo(Map("max#aggregation" -> MaxAggregationResult(value = Some(1.0)))))
          )
        },
        test("route by aggregation type regardless of the aggregation name") {
          val aggregations = """{ "value_count#avg#aggregation": { "value": 2 } }"""

          assert(results(aggregations))(
            isRight(equalTo(Map("avg#aggregation" -> ValueCountAggregationResult(value = 2))))
          )
        },
        test("ignore plain bucket fields and expose key as string") {
          val aggregations =
            """{
              |  "lterms#termsAggregation": {
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [
              |      {
              |        "key": 1,
              |        "key_as_string": "true",
              |        "doc_count": 2,
              |        "doc_count_error_upper_bound": 0
              |      }
              |    ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 2,
                        key = "1",
                        keyAsString = Some("true"),
                        subAggregations = Map.empty,
                        docCountErrorUpperBound = Some(0)
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("decode only typed keys inside a bucket as sub aggregations") {
          val aggregations =
            """{
              |  "lterms#termsAggregation": {
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [
              |      {
              |        "key": 1696118400000,
              |        "key_as_string": "2023-10-01T00:00:00.000Z",
              |        "doc_count": 1,
              |        "unknown_field": "value",
              |        "max#maxAggregation": { "value": 1.0 }
              |      }
              |    ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 1,
                        key = "1696118400000",
                        keyAsString = Some("2023-10-01T00:00:00.000Z"),
                        subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(1.0)))
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("decode numeric and string keys without altering their values") {
          val aggregations =
            """{
              |  "dterms#doubleTermsAggregation": {
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [{ "key": 1.5, "doc_count": 1 }]
              |  },
              |  "sterms#stringTermsAggregation": {
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [{ "key": "say \"hi\"", "doc_count": 1 }]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "doubleTermsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 1,
                        key = "1.5",
                        keyAsString = None,
                        subAggregations = Map.empty
                      )
                    )
                  ),
                  "stringTermsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 1,
                        key = "say \"hi\"",
                        keyAsString = None,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("use the bucket name as key for keyed range buckets") {
          val aggregations =
            """{
              |  "range#rangeAggregation": {
              |    "buckets": {
              |      "low": { "to": 50.0, "doc_count": 1, "max#maxAggregation": { "value": 7.0 } },
              |      "high": { "from": 50.0, "from_as_string": "50.0", "doc_count": 0 }
              |    }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "rangeAggregation" -> RangeAggregationResult(
                    buckets = Chunk(
                      RangeAggregationBucketResult(
                        key = "low",
                        from = None,
                        to = Some(50.0),
                        docCount = 1,
                        subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(7.0)))
                      ),
                      RangeAggregationBucketResult(
                        key = "high",
                        from = Some(50.0),
                        to = None,
                        docCount = 0,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        }
      ),
      suite("decoding typed key variants")(
        test("terms for string, long, double and unmapped fields") {
          val emptyTerms   = """{ "doc_count_error_upper_bound": 0, "sum_other_doc_count": 0, "buckets": [] }"""
          val aggregations =
            s"""{
               |  "sterms#stringTermsAggregation": $emptyTerms,
               |  "lterms#longTermsAggregation": $emptyTerms,
               |  "dterms#doubleTermsAggregation": $emptyTerms,
               |  "umterms#unmappedTermsAggregation": $emptyTerms
               |}""".stripMargin

          val emptyTermsResult = TermsAggregationResult(docErrorCount = 0, sumOtherDocCount = 0, buckets = Chunk.empty)

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "stringTermsAggregation"   -> emptyTermsResult,
                  "longTermsAggregation"     -> emptyTermsResult,
                  "doubleTermsAggregation"   -> emptyTermsResult,
                  "unmappedTermsAggregation" -> emptyTermsResult
                )
              )
            )
          )
        },
        test("terms for unsigned long fields") {
          val aggregations =
            """{
              |  "ulterms#unsignedLongTermsAggregation": {
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [ { "key": 18446744073709551615, "doc_count": 1 } ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "unsignedLongTermsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        key = "18446744073709551615",
                        keyAsString = None,
                        docCount = 1,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("percentiles for tdigest and hdr algorithms") {
          val aggregations =
            """{
              |  "tdigest_percentiles#tdigestPercentilesAggregation": { "values": { "50.0": 1.0 } },
              |  "hdr_percentiles#hdrPercentilesAggregation": { "values": { "50.0": 2.0 } }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "tdigestPercentilesAggregation" -> PercentilesAggregationResult(values = Map("50.0" -> Some(1.0))),
                  "hdrPercentilesAggregation"     -> PercentilesAggregationResult(values = Map("50.0" -> Some(2.0)))
                )
              )
            )
          )
        },
        test("percentile ranks for tdigest and hdr algorithms") {
          val aggregations =
            """{
              |  "tdigest_percentile_ranks#tdigestPercentileRanksAggregation": { "values": { "500.0": 10.0 } },
              |  "hdr_percentile_ranks#hdrPercentileRanksAggregation": { "values": { "500.0": 20.0 } }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "tdigestPercentileRanksAggregation" -> PercentileRanksAggregationResult(values =
                    Map("500.0" -> Some(10.0))
                  ),
                  "hdrPercentileRanksAggregation" -> PercentileRanksAggregationResult(values =
                    Map("500.0" -> Some(20.0))
                  )
                )
              )
            )
          )
        },
        test("typed key variants of sub aggregations inside a bucket") {
          val aggregations =
            """{
              |  "filter#filterAggregation": {
              |    "doc_count": 1,
              |    "umterms#termsAggregation": { "doc_count_error_upper_bound": 0, "sum_other_doc_count": 0, "buckets": [] },
              |    "hdr_percentiles#percentilesAggregation": { "values": { "50.0": 1.0 } },
              |    "hdr_percentile_ranks#percentileRanksAggregation": { "values": { "500.0": 10.0 } }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "filterAggregation" -> FilterAggregationResult(
                    docCount = 1,
                    subAggregations = Map(
                      "termsAggregation" -> TermsAggregationResult(
                        docErrorCount = 0,
                        sumOtherDocCount = 0,
                        buckets = Chunk.empty
                      ),
                      "percentilesAggregation"     -> PercentilesAggregationResult(values = Map("50.0" -> Some(1.0))),
                      "percentileRanksAggregation" -> PercentileRanksAggregationResult(values =
                        Map("500.0" -> Some(10.0))
                      )
                    )
                  )
                )
              )
            )
          )
        }
      ),
      suite("decoding keyed and non keyed values")(
        test("percentiles and percentile ranks with keyed set to false") {
          val aggregations =
            """{
              |  "tdigest_percentiles#percentilesAggregation": {
              |    "values": [
              |      { "key": 50.0, "value": 1.0 },
              |      { "key": 99.9, "value": null }
              |    ]
              |  },
              |  "hdr_percentile_ranks#percentileRanksAggregation": {
              |    "values": [{ "key": 500.0, "value": 10.0, "value_as_string": "10.0" }]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "percentilesAggregation" -> PercentilesAggregationResult(values =
                    Map("50.0" -> Some(1.0), "99.9" -> None)
                  ),
                  "percentileRanksAggregation" -> PercentileRanksAggregationResult(values = Map("500.0" -> Some(10.0)))
                )
              )
            )
          )
        },
        test("skip formatted percentile values") {
          val aggregations =
            """{
              |  "tdigest_percentiles#percentilesAggregation": {
              |    "values": { "50.0": 1.0, "50.0_as_string": "1.0", "99.0": null }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "percentilesAggregation" -> PercentilesAggregationResult(values =
                    Map("50.0" -> Some(1.0), "99.0" -> None)
                  )
                )
              )
            )
          )
        },
        test("use the bucket name as key for keyed ip range buckets") {
          val aggregations =
            """{
              |  "ip_range#ipRangeAggregation": {
              |    "buckets": {
              |      "internal": { "from": "10.0.0.0", "to": "10.0.0.255", "doc_count": 2 },
              |      "*-10.0.0.0": { "to": "10.0.0.0", "doc_count": 0 }
              |    }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "ipRangeAggregation" -> IpRangeAggregationResult(
                    buckets = Chunk(
                      IpRangeAggregationBucketResult(
                        key = "internal",
                        from = Some("10.0.0.0"),
                        to = Some("10.0.0.255"),
                        docCount = 2,
                        subAggregations = Map.empty
                      ),
                      IpRangeAggregationBucketResult(
                        key = "*-10.0.0.0",
                        from = None,
                        to = Some("10.0.0.0"),
                        docCount = 0,
                        subAggregations = Map.empty
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("date range with formatted bounds and sub aggregations, keyed or not") {
          val buckets =
            """
              |  { "key": "*-2024-01-01", "to": 1.7040672E12, "to_as_string": "2024-01-01", "doc_count": 2 },
              |  {
              |    "key": "2024-01-01-*",
              |    "from": 1.7040672E12,
              |    "from_as_string": "2024-01-01",
              |    "doc_count": 1,
              |    "max#maxAggregation": { "value": 5.0 }
              |  }
              |""".stripMargin
          val keyedBuckets =
            """
              |  "old": { "to": 1.7040672E12, "to_as_string": "2024-01-01", "doc_count": 2 },
              |  "new": {
              |    "from": 1.7040672E12,
              |    "from_as_string": "2024-01-01",
              |    "doc_count": 1,
              |    "max#maxAggregation": { "value": 5.0 }
              |  }
              |""".stripMargin

          def expected(firstKey: String, secondKey: String) =
            Map(
              "dateRangeAggregation" -> DateRangeAggregationResult(
                buckets = Chunk(
                  DateRangeAggregationBucketResult(
                    key = firstKey,
                    from = None,
                    fromAsString = None,
                    to = Some(1704067200000L),
                    toAsString = Some("2024-01-01"),
                    docCount = 2,
                    subAggregations = Map.empty
                  ),
                  DateRangeAggregationBucketResult(
                    key = secondKey,
                    from = Some(1704067200000L),
                    fromAsString = Some("2024-01-01"),
                    to = None,
                    toAsString = None,
                    docCount = 1,
                    subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(5.0)))
                  )
                )
              )
            )

          assert(results(s"""{ "date_range#dateRangeAggregation": { "buckets": [$buckets] } }"""))(
            isRight(equalTo(expected("*-2024-01-01", "2024-01-01-*")))
          ) &&
          assert(results(s"""{ "date_range#dateRangeAggregation": { "buckets": {$keyedBuckets} } }"""))(
            isRight(equalTo(expected("old", "new")))
          )
        }
      ),
      suite("decoding sub aggregations and meta")(
        test("nested aggregation with reverse nested sub aggregation and meta") {
          val json =
            """{"nested#items":{"doc_count":3,"meta":{"scope":"children"},"reverse_nested#parents":{"doc_count":1}}}"""
          val parents = ReverseNestedAggregationResult(1L, Map.empty)
          val items   = NestedAggregationResult(3L, Map("parents" -> parents), Map("scope" -> Str("children")))
          assert(results(json))(isRight(equalTo(Map("items" -> items))))
        },
        test("sub aggregations of a missing aggregation") {
          val aggregations =
            """{
              |  "missing#missingAggregation": {
              |    "doc_count": 2,
              |    "max#maxAggregation": { "value": 3.0 }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "missingAggregation" -> MissingAggregationResult(
                    docCount = 2,
                    subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(3.0)))
                  )
                )
              )
            )
          )
        },
        test("meta of aggregations and sub aggregations") {
          val aggregations =
            """{
              |  "sterms#termsAggregation": {
              |    "meta": { "color": "blue", "weight": 2 },
              |    "doc_count_error_upper_bound": 0,
              |    "sum_other_doc_count": 0,
              |    "buckets": [
              |      {
              |        "key": "name",
              |        "doc_count": 1,
              |        "avg#avgAggregation": { "meta": { "nested": { "flag": true } }, "value": 1.0 }
              |      }
              |    ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "termsAggregation" -> TermsAggregationResult(
                    docErrorCount = 0,
                    sumOtherDocCount = 0,
                    buckets = Chunk(
                      TermsAggregationBucketResult(
                        docCount = 1,
                        key = "name",
                        keyAsString = None,
                        subAggregations = Map(
                          "avgAggregation" -> AvgAggregationResult(
                            value = Some(1.0),
                            meta = Map("nested" -> Obj("flag" -> Bool(true)))
                          )
                        )
                      )
                    ),
                    meta = Map("color" -> Str("blue"), "weight" -> Num(2))
                  )
                )
              )
            )
          )
        }
      ),
      suite("decoding histogram, pipeline and filters aggregations")(
        test("histogram with numeric keys, keyed or not") {
          val buckets =
            """[
              |  { "key": 0.0, "doc_count": 1, "max#maxAggregation": { "value": 10.0 } },
              |  { "key": 20.0, "doc_count": 0, "max#maxAggregation": { "value": null } }
              |]""".stripMargin
          val keyedBuckets =
            """{
              |  "0.0": { "key": 0.0, "doc_count": 1, "max#maxAggregation": { "value": 10.0 } },
              |  "20.0": { "key": 20.0, "doc_count": 0, "max#maxAggregation": { "value": null } }
              |}""".stripMargin
          val aggregations =
            s"""{
               |  "histogram#histogramAggregation": { "buckets": $buckets },
               |  "histogram#keyedHistogramAggregation": { "buckets": $keyedBuckets }
               |}""".stripMargin

          val expected = HistogramAggregationResult(
            buckets = Chunk(
              HistogramAggregationBucketResult(
                key = 0.0,
                keyAsString = None,
                docCount = 1,
                subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(10.0)))
              ),
              HistogramAggregationBucketResult(
                key = 20.0,
                keyAsString = None,
                docCount = 0,
                subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = None))
              )
            )
          )

          assert(results(aggregations))(
            isRight(equalTo(Map("histogramAggregation" -> expected, "keyedHistogramAggregation" -> expected)))
          )
        },
        test("date histogram with epoch millis keys and parent pipeline sub aggregations") {
          val aggregations =
            """{
              |  "date_histogram#dateHistogramAggregation": {
              |    "buckets": [
              |      {
              |        "key_as_string": "2024-01-01T00:00:00.000Z",
              |        "key": 1704067200000,
              |        "doc_count": 2,
              |        "sum#sumAggregation": { "value": 35.0 },
              |        "simple_value#cumulativeSumAggregation": { "value": 35.0, "value_as_string": "35.0" }
              |      },
              |      {
              |        "key_as_string": "2024-02-01T00:00:00.000Z",
              |        "key": 1706745600000,
              |        "doc_count": 1,
              |        "sum#sumAggregation": { "value": 40.0 },
              |        "simple_value#cumulativeSumAggregation": { "value": 75.0, "value_as_string": "75.0" },
              |        "derivative#derivativeAggregation": { "value": 5.0, "normalized_value": 0.16129032258064516 }
              |      }
              |    ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "dateHistogramAggregation" -> DateHistogramAggregationResult(
                    buckets = Chunk(
                      DateHistogramAggregationBucketResult(
                        key = 1704067200000L,
                        keyAsString = Some("2024-01-01T00:00:00.000Z"),
                        docCount = 2,
                        subAggregations = Map(
                          "sumAggregation"           -> SumAggregationResult(value = 35.0),
                          "cumulativeSumAggregation" -> SimpleValueAggregationResult(
                            value = Some(35.0),
                            valueAsString = Some("35.0")
                          )
                        )
                      ),
                      DateHistogramAggregationBucketResult(
                        key = 1706745600000L,
                        keyAsString = Some("2024-02-01T00:00:00.000Z"),
                        docCount = 1,
                        subAggregations = Map(
                          "sumAggregation"           -> SumAggregationResult(value = 40.0),
                          "cumulativeSumAggregation" -> SimpleValueAggregationResult(
                            value = Some(75.0),
                            valueAsString = Some("75.0")
                          ),
                          "derivativeAggregation" -> DerivativeAggregationResult(
                            value = Some(5.0),
                            valueAsString = None,
                            normalizedValue = Some(0.16129032258064516)
                          )
                        )
                      )
                    )
                  )
                )
              )
            )
          )
        },
        test("derivative without a value") {
          val aggregations =
            """{
              |  "derivative#derivativeAggregation": { "value": null, "normalized_value": null }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "derivativeAggregation" -> DerivativeAggregationResult(
                    value = None,
                    valueAsString = None,
                    normalizedValue = None
                  )
                )
              )
            )
          )
        },
        test("sibling pipeline aggregations") {
          val aggregations =
            """{
              |  "simple_value#avgBucketAggregation": { "value": null },
              |  "simple_value#sumBucketAggregation": { "value": 75.0, "value_as_string": "75.00" },
              |  "bucket_metric_value#minBucketAggregation": { "value": 35.0, "keys": ["2024-01-01T00:00:00.000Z"] },
              |  "bucket_metric_value#maxBucketAggregation": { "value": 40.0, "keys": ["a", "b"] },
              |  "stats_bucket#statsBucketAggregation": {
              |    "count": 2,
              |    "min": 35.0,
              |    "max": 40.0,
              |    "avg": 37.5,
              |    "sum": 75.0,
              |    "min_as_string": "35.00",
              |    "max_as_string": "40.00",
              |    "avg_as_string": "37.50",
              |    "sum_as_string": "75.00"
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "avgBucketAggregation" -> SimpleValueAggregationResult(value = None, valueAsString = None),
                  "sumBucketAggregation" -> SimpleValueAggregationResult(
                    value = Some(75.0),
                    valueAsString = Some("75.00")
                  ),
                  "minBucketAggregation" -> BucketMetricValueAggregationResult(
                    value = Some(35.0),
                    valueAsString = None,
                    keys = Chunk("2024-01-01T00:00:00.000Z")
                  ),
                  "maxBucketAggregation" -> BucketMetricValueAggregationResult(
                    value = Some(40.0),
                    valueAsString = None,
                    keys = Chunk("a", "b")
                  ),
                  "statsBucketAggregation" -> StatsAggregationResult(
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
          )
        },
        test("named and anonymous filters") {
          val aggregations =
            """{
              |  "filters#namedFiltersAggregation": {
              |    "buckets": {
              |      "errors": { "doc_count": 2, "max#maxAggregation": { "value": 3.0 } },
              |      "warnings": { "doc_count": 1, "max#maxAggregation": { "value": 1.0 } },
              |      "_other_": { "doc_count": 0, "max#maxAggregation": { "value": null } }
              |    }
              |  },
              |  "filters#anonymousFiltersAggregation": {
              |    "buckets": [{ "doc_count": 2 }, { "doc_count": 1 }]
              |  }
              |}""".stripMargin

          val named = FiltersAggregationResult(
            buckets = Chunk(
              FiltersAggregationBucketResult(
                key = Some("errors"),
                docCount = 2,
                subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(3.0)))
              ),
              FiltersAggregationBucketResult(
                key = Some("warnings"),
                docCount = 1,
                subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(1.0)))
              ),
              FiltersAggregationBucketResult(
                key = Some("_other_"),
                docCount = 0,
                subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = None))
              )
            )
          )
          val anonymous = FiltersAggregationResult(
            buckets = Chunk(
              FiltersAggregationBucketResult(key = None, docCount = 2, subAggregations = Map.empty),
              FiltersAggregationBucketResult(key = None, docCount = 1, subAggregations = Map.empty)
            )
          )

          assert(results(aggregations))(
            isRight(equalTo(Map("namedFiltersAggregation" -> named, "anonymousFiltersAggregation" -> anonymous)))
          ) &&
          assert(named.bucketsByKey.map { case (key, bucket) => key -> bucket.docCount })(
            equalTo(Map("errors" -> 2L, "warnings" -> 1L, "_other_" -> 0L))
          ) &&
          assert(anonymous.bucketsByKey)(equalTo(Map.empty[String, FiltersAggregationBucketResult]))
        }
      ),
      suite("decoding composite aggregations")(
        test("buckets keyed by source name, with after key, sub aggregations and meta") {
          val aggregations =
            """{
              |  "composite#compositeAggregation": {
              |    "meta": { "color": "blue" },
              |    "after_key": { "name": null, "price": 20.0 },
              |    "buckets": [
              |      { "key": { "name": "a", "price": 10.0 }, "doc_count": 2, "max#maxAggregation": { "value": 5.0 } },
              |      { "key": { "name": null, "price": 20.0 }, "doc_count": 1, "max#maxAggregation": { "value": null } }
              |    ]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isRight(
              equalTo(
                Map(
                  "compositeAggregation" -> CompositeAggregationResult(
                    afterKey = Some(Map("name" -> Json.Null, "price" -> Num(20.0))),
                    buckets = Chunk(
                      CompositeAggregationBucketResult(
                        key = Map("name" -> Str("a"), "price" -> Num(10.0)),
                        docCount = 2,
                        subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = Some(5.0)))
                      ),
                      CompositeAggregationBucketResult(
                        key = Map("name" -> Json.Null, "price" -> Num(20.0)),
                        docCount = 1,
                        subAggregations = Map("maxAggregation" -> MaxAggregationResult(value = None))
                      )
                    ),
                    meta = Map("color" -> Str("blue"))
                  )
                )
              )
            )
          )
        },
        test("no after key when there are no buckets") {
          assert(results("""{ "composite#compositeAggregation": { "buckets": [] } }"""))(
            isRight(
              equalTo(Map("compositeAggregation" -> CompositeAggregationResult(afterKey = None, buckets = Chunk.empty)))
            )
          )
        }
      ),
      suite("decoding failures")(
        test("return an error for a bucket that cannot be decoded") {
          val aggregations =
            """{
              |  "range#rangeAggregation": {
              |    "buckets": [{ "key": "*-50.0", "doc_count": 1 }, { "key": "50.0-*" }]
              |  }
              |}""".stripMargin

          assert(results(aggregations))(isLeft(equalTo("range#rangeAggregation(.buckets[1](.doc_count(missing)))")))
        },
        test("return an error for an invalid aggregation") {
          val aggregations = """{ "avg#avgAggregation": { "value": "invalid" } }"""

          assert(results(aggregations))(isLeft(containsString("avg#avgAggregation")))
        },
        test("return an error for an invalid sub aggregation") {
          val aggregations =
            """{
              |  "filter#filterAggregation": {
              |    "doc_count": 1,
              |    "max#maxAggregation": { "value": "invalid" }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isLeft(equalTo("filter#filterAggregation(max#maxAggregation(.value(expected a Double)))"))
          )
        },
        test("return an error with the path of each invalid sub aggregation") {
          val aggregations =
            """{
              |  "filter#filterAggregation": {
              |    "doc_count": 1,
              |    "max#first": { "value": "invalid" },
              |    "max#second": { "value": "invalid" }
              |  }
              |}""".stripMargin

          assert(results(aggregations))(
            isLeft(
              equalTo(
                "filter#filterAggregation(max#first(.value(expected a Double)), max#second(.value(expected a Double)))"
              )
            )
          )
        },
        test("return an error for an unsupported aggregation") {
          val aggregations = """{ "geo_bounds#geoBoundsAggregation": { "bounds": {} } }"""

          assert(results(aggregations))(
            isLeft(equalTo("Unsupported aggregation: geo_bounds#geoBoundsAggregation"))
          )
        },
        test("return an error for unsupported aggregations whose type ends with terms or percentiles") {
          val emptyTerms = """{ "doc_count_error_upper_bound": 0, "sum_other_doc_count": 0, "buckets": [] }"""

          check(
            Gen.fromIterable(
              List(
                "significant_terms",
                "sigsterms",
                "siglterms",
                "rare_terms",
                "srareterms",
                "lrareterms",
                "multi_terms",
                "percentiles",
                "percentile_ranks",
                "percentiles_bucket"
              )
            )
          ) { tpe =>
            val aggregations = s"""{ "$tpe#aggregation": $emptyTerms }"""

            assert(results(aggregations))(isLeft(equalTo(s"Unsupported aggregation: $tpe#aggregation")))
          }
        }
      )
    )

  private val largeCount: Long = Int.MaxValue.toLong + 1

  private def extendedStats(count: Long): String =
    s"""{
       |  "count": $count,
       |  "min": null,
       |  "max": null,
       |  "avg": null,
       |  "sum": 0.0,
       |  "sum_of_squares": null,
       |  "variance": null,
       |  "variance_population": null,
       |  "variance_sampling": null,
       |  "std_deviation": null,
       |  "std_deviation_population": null,
       |  "std_deviation_sampling": null,
       |  "std_deviation_bounds": {
       |    "upper": null,
       |    "lower": null,
       |    "upper_population": null,
       |    "lower_population": null,
       |    "upper_sampling": null,
       |    "lower_sampling": null
       |  }
       |}""".stripMargin

  private val emptyExtendedStatsResult: ExtendedStatsAggregationResult =
    ExtendedStatsAggregationResult(
      count = 0,
      min = None,
      max = None,
      avg = None,
      sum = 0.0,
      sumOfSquares = None,
      variance = None,
      variancePopulation = None,
      varianceSampling = None,
      stdDeviation = None,
      stdDeviationPopulation = None,
      stdDeviationSampling = None,
      stdDeviationBoundsResult = StdDeviationBoundsResult(
        upper = None,
        lower = None,
        upperPopulation = None,
        lowerPopulation = None,
        upperSampling = None,
        lowerSampling = None
      )
    )

  private def results(aggregations: String): Either[String, Map[String, AggregationResult]] =
    SearchWithAggregationsResponse.decoder
      .decodeJson(
        s"""{
           |  "took": 1,
           |  "timed_out": false,
           |  "_shards": { "total": 1, "successful": 1, "skipped": 0, "failed": 0 },
           |  "hits": { "total": { "value": 0, "relation": "eq" }, "max_score": null, "hits": [] },
           |  "aggregations": $aggregations
           |}""".stripMargin
      )
      .flatMap(_.aggs)
}
