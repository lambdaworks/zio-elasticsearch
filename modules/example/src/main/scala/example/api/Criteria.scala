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

package example.api

import zio.Chunk
import zio.schema.{DeriveSchema, Schema}

import java.time.LocalDateTime

sealed trait Criteria

object Criteria {
  implicit val schema: Schema[Criteria] = DeriveSchema.gen[Criteria]
}

final case class CompoundCriteria(operator: CompoundOperator, filters: Chunk[Criteria]) extends Criteria

final case class DateCriteria(field: DateFilter, operator: FilterOperator, value: LocalDateTime) extends Criteria

final case class IntCriteria(field: IntFilter, operator: FilterOperator, value: Int) extends Criteria

final case class StringCriteria(field: StringFilter, operator: StringFilterOperator, value: String) extends Criteria

sealed trait CompoundOperator

object CompoundOperator {
  case object And extends CompoundOperator
  case object Not extends CompoundOperator
  case object Or  extends CompoundOperator
}

sealed trait FilterOperator

object FilterOperator {
  case object GreaterThan extends FilterOperator
  case object LessThan    extends FilterOperator
  case object EqualTo     extends FilterOperator
}

sealed trait StringFilterOperator

object StringFilterOperator {
  case object Contains   extends StringFilterOperator
  case object StartsWith extends StringFilterOperator
  case object Pattern    extends StringFilterOperator
}

sealed trait DateFilter

case object LastCommitAt extends DateFilter

sealed trait IntFilter

object IntFilter {
  case object Stars extends IntFilter

  case object Forks extends IntFilter
}

sealed trait StringFilter

object StringFilter {
  case object Id extends StringFilter

  case object Organization extends StringFilter

  case object Name extends StringFilter

  case object Url extends StringFilter

  case object Description extends StringFilter

  case object Language extends StringFilter
}
