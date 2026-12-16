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

package zio.elasticsearch.query.options

import zio.elasticsearch.query.ZeroTermsQuery

private[elasticsearch] trait HasZeroTermsQuery[Q <: HasZeroTermsQuery[Q]] {

  /**
   * Sets what the query returns when analysis removes every token.
   * Elasticsearch defaults to `ZeroTermsQuery.None` (no documents) when this option is omitted.
   *
   * @param value
   *   use `ZeroTermsQuery.All` to match every document instead.
   */
  def zeroTermsQuery(value: ZeroTermsQuery): Q
}
