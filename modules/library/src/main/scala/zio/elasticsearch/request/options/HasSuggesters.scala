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

import zio.elasticsearch.suggester.ElasticSuggester

private[elasticsearch] trait HasSuggesters[R <: HasSuggesters[R]] {

  /**
   * Adds suggesters to the [[zio.elasticsearch.ElasticRequest.SearchRequest]] or the
   * [[zio.elasticsearch.ElasticRequest.SearchAndAggregateRequest]]. The suggestions of each suggester are returned
   * under its name, so a suggester replaces a suggester with the same name that was added before it.
   *
   * @param suggester
   *   required [[zio.elasticsearch.suggester.ElasticSuggester]] to add
   * @param suggesters
   *   rest of the [[zio.elasticsearch.suggester.ElasticSuggester]]s to add
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the suggesters.
   */
  def suggest(suggester: ElasticSuggester, suggesters: ElasticSuggester*): R
}
