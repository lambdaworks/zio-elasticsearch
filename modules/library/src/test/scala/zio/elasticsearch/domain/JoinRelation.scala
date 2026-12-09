package zio.elasticsearch.domain

import zio.schema.{DeriveSchema, Schema}

/**
 * The value of a `join` field of a child document: the name of its relation and the ID of its parent document.
 */
final case class JoinRelation(name: String, parent: String)

object JoinRelation {
  implicit val schema: Schema.CaseClass2[String, String, JoinRelation] = DeriveSchema.gen[JoinRelation]
}
