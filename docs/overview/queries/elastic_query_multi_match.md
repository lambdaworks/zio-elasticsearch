---
id: elastic_query_multi_match
title: "Multi Match Query"
description: "How to run a full-text search across several fields with the Elasticsearch Multi Match query in ZIO Elasticsearch."
---

The `MultiMatch` query builds on the `match` query to allow multi-field queries.

In order to use the `MultiMatch` query import the following:
```scala
import zio.elasticsearch.query.MultiMatchQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `MultiMatch` query without specifying fields using the `multiMatch` method this way:
```scala
val query: MultiMatchQuery[Any] = multiMatch(value = "test")
```

If you want to change the `fields` that will be searched, you can use the `fields` method:
```scala
val query: MultiMatchQuery[Any] = multiMatch(value = "test").fields("stringField1", "stringField2")
```

If you want to change the `fields` that will be searched, you can use the `fields` method with the [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) parameters this way:
```scala
val query: MultiMatchQuery[Document] = multiMatch(value = "test").fields(Document.stringField1, Document.stringField2)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: MultiMatchQuery[Document] = multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).boost(2.2)
```

If you want to change the `minimum_should_match`, you can use the `minimumShouldMatch` method:
```scala
val queryWithMinimumShouldMatch: MultiMatchQuery[Document] = multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)` or `MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to change the `type`, you can use the `matchingType` method:
```scala
import zio.elasticsearch.query.MultiMatchType._

val queryWithType: MultiMatchQuery[Document] = multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).matchingType(MostFields)
```

When a `MultiMatch` query is used inside a [`Nested`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_nested) query, the nested path is prepended to every entry in `fields`, while the query text is sent unchanged:
```scala
val query: NestedQuery[Document] =
  nested(path = Document.subDocumentList, query = multiMatch(value = "test").fields(SubDocument.stringField))
// "fields": ["subDocumentList.stringField"]
```

If no `fields` are set, there is nothing to prefix, so Elasticsearch falls back to the `index.query.default_field` setting (which defaults to all eligible fields), just as it does outside a `Nested` query.

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).analyzer("standard")
```

If you want to change the `auto_generate_synonyms_phrase_query`, you can use the `autoGenerateSynonymsPhraseQuery` method:
```scala
val queryWithAutoGenerateSynonymsPhraseQuery: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).autoGenerateSynonymsPhraseQuery(false)
```

If you want to change the `fuzziness`, you can use the `fuzziness` method. Elasticsearch does not allow it for the `CrossFields`, `Phrase` and `PhrasePrefix` types, and does not use it for the last term of the `BoolPrefix` type, which is matched as a prefix:
```scala
import zio.elasticsearch.query.Fuzziness

val queryWithFuzziness: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).fuzziness(Fuzziness.Auto)
```

If you want to change the `fuzzy_rewrite`, you can use the `fuzzyRewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithFuzzyRewrite: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).fuzzyRewrite(RewriteMethod.TopTerms(10))
```

If you want to change the `fuzzy_transpositions`, you can use the `fuzzyTranspositions` method:
```scala
val queryWithFuzzyTranspositions: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).fuzzyTranspositions(false)
```

If you want to change the `lenient`, you can use the `lenient` method:
```scala
val queryWithLenient: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).lenient(true)
```

If you want to change the `max_expansions`, you can use the `maxExpansions` method. It does not limit the last term of the `BoolPrefix` type, which is matched as a prefix:
```scala
val queryWithMaxExpansions: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).maxExpansions(20)
```

If you want to change the `operator`, you can use the `operator` method:
```scala
import zio.elasticsearch.query.Operator

val queryWithOperator: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).operator(Operator.And)
```

If you want to change the `prefix_length`, you can use the `prefixLength` method:
```scala
val queryWithPrefixLength: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).prefixLength(1)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).name("name")
```

If you want to change the `slop`, you can use the `slop` method. It is used only for the `Phrase` and `PhrasePrefix` types, and Elasticsearch does not allow it for the `BoolPrefix` type:
```scala
val queryWithSlop: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).slop(1)
```

If you want to change the `tie_breaker`, you can use the `tieBreaker` method. By default, it is `1` for the `BoolPrefix` and `MostFields` types, so the scores of all fields are fully added, and `0` for the other types, so only the best matching field counts:
```scala
val queryWithTieBreaker: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).tieBreaker(0.3)
```

If you want to change the `zero_terms_query`, you can use the `zeroTermsQuery` method:
```scala
import zio.elasticsearch.query.ZeroTermsQuery

val queryWithZeroTermsQuery: MultiMatchQuery[Document] =
  multiMatch(value = "test").fields(Document.stringField1, Document.stringField2).zeroTermsQuery(ZeroTermsQuery.All)
```

You can find more information about `MultiMatch` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-multi-match-query.html#query-dsl-multi-match-query).

