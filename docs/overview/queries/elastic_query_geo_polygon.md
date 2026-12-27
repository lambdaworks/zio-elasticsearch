---
id: elastic_query_geo_polygon
title: "Geo-polygon Query"
description: "How to match geo points that fall within a polygon with the Elasticsearch Geo-polygon query in ZIO Elasticsearch."
---

A query returning hits that only fall within a polygon of points.

:::caution
Elasticsearch deprecated the `geo_polygon` query in 7.12, and `geoPolygon` is deprecated as well. Use the [`geoShape`](https://lambdaworks.github.io/zio-elasticsearch/overview/queries/elastic_query_geo_shape) query with a `GeoShape.Polygon` instead.
:::

In order to use the `GeoPolygon` query import the following:
```scala
import zio.Chunk
import zio.elasticsearch.query.GeoPolygonQuery
import zio.elasticsearch.ElasticQuery._
```

You can create a `GeoPolygon` query using the `geoPolygon` method with list of coordinates in the following manner:
```scala
val query: GeoPolygonQuery[Any] = geoPolygon(field = "location", coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
```

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `GeoPolygon` query using the `geoPolygon` method with list of coordinates in the following manner:
```scala
val query: GeoPolygonQuery[Document] = geoPolygon(field = Document.location, coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0"))
```

If you want to change the `_name`, you can use `name` method:
```scala
val queryWithName: GeoPolygonQuery[Any] = geoPolygon(field = "location", coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0")).name("name")
```

If you want to change the `validation_method`, you can use `validationMethod` method:
```scala
import zio.elasticsearch.query.ValidationMethod

val queryWithValidationMethod: GeoPolygonQuery[Any] = geoPolygon(field = "location", coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0")).validationMethod(value = ValidationMethod.IgnoreMalformed)
```

If you want to change the `boost`, you can use the `boost` method:
```scala
val queryWithBoost: GeoPolygonQuery[Document] =
  geoPolygon(field = Document.location, coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0")).boost(2.2)
```

If you want to change the `ignore_unmapped`, you can use the `ignoreUnmapped` method:
```scala
val queryWithIgnoreUnmapped: GeoPolygonQuery[Document] =
  geoPolygon(field = Document.location, coordinates = Chunk("0, 0", "0, 90", "90, 90", "90, 0")).ignoreUnmapped(true)
```

You can find more information about `GeoPolygon` query [here](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-geo-polygon-query.html).
