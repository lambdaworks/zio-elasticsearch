---
id: elastic_request_search
title: "Search Request"
description: "How to search an Elasticsearch index and decode the hits, with sorting, pagination, highlights, suggesters and aggregations, using the Search request in ZIO Elasticsearch."
---

The `Search` request allows you to execute a search query (and aggregation) and get back search hits that match the query.

There are two ways of executing a search query: 
1. By using `Search` request
2. By using `SearchAndAggregate` request

To create a `Search` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.SearchRequest
import zio.elasticsearch.ElasticRequest.search
// this import is required for using `IndexName`, `IndexPattern` and `MultiIndex`
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery._

val request: SearchRequest = search(selectors = IndexName("index"), query = matchAll)
```

To create a `SearchAndAggregate` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest
import zio.elasticsearch.ElasticRequest.search
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery._
import zio.elasticsearch.ElasticAggregation._

val request: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField"))
```

If you want to add aggregation to `SearchRequest`, you can use the `aggregate` method on it:
```scala
import zio.elasticsearch.ElasticAggregation._

val requestWithAggregation: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll).aggregate(aggregation = maxAggregation(name = "aggregation", field = "intField"))
```

If you want to collapse the search results, so that only the top document of each group of documents sharing a field value is returned, you can use the `collapse` method on both requests.
The collapse field has to be a single-valued `keyword` or numeric field with doc values.
To get the documents of each group, expand the groups with one or more `InnerHits` (give each a different `name`), and read them with `item.innerHit(name)` or `item.innerHitAs[A](name)`.
With `maxConcurrentGroupSearches` you can limit the number of concurrent searches Elasticsearch runs to expand the groups:
```scala
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.query.InnerHits

val request1WithCollapse: SearchRequest = search(selectors = IndexName("index"), query = matchAll).collapse(collapse("stringField.keyword"))
val request2WithCollapse: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).collapse(collapse("intField"))
// type-safe fields, with inner hits:
val requestTsWithCollapse: SearchRequest =
  search(selectors = IndexName("index"), query = matchAll)
    .collapse(
      collapse(Document.stringField.keyword)
        .innerHits(InnerHits().name("cheapest").size(3), InnerHits().name("newest").size(1))
        .maxConcurrentGroupSearches(4)
    )
```

Collapsing can be combined with `searchAfter` only when the request is sorted on the collapse field alone.
Since Elasticsearch doesn't support collapsing with the Scroll API, collapsed search results are always streamed with `search_after` and a point in time (more about streaming [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_streaming)).

If you want to change the `excludes`, you can use the `excludes` method on both requests:
```scala
val request1WithExcludes: SearchRequest = search(selectors = IndexName("index"), query = matchAll).excludes("longField")
val request2WithExcludes: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).excludes("longField", "intField")
// type-safe fields:
val request1TsWithExcludes: SearchRequest = search(selectors = IndexName("index"), query = matchAll).excludes(Document.longField)
val request2TsWithExcludes: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).excludes(Document.longField, Document.intField)
```

If you want to change the `from`, you can use the `from` method on both requests:
```scala
val request1WithFrom: SearchRequest = search(selectors = IndexName("index"), query = matchAll).from(2)
val request2WithFrom: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).from(2)
```

If you want to change the `highlight`, you can use the `highlights` method on both requests (more about highlights [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_highlight)):
```scala
import zio.elasticsearch.ElasticHighlight.highlight

val request1WithHighlights: SearchRequest = search(selectors = IndexName("index"), query = matchAll).highlights(highlight("stringField"))
val request2WithHighlights: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).highlights(highlight(Document.stringField))
```

If you want to change the `includes`, you can use the `includes` method on both requests:
```scala
val request1WithIncludes: SearchRequest = search(selectors = IndexName("index"), query = matchAll).includes("longField")
val request2WithIncludes: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes("longField", "intField")
// type-safe fields:
val request1TsWithIncludes: SearchRequest = search(selectors = IndexName("index"), query = matchAll).includes(Document.longField)
val request2TsWithIncludes: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes(Document.longField, Document.intField)
// with schema
val request1WithIncludesSchema: SearchRequest = search(selectors = IndexName("index"), query = matchAll).includes[Document]
val request2WithIncludesSchema: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes[Document]
```

If you want to change the `routing`, you can use the `routing` method on both requests:
```scala
// this import is required for using `Routing` also
import zio.elasticsearch._

val request1WithRouting: SearchRequest = search(selectors = IndexName("index"), query = matchAll).routing(Routing("routing"))
val request2WithRouting: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).routing(Routing("routing"))
```

If you want to change the `search_after`, you can use the `searchAfter` method on both requests:
```scala
import zio.json.ast.Json.{Arr, Str}

val request1WithSearchAfter: SearchRequest = search(selectors = IndexName("index"), query = matchAll).searchAfter(Arr(Str("12345")))
val request2WithSearchAfter: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).searchAfter(Arr(Str("12345")))
```

If you want to change the `size`, you can use the `size` method on both requests:
```scala
val request1WithSize: SearchRequest = search(selectors = IndexName("index"), query = matchAll).size(5)
val request2WithSize: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).size(5)
```

If you want to change the `sort`, you can use the `sort` method on both requests (more about sorting [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_sort)):
```scala
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.query.sort.SortOrder.Asc
import zio.elasticsearch.query.sort.Missing.First

val request1WithSort: SearchRequest = search(selectors = IndexName("index"), query = matchAll).sort(sortBy(Document.intField).order(Asc))
val request2WithSort: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).sort(sortBy("intField").missing(First))
```

If you want to add suggesters (e.g. for spelling corrections or autocomplete), you can use the `suggest` method on both requests, and read their results with `suggestion` or `suggestions` (more about suggesters [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_suggester)):
```scala
import zio.elasticsearch.ElasticSuggester.{completionSuggester, termSuggester}

val request1WithSuggesters: SearchRequest = search(selectors = IndexName("index"), query = matchAll).suggest(termSuggester(name = "spelling", field = Document.stringField, text = "quikc"))
val request2WithSuggesters: SearchAndAggregateRequest = search(selectors = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).suggest(completionSuggester(name = "autocomplete", field = "stringField.completion", prefix = "qui"))
```

If you want to create `Search` request with `IndexPattern`, do the following:
```scala
val requestWithIndexPattern: SearchRequest = search(selectors = IndexPattern("index*"), query = matchAll)
```

If you want to create `Search` request with `MultiIndex`, do the following:
```scala
val requestWithMultiIndex: SearchRequest = search(selectors = MultiIndex.names(IndexName("index1"), IndexName("index2")), query = matchAll)
```

Besides decoding the documents with `documentAs`, you can get the found documents together with their metadata with `items`.
Each `Item` contains the `index` and the `id` of the document, its `score` (if Elasticsearch computed one) and its custom `routing` value (if it was indexed with one).
Elasticsearch returns the `version`, `seqNo` and `primaryTerm` of search hits only when they are requested, so set them with `version(true)` and `seqNoPrimaryTerm(true)` (for example, to use `seqNo` and `primaryTerm` for optimistic concurrency control). Otherwise, these fields are `None`:
```scala
import zio.elasticsearch.result.Item

val items: RIO[Elasticsearch, Chunk[Item]] = Elasticsearch.execute(search(selectors = IndexName("index"), query = matchAll)).flatMap(_.items)
val ids: RIO[Elasticsearch, Chunk[DocumentId]] = items.map(_.map(_.id))

val requestWithVersioning: SearchRequest = search(selectors = IndexName("index"), query = matchAll).seqNoPrimaryTerm(true).version(true)
```

Inner hits (`item.innerHit(name)`) contain the same metadata, so a nested inner hit has the `id` of its parent document.

You can find more information about `Search` and `SearchAndAggregate` requests [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-search.html).
