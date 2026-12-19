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

import zio.elasticsearch.request.Collapse

private[elasticsearch] trait HasCollapse[R <: HasCollapse[R]] {

  /**
   * Sets the [[zio.elasticsearch.request.Collapse]] for the [[zio.elasticsearch.ElasticRequest]], so that only the top
   * document of each group of documents sharing the value of the collapse field is returned.
   *
   * @param value
   *   the [[zio.elasticsearch.request.Collapse]] to be set
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with field collapsing.
   */
  def collapse(value: Collapse): R
}
