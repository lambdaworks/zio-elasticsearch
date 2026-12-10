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

import zio.elasticsearch.request.Collapse

object ElasticCollapse {

  /**
   * Constructs a type-safe instance of [[zio.elasticsearch.request.Collapse]] that collapses search results on the
   * specified field.
   *
   * @param field
   *   the type-safe single-valued `keyword` or numeric field to collapse the search results on
   * @return
   *   an instance of [[zio.elasticsearch.request.Collapse]] that represents field collapsing to be performed.
   */
  final def collapse(field: Field[_, _]): Collapse =
    Collapse(field = field.toString)

  /**
   * Constructs an instance of [[zio.elasticsearch.request.Collapse]] that collapses search results on the specified
   * field.
   *
   * @param field
   *   the single-valued `keyword` or numeric field to collapse the search results on
   * @return
   *   an instance of [[zio.elasticsearch.request.Collapse]] that represents field collapsing to be performed.
   */
  final def collapse(field: String): Collapse =
    Collapse(field = field)
}
