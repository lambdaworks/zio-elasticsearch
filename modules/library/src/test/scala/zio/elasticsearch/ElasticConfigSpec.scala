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

import sttp.client4.GenericRequest
import sttp.client4.httpclient.zio.HttpClientZioBackend
import sttp.client4.testing.ResponseStub
import sttp.model.{HeaderNames, StatusCode}
import zio.elasticsearch.executor.ElasticCredentials
import zio.test.Assertion._
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assert, assertZIO}
import zio.{Duration, Task, TaskLayer, ZLayer, durationInt}

import java.nio.charset.StandardCharsets
import java.util.Base64

object ElasticConfigSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("ElasticConfig")(
      suite("uri")(
        test("without a path prefix") {
          assert(ElasticConfig.Default.uri.toString)(equalTo("http://localhost:9200"))
        },
        test("with a path prefix") {
          assert(ElasticConfig("host", 443, useSSL = true).pathPrefix("/es/v1/").uri.toString)(
            equalTo("https://host:443/es/v1")
          )
        },
        test("with a path prefix that needs encoding") {
          assert(ElasticConfig.Default.pathPrefix("my es").uri.toString)(equalTo("http://localhost:9200/my%20es"))
        }
      ),
      suite("request timeout")(
        test("reject a zero or negative timeout") {
          assert(ElasticConfig.Default.requestTimeout(Duration.Zero))(throwsA[IllegalArgumentException]) &&
          assert(ElasticConfig.Default.requestTimeout((-1).second))(throwsA[IllegalArgumentException])
        }
      ),
      suite("credentials")(
        test("mask the password, the API key and the bearer token") {
          assert(ElasticCredentials("user", "secret-password").username)(equalTo("user")) &&
          assert(ElasticCredentials("user", "secret-password").toString)(
            equalTo("ElasticCredentials.Basic(username = user, password = ***)")
          ) &&
          assert(ElasticCredentials.ApiKey("secret-key").toString)(not(containsString("secret-key"))) &&
          assert(ElasticCredentials.BearerToken("secret-token").toString)(not(containsString("secret-token")))
        },
        test("encode an API key from its ID and key") {
          assert(ElasticCredentials.ApiKey(id = "id", apiKey = "key"))(
            equalTo(
              ElasticCredentials.ApiKey(Base64.getEncoder.encodeToString("id:key".getBytes(StandardCharsets.UTF_8)))
            )
          )
        }
      ),
      suite("requests")(
        test("send basic credentials") {
          val encoded = Base64.getEncoder.encodeToString("elastic:password".getBytes(StandardCharsets.UTF_8))

          assertZIO(refresh(ElasticConfig.Default.credentials(ElasticCredentials("elastic", "password"))) {
            _.header(HeaderNames.Authorization).contains(s"Basic $encoded")
          })(isTrue)
        },
        test("send an API key") {
          assertZIO(refresh(ElasticConfig.Default.credentials(ElasticCredentials.ApiKey("encoded-key"))) {
            _.header(HeaderNames.Authorization).contains("ApiKey encoded-key")
          })(isTrue)
        },
        test("send a bearer token") {
          assertZIO(refresh(ElasticConfig.Default.credentials(ElasticCredentials.BearerToken("token"))) {
            _.header(HeaderNames.Authorization).contains("Bearer token")
          })(isTrue)
        },
        test("send no credentials when none are set") {
          assertZIO(refresh(ElasticConfig.Default)(_.header(HeaderNames.Authorization).isEmpty))(isTrue)
        },
        test("send requests under the path prefix") {
          assertZIO(refresh(ElasticConfig.Default.pathPrefix("es")) {
            _.uri.toString == "http://localhost:9200/es/repositories/_refresh"
          })(isTrue)
        },
        test("set the request timeout") {
          assertZIO(refresh(ElasticConfig.Default.requestTimeout(5.seconds)) {
            _.options.readTimeout == scala.concurrent.duration.Duration(5, "seconds")
          })(isTrue)
        },
        test("disable the request timeout") {
          assertZIO(refresh(ElasticConfig.Default.requestTimeout(Duration.Infinity)) {
            _.options.readTimeout == scala.concurrent.duration.Duration.Inf
          })(isTrue)
        }
      )
    )

  /**
   * Executes a refresh request against a backend that only responds successfully if the request matches.
   */
  private def refresh(config: ElasticConfig)(matches: GenericRequest[_, _] => Boolean): Task[Boolean] =
    Elasticsearch.execute(ElasticRequest.refresh(IndexName("repositories"))).provideLayer(executor(config, matches))

  private def executor(config: ElasticConfig, matches: GenericRequest[_, _] => Boolean): TaskLayer[Elasticsearch] = {
    val backend =
      HttpClientZioBackend.stub
        .whenRequestMatches(matches)
        .thenRespond(ResponseStub.adjust("{}"))
        .whenAnyRequest
        .thenRespond(ResponseStub.adjust("{}", StatusCode.BadRequest))

    (ZLayer.succeed(backend) ++ ZLayer.succeed(config)) >>> ElasticExecutor.live >>> Elasticsearch.layer
  }
}
