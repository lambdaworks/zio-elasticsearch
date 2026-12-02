package zio.elasticsearch.domain

import zio.elasticsearch.FieldAccessorBuilder
import zio.schema.{DeriveSchema, Schema}

final case class NumericDocument(shortField: Short, bigField: BigInt)

object NumericDocument {
  implicit val schema: Schema.CaseClass2[Short, BigInt, NumericDocument] = DeriveSchema.gen[NumericDocument]

  val (shortField, bigField) = schema.makeAccessors(FieldAccessorBuilder)
}
