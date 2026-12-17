---
id: elastic_query_more_like_this
title: "More like this query"
description: "Find documents that share significant terms with supplied examples."
---

Use `moreLikeThis` to search for documents similar to free text, indexed
documents, or a mixture of both.

```scala
import zio.elasticsearch.ElasticQuery._
import zio.elasticsearch.query.LikeInput

val related = moreLikeThis(
  LikeInput.Text("solar energy storage"),
  LikeInput.Document("articles", "42")
).fields("title", "body")
  .unlike("advertisement")
  .minTermFreq(1)
  .minDocFreq(1)
  .maxQueryTerms(12)
  .include(false)
```

For a single text example, use `moreLikeThis("solar energy")`. The
`fields` method also accepts typed fields and applies the enclosing
nested path. Use `unlike` to exclude terms from text or indexed examples.
Elasticsearch applies its own defaults for omitted options.
