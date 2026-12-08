---
id: elastic_aggregation_date_range
title: "Date Range Aggregation"
description: "How to bucket documents by date ranges and date math expressions with the Elasticsearch Date Range aggregation in ZIO Elasticsearch."
---

The `Date Range` aggregation is a multi-bucket aggregation that creates a bucket for each range of dates. It works like the [`Range`](https://lambdaworks.github.io/zio-elasticsearch/overview/aggregations/elastic_aggregation_range) aggregation, but the `from` and `to` values of a range can be dates or date math expressions (e.g. `now-10d/d`). Each range includes the `from` value and excludes the `to` value.

In order to use the `Date Range` aggregation import the following:
```scala
import zio.elasticsearch.aggregation.{DateRangeAggregation, DateRangeBound}
import zio.elasticsearch.ElasticAggregation.dateRangeAggregation
```

You can create a `DateRangeAggregation` using the `dateRangeAggregation` method this way:
```scala
val aggregation: DateRangeAggregation =
  dateRangeAggregation(
    name = "dateRangeAggregation",
    field = "dateField",
    range = DateRangeBound().to("now-10M/M"),
    ranges = DateRangeBound().from("now-10M/M")
  )
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `DateRangeAggregation` using the `dateRangeAggregation` method this way:
```scala
// Document.dateField must be a date or a number value
val aggregation: DateRangeAggregation =
  dateRangeAggregation(
    name = "dateRangeAggregation",
    field = Document.dateField,
    range = DateRangeBound().to("now-10M/M"),
    ranges = DateRangeBound().from("now-10M/M")
  )
```

The bounds of a range can be dates (`LocalDate`, `LocalDateTime`, `Instant`, `OffsetDateTime` or `ZonedDateTime`), `Long` numbers of milliseconds since the epoch, or date strings and date math expressions:
```scala
import java.time.LocalDate

val aggregationWithDates: DateRangeAggregation =
  dateRangeAggregation(
    name = "dateRangeAggregation",
    field = Document.dateField,
    range = DateRangeBound().from(LocalDate.of(2024, 1, 1)).to(LocalDate.of(2025, 1, 1)),
    ranges = DateRangeBound().from("2025-01-01").to("now/d")
  )
```

If you want to change how dates are formatted in the response (`from_as_string`, `to_as_string` and the generated bucket keys), and parsed in the date strings of the ranges, you can use the `format` method:
```scala
val aggregationWithFormat: DateRangeAggregation =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("2025-01-01"))
    .format("yyyy-MM-dd")
```

If you want to convert dates and date math expressions of the ranges from another time zone, you can use the `timeZone` method. It also changes how `fromAsString`, `toAsString` and the generated bucket keys are formatted, while `from` and `to` stay in UTC milliseconds since the epoch:
```scala
import java.time.ZoneId

val aggregationWithTimeZone: DateRangeAggregation =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("now/d"))
    .timeZone(ZoneId.of("Europe/Belgrade"))
```

If you want to set a value for documents that are missing the field, you can use the `missing` method. Like the bounds of the ranges, a date is sent as a string, so it has to match the `format` of the aggregation, if one is set:
```scala
val aggregationWithMissing: DateRangeAggregation =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("now/d"))
    .missing(LocalDate.of(1970, 1, 1))
```

If you want to associate each bucket with a unique string key, you can use the `keyed` method together with the `key` of each range:
```scala
val aggregationWithKeyed: DateRangeAggregation =
  dateRangeAggregation(
    name = "dateRangeAggregation",
    field = Document.dateField,
    range = DateRangeBound().to("now-1y/y").key("old"),
    ranges = DateRangeBound().from("now-1y/y").key("recent")
  ).keyed
```

If you want to add aggregation (on the same level), you can use `withAgg` method:
```scala
val multipleAggregations: MultipleAggregations =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("now/d"))
    .withAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

If you want to add another sub-aggregation, you can use `withSubAgg` method:
```scala
val aggregationWithSubAgg: DateRangeAggregation =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("now/d"))
    .withSubAgg(maxAggregation(name = "maxAggregation", field = Document.intField))
```

If you want to add custom metadata, which Elasticsearch returns together with the aggregation result, you can use `meta` method:
```scala
val aggregationWithMeta: DateRangeAggregation =
  dateRangeAggregation(name = "dateRangeAggregation", field = Document.dateField, range = DateRangeBound().to("now/d"))
    .meta("color", "blue")
```

Each bucket of the result contains its `key`, `docCount`, the `from` and `to` bounds as `Long` milliseconds since the epoch, and the formatted `fromAsString` and `toAsString` bounds:
```scala
val buckets = Elasticsearch
  .execute(ElasticRequest.aggregate(selectors = IndexName("index"), aggregation = aggregation))
  .asDateRangeAggregation("dateRangeAggregation")
  .map(_.toList.flatMap(_.buckets).map(bucket => (bucket.key, bucket.fromAsString, bucket.toAsString, bucket.docCount)))
```

You can find more information about `Date Range` aggregation [here](https://www.elastic.co/docs/reference/aggregations/search-aggregations-bucket-daterange-aggregation).
