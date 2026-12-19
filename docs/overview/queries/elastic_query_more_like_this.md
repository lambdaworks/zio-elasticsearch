---
id: elastic_query_more_like_this
title: "More Like This Query"
description: "How to find similar documents with the Elasticsearch More Like This query in ZIO Elasticsearch."
---

Elasticsearch selects significant terms from positive examples and searches for documents containing those terms.

```scala
import zio.elasticsearch.{DocumentId, IndexName}
import zio.elasticsearch.ElasticQuery._
import zio.elasticsearch.query.{LikeInput, MoreLikeThisQuery, NestedQuery}
```

## Free text

Specify the fields to analyze whenever an example includes free text, even when mixing text and documents.
Unless the index explicitly configures `index.query.default_field`, omitting fields can result in HTTP 400.
The default minimum frequencies are two occurrences per example and five documents per term.
Lower both for short samples and small indices.

```scala
val query: MoreLikeThisQuery[Any] =
  moreLikeThis("solar energy").fields("title", "body").minTermFreq(1).minDocFreq(1)
```

## Type-safe fields

Use the field accessor from your document schema. Inside a nested query, the path prefixes each field.

```scala
val typed: MoreLikeThisQuery[Document] =
  moreLikeThis("solar energy").fields(Document.stringField)

val nestedQuery: NestedQuery[Document] =
  nested(path = Document.subDocumentList, query = moreLikeThis("solar energy").fields(SubDocument.stringField))
// "fields": ["subDocumentList.stringField"]
```

## Indexed documents and negative examples

`LikeInput.Document` sends an object such as `{"_index":"articles","_id":"42"}` in `like` or `unlike`. Use `LikeInput.Document(DocumentId("42"))` to send only `{"_id":"42"}` and use the index being searched. The example document itself is excluded by default.
Use `unlike` to ignore terms, not to exclude matching documents.

```scala
val article = LikeInput.Document(IndexName("articles"), DocumentId("42"))
val byDocument: MoreLikeThisQuery[Any] = moreLikeThis(article).include(true)
val mixed: MoreLikeThisQuery[Any] =
  moreLikeThis(article, LikeInput.Text("solar storage")).fields("body")
    .unlike(LikeInput.Text("advertisement"), LikeInput.Text("sponsored"))
```

## Term selection

By default, Elasticsearch selects up to 25 terms (`max_query_terms`). Limit common terms or filter by word length when a corpus contains noisy tokens.

```scala
val selected: MoreLikeThisQuery[Any] =
  query.maxQueryTerms(12).maxDocFreq(1000).minWordLength(3).maxWordLength(20)
```

## Matching and scoring

```scala
val ranked: MoreLikeThisQuery[Any] =
  selected.analyzer("standard").minimumShouldMatch(1)
    .boost(2.0).name("related")
```

You can find more information about the `MoreLikeThis` query [here](https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-mlt-query).
