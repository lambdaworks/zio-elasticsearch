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

package zio.elasticsearch.executor

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * The credentials used to authenticate requests to Elasticsearch. Their `toString` never contains the secret.
 */
sealed trait ElasticCredentials

object ElasticCredentials {

  /**
   * Creates [[ElasticCredentials.Basic]] credentials for HTTP basic authentication.
   */
  def apply(username: String, password: String): ElasticCredentials =
    Basic(username = username, password = password)

  /**
   * Credentials for HTTP basic authentication with a username and a password.
   */
  final case class Basic(username: String, password: String) extends ElasticCredentials {
    override def toString: String = s"ElasticCredentials.Basic(username = $username, password = ***)"
  }

  /**
   * An Elasticsearch API key, sent as `Authorization: ApiKey <encoded>`.
   *
   * @param encoded
   *   the Base64 encoded API key (`id:api_key`), as returned in the `encoded` field when the key is created
   */
  final case class ApiKey(encoded: String) extends ElasticCredentials {
    override def toString: String = "ElasticCredentials.ApiKey(***)"
  }

  object ApiKey {

    /**
     * Creates an [[ApiKey]] from the `id` and the `api_key` returned when the key is created.
     */
    def apply(id: String, apiKey: String): ApiKey =
      ApiKey(Base64.getEncoder.encodeToString(s"$id:$apiKey".getBytes(StandardCharsets.UTF_8)))
  }

  /**
   * A bearer token (e.g. an OAuth2 token or an Elasticsearch service account token), sent as
   * `Authorization: Bearer <token>`.
   */
  final case class BearerToken(token: String) extends ElasticCredentials {
    override def toString: String = "ElasticCredentials.BearerToken(***)"
  }
}
