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

import sttp.model.Uri
import zio.Duration
import zio.elasticsearch.executor.ElasticCredentials

/**
 * The configuration of the connection to Elasticsearch.
 *
 * @param host
 *   the host of the Elasticsearch node
 * @param port
 *   the port of the Elasticsearch node
 * @param credentials
 *   the credentials used to authenticate requests (basic, API key or bearer token), if any
 * @param useSSL
 *   whether to use HTTPS
 * @param pathPrefix
 *   the path under which Elasticsearch is available, e.g. `"es"` when it runs behind a reverse proxy at
 *   `https://host/es`
 * @param requestTimeout
 *   the maximum time to wait for the response to a request, if any. When it elapses, the request fails.
 */
final case class ElasticConfig(
  host: String,
  port: Int,
  credentials: Option[ElasticCredentials],
  useSSL: Boolean,
  pathPrefix: Option[String],
  requestTimeout: Option[Duration]
) { self =>

  lazy val uri: Uri = {
    val base = Uri(if (useSSL) "https" else "http", host, port)

    pathPrefix.map(_.split('/').toList.filter(_.nonEmpty)) match {
      case Some(segments) if segments.nonEmpty => base.withPath(segments)
      case _                                   => base
    }
  }

  /**
   * Sets the credentials used to authenticate requests.
   */
  def credentials(value: ElasticCredentials): ElasticConfig =
    self.copy(credentials = Some(value))

  /**
   * Sets the path under which Elasticsearch is available (e.g. `"es"` for `https://host/es`).
   */
  def pathPrefix(value: String): ElasticConfig =
    self.copy(pathPrefix = Some(value))

  /**
   * Sets the maximum time to wait for the response to a request.
   */
  def requestTimeout(value: Duration): ElasticConfig =
    self.copy(requestTimeout = Some(value))
}

object ElasticConfig {
  def apply(host: String, port: Int, useSSL: Boolean = false): ElasticConfig =
    ElasticConfig(host = host, port = port, credentials = None, useSSL = useSSL)

  def apply(host: String, port: Int, credentials: Option[ElasticCredentials], useSSL: Boolean): ElasticConfig =
    ElasticConfig(
      host = host,
      port = port,
      credentials = credentials,
      useSSL = useSSL,
      pathPrefix = None,
      requestTimeout = None
    )

  lazy val Default: ElasticConfig = ElasticConfig(host = "localhost", port = 9200)
}
