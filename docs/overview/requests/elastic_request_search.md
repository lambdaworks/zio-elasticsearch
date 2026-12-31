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

val request: SearchRequest = search(index = IndexName("index"), query = matchAll)
```

To create a `SearchAndAggregate` request do the following:
```scala
import zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest
import zio.elasticsearch.ElasticRequest.search
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery._
import zio.elasticsearch.ElasticAggregation._

val request: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField"))
```

If you want to add aggregation to `SearchRequest`, you can use the `aggregate` method on it:
```scala
import zio.elasticsearch.ElasticAggregation._

val requestWithAggregation: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll).aggregate(aggregation = maxAggregation(name = "aggregation", field = "intField"))
```

If you want to change the `allow_partial_search_results`, you can use the `allowPartialSearchResults` method on both requests. With `false`, the search fails instead of returning partial results when some shards fail or time out:
```scala
val request1WithoutPartialResults: SearchRequest = search(index = IndexName("index"), query = matchAll).allowPartialSearchResults(false)
val request2WithoutPartialResults: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).allowPartialSearchResults(false)
```

If you want to collapse the search results, so that only the top document of each group of documents sharing a field value is returned, you can use the `collapse` method on both requests.
The collapse field has to be a single-valued `keyword` or numeric field with doc values.
To get the documents of each group, expand the groups with one or more `InnerHits` (give each a different `name`), and read them with `item.innerHit(name)` or `item.innerHitAs[A](name)`.
With `maxConcurrentGroupSearches` you can limit the number of concurrent searches Elasticsearch runs to expand the groups:
```scala
import zio.elasticsearch.ElasticCollapse.collapse
import zio.elasticsearch.query.InnerHits

val request1WithCollapse: SearchRequest = search(index = IndexName("index"), query = matchAll).collapse(collapse("stringField.keyword"))
val request2WithCollapse: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).collapse(collapse("intField"))
// type-safe fields, with inner hits:
val requestTsWithCollapse: SearchRequest =
  search(index = IndexName("index"), query = matchAll)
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
val request1WithExcludes: SearchRequest = search(index = IndexName("index"), query = matchAll).excludes("longField")
val request2WithExcludes: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).excludes("longField", "intField")
// type-safe fields:
val request1TsWithExcludes: SearchRequest = search(index = IndexName("index"), query = matchAll).excludes(Document.longField)
val request2TsWithExcludes: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).excludes(Document.longField, Document.intField)
```

If you want to change the `explain`, you can use the `explain` method on both requests. Each `Item` then contains the `explanation` of how its score was computed:
```scala
val request1WithExplain: SearchRequest = search(index = IndexName("index"), query = matchAll).explain(true)
val request2WithExplain: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).explain(true)
```

If you want to change the `from`, you can use the `from` method on both requests:
```scala
val request1WithFrom: SearchRequest = search(index = IndexName("index"), query = matchAll).from(2)
val request2WithFrom: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).from(2)
```

If you want to change the `highlight`, you can use the `highlights` method on both requests (more about highlights [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_highlight)):
```scala
import zio.elasticsearch.ElasticHighlight.highlight

val request1WithHighlights: SearchRequest = search(index = IndexName("index"), query = matchAll).highlights(highlight("stringField"))
val request2WithHighlights: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).highlights(highlight(Document.stringField))
```

If you want to change the `includes`, you can use the `includes` method on both requests:
```scala
val request1WithIncludes: SearchRequest = search(index = IndexName("index"), query = matchAll).includes("longField")
val request2WithIncludes: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes("longField", "intField")
// type-safe fields:
val request1TsWithIncludes: SearchRequest = search(index = IndexName("index"), query = matchAll).includes(Document.longField)
val request2TsWithIncludes: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes(Document.longField, Document.intField)
// with schema
val request1WithIncludesSchema: SearchRequest = search(index = IndexName("index"), query = matchAll).includes[Document]
val request2WithIncludesSchema: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).includes[Document]
```

If you want to change the `min_score`, you can use the `minScore` method on both requests. Documents with a lower score are not returned:
```scala
val request1WithMinScore: SearchRequest = search(index = IndexName("index"), query = matchAll).minScore(0.5)
val request2WithMinScore: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).minScore(0.5)
```

If you want to change the `preference`, you can use the `preference` method on both requests, e.g. to prefer the local shards or to route searches with the same custom value (such as a session ID) to the same shards:
```scala
val request1WithPreference: SearchRequest = search(index = IndexName("index"), query = matchAll).preference("_local")
val request2WithPreference: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).preference("session-id")
```

If you want to change the `routing`, you can use the `routing` method on both requests:
```scala
// this import is required for using `Routing` also
import zio.elasticsearch._

val request1WithRouting: SearchRequest = search(index = IndexName("index"), query = matchAll).routing(Routing("routing"))
val request2WithRouting: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).routing(Routing("routing"))
```

If you want to change the `search_after`, you can use the `searchAfter` method on both requests:
```scala
import zio.json.ast.Json.{Arr, Str}

val request1WithSearchAfter: SearchRequest = search(index = IndexName("index"), query = matchAll).searchAfter(Arr(Str("12345")))
val request2WithSearchAfter: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).searchAfter(Arr(Str("12345")))
```

If you want to change the `search_type`, you can use the `searchType` method on both requests:
```scala
import zio.elasticsearch.request.SearchType

val request1WithSearchType: SearchRequest = search(index = IndexName("index"), query = matchAll).searchType(SearchType.DfsQueryThenFetch)
val request2WithSearchType: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).searchType(SearchType.QueryThenFetch)
```

If you want to change the `size`, you can use the `size` method on both requests:
```scala
val request1WithSize: SearchRequest = search(index = IndexName("index"), query = matchAll).size(5)
val request2WithSize: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).size(5)
```

If you want to change the `sort`, you can use the `sort` method on both requests (more about sorting [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_sort)):
```scala
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch.query.sort.SortOrder.Asc
import zio.elasticsearch.query.sort.Missing.First

val request1WithSort: SearchRequest = search(index = IndexName("index"), query = matchAll).sort(sortBy(Document.intField).order(Asc))
val request2WithSort: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).sort(sortBy("intField").missing(First))
```

If you want to add suggesters (e.g. for spelling corrections or autocomplete), you can use the `suggest` method on both requests, and read their results with `suggestion` or `suggestions` (more about suggesters [here](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_elastic_suggester)):
```scala
import zio.elasticsearch.ElasticSuggester.{completionSuggester, termSuggester}

val request1WithSuggesters: SearchRequest = search(index = IndexName("index"), query = matchAll).suggest(termSuggester(name = "spelling", field = Document.stringField, text = "quikc"))
val request2WithSuggesters: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).suggest(completionSuggester(name = "autocomplete", field = "stringField.completion", prefix = "qui"))
```

If you want to change the `terminate_after`, you can use the `terminateAfter` method on both requests. Each shard stops collecting documents once it reaches the given number, and `terminatedEarly` of the result is then `true`:
```scala
val request1WithTerminateAfter: SearchRequest = search(index = IndexName("index"), query = matchAll).terminateAfter(100)
val request2WithTerminateAfter: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).terminateAfter(100)

val terminatedEarly: RIO[Elasticsearch, Boolean] = Elasticsearch.execute(request1WithTerminateAfter).flatMap(_.terminatedEarly)
```

If you want to change the `timeout`, you can use the `timeout` method on both requests. Shards that time out return the hits they collected so far, and `timedOut` of the result is then `true`:
```scala
import zio._

val request1WithTimeout: SearchRequest = search(index = IndexName("index"), query = matchAll).timeout(2.seconds)
val request2WithTimeout: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).timeout(500.millis)

val timedOut: RIO[Elasticsearch, Boolean] = Elasticsearch.execute(request1WithTimeout).flatMap(_.timedOut)
```

If you want to change the `track_total_hits`, you can use the `trackTotalHits` method on both requests.
By default, Elasticsearch counts the documents that match the search accurately only up to 10,000, so `total` of the result is `10000` even if more documents match.
With `true`, all matching documents are counted, which can make the search slower. With a number, they are counted accurately up to that number, and with `false`, they are not counted at all:
```scala
val request1WithTrackTotalHits: SearchRequest = search(index = IndexName("index"), query = matchAll).trackTotalHits(true)
val request2WithTrackTotalHits: SearchAndAggregateRequest = search(index = IndexName("index"), query = matchAll, aggregation = maxAggregation(name = "aggregation", field = "intField")).trackTotalHits(50000)
```

To find out whether the limit was reached, use `totalHits` of the result, which returns the `value` together with its `relation`: `GreaterThanOrEqualTo` if the value is a lower bound because of the limit, or `EqualTo` otherwise.
The relation is also `EqualTo` when the search was incomplete, so check `terminatedEarly` and `timedOut` too if you use `terminateAfter` or `timeout`.
If the total hits are not tracked, `totalHits` is `None` and `total` fails:
```scala
import zio.elasticsearch.result.{TotalHits, TotalHitsRelation}

val totalHits: RIO[Elasticsearch, Option[TotalHits]] = Elasticsearch.execute(request2WithTrackTotalHits).flatMap(_.totalHits)
val isLowerBound: RIO[Elasticsearch, Boolean] = totalHits.map(_.exists(_.relation == TotalHitsRelation.GreaterThanOrEqualTo))
```

The `allowPartialSearchResults`, `preference`, `routing` and `searchType` parameters are also sent when the request is part of a `MultiSearch` request or is streamed.
When a request is streamed, `terminateAfter` and `timeout` are ignored, because they would apply to each page separately and could make the stream end early or skip documents. `trackTotalHits` is also ignored, because a stream does not return the total hits.

If you want to create `Search` request with `IndexPattern`, do the following:
```scala
val requestWithIndexPattern: SearchRequest = search(index = IndexPattern("index*"), query = matchAll)
```

If you want to create `Search` request with `MultiIndex`, do the following:
```scala
val requestWithMultiIndex: SearchRequest = search(index = MultiIndex.names(IndexName("index1"), IndexName("index2")), query = matchAll)
```

Besides decoding the documents with `documentAs`, you can get the found documents together with their metadata with `items`.
Each `Item` contains the `index` and the `id` of the document, its `score` (if Elasticsearch computed one) and its custom `routing` value (if it was indexed with one).
Elasticsearch returns the `version`, `seqNo` and `primaryTerm` of search hits only when they are requested, so set them with `version(true)` and `seqNoPrimaryTerm(true)` (for example, to use `seqNo` and `primaryTerm` for optimistic concurrency control). Otherwise, these fields are `None`:
```scala
import zio.elasticsearch.result.Item

val items: RIO[Elasticsearch, Chunk[Item]] = Elasticsearch.execute(search(index = IndexName("index"), query = matchAll)).flatMap(_.items)
val ids: RIO[Elasticsearch, Chunk[DocumentId]] = items.map(_.map(_.id))

val requestWithVersioning: SearchRequest = search(index = IndexName("index"), query = matchAll).seqNoPrimaryTerm(true).version(true)
```

If you give names to queries with the `name` method, `matchedQueries` of each `Item` contains the names of those that the document matched:
```scala
val queryWithNames =
  should(
    combinedFields(value = "database", field = Document.title).name("title"),
    combinedFields(value = "database", field = Document.body).name("body")
  )

val matchedQueries: RIO[Elasticsearch, Chunk[Chunk[String]]] =
  Elasticsearch.execute(search(index = IndexName("index"), query = queryWithNames)).flatMap(_.items).map(_.map(_.matchedQueries))
```

The name of a query inside a `Nested` query is not in `matchedQueries` of the `Item`, even if the nested query matched. It is only in `matchedQueries` of the inner hits, so it is available only if you use `innerHits`.

Inner hits (`item.innerHit(name)`) contain the same metadata, so a nested inner hit has the `id` of its parent document.

You can find more information about `Search` and `SearchAndAggregate` requests [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-search.html).
