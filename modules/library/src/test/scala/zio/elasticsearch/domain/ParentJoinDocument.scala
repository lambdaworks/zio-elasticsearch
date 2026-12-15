package zio.elasticsearch.domain

import zio.schema.{DeriveSchema, Schema}

/**
 * A parent document in an index with a `join` field, where `relation` is the name of its relation (e.g. `"question"`).
 */
final case class ParentJoinDocument(text: String, relation: String)

object ParentJoinDocument {
  implicit val schema: Schema.CaseClass2[String, String, ParentJoinDocument] = DeriveSchema.gen[ParentJoinDocument]
}
