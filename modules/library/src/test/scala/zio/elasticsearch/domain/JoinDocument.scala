package zio.elasticsearch.domain

import zio.schema.{DeriveSchema, Schema}

/**
 * A parent document in an index with a `join` field, where `relation` is the name of its relation (e.g. `"question"`).
 */
final case class ParentJoinDocument(text: String, relation: String)

object ParentJoinDocument {
  implicit val schema: Schema.CaseClass2[String, String, ParentJoinDocument] = DeriveSchema.gen[ParentJoinDocument]
}

/**
 * A child document in an index with a `join` field, joined to the parent document with ID `relation.parent`.
 */
final case class ChildJoinDocument(text: String, relation: JoinRelation)

object ChildJoinDocument {
  implicit val schema: Schema.CaseClass2[String, JoinRelation, ChildJoinDocument] = DeriveSchema.gen[ChildJoinDocument]
}

final case class JoinRelation(name: String, parent: String)

object JoinRelation {
  implicit val schema: Schema.CaseClass2[String, String, JoinRelation] = DeriveSchema.gen[JoinRelation]
}
