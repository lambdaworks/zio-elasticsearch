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

package zio.elasticsearch.request.options

import zio.Chunk
import zio.elasticsearch.Field
import zio.schema.Schema

private[elasticsearch] trait HasSourceFiltering[R <: HasSourceFiltering[R]] {

  /**
   * Specifies one or more type-safe fields to be excluded in the response of the [[zio.elasticsearch.ElasticRequest]].
   *
   * @param field
   *   a type-safe field to be excluded
   * @param fields
   *   type-safe fields to be excluded
   * @tparam S
   *   document which fields are excluded
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] with specified fields to be excluded.
   */
  final def excludes[S](field: Field[S, _], fields: Field[S, _]*): R =
    withExcluded(field.toString +: Chunk.fromIterable(fields.map(_.toString)))

  /**
   * Specifies one or more fields to be excluded in the response of the [[zio.elasticsearch.ElasticRequest]].
   *
   * @param field
   *   a field to be excluded
   * @param fields
   *   fields to be excluded
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] with specified fields to be excluded.
   */
  final def excludes(field: String, fields: String*): R =
    withExcluded(field +: Chunk.fromIterable(fields))

  /**
   * Specifies one or more type-safe fields to be included in the response of the [[zio.elasticsearch.ElasticRequest]].
   *
   * @param field
   *   a type-safe field to be included
   * @param fields
   *   type-safe fields to be included
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] with specified fields to be included.
   */
  final def includes[S](field: Field[S, _], fields: Field[S, _]*): R =
    withIncluded(field.toString +: Chunk.fromIterable(fields.map(_.toString)))

  /**
   * Specifies one or more fields to be included in the response of the [[zio.elasticsearch.ElasticRequest]].
   *
   * @param field
   *   a field to be included
   * @param fields
   *   fields to be included
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] with specified fields to be included.
   */
  final def includes(field: String, fields: String*): R =
    withIncluded(field +: Chunk.fromIterable(fields))

  /**
   * Specifies fields to be included in the response of the [[zio.elasticsearch.ElasticRequest]] based on the schema of
   * a case class.
   *
   * @tparam A
   *   a case class whose fields will be included in the response
   * @param schema
   *   a record schema of [[A]]
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] with specified fields to be included.
   */
  final def includes[A](implicit schema: Schema.Record[A]): R =
    withIncluded(HasSourceFiltering.getFieldNames(schema))

  /**
   * Adds the given fields to the fields excluded from the response.
   */
  private[elasticsearch] def withExcluded(fields: Chunk[String]): R

  /**
   * Adds the given fields to the fields included in the response.
   */
  private[elasticsearch] def withIncluded(fields: Chunk[String]): R
}

private[elasticsearch] object HasSourceFiltering {

  /**
   * Returns the names of the fields of a record, using the dot notation for the fields of nested records.
   */
  def getFieldNames(schema: Schema.Record[_]): Chunk[String] = {
    def extractInnerSchema(schema: Schema[_]): Schema[_] =
      Schema.force(schema) match {
        case schema: Schema.Sequence[_, _, _] => Schema.force(schema.elementSchema)
        case schema                           => schema
      }

    def loop(schema: Schema.Record[_], prefix: Option[String]): Chunk[String] =
      schema.fields.flatMap { field =>
        extractInnerSchema(field.schema) match {
          case schema: Schema.Record[_] => loop(schema, prefix.map(_ + "." + field.name).orElse(Some(field.name)))
          case _                        => List(prefix.fold[String](field.name)(_ + "." + field.name))
        }
      }

    loop(schema, None)
  }
}
