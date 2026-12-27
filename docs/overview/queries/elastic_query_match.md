---
id: elastic_query_match
title: "Match Query"
description: "How to run a full-text search on text, numbers, dates or booleans with the Elasticsearch Match query in ZIO Elasticsearch."
---

The `Match` query is a type of query that searches for a provided text, number, date or boolean value.
This is the standard query for performing a full-text search, including options for fuzzy matching.

In order to use the `Match` query import the following:

```scala
import zio.elasticsearch.query.MatchQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `Match` query using the `matches` method in the following manner:
```scala
val query: MatchQuery[Any] = matches(field = "message", value = "this is a test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Match` query using the `matches` method in the following manner:
```scala
val query: MatchQuery[Document] = matches(field = Document.message, value = "this is a test")
```

If you want to change the `operator`, you can use the `operator` method. By default, documents that contain any of the terms are returned:
```scala
import zio.elasticsearch.query.Operator

val queryWithOperator: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").operator(Operator.And)
```

If you want to change the `minimum_should_match`, you can use the `minimumShouldMatch` method:
```scala
val queryWithMinimumShouldMatch: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to match terms that are similar to the searched ones, you can use the `fuzziness` method, which accepts a value of type `Fuzziness` (`Fuzziness.Auto`, `Fuzziness.AutoLength`, or `Fuzziness.EditDistance`). It can be used only on text and keyword fields:
```scala
import zio.elasticsearch.query.Fuzziness

val queryWithFuzziness: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").fuzziness(Fuzziness.Auto)
```

Fuzzy matching can be adjusted with the `prefixLength`, `maxExpansions` and `fuzzyTranspositions` methods, which are used only when `fuzziness` is set:
```scala
import zio.elasticsearch.query.Fuzziness

val queryWithFuzzyOptions: MatchQuery[Document] =
  matches(field = Document.message, value = "this is a test")
    .fuzziness(Fuzziness.Auto)
    .prefixLength(1)
    .maxExpansions(10)
    .fuzzyTranspositions(false)
```

If you want to change how the terms found by fuzzy matching are scored, you can use the `fuzzyRewrite` method, which is also used only when `fuzziness` is set. The `maxExpansions` value has no effect when `fuzzyRewrite` is set, so use the size of the rewrite method to limit the number of terms:
```scala
import zio.elasticsearch.query.{Fuzziness, RewriteMethod}

val queryWithFuzzyRewrite: MatchQuery[Document] =
  matches(field = Document.message, value = "this is a test")
    .fuzziness(Fuzziness.Auto)
    .fuzzyRewrite(RewriteMethod.TopTerms(10))
```

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").analyzer("standard")
```

If you want to change what is returned when the analyzer removes all terms of the query text (e.g. a text made only of stop words), you can use the `zeroTermsQuery` method:
```scala
import zio.elasticsearch.query.ZeroTermsQuery

val queryWithZeroTermsQuery: MatchQuery[Document] = matches(field = Document.message, value = "the").analyzer("stop").zeroTermsQuery(ZeroTermsQuery.All)
```

If you want to change the `auto_generate_synonyms_phrase_query`, you can use the `autoGenerateSynonymsPhraseQuery` method:
```scala
val queryWithAutoGenerateSynonymsPhraseQuery: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").autoGenerateSynonymsPhraseQuery(false)
```

If you want to ignore errors caused by a value that does not match the type of the field, you can use the `lenient` method. Such a query matches no documents:
```scala
val queryWithLenient: MatchQuery[Any] = matches(field = "count", value = "text").lenient(true)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MatchQuery[Document] = matches(field = Document.message, value = "this is a test").name("name")
```

You can find more information about `Match` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-match-query.html#query-dsl-match-query).
