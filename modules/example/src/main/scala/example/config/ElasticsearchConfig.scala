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

package example.config

import zio.elasticsearch.executor.ElasticCredentials
import zio.elasticsearch.{ElasticConfig, ElasticNode, IndexName}
import zio.{Duration, NonEmptyChunk}

/**
 * The configuration of the connection to Elasticsearch, and of the index the repositories are stored in.
 *
 * @param nodes
 *   the nodes of the cluster. Requests are spread over them, and sent to the next node if one cannot be connected to.
 * @param index
 *   the name of the index the repositories are stored in
 * @param username
 *   the username for basic authentication, set together with `password`
 * @param password
 *   the password for basic authentication, set together with `username`
 * @param apiKey
 *   the Base64-encoded API key, instead of `username` and `password`
 * @param pathPrefix
 *   the path under which Elasticsearch is available, e.g. `es` when it runs behind a reverse proxy at `https://host/es`
 * @param requestTimeout
 *   the maximum time to wait for a response from a node
 */
final case class ElasticsearchConfig(
  nodes: List[ElasticsearchNodeConfig],
  index: String,
  username: Option[String],
  password: Option[String],
  apiKey: Option[String],
  pathPrefix: Option[String],
  requestTimeout: Option[Duration]
) {

  /**
   * The name of the index, or the reason why it is not a valid index name.
   */
  def indexName: Either[String, IndexName] =
    IndexName.make(index).toEither.left.map(errors => s"Invalid index name '$index': ${errors.mkString(", ")}")

  /**
   * The configuration of the library, or the reason why this configuration is invalid.
   */
  def elasticConfig: Either[String, ElasticConfig] =
    for {
      nodes <- NonEmptyChunk
                 .fromIterableOption(nodes.map(node => ElasticNode(node.host, node.port, node.useSSL)))
                 .toRight("At least one Elasticsearch node must be configured.")
      credentials <- (username, password, apiKey) match {
                       case (None, None, None)             => Right(None)
                       case (None, None, Some(key))        => Right(Some(ElasticCredentials.ApiKey(key)))
                       case (Some(user), Some(pass), None) => Right(Some(ElasticCredentials(user, pass)))
                       case (_, _, Some(_))                =>
                         Left("Set either an API key, or a username and a password, but not both.")
                       case _ =>
                         Left("A username and a password must be set together.")
                     }
      timeout <- requestTimeout match {
                   case Some(timeout) if timeout.isNegative || timeout.isZero =>
                     Left(s"The request timeout must be positive, but was $timeout.")
                   case timeout => Right(timeout)
                 }
    } yield ElasticConfig(nodes, credentials, pathPrefix, timeout)
}

/**
 * An Elasticsearch node.
 *
 * @param host
 *   the host of the node
 * @param port
 *   the port of the node
 * @param useSSL
 *   whether to connect with HTTPS
 */
final case class ElasticsearchNodeConfig(host: String, port: Int, useSSL: Boolean = false)
