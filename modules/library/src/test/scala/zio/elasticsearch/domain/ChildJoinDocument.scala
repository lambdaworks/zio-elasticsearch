package zio.elasticsearch.domain

import zio.schema.{DeriveSchema, Schema}

/**
 * A child document in an index with a `join` field, joined to the parent document with ID `relation.parent`.
 */
final case class ChildJoinDocument(text: String, relation: JoinRelation)

object ChildJoinDocument {
  implicit val schema: Schema.CaseClass2[String, JoinRelation, ChildJoinDocument] = DeriveSchema.gen[ChildJoinDocument]
}
