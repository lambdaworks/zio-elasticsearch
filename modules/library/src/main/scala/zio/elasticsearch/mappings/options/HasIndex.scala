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

package zio.elasticsearch.mappings.options

private[elasticsearch] trait HasIndex[P <: HasIndex[P]] {

  /**
   * Sets the `index` parameter of this [[zio.elasticsearch.mappings.Property]], whether the field is indexed, which is
   * needed to search it.
   *
   * @param value
   *   `true` to enable `index`, `false` to disable it
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.Property]] enriched with the `index` parameter.
   */
  def index(value: Boolean): P
}
