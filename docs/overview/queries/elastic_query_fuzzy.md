---
id: elastic_query_fuzzy
title: "Fuzzy Query"
description: "How to match terms similar to a search term by Levenshtein edit distance with the Elasticsearch Fuzzy query in ZIO Elasticsearch."
---

The `Fuzzy` query returns documents that contain terms similar to the search term, as measured by a [Levenshtein edit distance](https://en.wikipedia.org/wiki/Levenshtein_distance).

In order to use the `Fuzzy` query import the following:
```scala
import zio.elasticsearch.query.{Fuzziness, FuzzyQuery}
import zio.elasticsearch.ElasticQuery._
```

You can create a `Fuzzy` query using the `fuzzy` method this way:
```scala
val query: FuzzyQuery[Any] = fuzzy(field = "name", value = "test")
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `Fuzzy` query using the `fuzzy` method this way:
```scala
val query: FuzzyQuery[Document] = fuzzy(field = Document.name, value = "test")
```

If you want to change the `fuzziness`, you can use `fuzziness` method, which accepts a value of type `Fuzziness` (`Fuzziness.Auto`, `Fuzziness.AutoLength`, or `Fuzziness.EditDistance`):
```scala
val queryWithFuzzinessAuto: FuzzyQuery[Document] = fuzzy(field = Document.name, value = "test").fuzziness(Fuzziness.Auto)
val queryWithFuzzinessAutoLength: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").fuzziness(Fuzziness.AutoLength(lowLength = 3, highLength = 6))
val queryWithFuzzinessEditDistance: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").fuzziness(Fuzziness.EditDistance.Two)
```

If you want to change the `maxExpansions`, you can use `maxExpansions` method:
```scala
val queryWithMaxExpansions: FuzzyQuery[Document] = fuzzy(field = Document.name, value = "test").maxExpansions(50)
```

If you want to change the `prefixLength`, you can use `prefixLength` method:
```scala
val queryWithPrefixLength: FuzzyQuery[Document] = fuzzy(field = Document.name, value = "test").prefixLength(3)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").boost(2.2)
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").name("name")
```

If you want to change the `rewrite`, you can use the `rewrite` method:
```scala
import zio.elasticsearch.query.RewriteMethod

val queryWithRewrite: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").rewrite(RewriteMethod.ConstantScore)
```

If you want to change the `transpositions`, you can use the `transpositions` method:
```scala
val queryWithTranspositions: FuzzyQuery[Document] =
  fuzzy(field = Document.name, value = "test").transpositions(false)
```

You can find more information about `Fuzzy` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-fuzzy-query.html).

