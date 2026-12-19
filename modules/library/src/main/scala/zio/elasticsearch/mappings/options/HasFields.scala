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

import zio.elasticsearch.mappings.LeafProperty

private[elasticsearch] trait HasFields[P] {

  /**
   * Adds multi-fields to this [[zio.elasticsearch.mappings.Property]], which index the same value in other ways, for
   * example a `text` field with a `keyword` multi-field named `raw` that can be searched as `field.raw`. Multi-fields
   * added by subsequent calls are kept. A property with multi-fields cannot be a multi-field itself.
   *
   * @param field
   *   the first multi-field, named relative to this property
   * @param fields
   *   the rest of the multi-fields
   * @return
   *   an instance of the [[zio.elasticsearch.mappings.Property]] enriched with the `fields` parameter.
   */
  def fields(field: LeafProperty, fields: LeafProperty*): P
}
