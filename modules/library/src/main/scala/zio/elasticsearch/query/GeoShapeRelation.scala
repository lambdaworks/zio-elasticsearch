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

package zio.elasticsearch.query

/**
 * The spatial relation used by the [[zio.elasticsearch.query.GeoShapeQuery]] to match documents against the query
 * shape.
 */
sealed trait GeoShapeRelation

object GeoShapeRelation {

  /** Matches documents whose shape contains the query shape. */
  case object Contains extends GeoShapeRelation {
    override def toString: String = "contains"
  }

  /** Matches documents whose shape has nothing in common with the query shape. */
  case object Disjoint extends GeoShapeRelation {
    override def toString: String = "disjoint"
  }

  /** Matches documents whose shape intersects the query shape. This is the Elasticsearch default. */
  case object Intersects extends GeoShapeRelation {
    override def toString: String = "intersects"
  }

  /** Matches documents whose shape is within the query shape. */
  case object Within extends GeoShapeRelation {
    override def toString: String = "within"
  }
}
