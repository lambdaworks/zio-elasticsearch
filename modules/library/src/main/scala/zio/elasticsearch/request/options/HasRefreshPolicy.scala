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

import zio.elasticsearch.request.RefreshPolicy

private[elasticsearch] trait HasRefreshPolicy[R <: HasRefreshPolicy[R]] extends HasRefresh[R] {

  /**
   * Sets the `refresh` parameter of the [[zio.elasticsearch.ElasticRequest]], which controls when its changes become
   * visible to search.
   *
   * @param value
   *   the [[zio.elasticsearch.request.RefreshPolicy]] to use
   * @return
   *   an instance of the [[zio.elasticsearch.ElasticRequest]] enriched with the `refresh` parameter.
   */
  def refresh(value: RefreshPolicy): R

  final def refresh(value: Boolean): R =
    refresh(if (value) RefreshPolicy.True else RefreshPolicy.False)

  /**
   * Sets the `refresh` parameter to `wait_for` in the [[zio.elasticsearch.ElasticRequest]], so that the request waits
   * until its changes are visible to search, without forcing a refresh. Same as
   * [[refresh]]([[zio.elasticsearch.request.RefreshPolicy.WaitFor]]).
   *
   * @return
   *   a new instance of the [[zio.elasticsearch.ElasticRequest]] with the `refresh` parameter set to `wait_for`.
   */
  final def refreshWaitFor: R = refresh(RefreshPolicy.WaitFor)
}
