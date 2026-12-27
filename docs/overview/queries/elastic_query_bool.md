---
id: elastic_query_bool
title: "Boolean Query"
description: "How to combine Elasticsearch queries with must, mustNot, should and filter clauses using the Bool query in ZIO Elasticsearch."
---

The query that matches documents matching boolean combinations of other queries. It is built using one or more boolean clauses (queries):
- `filter`: The clause (query) must appear in matching documents. However, unlike `must` the score of the query will be ignored.
- `must`: the clause (query) must appear in matching documents and will contribute to the score.
- `must not`: the clause (query) must not appear in the matching documents.
- `should`: the clause (query) should appear in the matching document.

In order to use the `Bool` query import the following:
```scala
import zio.elasticsearch.query.BoolQuery
import zio.elasticsearch.ElasticQuery._
```

The `Bool` query can be created with `filter`, `must`, `mustNot` or `should` method:
```scala
val filterQuery: BoolQuery[Document] = filter(contains(field = Document.name, value = "a"), startsWith(field = Document.id, value = "b"))
val mustQuery: BoolQuery[Document] = must(contains(field = Document.name, value = "a"), startsWith(field = Document.id, value = "b"))
val mustNotQuery: BoolQuery[Document] = mustNot(contains(field = Document.name, value = "a"))
val shouldQuery: BoolQuery[Document] = should(startsWith(field = Document.name, value = "a"))
```

Once the `Bool` query is created, you can call `filter`, `must`, `mustNot`, `should`, `boost` and `minimumShouldMatch` methods on it.

If you want to add `Filter` query to `Bool` query, you can use `filter` method (you can also call `filter` method on `Bool` query that is created with `filter` method):
```scala
val filterQuery: BoolQuery[Document] = filter(contains(field = Document.name, value = "a")).filter(contains(field = Document.name, value = "c"))
```

If you want to add `Must` query to the `Bool` query, you can use `must` method:
```scala
val boolQuery: BoolQuery[Document] = filter(contains(field = Document.name, value = "a")).must(contains(field = Document.name, value = "c"))
```

If you want to add `MustNot` query to the `Bool` query, you can use `mustNot` method:
```scala
val boolQuery: BoolQuery[Document] = filter(contains(field = Document.name, value = "a")).mustNot(contains(field = Document.name, value = "c"))
```

If you want to add `Should` query to the `Bool` query, you can use `should` method:
```scala
val boolQuery: BoolQuery[Document] = filter(contains(field = Document.name, value = "a")).should(contains(field = Document.name, value = "c"))
```

If you want to change the `_score` parameter, you can use the `boost` method:
```scala
val queryWithBoost: BoolQuery[Document] = filter(contains(field = Document.name, value = "a")).boost(1.2)
```

If you want to change the `minimum_should_match` parameter, you can use the `minimumShouldMatch` method:
```scala
val queryWithMinimumShouldMatch: BoolQuery[Document] = should(contains(field = Document.name, value = "a")).minimumShouldMatch(2)
```

Besides a fixed number of clauses, the `minimumShouldMatch` method also accepts a `MinimumShouldMatch` value, which supports all formats Elasticsearch allows: a (negative) number, a (negative) percentage, or one or more conditional combinations:
```scala
import zio.elasticsearch.query.MinimumShouldMatch._

// "minimum_should_match": -2
val queryWithNegativeCount: BoolQuery[Document] = should(contains(field = Document.name, value = "a")).minimumShouldMatch(Count(-2))

// "minimum_should_match": "75%"
val queryWithPercentage: BoolQuery[Document] = should(contains(field = Document.name, value = "a")).minimumShouldMatch(Percentage(75))

// "minimum_should_match": "3<90%"
val queryWithCombination: BoolQuery[Document] = should(contains(field = Document.name, value = "a")).minimumShouldMatch(Combination(Condition(3, Percentage(90))))

// "minimum_should_match": "2<-25% 9<-3"
val queryWithCombinations: BoolQuery[Document] =
  should(contains(field = Document.name, value = "a"))
    .minimumShouldMatch(Combination(Condition(2, Percentage(-25)), Condition(9, Count(-3))))

// conditions can also be added one by one using the `addCondition` method
val queryWithAddedCondition: BoolQuery[Document] =
  should(contains(field = Document.name, value = "a"))
    .minimumShouldMatch(Combination(Condition(2, Percentage(-25))).addCondition(Condition(9, Count(-3))))
```

You can find more information about the `minimum_should_match` parameter [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-minimum-should-match.html).

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: BoolQuery[Document] =
  filter(contains(field = Document.name, value = "a")).name("name")
```

You can find more information about `Bool` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/query-dsl-bool-query.html).
