---
id: elastic_query_match_boolean_prefix
title: "Match Boolean Prefix Query"
description: "How to match analyzed terms with the last term treated as a prefix using the Elasticsearch Match Boolean Prefix query in ZIO Elasticsearch."
---

The `MatchBooleanPrefix` query analyzes its input and constructs a `bool` query from the terms. Each term except the last is used in a `term` query. 
The last term is used in a `prefix` query.

In order to use the `MatchBooleanPrefix` query import the following:
```scala
import zio.elasticsearch.query.MatchBooleanPrefixQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `MatchBooleanPrefix` query using the `matchBooleanPrefix` method this way:
```scala
val query: MatchBooleanPrefixQuery[Any] = matchBooleanPrefix(field = "stringField", value = "test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `MatchBooleanPrefix` query using the `matchBooleanPrefix` method this way:
```scala
val query: MatchBooleanPrefixQuery[Document] = matchBooleanPrefix(field = Document.stringField, value = "test")
```

If you want to change the `minimum_should_match` parameter, you can use the `minimumShouldMatch` method:
```scala
val queryWithMinimumShouldMatch: MatchBooleanPrefixQuery[Document] = matchBooleanPrefix(field = Document.stringField, value = "test").minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)` or `MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").analyzer("standard")
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").boost(2.2)
```

If you want to change the `fuzziness`, you can use the `fuzziness` method. It is not used for the last term, which is matched as a prefix:
```scala
import zio.elasticsearch.query.Fuzziness

val queryWithFuzziness: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").fuzziness(Fuzziness.Auto)
```

If you want to change the `fuzzy_rewrite`, you can use the `fuzzyRewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithFuzzyRewrite: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").fuzzyRewrite(RewriteMethod.TopTerms(10))
```

If you want to change the `fuzzy_transpositions`, you can use the `fuzzyTranspositions` method:
```scala
val queryWithFuzzyTranspositions: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").fuzzyTranspositions(false)
```

If you want to change the `max_expansions`, you can use the `maxExpansions` method. It limits only fuzzy matching, and not the last term, which is matched as a prefix:
```scala
val queryWithMaxExpansions: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").maxExpansions(20)
```

If you want to change the `operator`, you can use the `operator` method:
```scala
import zio.elasticsearch.query.Operator

val queryWithOperator: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").operator(Operator.And)
```

If you want to change the `prefix_length`, you can use the `prefixLength` method:
```scala
val queryWithPrefixLength: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").prefixLength(1)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MatchBooleanPrefixQuery[Document] =
  matchBooleanPrefix(field = Document.stringField, value = "test").name("name")
```

You can find more information about `MatchBooleanPrefix` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-match-bool-prefix-query.html).

