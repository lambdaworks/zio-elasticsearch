---
id: overview_elastic_suggester
title: "Suggesters"
description: "How to suggest spelling corrections and completions in Elasticsearch searches with the term, phrase and completion suggesters of ZIO Elasticsearch."
---

Suggesters suggest similar looking terms (e.g. corrections of misspelled words) or completions of a prefix, based on the indexed documents.
They are added to `Search` and `SearchAndAggregate` requests, and their results are returned together with the search hits.
Suggesters are constructed from the DSL methods found under the following import:
```scala
import zio.elasticsearch.ElasticSuggester._
```

Each suggester has a name, under which its result is returned, so a suggester replaces a suggester with the same name that was added to the request before it.
Each suggester takes the field to suggest from as either a string or a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) field.

## Term suggester

The `term` suggester suggests corrections for each term of the given text, based on edit distance.
You can create a `term` suggester using the `termSuggester` method this way:
```scala
import zio.elasticsearch.suggester.TermSuggester

val suggester: TermSuggester = termSuggester(name = "spelling", field = Document.stringField, text = "quikc brwn fox")
```

If you want to change the `analyzer`, `max_edits`, `min_word_length`, `prefix_length`, `size`, `sort` or `suggest_mode`, you can use the methods of the same name:
```scala
import zio.elasticsearch.suggester.{SuggestMode, SuggestSort}

val suggesterWithOptions: TermSuggester =
  termSuggester(name = "spelling", field = "stringField", text = "quikc brwn fox")
    .analyzer("standard")
    .maxEdits(1)
    .minWordLength(3)
    .prefixLength(0)
    .size(3)
    .sort(SuggestSort.Frequency)
    .suggestMode(SuggestMode.Popular)
```

## Phrase suggester

The `phrase` suggester suggests corrections of the whole text, choosing the corrections of its terms based on n-gram language models.
It gives the best results on a field with shingles (n-grams of words) in its mapping.
You can create a `phrase` suggester using the `phraseSuggester` method this way:
```scala
import zio.elasticsearch.suggester.PhraseSuggester

val suggester: PhraseSuggester = phraseSuggester(name = "phrase", field = Document.stringField, text = "quikc brown fox")
```

If you want to change the `analyzer`, `confidence`, `gram_size`, `max_errors`, `real_word_error_likelihood`, `separator` or `size`, you can use the methods of the same name.
If you want the corrected terms of each option to be highlighted, you can use the `highlight` method:
```scala
val suggesterWithOptions: PhraseSuggester =
  phraseSuggester(name = "phrase", field = "stringField.trigram", text = "quikc brown fox")
    .confidence(0.0)
    .gramSize(3)
    .highlight(preTag = "<em>", postTag = "</em>")
    .maxErrors(2.0)
    .size(1)
```

## Completion suggester

The `completion` suggester suggests values of a field mapped as `completion` that start with the given prefix, which makes it suitable for autocomplete.
You can create a `completion` suggester using the `completionSuggester` method this way:
```scala
import zio.elasticsearch.suggester.CompletionSuggester

val suggester: CompletionSuggester = completionSuggester(name = "autocomplete", field = "stringField.completion", prefix = "qui")
```

If you want to change the `size` or `skip_duplicates`, you can use the methods of the same name.
If you want to also suggest completions of prefixes that are similar to the given one, you can use the `fuzziness` method:
```scala
import zio.elasticsearch.query.Fuzziness

val suggesterWithOptions: CompletionSuggester =
  completionSuggester(name = "autocomplete", field = "stringField.completion", prefix = "qiu")
    .fuzziness(Fuzziness.Auto)
    .size(5)
    .skipDuplicates(true)
```

## Using suggesters

Suggesters can be added to the [`Search` and `SearchAndAggregate`](https://lambdaworks.github.io/zio-elasticsearch/overview/requests/elastic_request_search) requests using the `suggest` method, which takes one or more suggesters:
```scala
import zio.elasticsearch._
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.ElasticRequest.{search, SearchRequest}

val request: SearchRequest =
  search(selectors = IndexName("index"), query = matchAll)
    .size(0)
    .suggest(
      termSuggester(name = "spelling", field = Document.stringField, text = "quikc brwn fox"),
      completionSuggester(name = "autocomplete", field = "stringField.completion", prefix = "qui")
    )
```

If you only need the suggestions, set the `size` of the request to `0`, so that no search hits are returned.
Suggesters are left out when the request is [streamed](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_streaming), since a stream produces only the found documents.

## Reading suggestions

The suggestions of a suggester can be read with the `suggestion` method (by the name of the suggester), and the suggestions of all suggesters with the `suggestions` method:
```scala
import zio._
import zio.elasticsearch.result.Suggestion

val spelling: RIO[Elasticsearch, Option[Chunk[Suggestion]]] =
  Elasticsearch.execute(request).suggestion("spelling")

val allSuggestions: RIO[Elasticsearch, Map[String, Chunk[Suggestion]]] =
  Elasticsearch.execute(request).suggestions
```

A `Suggestion` is an entry of the result of a suggester.
The `term` suggester returns an entry for each term of the text, while the `phrase` and `completion` suggesters return a single entry for the whole text.
Each entry contains the `text` it was made for, its `offset` and `length` in the given text, and the suggested `options`, best first.
Each option has the suggested `text` and its `score`, and, depending on the type of the suggester, more information:
- `TermSuggestOption` has the number of documents that contain the suggested term (`freq`).
- `PhraseSuggestOption` has the `highlighted` text, if highlighting was requested.
- `CompletionSuggestOption` has the `index` and the `id` of the document it was suggested from, and its `source`, which can be decoded with `documentAs`.

```scala
import zio.elasticsearch.result.CompletionSuggestOption

val corrections: RIO[Elasticsearch, Chunk[(String, Chunk[String])]] =
  spelling.map(_.getOrElse(Chunk.empty).map(entry => entry.text -> entry.options.map(_.text)))

val completedDocuments: RIO[Elasticsearch, Chunk[Document]] =
  Elasticsearch
    .execute(request)
    .suggestion("autocomplete")
    .map(_.getOrElse(Chunk.empty).flatMap(_.options).collect { case option: CompletionSuggestOption => option })
    .flatMap(options => ZIO.foreach(options)(option => ZIO.fromEither(option.documentAs[Document])))
```

You can find more information about suggesters [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/search-suggesters.html).
