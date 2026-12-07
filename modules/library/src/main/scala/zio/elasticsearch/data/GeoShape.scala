/*
 * Copyright 2022 LambdaWorks
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zio.elasticsearch.data

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive._
import zio.elasticsearch.query.Distance
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj}

/**
 * A shape used by the [[zio.elasticsearch.query.GeoShapeQuery]], written as GeoJSON (or as the Elasticsearch `envelope`
 * and `circle` extensions).
 *
 * Points are given as [[zio.elasticsearch.data.GeoPoint]] (latitude, longitude) and are written to GeoJSON in its
 * longitude, latitude order.
 */
sealed trait GeoShape {
  private[elasticsearch] def toJson: Json
}

object GeoShape {

  /**
   * A circle with the given center and radius.
   */
  final case class Circle(center: GeoPoint, radius: Distance) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "circle".toJson, "coordinates" -> coordinates(center), "radius" -> radius.toString.toJson)
  }

  /**
   * A bounding rectangle given by its top-left and bottom-right corners.
   */
  final case class Envelope(topLeft: GeoPoint, bottomRight: GeoPoint) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "envelope".toJson, "coordinates" -> Arr(coordinates(topLeft), coordinates(bottomRight)))
  }

  /**
   * A line through two or more points.
   */
  final case class LineString(points: Chunk[GeoPoint]) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "linestring".toJson, "coordinates" -> Arr(points.map(coordinates)))
  }

  /**
   * Several polygons.
   */
  final case class MultiPolygon(polygons: Chunk[Polygon]) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "multipolygon".toJson, "coordinates" -> Arr(polygons.map(_.rings)))
  }

  /**
   * A single point.
   */
  final case class Point(point: GeoPoint) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "point".toJson, "coordinates" -> coordinates(point))
  }

  /**
   * A polygon given by its outer ring and optional holes. A ring whose last point differs from its first one is closed
   * by repeating the first point.
   */
  final case class Polygon(exterior: Chunk[GeoPoint], holes: Chunk[Chunk[GeoPoint]] = Chunk.empty) extends GeoShape {
    private[elasticsearch] def toJson: Json =
      Obj("type" -> "polygon".toJson, "coordinates" -> rings)

    private[data] def rings: Arr =
      Arr((exterior +: holes).map(ring => Arr(close(ring).map(coordinates))))
  }

  private def close(ring: Chunk[GeoPoint]): Chunk[GeoPoint] =
    if (ring.nonEmpty && ring.head != ring.last) ring :+ ring.head else ring

  private def coordinates(point: GeoPoint): Arr =
    Arr(point.lon.toJson, point.lat.toJson)
}
