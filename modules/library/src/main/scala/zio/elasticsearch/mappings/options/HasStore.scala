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

private[elasticsearch] trait HasStore[P <: HasStore[P]] {

  /**
   * Sets the `store` parameter of this [[zio.elasticsearch.mappings.Property]], whether the field value is stored apart
   * from `_source`, so that it can be retrieved on its own.
   *
   * @param value
   *   `true` to enable `store`, `false` to disable it
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.Property]] enriched with the `store` parameter.
   */
  def store(value: Boolean): P
}
