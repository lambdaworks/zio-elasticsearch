package zio.elasticsearch.domain

import zio.schema.{DeriveSchema, Schema}

/**
 * A document with a `geo_shape` field, written as WKT (e.g. `"POLYGON ((0 0, 10 0, 10 10, 0 10, 0 0))"`).
 */
final case class ShapeDocument(shape: String)

object ShapeDocument {
  implicit val schema: Schema.CaseClass1[String, ShapeDocument] = DeriveSchema.gen[ShapeDocument]
}
