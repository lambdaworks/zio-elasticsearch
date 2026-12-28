---
id: elastic_query_simple_query_string
title: "Simple Query String Query"
description: "How to search across fields with a forgiving, simple query syntax using the Elasticsearch Simple Query String query in ZIO Elasticsearch."
---

The `SimpleQueryString` query provides a simple query syntax for performing searches across multiple fields.

To use the `SimpleQueryString` query, import the following:
```scala
import zio.elasticsearch.query.{MinimumShouldMatch, SimpleQueryStringQuery}
import zio.elasticsearch.ElasticQuery._
```

You can create a `SimpleQueryString` query without specifying `fields` using the `simpleQueryString` method:
```scala
val query: SimpleQueryStringQuery[Any] = simpleQueryString(query = "name")
```

If you want to specify which fields should be searched, you can use the `fields` method:
```scala
val query: SimpleQueryStringQuery[Any] =
simpleQueryString(query = "name").fields("stringField1", "stringField2")
```

To define `fields` in a type-safe manner, use the overloaded `fields` method with `field` definitions from your document:
```scala
val query: SimpleQueryStringQuery[Document] =
simpleQueryString(query = "name").fields(Document.stringField1, Document.stringField2)
```

Alternatively, you can pass a Chunk of `fields`:
```scala
val query: SimpleQueryStringQuery[Document] =
simpleQueryString(query = "name").fields(Chunk(Document.stringField1, Document.stringField2))
```

If you want to define the `minimum_should_match` parameter, use the `minimumShouldMatch` method:
```scala
val query: SimpleQueryStringQuery[Any] =
simpleQueryString(query = "name").minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)` or `MinimumShouldMatch.Combination(MinimumShouldMatch.Condition(3, MinimumShouldMatch.Percentage(90)))`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

When a `SimpleQueryString` query is used inside a [`Nested`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_nested) query, the nested path is prepended to every entry in `fields`, so you should pass field names relative to the nested object:
```scala
val query: NestedQuery[Document] =
  nested(path = Document.subDocumentList, query = simpleQueryString(query = "apple").fields(SubDocument.name))
// "fields": ["subDocumentList.name"]
```

:::caution
Earlier versions ignored the nested path for `SimpleQueryString`, so the only way to use it inside `nested` was to pass the full path yourself (e.g. `fields("subDocumentList.name")`). Such field names now get the path twice (`subDocumentList.subDocumentList.name`) and the query silently matches nothing, so drop the path prefix when upgrading.
:::

If you want to change the `analyze_wildcard`, you can use the `analyzeWildcard` method:
```scala
val queryWithAnalyzeWildcard: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).analyzeWildcard(true)
```

If you want to change the `analyzer`, you can use the `analyzer` method:
```scala
val queryWithAnalyzer: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).analyzer("standard")
```

If you want to change the `auto_generate_synonyms_phrase_query`, you can use the `autoGenerateSynonymsPhraseQuery` method:
```scala
val queryWithAutoGenerateSynonymsPhraseQuery: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).autoGenerateSynonymsPhraseQuery(false)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).boost(2.2)
```

If you want to change the `default_operator`, you can use the `defaultOperator` method:
```scala
import zio.elasticsearch.query.Operator

val queryWithDefaultOperator: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).defaultOperator(Operator.And)
```

If you want to change the `flags`, you can use the `flags` method, which enables only the given operators:
```scala
import zio.elasticsearch.query.SimpleQueryStringFlag

val queryWithFlags: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).flags(SimpleQueryStringFlag.And, SimpleQueryStringFlag.Prefix)
```

If you want to change the `fuzzy_max_expansions`, you can use the `fuzzyMaxExpansions` method:
```scala
val queryWithFuzzyMaxExpansions: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).fuzzyMaxExpansions(20)
```

If you want to change the `fuzzy_prefix_length`, you can use the `fuzzyPrefixLength` method:
```scala
val queryWithFuzzyPrefixLength: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).fuzzyPrefixLength(1)
```

If you want to change the `fuzzy_transpositions`, you can use the `fuzzyTranspositions` method:
```scala
val queryWithFuzzyTranspositions: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).fuzzyTranspositions(false)
```

If you want to change the `lenient`, you can use the `lenient` method:
```scala
val queryWithLenient: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).lenient(true)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).name("name")
```

If you want to change the `quote_field_suffix`, you can use the `quoteFieldSuffix` method:
```scala
val queryWithQuoteFieldSuffix: SimpleQueryStringQuery[Document] =
  simpleQueryString(query = "test", Document.stringField).quoteFieldSuffix(".exact")
```
