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

import zio.elasticsearch.ElasticPrimitive._
import zio.json.ast.Json
import zio.json.ast.Json.{Num, Obj}

/**
 * The algorithm used to calculate percentiles. Elasticsearch accepts only one algorithm per aggregation.
 */
private[elasticsearch] sealed trait PercentilesMethod {
  def toJsonPair: (String, Json)
}

private[elasticsearch] object PercentilesMethod {

  final case class Hdr(numberOfSignificantValueDigits: Int) extends PercentilesMethod {
    def toJsonPair: (String, Json) =
      "hdr" -> Obj("number_of_significant_value_digits" -> Num(numberOfSignificantValueDigits))
  }

  final case class TDigest(compression: Double) extends PercentilesMethod {
    def toJsonPair: (String, Json) =
      "tdigest" -> Obj("compression" -> compression.toJson)
  }
}
