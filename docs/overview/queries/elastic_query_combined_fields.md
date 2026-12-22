---
id: elastic_query_combined_fields
title: "Combined Fields Query"
description: "How to search several text fields as if they were one combined field with the Elasticsearch Combined Fields query in ZIO Elasticsearch."
---

The `CombinedFields` query analyzes the query text and searches it across several text fields as if their contents had been indexed into one combined field. All fields must use the same search analyzer. This query requires Elasticsearch 7.13 or newer.

In order to use the `CombinedFields` query import the following:
```scala
import zio.elasticsearch.query.CombinedFieldsQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `CombinedFields` query using the `combinedFields` method this way:
```scala
val query: CombinedFieldsQuery[Any] = combinedFields(value = "database systems", field = "title", fields = "summary", "body")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `CombinedFields` query using the `combinedFields` method this way:
```scala
val query: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.summary, Document.body)
```

Per-field boosts can be set with the `^` notation in the field name, which is available only when fields are passed as `String` values. Elasticsearch rejects field boosts lower than `1` for this query (e.g. `title^0.5`):
```scala
val query: CombinedFieldsQuery[Any] = combinedFields(value = "database systems", field = "title^2", fields = "body")
```

If you want to change the `operator`, you can use the `operator` method:
```scala
import zio.elasticsearch.query.Operator

val queryWithOperator: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.body).operator(Operator.And)
```

If you want to change the `minimum_should_match`, you can use the `minimumShouldMatch` method:
```scala
val queryWithMinimumShouldMatch: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.body).minimumShouldMatch(2)
```

The `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports percentages and conditional combinations as well (e.g. `MinimumShouldMatch.Percentage(75)`). You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to change what is returned when the analyzer removes all terms of the query text (e.g. a text made only of stop words), you can use the `zeroTermsQuery` method. In this example, `title` and `body` use the `stop` analyzer, whose stop filter removes the only search term, `the`:
```scala
import zio.elasticsearch.query.ZeroTermsQuery

val queryWithZeroTermsQuery: CombinedFieldsQuery[Document] = combinedFields(value = "the", field = Document.title, fields = Document.body).zeroTermsQuery(ZeroTermsQuery.All)
```

If you want to change the `auto_generate_synonyms_phrase_query`, you can use the `autoGenerateSynonymsPhraseQuery` method:
```scala
val queryWithAutoGenerateSynonymsPhraseQuery: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.body).autoGenerateSynonymsPhraseQuery(false)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.body).boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: CombinedFieldsQuery[Document] = combinedFields(value = "database systems", field = Document.title, fields = Document.body).name("name")
```

When a `CombinedFields` query is used inside a [`Nested`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_nested) query, the nested path is prepended to every field:
```scala
import zio.elasticsearch.query.NestedQuery

val query: NestedQuery[Document] =
  nested(path = Document.subDocumentList, query = combinedFields(value = "test", field = SubDocument.stringField))
// "fields": ["subDocumentList.stringField"]
```

You can find more information about `CombinedFields` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-combined-fields-query.html).
