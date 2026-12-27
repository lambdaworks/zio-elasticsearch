---
id: elastic_query_query_string
title: "Query String Query"
description: "How to search with Lucene query string syntax using the Elasticsearch Query String query in ZIO Elasticsearch."
---

The `QueryString` query returns documents based on a provided query string, using a parser with a strict syntax.

To use the `QueryString` query, import the following:
```scala
import zio.elasticsearch.query.QueryStringQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `QueryString` query without specifying `fields` using the `queryString` method:
```scala
val query: QueryStringQuery[Any] = queryString(query = "name")
```

If you want to specify which fields should be searched, you can use the `fields` method:
```scala
val query: QueryStringQuery[Any] =
queryString(query = "name").fields("stringField1", "stringField2")
```

To define `fields` in a type-safe manner, use the overloaded `fields` method with `field` definitions from your document:
```scala
val query: QueryStringQuery[Document] =
queryString(query = "name").fields(Document.stringField1, Document.stringField2)
```

Alternatively, you can pass a `Chunk` of `fields`:
```scala
val query: QueryStringQuery[Document] =
queryString(query = "name").fields(Chunk(Document.stringField1, Document.stringField2))
```

You can also specify type-safe `fields` when constructing the query itself:
```scala
val query: QueryStringQuery[Document] =
queryString(query = "name", Document.stringField1, Document.stringField2)
```

If you want to define the `boost` parameter, use the `boost` method:
```scala
val query: QueryStringQuery[Any] =
queryString(query = "name").boost(2.0)
```

If you want to define the `minimum_should_match` parameter, use the `minimumShouldMatch` method:
```scala
val query: QueryStringQuery[Any] =
queryString(query = "name").minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)` or `MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to define the `default_field` parameter, use the `defaultField` method:
```scala
val query: QueryStringQuery[Any] =
queryString(query = "name").defaultField("stringField")
```

Elasticsearch does not allow `default_field` and `fields` to be used together, so they are mutually exclusive: calling `defaultField` clears any previously set `fields`, and calling `fields` clears any previously set `default_field`.

You can combine `fields` (or `default_field`) with the other parameters:
```scala
val query: QueryStringQuery[Document] =
queryString(query = "name", Document.stringField1, Document.stringField2)
  .boost(2.0)
  .minimumShouldMatch(2)
```

When a `QueryString` query is used inside a [`Nested`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_nested) query, the nested path is prepended to every entry in `fields` and to `default_field`, so you should pass field names relative to the nested object:
```scala
val query: NestedQuery[Document] =
  nested(path = Document.subDocumentList, query = queryString(query = "apple").fields(SubDocument.name))
// "fields": ["subDocumentList.name"]
```

:::caution
Earlier versions ignored the nested path for `QueryString`, so the only way to use it inside `nested` was to pass the full path yourself (e.g. `fields("subDocumentList.name")`). Such field names now get the path twice (`subDocumentList.subDocumentList.name`) and the query silently matches nothing, so drop the path prefix when upgrading.
:::

Field names written in the query text itself (e.g. `name:apple AND color:red`) are sent as they are. Inside a `Nested` query, use the full path for them (e.g. `subDocumentList.name:apple`).

If you want to change the `allow_leading_wildcard`, you can use the `allowLeadingWildcard` method:
```scala
val queryWithAllowLeadingWildcard: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).allowLeadingWildcard(false)
```

If you want to change the `analyze_wildcard`, you can use the `analyzeWildcard` method:
```scala
val queryWithAnalyzeWildcard: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).analyzeWildcard(true)
```

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).analyzer("standard")
```

If you want to change the `auto_generate_synonyms_phrase_query`, you can use the `autoGenerateSynonymsPhraseQuery` method:
```scala
val queryWithAutoGenerateSynonymsPhraseQuery: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).autoGenerateSynonymsPhraseQuery(false)
```

If you want to change the `default_operator`, you can use the `defaultOperator` method:
```scala
import zio.elasticsearch.query.Operator

val queryWithDefaultOperator: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).defaultOperator(Operator.And)
```

If you want to change the `enable_position_increments`, you can use the `enablePositionIncrements` method:
```scala
val queryWithEnablePositionIncrements: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).enablePositionIncrements(false)
```

If you want to change the `fuzziness`, you can use the `fuzziness` method, which is used for terms marked as fuzzy without an edit distance (e.g. `test~`):
```scala
import zio.elasticsearch.query.Fuzziness

val queryWithFuzziness: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).fuzziness(Fuzziness.Auto)
```

If you want to change the `fuzzy_max_expansions`, you can use the `fuzzyMaxExpansions` method:
```scala
val queryWithFuzzyMaxExpansions: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).fuzzyMaxExpansions(20)
```

If you want to change the `fuzzy_prefix_length`, you can use the `fuzzyPrefixLength` method:
```scala
val queryWithFuzzyPrefixLength: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).fuzzyPrefixLength(1)
```

If you want to change the `fuzzy_rewrite`, you can use the `fuzzyRewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithFuzzyRewrite: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).fuzzyRewrite(RewriteMethod.TopTerms(10))
```

If you want to change the `fuzzy_transpositions`, you can use the `fuzzyTranspositions` method:
```scala
val queryWithFuzzyTranspositions: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).fuzzyTranspositions(false)
```

If you want to change the `lenient`, you can use the `lenient` method:
```scala
val queryWithLenient: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).lenient(true)
```

If you want to change the `type`, you can use the `matchingType` method:
```scala
import zio.elasticsearch.query.MultiMatchType

val queryWithMatchingType: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).matchingType(MultiMatchType.MostFields)
```

If you want to change the `max_determinized_states`, you can use the `maxDeterminizedStates` method:
```scala
val queryWithMaxDeterminizedStates: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).maxDeterminizedStates(5000)
```

If you want to change the `phrase_slop`, you can use the `phraseSlop` method:
```scala
val queryWithPhraseSlop: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).phraseSlop(1)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).name("name")
```

If you want to change the `quote_analyzer`, you can use the `quoteAnalyzer` method:
```scala
val queryWithQuoteAnalyzer: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).quoteAnalyzer("simple")
```

If you want to change the `quote_field_suffix`, you can use the `quoteFieldSuffix` method:
```scala
val queryWithQuoteFieldSuffix: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).quoteFieldSuffix(".exact")
```

If you want to change the `rewrite`, you can use the `rewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithRewrite: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).rewrite(RewriteMethod.ConstantScore)
```

If you want to change the `tie_breaker`, you can use the `tieBreaker` method:
```scala
val queryWithTieBreaker: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).tieBreaker(0.3)
```

If you want to change the `time_zone`, you can use the `timeZone` method:
```scala
import java.time.ZoneId

val queryWithTimeZone: QueryStringQuery[Document] =
  queryString(query = "test").fields(Document.stringField).timeZone(ZoneId.of("+01:00"))
```
