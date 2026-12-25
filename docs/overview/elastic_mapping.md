---
id: overview_elastic_mapping
title: "Mappings and Settings"
description: "How to describe Elasticsearch index mappings and index settings with the typed Mapping and IndexSettings DSL in ZIO Elasticsearch."
---

The mapping of an index describes its fields (properties) and how they are indexed, while its settings configure the index itself, such as its number of replicas or how often it is refreshed.
Both can be described with typed values, used when [creating an index](requests/elastic_request_create_index.md), [updating mappings](requests/elastic_request_put_mapping.md) or [updating settings](requests/elastic_request_update_settings.md).
Every request that accepts a typed mapping or typed settings also accepts them as JSON, for the parts of the Elasticsearch API that the DSL does not cover.

## Mapping

A mapping is described with the `Mapping` data type, which can be constructed from the DSL methods found under the following import:
```scala
import zio.elasticsearch.ElasticMapping._
```

You can create a `Mapping` from one or more properties using the `mapping` method:
```scala
import zio.elasticsearch.mappings.Mapping

val userMapping: Mapping =
  mapping(
    keywordProperty("id"),
    textProperty("name"),
    integerProperty("age"),
    dateProperty("registeredAt").format("yyyy-MM-dd")
  )
```

Properties can also be created from [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) fields:
```scala
val typeSafeMapping: Mapping = mapping(keywordProperty(User.id), textProperty(User.name), integerProperty(User.age))
```

You can choose how fields of a document that are not in the mapping are handled with `dynamic`:
```scala
import zio.elasticsearch.mappings.DynamicMapping

val strictMapping: Mapping = mapping(keywordProperty("id")).dynamic(DynamicMapping.Strict)
```

`DynamicMapping` can be `True` (the default, new fields are added to the mapping), `False` (new fields are kept in `_source` but not indexed), `Strict` (documents with new fields are rejected) or `Runtime` (new fields are added as runtime fields, Elasticsearch 7.11 or newer).

### Properties

The following properties are available:

| DSL method                                | Elasticsearch type                                    | Parameters                                                                     |
|-------------------------------------------|-------------------------------------------------------|--------------------------------------------------------------------------------|
| `booleanProperty`                         | `boolean`                                             | `docValues`, `index`, `store`                                                  |
| `byteProperty`, `shortProperty`, `integerProperty`, `longProperty`, `floatProperty`, `doubleProperty` | `byte`, `short`, `integer`, `long`, `float`, `double` | `docValues`, `index`, `store` |
| `dateProperty`                            | `date`                                                | `docValues`, `format`, `index`, `store`                                        |
| `denseVectorProperty(field, dims)`        | `dense_vector`                                        |                                                                                |
| `geoPointProperty`                        | `geo_point`                                           | `docValues`, `index`, `store`                                                  |
| `geoShapeProperty`                        | `geo_shape`                                           |                                                                                |
| `keywordProperty`                         | `keyword`                                             | `docValues`, `fields`, `ignoreAbove`, `index`, `normalizer`, `store`           |
| `nestedProperty(field, properties*)`      | `nested`                                              | `dynamic`                                                                      |
| `objectProperty(field, properties*)`      | `object`                                              | `dynamic`                                                                      |
| `textProperty`                            | `text`                                                | `analyzer`, `fields`, `index`, `searchAnalyzer`, `store`                       |

For example:
```scala
val keyword = keywordProperty("tag").ignoreAbove(256).normalizer("lowercase")
val text    = textProperty("description").analyzer("english").searchAnalyzer("standard")
val number  = longProperty("views").index(false)
```

When several properties have the same name, the last one wins. Properties of `object` and `nested` fields are named relative to the field they belong to, so type-safe fields used inside them should be fields of the inner type:
```scala
val addresses =
  nestedProperty(
    "addresses",
    keywordProperty("city"),
    objectProperty("location", geoPointProperty("point"))
  )
```

Multi-fields index the same value in other ways. They are added to `keyword` and `text` properties with `fields`, and are searched as `field.name`. Any property except `object`, `nested`, `dense_vector` and `geo_shape` ones can be a multi-field, but a multi-field cannot have multi-fields of its own, so a property that `fields` was called on cannot be passed to `fields`:
```scala
// `title` can be searched as text, and `title.raw` as a keyword
val title = textProperty("title").fields(keywordProperty("raw"))

// does not compile: the `raw` multi-field has multi-fields of its own
// val invalid = textProperty("title").fields(keywordProperty("raw").fields(keywordProperty("lower")))
```

### Deriving a mapping from a schema

Instead of writing the mapping of a document by hand, you can derive it from the document's `Schema` with `Mapping.fromSchema`:
```scala
import zio.elasticsearch.mappings.Mapping
import zio.elasticsearch.result.MappingDerivationException

val derived: Either[MappingDerivationException, Mapping] = Mapping.fromSchema[User]()
```

Fields are mapped by their type, based on how the document is encoded to JSON:

| Scala type                                                                 | Elasticsearch type                                                    |
|----------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `String`                                                                   | `text`, with a `keyword` multi-field that has `ignore_above` of `256` |
| `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Float`, `Double`               | `boolean`, `byte`, `short`, `integer`, `long`, `float`, `double`      |
| `BigInt`, `BigDecimal`                                                     | `long`, `double`                                                      |
| `Instant`, `LocalDate`, `LocalDateTime`, `OffsetDateTime`                  | `date`                                                                |
| `UUID`, `Char`, other date and time types, enumerations of case objects    | `keyword`                                                             |
| `GeoPoint`                                                                 | `geo_point`                                                           |
| case classes                                                               | `object`                                                              |
| `Option`, `List`, `Set`, `Chunk` and other sequences                       | the type of their elements                                            |
| `Map`, `Either`, tuples, enumerations with data, recursive types, `ZonedDateTime` | none, must be overridden                                       |

`BigInt` values are encoded as plain numbers, and Elasticsearch rejects documents with values outside of the `long` range in a `long` field. If you expect such values, override the field, for example with `keywordProperty`.

Names set with `@fieldName` are used, and fields annotated with `@transientField` are skipped.

To map some fields differently, pass their properties to `fromSchema`. They are matched to the fields of the document by their paths, so you can use the same type-safe fields as in queries:
```scala
val withOverrides: Either[MappingDerivationException, Mapping] =
  Mapping.fromSchema[User](
    keywordProperty(User.email),
    textProperty(User.address / Address.street).analyzer("english")
  )
```

An `object` or `nested` property keeps the derived properties of the field, and its own properties override them. This is also how to override fields of the elements of a collection:
```scala
// `orders` is a `List[Order]`: all fields of `Order` are mapped, `Order.code` as a keyword
val withNested: Either[MappingDerivationException, Mapping] =
  Mapping.fromSchema[Customer](nestedProperty(Customer.orders, keywordProperty(Order.code)))
```

If a field has a type without a default mapping and is not overridden, or an override does not match any field, the result is a `MappingDerivationException` that lists all such fields. For example, a `Map` can be mapped as an object with dynamic properties, and a `ZonedDateTime`, which is encoded with its zone ID (`2020-01-01T10:15:30+01:00[Europe/Paris]`), as a `keyword`:
```scala
val mapped: Either[MappingDerivationException, Mapping] =
  Mapping.fromSchema[Event](objectProperty(Event.attributes), keywordProperty(Event.createdAt))
```

For a recursive type, an `object` or `nested` override ends the recursion: only the properties passed to it are mapped.

## Settings

Index settings are described with the `IndexSettings` data type, built from `IndexSettings.empty`:
```scala
import zio._
import zio.elasticsearch.request.IndexSettings

val settings: IndexSettings =
  IndexSettings.empty
    .numberOfShards(3)
    .numberOfReplicas(1)
    .refreshInterval(30.seconds)
    .maxResultWindow(20000)
```

| Method                  | Elasticsearch setting                                            |
|-------------------------|------------------------------------------------------------------|
| `numberOfShards(n)`     | `index.number_of_shards` (static, can only be set at creation)   |
| `numberOfReplicas(n)`   | `index.number_of_replicas`                                       |
| `refreshInterval(d)`    | `index.refresh_interval` (a negative interval disables refresh)  |
| `disableRefresh`        | `index.refresh_interval` set to `-1`                             |
| `maxResultWindow(n)`    | `index.max_result_window`                                        |
| `setting(name, value)`  | any other setting, for example `index.blocks.write`              |

Disabling the periodic refresh speeds up the indexing of many documents:
```scala
val bulkLoadSettings: IndexSettings = IndexSettings.empty.disableRefresh.numberOfReplicas(0)
```

Settings without a dedicated method can be set with `setting`. The `index.` prefix is added to names that do not start with it:
```scala
val readOnly: IndexSettings = IndexSettings.empty.setting("index.blocks.write", true)
```

When the same setting is set more than once, the last value wins.
