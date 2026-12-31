---
id: overview_streaming
title: "Streaming"
description: "How to stream Elasticsearch search results as ZIO Streams with scroll or search_after pagination in ZIO Elasticsearch."
---

ZIO Elasticsearch offers a few different API methods for creating ZIO streams out of search requests.
The library offers two different streaming modes relying on two different ways of retrieving paged results from Elasticsearch: `scroll` and `search_after`.
When using the `Elasticsearch.stream(...)` method you can provide your own configuration by creating the `StreamConfig` object and providing
it as a parameter for the method next to `SearchRequest`. If you choose not to provide `StreamConfig` then `StreamConfig.Default` will be used.

`StreamConfig.Default` uses Scroll API by default (which is recommended for queries that have under 10,000 results), has keep_alive parameter set for `1m` and
uses Elasticsearch default page size.

`StreamConfig` also makes use of our fluent API, so you can use methods `withPageSize` (used to determine how many documents to return per page),
`withSlices` (used to read the results in several slices concurrently, see [Slicing](#slicing)) and `keepAliveFor` (used to tell Elasticsearch how long should search be kept alive after every pagination).
`keepAliveFor` accepts either a `Duration` (e.g. `keepAliveFor(5.minutes)`), which must be positive and finite, or a string in [Time units](https://www.elastic.co/guide/en/elasticsearch/reference/8.6/api-conventions.html#time-units) (e.g. `keepAliveFor("5m")`).
`StreamConfig` has two predefined values for `StreamConfig.Scroll` that uses ElasticSearch Scroll API and `StreamConfig.SearchAfter` that uses Search After API with Point In Time.

```scala
StreamConfig(searchAfter = false, keepAlive = "5m", pageSize = Some(100))
```

Every page of the stream is fetched using the body of the provided `SearchRequest`, so its query, sorting, source filtering (`includes` / `excludes`) and highlights are respected in both modes.
The page size is taken only from `StreamConfig` (Elasticsearch default if not set), while `from` and `size` of the request are ignored, since paging is managed by the stream itself.
When using `search_after`, the `searchAfter` value of the request (if any) is used as the starting point of the stream, which requires the request to be sorted, so that the value matches the sort values of the documents.
It is ignored when using `scroll`, which does not support it.

A [collapsed](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_search) request is always streamed with `search_after` and a point in time, whatever `StreamConfig` says, since Elasticsearch doesn't support collapsing with the Scroll API.
Its stream is sorted on the collapse field when the request isn't sorted, and Elasticsearch requires a sorted collapsed request to be sorted on the collapse field alone.
The inner hits of the streamed documents are kept in both modes.

The scroll context or point in time is released as soon as the stream completes, fails or is interrupted (e.g. when using `take`), so it doesn't keep cluster resources open until `keep_alive` expires.
If releasing it fails or takes longer than 10 seconds, a warning is logged and the context expires after `keep_alive`.

When using the `streamAs[A]` method, results are parsed into the desired type `A`, relying on an implicit schema for `A`.
If a document cannot be decoded as `A`, the stream fails with a `DecodingException`. To handle such documents yourself, use `stream` and decode each `Item` with `documentAs`.

```scala
final case class User(id: Int, name: String)

object User {
  implicit val schema: Schema.CaseClass2[Int, String, User] =
    DeriveSchema.gen[User]

  val (id, name) = schema.makeAccessors(FieldAccessorBuilder)
}

val request: SearchRequest =
  ElasticRequest.search(IndexName("index"), ElasticQuery.range(User.id).gte(5))

val searchAfterStream: ZStream[Elasticsearch, Throwable, User] =
  Elasticsearch.streamAs[User](request, StreamConfig.SearchAfter)
```

Besides the type-safe `streamAs[A]` method, the library offers a basic `stream` method, which result will be a stream of type `Item` which contains a `raw` field that represents a document using the `Json` type from the ZIO JSON library.

```scala
val request: SearchRequest =
  ElasticRequest.search(IndexName("index"), ElasticQuery.range("id").gte(5))

val defaultStream: ZStream[Elasticsearch, Throwable, Item] =
  Elasticsearch.stream(request)

val scrollStream: ZStream[Elasticsearch, Throwable, Item]  =
  Elasticsearch.stream(request, StreamConfig.Scroll)
```

## Streaming aggregation buckets

All buckets of a [`Composite`](https://lambdaworks.github.io/zio-elasticsearch/overview/aggregations/elastic_aggregation_composite) aggregation can be streamed with the `streamAggregation` method, which fetches the pages using the `after_key` that Elasticsearch returns.
The buckets are computed for the documents that match the `SearchRequest`, and the `size` of the aggregation sets the number of buckets per page:

```scala
val aggregation: CompositeAggregation =
  compositeAggregation(name = "users", source = CompositeSource.terms(name = "name", field = User.name.keyword)).size(1000)

val buckets: ZStream[Elasticsearch, Throwable, CompositeAggregationBucketResult] =
  Elasticsearch.streamAggregation(ElasticRequest.search(IndexName("index"), ElasticQuery.matchAll), aggregation)
```

Every page is a separate search without a point in time, so changes made to the index while streaming can be visible in the following pages.
For the same reason, a `bucketSort` sub-aggregation sorts and limits the buckets of each page separately, not all of the streamed buckets.
Of the `SearchRequest`, only the query, `minScore`, `routing`, `preference`, `searchType` and `allowPartialSearchResults` are used. The options that affect the returned documents, as well as `terminateAfter`, `timeout` and `trackTotalHits`, are ignored.
Elasticsearch returns partial results by default when some shards fail, so set `allowPartialSearchResults(false)` if the stream should fail instead of returning incomplete buckets.

## Slicing

Large result sets can be read faster by splitting the stream into slices that are read concurrently, using the `withSlices` method.
With `scroll`, every slice opens its own scroll context. With `search_after`, a single point in time is opened, and every slice is paginated over it.
Items of different slices are interleaved, so the stream is no longer ordered by the sort of the request.
If one slice fails, the stream fails and the other slices are stopped.
A value of `1` or less streams without slicing. A collapsed request is also streamed without slicing, since Elasticsearch collapses each slice separately and would return the same group once per slice.

```scala
val request: SearchRequest =
  ElasticRequest.search(IndexName("index"), ElasticQuery.matchAll)

val slicedStream: ZStream[Elasticsearch, Throwable, Item] =
  Elasticsearch.stream(request, StreamConfig.Scroll.withPageSize(1000).withSlices(4))
```

As a rule of thumb, Elasticsearch recommends not using more slices than the index has shards.
With `scroll`, Elasticsearch also rejects more slices than the `index.max_slices_per_scroll` index setting allows (1024 by default), so the stream fails on its first request.

You can find more information about slicing a [scroll](https://www.elastic.co/guide/en/elasticsearch/reference/8.19/paginate-search-results.html#slice-scroll) and a [point in time](https://www.elastic.co/guide/en/elasticsearch/reference/8.19/point-in-time-api.html#search-slicing) in the Elasticsearch documentation.
