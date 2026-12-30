---
id: elastic_query_match_phrase_prefix
title: "Match Phrase Prefix Query"
description: "How to match a phrase whose last word is a prefix, for search-as-you-type, with the Elasticsearch Match Phrase Prefix query in ZIO Elasticsearch."
---

The `MatchPhrasePrefix` query returns documents that contain the words of a provided text, in the same order as provided. 
The last term of the provided text is treated as a prefix, matching any words that begin with that term.

In order to use the `MatchPhrasePrefix` query import the following:
```scala
import zio.elasticsearch.query.MatchPhrasePrefixQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `MatchPhrasePrefix` query using the `matchPhrasePrefix` method this way:
```scala
val query: MatchPhrasePrefixQuery[Any] = matchPhrasePrefix(field = "stringField", value = "test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `MatchPhrasePrefix` query using the `matchPhrasePrefix` method this way:
```scala
val query: MatchPhrasePrefixQuery[Document] = matchPhrasePrefix(field = Document.stringField, value = "test")
```

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").analyzer("standard")
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").boost(2.2)
```

If you want to change the `max_expansions`, you can use the `maxExpansions` method:
```scala
val queryWithMaxExpansions: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").maxExpansions(20)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").name("name")
```

If you want to change the `slop`, you can use the `slop` method:
```scala
val queryWithSlop: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").slop(1)
```

If you want to change the `zero_terms_query`, you can use the `zeroTermsQuery` method:
```scala
import zio.elasticsearch.query.ZeroTermsQuery

val queryWithZeroTermsQuery: MatchPhrasePrefixQuery[Document] =
  matchPhrasePrefix(field = Document.stringField, value = "test").zeroTermsQuery(ZeroTermsQuery.All)
```

You can find more information about `MatchPhrasePrefix` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-match-query-phrase-prefix.html).

