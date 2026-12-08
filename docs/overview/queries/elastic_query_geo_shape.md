---
id: elastic_query_geo_shape
title: "Geo-shape Query"
description: "How to match geo points and shapes against a polygon, envelope, circle or an indexed shape with the Elasticsearch Geo-shape query in ZIO Elasticsearch."
---

The `GeoShape` query matches documents whose `geo_shape` or `geo_point` field relates to a query shape, for example lies within a polygon or intersects a circle.

To use the `GeoShape` query, import the following:
```scala
import zio.elasticsearch.data.GeoShape
import zio.elasticsearch.query.GeoShapeQuery
import zio.elasticsearch.ElasticQuery._
```

Shapes are given with `GeoPoint(lat, lon)` values. The supported shapes are:
```scala
import zio.Chunk
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.query.{Distance, DistanceUnit}

val point: GeoShape        = GeoShape.Point(GeoPoint(40.73, -74.1))
val envelope: GeoShape     = GeoShape.Envelope(topLeft = GeoPoint(40.73, -74.1), bottomRight = GeoPoint(40.01, -71.12))
val lineString: GeoShape   = GeoShape.LineString(Chunk(GeoPoint(40.73, -74.1), GeoPoint(40.01, -71.12)))
val circle: GeoShape       = GeoShape.Circle(center = GeoPoint(40.73, -74.1), radius = Distance(10, DistanceUnit.Kilometers))
val polygon: GeoShape.Polygon =
  GeoShape.Polygon(
    exterior = Chunk(GeoPoint(40, -75), GeoPoint(40, -70), GeoPoint(45, -70), GeoPoint(45, -75)),
    holes = Chunk(Chunk(GeoPoint(41, -74), GeoPoint(41, -73), GeoPoint(42, -73)))
  )
val multiPolygon: GeoShape = GeoShape.MultiPolygon(Chunk(polygon))
```

A polygon ring doesn't need to repeat its first point at the end; it is closed automatically.

You can create a [type-safe](https://lambdaworks.github.io/zio-elasticsearch/overview/overview_zio_prelude_schema) `GeoShape` query using typed document fields like this:
```scala
val query: GeoShapeQuery[Document] = geoShape(field = Document.location, shape = polygon)
```

You can create a `GeoShape` query using the `geoShape` method with a field name:
```scala
val query: GeoShapeQuery[Any] = geoShape(field = "location", shape = polygon)
```

Instead of an inline shape, you can use a shape stored in another document with `IndexedShape`:
```scala
import zio.elasticsearch.{DocumentId, IndexName, Routing}
import zio.elasticsearch.data.IndexedShape

val queryWithIndexedShape: GeoShapeQuery[Any] =
  geoShape(
    field = "location",
    indexedShape = IndexedShape(index = IndexName("shapes"), id = DocumentId("deu"))
      .path("geometry")
      .routing(Routing("routing"))
  )
```

If you want to change how document shapes relate to the query shape (`intersects` by default), you can use the `relation` method:
```scala
import zio.elasticsearch.query.GeoShapeRelation

val queryWithRelation: GeoShapeQuery[Any] =
  geoShape(field = "location", shape = polygon).relation(GeoShapeRelation.Within)
```

If you want to `boost` the relevance score of the query, you can use the `boost` method:
```scala
val queryWithBoost: GeoShapeQuery[Any] = geoShape(field = "location", shape = polygon).boost(value = 1.5)
```

To ignore unmapped fields (fields that do not exist in the mapping), use the `ignoreUnmapped` method:
```scala
val queryWithIgnoreUnmapped: GeoShapeQuery[Any] = geoShape(field = "location", shape = polygon).ignoreUnmappedTrue
```

If you want to specify a query name, you can use the `name` method:
```scala
val queryWithName: GeoShapeQuery[Any] = geoShape(field = "location", shape = polygon).name(value = "name")
```

You can find more information about `GeoShape` query [here](https://www.elastic.co/docs/reference/query-languages/query-dsl/query-dsl-geo-shape-query).
