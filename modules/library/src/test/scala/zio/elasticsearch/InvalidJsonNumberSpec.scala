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

package zio.elasticsearch

import zio.elasticsearch.ElasticQuery.term
import zio.test.Assertion._
import zio.test.{Spec, TestEnvironment, assert}

object InvalidJsonNumberSpec extends SttpBackendStubSpec {
  private def failsWith(value: String) =
    fails(isSubtype[IllegalArgumentException](hasMessage(containsString(value))))

  def spec: Spec[TestEnvironment, Any] =
    suite("InvalidJsonNumber")(
      test("fails when a number in the request is NaN or infinite") {
        for {
          double <- Elasticsearch.execute(ElasticRequest.search(index, term("field", Double.NaN))).exit
          float  <- Elasticsearch.execute(ElasticRequest.search(index, term("field", Float.NaN))).exit
          max    <- Elasticsearch.execute(ElasticRequest.search(index, term("field", Double.PositiveInfinity))).exit
          min    <- Elasticsearch.execute(ElasticRequest.search(index, term("field", Float.NegativeInfinity))).exit
        } yield assert(double)(failsWith("NaN")) && assert(float)(failsWith("NaN")) &&
          assert(max)(failsWith("Infinity")) && assert(min)(failsWith("-Infinity"))
      }
    ).provideShared(elasticsearchSttpLayer)
}
