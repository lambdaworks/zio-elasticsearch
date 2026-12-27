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

package zio.elasticsearch.aggregation

/**
 * The type of the values that an aggregation works on. Elasticsearch takes the type from the mapping of the field, so
 * it has to be set only when there is no mapping to take it from, for a script or for an unmapped field.
 */
sealed trait ValueType

/**
 * A [[zio.elasticsearch.aggregation.ValueType]] of numbers, which is required by aggregations that work only on numeric
 * values.
 */
sealed trait NumericValueType extends ValueType

object ValueType {

  case object Boolean extends ValueType {
    override def toString: Predef.String = "boolean"
  }

  case object Date extends ValueType {
    override def toString: Predef.String = "date"
  }

  case object Double extends NumericValueType {
    override def toString: Predef.String = "double"
  }

  case object Ip extends ValueType {
    override def toString: Predef.String = "ip"
  }

  case object Long extends NumericValueType {
    override def toString: Predef.String = "long"
  }

  case object Number extends NumericValueType {
    override def toString: Predef.String = "number"
  }

  case object String extends ValueType {
    override def toString: Predef.String = "string"
  }
}
