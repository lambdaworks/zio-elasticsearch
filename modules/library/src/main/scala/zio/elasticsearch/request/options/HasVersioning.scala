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

package zio.elasticsearch.request.options

private[elasticsearch] trait HasVersioning[R <: HasVersioning[R]] {

  /**
   * Sets whether the response includes the sequence number and primary term of each hit, which can be used for
   * optimistic concurrency control. They are then available as `seqNo` and `primaryTerm` of each
   * [[zio.elasticsearch.result.Item]].
   *
   * @param value
   *   should be `true` if the sequence number and primary term should be returned, `false` otherwise
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `seq_no_primary_term` parameter.
   */
  def seqNoPrimaryTerm(value: Boolean): R

  /**
   * Sets whether the response includes the version of each hit. It is then available as `version` of each
   * [[zio.elasticsearch.result.Item]].
   *
   * @param value
   *   should be `true` if the version should be returned, `false` otherwise
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `version` parameter.
   */
  def version(value: Boolean): R
}
