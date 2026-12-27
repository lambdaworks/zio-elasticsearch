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

package zio.elasticsearch.aggregation.options

private[elasticsearch] trait HasPercentilesOptions[A <: HasPercentilesOptions[A]] {

  /**
   * Calculates percentiles with the HDR Histogram algorithm, which can be faster than the default TDigest algorithm,
   * but uses more memory and supports only non-negative values. Elasticsearch accepts only one algorithm, so this
   * replaces a previously set `tdigest`.
   *
   * @param numberOfSignificantValueDigits
   *   the number of significant digits to which the values are kept, between `0` and `5`
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.SingleElasticAggregation]] enriched with the `hdr` parameter.
   */
  def hdr(numberOfSignificantValueDigits: Int): A

  /**
   * Sets the `keyed` parameter for the [[zio.elasticsearch.aggregation.SingleElasticAggregation]], which defines
   * whether Elasticsearch returns the values as an object (`true`, the default) or as an array (`false`). Both are
   * decoded to the same result.
   *
   * @param value
   *   whether to return the values as an object
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.SingleElasticAggregation]] enriched with the `keyed`
   *   parameter.
   */
  def keyed(value: Boolean): A

  /**
   * Calculates percentiles with the TDigest algorithm (the default one), using the given compression. Elasticsearch
   * accepts only one algorithm, so this replaces a previously set `hdr`.
   *
   * @param compression
   *   a non-negative number that balances memory usage and accuracy: a higher compression is more accurate, but slower
   *   and uses more memory (`100` by default)
   * @return
   *   an instance of the [[zio.elasticsearch.aggregation.SingleElasticAggregation]] enriched with the `tdigest`
   *   parameter.
   */
  def tdigest(compression: Double): A
}
