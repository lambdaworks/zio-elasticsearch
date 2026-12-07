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

package example

import zio.http.Request

package object api {

  /**
   * Elasticsearch's default `index.max_result_window`: `from + size` cannot be greater than it.
   */
  private[api] final val MaxResultWindow = 10000

  implicit final class RequestOps(private val req: Request) extends AnyVal {

    /**
     * Reads the `offset` (default 0) and `limit` (default 10) query parameters, or describes why they are invalid.
     */
    def page: Either[String, (Int, Int)] =
      for {
        offset <- intParam("offset", default = 0)
        limit  <- intParam("limit", default = 10)
        _      <- Either.cond(offset >= 0, (), "'offset' must not be negative.")
        _      <- Either.cond(limit >= 0, (), "'limit' must not be negative.")
        _      <- Either.cond(
               offset.toLong + limit <= MaxResultWindow,
               (),
               s"'offset' + 'limit' must not be greater than $MaxResultWindow."
             )
      } yield (offset, limit)

    private def intParam(name: String, default: Int): Either[String, Int] =
      req.url.queryParams.map.get(name).flatMap(_.headOption) match {
        case None        => Right(default)
        case Some(value) => value.toIntOption.toRight(s"'$name' must be an integer, but was '$value'.")
      }
  }
}
