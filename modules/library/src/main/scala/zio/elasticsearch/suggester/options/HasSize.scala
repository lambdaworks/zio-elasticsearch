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

package zio.elasticsearch.suggester.options

private[elasticsearch] trait HasSize[S <: HasSize[S]] {

  /**
   * Sets the maximum number of options suggested for each entry of the suggester result.
   *
   * @param value
   *   a positive number to set the `size` parameter in the [[zio.elasticsearch.suggester.ElasticSuggester]]
   * @return
   *   an instance of the [[zio.elasticsearch.suggester.ElasticSuggester]] enriched with the `size` parameter.
   */
  def size(value: Int): S
}
