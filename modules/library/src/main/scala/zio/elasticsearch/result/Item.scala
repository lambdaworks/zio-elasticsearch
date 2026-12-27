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

package zio.elasticsearch.result

import zio.Chunk
import zio.elasticsearch.executor.response.Hit
import zio.elasticsearch.{DocumentId, Field, Routing}
import zio.json.DecoderOps
import zio.json.ast.{Json, JsonCursor}
import zio.prelude.Validation
import zio.schema.Schema
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}

/**
 * A document returned by Elasticsearch, together with its metadata.
 *
 * @param raw
 *   the source of the document, or JSON `null` if Elasticsearch did not return it (e.g. `_source` is disabled)
 * @param index
 *   the name of the index that contains the document
 * @param id
 *   the ID of the document
 * @param highlight
 *   the highlighted fragments of the document, if highlighting was requested
 * @param sort
 *   the sort values of the document, if the search was sorted
 * @param score
 *   the relevance score of the document, if Elasticsearch computed one (e.g. not for sorted searches)
 * @param version
 *   the version of the document, if Elasticsearch returned it (e.g. always for `getById`)
 * @param seqNo
 *   the sequence number of the document, if Elasticsearch returned it, used for optimistic concurrency control
 * @param primaryTerm
 *   the primary term of the document, if Elasticsearch returned it, used for optimistic concurrency control
 * @param routing
 *   the custom routing value of the document, if it was indexed with one
 * @param explanation
 *   the explanation of how the score of the document was computed, if the search was executed with `explain`
 * @param matchedQueries
 *   the names of the named queries that the document matched, or empty if it did not match any. The names of queries
 *   inside a `nested` query are not included, they are available only on its inner hits.
 */
final case class Item(
  raw: Json,
  index: String,
  id: DocumentId,
  highlight: Option[Json] = None,
  private val innerHits: Map[String, Chunk[Hit]] = Map.empty,
  sort: Option[Json] = None,
  score: Option[Double] = None,
  version: Option[Long] = None,
  seqNo: Option[Long] = None,
  primaryTerm: Option[Long] = None,
  routing: Option[Routing] = None,
  explanation: Option[Json] = None,
  matchedQueries: Chunk[String] = Chunk.empty
) {

  def documentAs[A](implicit schema: Schema[A]): Either[DecodingException, A] =
    raw match {
      case Json.Null => Left(DecodingException(s"Document [$index/$id] was found, but its _source is not available"))
      case _         =>
        JsonDecoder.decode(schema, raw.toString, JsonCodecConfig.default).left.map(e => DecodingException(e.message))
    }

  lazy val highlights: Option[Map[String, Chunk[String]]] = highlight.flatMap { json =>
    json.toString.fromJson[Map[String, Chunk[String]]].toOption
  }

  def highlight(field: Field[_, _]): Option[Chunk[String]] =
    highlight(field.toString)

  def highlight(field: String): Option[Chunk[String]] =
    highlight.flatMap(_.get(JsonCursor.field(field)).toOption).flatMap(_.toString.fromJson[Chunk[String]].toOption)

  def innerHit(name: String): Option[Chunk[Item]] =
    innerHits.get(name).map(_.map(hit => Item.fromHit(hit, innerHits = Map.empty)))

  def innerHitAs[A](name: String)(implicit schema: Schema[A]): Either[DecodingException, Chunk[A]] =
    for {
      innerHitItems <- innerHit(name).toRight(DecodingException(s"Could not find inner hits with name $name"))
      innerHits     <-
        Validation
          .validateAll(innerHitItems.map(item => Validation.fromEither(item.documentAs[A]).mapError(_.message)))
          .toEitherWith(errors =>
            DecodingException(s"Could not parse all documents successfully: ${errors.mkString(", ")}")
          )
    } yield innerHits
}

object Item {

  private[elasticsearch] def fromHit(hit: Hit, innerHits: Map[String, Chunk[Hit]]): Item =
    Item(
      raw = hit.source,
      index = hit.index,
      id = DocumentId(hit.id),
      highlight = hit.highlight,
      innerHits = innerHits,
      sort = hit.sort,
      score = hit.score,
      version = hit.version,
      seqNo = hit.seqNo,
      primaryTerm = hit.primaryTerm,
      routing = toRouting(hit.routing),
      explanation = hit.explanation,
      matchedQueries = hit.matchedQueries.getOrElse(Chunk.empty)
    )

  private[elasticsearch] def toRouting(value: Option[String]): Option[Routing] =
    value.flatMap(Routing.make(_).toOption)
}
