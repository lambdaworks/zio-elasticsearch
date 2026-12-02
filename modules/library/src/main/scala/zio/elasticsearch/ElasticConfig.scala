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
import zio.elasticsearch.executor.ElasticCredentials
import zio.{Duration, NonEmptyChunk}

/**
 * An Elasticsearch node that requests can be sent to.
 *
 * @param host
 *   the host of the node
 * @param port
 *   the port of the node
 * @param useSSL
 *   whether to use HTTPS
 */
final case class ElasticNode(host: String, port: Int, useSSL: Boolean = false) {
  private[elasticsearch] lazy val uri: Uri = Uri(if (useSSL) "https" else "http", host, port)
}

/**
 * The configuration of the connection to Elasticsearch.
 *
 * Requests are spread over the `nodes` in round-robin order. If a node cannot be connected to (the connection is
 * refused or times out), the request is sent to the next node, until every node has been tried once, and the node is
 * tried only after the other nodes for the next 30 seconds. Only failures to connect are retried, since the request did
 * not reach Elasticsearch, so a request is never executed twice.
 *
 * @param nodes
 *   the nodes of the cluster that requests are sent to
 * @param credentials
 *   the credentials used to authenticate requests (basic, API key or bearer token), if any
 * @param pathPrefix
 *   the path under which Elasticsearch is available on every node, e.g. `"es"` when it runs behind a reverse proxy at
 *   `https://host/es`. Its segments are given unencoded, and are percent-encoded when the request is sent.
 * @param requestTimeout
 *   the maximum time to wait for a response on each node attempt. A connection timeout can trigger another attempt on a
 *   different node. It must be positive. If it is not set, the default read timeout of the sttp backend (one minute)
 *   applies. `Duration.Infinity` disables the timeout.
 */
final case class ElasticConfig(
  nodes: NonEmptyChunk[ElasticNode],
  credentials: Option[ElasticCredentials],
  pathPrefix: Option[String],
  requestTimeout: Option[Duration]
) { self =>

  requestTimeout.foreach(timeout =>
    require(!timeout.isNegative && !timeout.isZero, s"The request timeout must be positive, but was $timeout.")
  )

  /**
   * The URI of the first node, with the path prefix. Requests are built against it, and sent to the node chosen for
   * them.
   */
  lazy val uri: Uri = {
    val base = nodes.head.uri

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

  @deprecated("Use `nodes` instead, since a configuration can have several nodes.", "0.7.0")
  def host: String = nodes.head.host

  @deprecated("Use `nodes` instead, since a configuration can have several nodes.", "0.7.0")
  def port: Int = nodes.head.port

  @deprecated("Use `nodes` instead, since a configuration can have several nodes.", "0.7.0")
  def useSSL: Boolean = nodes.head.useSSL

  /**
   * Sets the path under which Elasticsearch is available (e.g. `"es"` for `https://host/es`). The segments are given
   * unencoded, e.g. `"my es"` rather than `"my%20es"`.
   */
  def pathPrefix(value: String): ElasticConfig =
    self.copy(pathPrefix = Some(value))

  /**
   * Sets the maximum time to wait for a response on each node attempt. It must be positive, otherwise an
   * `IllegalArgumentException` is thrown. If it is not set, the default read timeout of the sttp backend (one minute)
   * applies. Use `Duration.Infinity` to disable the timeout.
   */
  def requestTimeout(value: Duration): ElasticConfig =
    self.copy(requestTimeout = Some(value))
}

object ElasticConfig {

  /**
   * Creates the configuration for a single node.
   */
  def apply(host: String, port: Int, useSSL: Boolean = false): ElasticConfig =
    ElasticConfig(host = host, port = port, credentials = None, useSSL = useSSL)

  /**
   * Creates the configuration for a single node, with credentials.
   */
  def apply(host: String, port: Int, credentials: Option[ElasticCredentials], useSSL: Boolean): ElasticConfig =
    ElasticConfig(
      nodes = NonEmptyChunk(ElasticNode(host = host, port = port, useSSL = useSSL)),
      credentials = credentials,
      pathPrefix = None,
      requestTimeout = None
    )

  /**
   * Creates the configuration for a cluster with the given nodes. Use `credentials` to set the credentials, e.g.
   * `ElasticConfig.nodes(node1, node2).credentials(ElasticCredentials("username", "password"))`.
   */
  def nodes(node: ElasticNode, nodes: ElasticNode*): ElasticConfig =
    ElasticConfig(nodes = NonEmptyChunk(node, nodes: _*), credentials = None, pathPrefix = None, requestTimeout = None)

  lazy val Default: ElasticConfig = ElasticConfig(host = "localhost", port = 9200)
}
