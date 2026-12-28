---
id: elastic_query_match_phrase
title: "Match Phrase Query"
description: "How to match an exact phrase in analyzed text with the Elasticsearch Match Phrase query in ZIO Elasticsearch."
---

The `MatchPhrase` query analyzes the text and creates a `phrase` query out of the analyzed text.

In order to use the `MatchPhrase` query import the following:
```scala
import zio.elasticsearch.ElasticQuery._
```

You can create a `MatchPhrase` query using the `matchPhrase` method this way:
```scala
val query = matchPhrase(field = "stringField", value = "test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `MatchPhrase` query using the `matchPhrase` method this way:
```scala
val typedQuery = matchPhrase(field = Document.stringField, value = "test")
```

If you want to change the `boost`, you can use `boost` method:
```scala
val queryWithBoost = typedQuery.boost(2.0)
```

By default, the tokens must occur in order at consecutive positions. Use `slop` to allow a gap.
For example, this query matches both "quick fox" and "quick brown fox":

```scala
val relaxed = matchPhrase(field = "stringField", value = "quick fox").slop(1)
```

If the analyzer removes every token in a query, the default behavior is to match no documents. Use
`zeroTermsQuery(ZeroTermsQuery.All)` to match all documents in that case. In this example, `stringField` uses the
`stop` analyzer, whose stop filter removes the only search term, `the`.

```scala
import zio.elasticsearch.query.ZeroTermsQuery

val queryWithZeroTerms = matchPhrase(field = "stringField", value = "the").zeroTermsQuery(ZeroTermsQuery.All)
```

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer =
  matchPhrase(field = Document.stringField, value = "test").analyzer("standard")
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName =
  matchPhrase(field = Document.stringField, value = "test").name("name")
```

You can find more information about `MatchPhrase` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-match-query-phrase.html).
