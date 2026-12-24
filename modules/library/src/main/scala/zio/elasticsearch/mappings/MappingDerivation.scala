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

package zio.elasticsearch.mappings

import zio.Chunk
import zio.elasticsearch.ElasticMapping._
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.result.MappingDerivationException
import zio.schema.annotation.simpleEnum
import zio.schema.{Schema, StandardType}

import scala.annotation.tailrec

/**
 * Derives a [[Mapping]] from the JSON that the `Schema` of a document encodes to. Every step returns either all of the
 * problems found or the result, so that they can be reported together.
 */
private[mappings] object MappingDerivation {

  /**
   * The default value of `index.mapping.depth.limit`.
   */
  private final val MaxDepth = 20

  /**
   * How many levels of fields are compared to tell a recursive type from a generic one that is nested in itself, such
   * as `Box[Box[Int]]`.
   */
  private final val ComparedLevels = 4

  /**
   * How many wrappers (collections, optional values, transformations) of a value are removed before its type is
   * considered to have no end, such as a collection of itself.
   */
  private final val MaxWrappers = 100

  def derive[A](schema: Schema[A], overrides: Chunk[Property]): Either[MappingDerivationException, Mapping] =
    (resolve(schema) match {
      case record: Schema.Record[_] =>
        deriveProperties(record, overrides, path = "", parents = Nil, onlyOverridden = false)
      case _ =>
        Left(Chunk("the document type must be a case class or another record"))
    }) match {
      case Left(problems) =>
        Left(MappingDerivationException(s"Could not derive the mapping from the schema: ${problems.mkString("; ")}"))
      case Right(properties) =>
        Right(MappingOptions(properties = properties, dynamic = None))
    }

  /**
   * Derives the properties of a record.
   *
   * @param overrides
   *   the overrides of the fields of the record, named relative to it
   * @param onlyOverridden
   *   whether to skip the fields without overrides, which ends the derivation of recursive types
   */
  private def deriveProperties(
    record: Schema.Record[_],
    overrides: Chunk[Property],
    path: String,
    parents: List[Schema.Record[_]],
    onlyOverridden: Boolean
  ): Either[Chunk[String], Chunk[Property]] = {
    val fields: Chunk[Schema.Field[_, _]] = Chunk.fromIterable[Schema.Field[_, _]](record.fields).filterNot(_.transient)
    val names                             = fields.map(_.fieldName)

    // names set with `@fieldName` can contain dots, so an override can match the paths of several fields
    val targets: Chunk[(Property, Option[String])] =
      overrides.map { property =>
        property ->
          names
            .find(_ == property.name)
            .orElse(names.filter(name => property.name.startsWith(s"$name.")).sortBy(-_.length).headOption)
      }
    val unknown = targets.collect { case (property, None) => property }
    val derived =
      fields.map(field => field -> targets.collect { case (property, Some(field.fieldName)) => property }).collect {
        case (field, fieldOverrides) if !onlyOverridden || fieldOverrides.nonEmpty =>
          val name = field.fieldName
          val own  = fieldOverrides.filter(_.name == name).lastOption

          deriveProperty(
            name = name,
            schema = field.schema,
            own = own,
            inner = fieldOverrides.flatMap {
              case property if property.name != name =>
                Chunk(Property.rename(property, property.name.stripPrefix(s"$name.")))
              case property if own.exists(_ eq property) => ownProperties(property)
              case _                                     => Chunk.empty
            },
            path = path + name,
            parents = record :: parents
          )
      }
    val problems =
      derived.collect { case Left(problems) => problems }.flatten ++ unknownOverrides(unknown, path)

    if (problems.isEmpty) Right(derived.collect { case Right(property) => property }) else Left(problems)
  }

  private def ownProperties(property: Property): Chunk[Property] =
    property match {
      case property: NestedPropertyOptions => property.properties
      case property: ObjectPropertyOptions => property.properties
      case _                               => Chunk.empty
    }

  /**
   * Derives the property of a field.
   *
   * @param own
   *   the override of the field itself
   * @param inner
   *   the overrides of the fields inside it, named relative to it, including the properties of `own`
   */
  private def deriveProperty(
    name: String,
    schema: Schema[_],
    own: Option[Property],
    inner: Chunk[Property],
    path: String,
    parents: List[Schema.Record[_]]
  ): Either[Chunk[String], Property] = {
    val element = elementSchema(schema)

    def withProperties(create: Chunk[Property] => Property): Either[Chunk[String], Property] =
      element match {
        case record: Schema.Record[_] =>
          deriveProperties(record, inner, s"$path.", parents, onlyOverridden = isRecursive(record, parents)).map(create)
        // encoded as single values, so there are no fields inside of them
        case _: Schema.Primitive[_] =>
          leaf(create(inner))
        case enum0: Schema.Enum[_] if isSimpleEnum(enum0) =>
          leaf(create(inner))
        case _ =>
          Right(create(inner))
      }

    def leaf(property: Property): Either[Chunk[String], Property] =
      if (inner.isEmpty) Right(property) else Left(unknownOverrides(inner, s"$path."))

    own match {
      case Some(property: ObjectPropertyOptions) =>
        withProperties(properties => property.copy(name = name, properties = properties))
      case Some(property: NestedPropertyOptions) =>
        withProperties(properties => property.copy(name = name, properties = properties))
      case Some(property) =>
        leaf(Property.rename(property, name))
      case None =>
        element match {
          case record: Schema.Record[_] if record.id == GeoPoint.schema.id =>
            leaf(geoPointProperty(name))
          case record: Schema.Record[_] if isRecursive(record, parents) =>
            Left(Chunk(s"`$path` has a recursive or too deeply nested type and must be overridden"))
          case _: Schema.Record[_] =>
            withProperties(properties => objectProperty(name, properties: _*))
          case enum0: Schema.Enum[_] if isSimpleEnum(enum0) =>
            leaf(keywordProperty(name))
          case Schema.Primitive(standardType, _) =>
            primitiveProperty(name, standardType) match {
              case Some(property) => leaf(property)
              case None           => Left(Chunk(unsupported(path, standardType.tag)))
            }
          case other =>
            Left(Chunk(unsupported(path, describe(other))))
        }
    }
  }

  private def primitiveProperty(name: String, standardType: StandardType[_]): Option[Property] =
    standardType match {
      case StandardType.StringType =>
        Some(textProperty(name).fields(keywordProperty("keyword").ignoreAbove(256)))
      case StandardType.BoolType => Some(booleanProperty(name))
      // binary values are encoded as arrays of bytes
      case StandardType.ByteType | StandardType.BinaryType       => Some(byteProperty(name))
      case StandardType.ShortType                                => Some(shortProperty(name))
      case StandardType.IntType                                  => Some(integerProperty(name))
      case StandardType.LongType | StandardType.BigIntegerType   => Some(longProperty(name))
      case StandardType.FloatType                                => Some(floatProperty(name))
      case StandardType.DoubleType | StandardType.BigDecimalType => Some(doubleProperty(name))
      case StandardType.InstantType | StandardType.LocalDateType | StandardType.LocalDateTimeType |
          StandardType.OffsetDateTimeType =>
        Some(dateProperty(name))
      // `ZonedDateTime` is encoded with its zone ID, which the default format of `date` fields does not accept
      case StandardType.UnitType | StandardType.ZonedDateTimeType => None
      // all other types are encoded as strings that are not full text
      case _ => Some(keywordProperty(name))
    }

  private def isSimpleEnum(enum0: Schema.Enum[_]): Boolean =
    enum0.annotations.exists(_.isInstanceOf[simpleEnum])

  private def isRecursive(record: Schema.Record[_], parents: List[Schema.Record[_]]): Boolean =
    parents.size >= MaxDepth || parents.exists(isSameType(record, _, ComparedLevels))

  /**
   * Schemas cannot be compared only by reference, because an `implicit def` creates a new one at every level of a
   * recursive type, nor only by their IDs, which do not contain type arguments.
   */
  private def isSameType(first: Schema[_], second: Schema[_], levels: Int): Boolean =
    (first eq second) || ((first, second) match {
      case (first: Schema.Record[_], second: Schema.Record[_]) =>
        first.id == second.id && (levels == 0 || {
          val firstFields  = Chunk.fromIterable(first.fields)
          val secondFields = Chunk.fromIterable(second.fields)

          firstFields.map(_.fieldName) == secondFields.map(_.fieldName) &&
          firstFields.zip(secondFields).forall { case (firstField, secondField) =>
            isSameType(elementSchema(firstField.schema), elementSchema(secondField.schema), levels - 1)
          }
        })
      case (first: Schema.Enum[_], second: Schema.Enum[_])           => first.id == second.id
      case (Schema.Primitive(first, _), Schema.Primitive(second, _)) => first == second
      case _                                                         => first.getClass == second.getClass
    })

  private def resolve(schema: Schema[_]): Schema[_] =
    unwrap(schema, collections = false, remaining = MaxWrappers)

  /**
   * Elasticsearch has no array or optional types, so such fields are mapped as their elements.
   */
  private def elementSchema(schema: Schema[_]): Schema[_] =
    unwrap(schema, collections = true, remaining = MaxWrappers)

  @tailrec
  private def unwrap(schema: Schema[_], collections: Boolean, remaining: Int): Schema[_] =
    schema match {
      case _ if remaining == 0 =>
        Schema.Fail[Any]("recursive")
      case lazy0: Schema.Lazy[_] =>
        unwrap(lazy0.schema, collections, remaining - 1)
      case transform: Schema.Transform[_, _, _] =>
        // annotations of a transformed schema apply to the underlying one when it is encoded
        val annotated =
          transform.annotations.foldLeft[Schema[_]](transform.schema)((acc, value) => acc.annotate(value))
        unwrap(annotated, collections, remaining - 1)
      case optional: Schema.Optional[_] if collections =>
        unwrap(optional.schema, collections, remaining - 1)
      case sequence: Schema.Sequence[_, _, _] if collections =>
        unwrap(sequence.elementSchema, collections, remaining - 1)
      case sequence: Schema.NonEmptySequence[_, _, _] if collections =>
        unwrap(sequence.elementSchema, collections, remaining - 1)
      case set: Schema.Set[_] if collections =>
        unwrap(set.elementSchema, collections, remaining - 1)
      case other =>
        other
    }

  private def describe(schema: Schema[_]): String =
    schema match {
      case _: Schema.Map[_, _] | _: Schema.NonEmptyMap[_, _] => "map"
      case _: Schema.Either[_, _]                            => "either"
      case _: Schema.Fallback[_, _]                          => "fallback"
      case _: Schema.Tuple2[_, _]                            => "tuple"
      case enum0: Schema.Enum[_]                             => s"enum ${enum0.id.name}"
      case _: Schema.Dynamic                                 => "dynamic"
      case Schema.Fail(message, _)                           => message
      case _                                                 => "unknown"
    }

  private def unsupported(path: String, `type`: String): String =
    s"`$path` has a type without a default mapping (${`type`}) and must be overridden"

  private def unknownOverrides(overrides: Chunk[Property], path: String): Chunk[String] =
    overrides.map(property => s"the override `$path${property.name}` does not match any derived field")
}
