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

import zio._
import zio.config.typesafe.TypesafeConfigProvider
import zio.elasticsearch.ElasticNode
import zio.elasticsearch.executor.ElasticCredentials
import zio.test._

object ElasticsearchConfigSpec extends ZIOSpecDefault {

  private val local: ElasticsearchConfig =
    ElasticsearchConfig(
      nodes = List(ElasticsearchNodeConfig("localhost", 9200)),
      index = "repositories",
      username = None,
      password = None,
      apiKey = None,
      pathPrefix = None,
      requestTimeout = None
    )

  def spec: Spec[TestEnvironment & Scope, Any] =
    suite("ElasticsearchConfig")(
      test("is read from application.conf") {
        ZIO.withConfigProvider(TypesafeConfigProvider.fromResourcePath())(
          for {
            config  <- AppConfig.live.build.map(_.get[ElasticsearchConfig])
            elastic <- ZIO.fromEither(config.elasticConfig)
          } yield assertTrue(
            elastic.nodes == NonEmptyChunk(ElasticNode("localhost", 9200)),
            elastic.requestTimeout.contains(30.seconds),
            config.indexName.isRight
          )
        )
      },
      test("builds the library configuration with every node and option") {
        val config = local.copy(
          nodes = List(ElasticsearchNodeConfig("es1", 9200, useSSL = true), ElasticsearchNodeConfig("es2", 9201)),
          pathPrefix = Some("es"),
          requestTimeout = Some(5.seconds)
        )
        val elastic = config.elasticConfig
        assertTrue(
          elastic.map(_.nodes) == Right(
            NonEmptyChunk(ElasticNode("es1", 9200, useSSL = true), ElasticNode("es2", 9201))
          ),
          elastic.map(_.pathPrefix) == Right(Some("es")),
          elastic.map(_.requestTimeout) == Right(Some(5.seconds))
        )
      },
      test("uses basic credentials or an API key") {
        val basic  = local.copy(username = Some("elastic"), password = Some("changeme")).elasticConfig
        val apiKey = local.copy(apiKey = Some("a2V5")).elasticConfig
        assertTrue(
          basic.map(_.credentials) == Right(Some(ElasticCredentials("elastic", "changeme"))),
          apiKey.map(_.credentials) == Right(Some(ElasticCredentials.ApiKey("a2V5")))
        )
      },
      test("rejects invalid configurations") {
        assertTrue(
          local.copy(nodes = Nil).elasticConfig.isLeft,
          local.copy(username = Some("elastic")).elasticConfig.isLeft,
          local.copy(password = Some("changeme")).elasticConfig.isLeft,
          local
            .copy(username = Some("elastic"), password = Some("changeme"), apiKey = Some("a2V5"))
            .elasticConfig
            .isLeft,
          local.copy(requestTimeout = Some(Duration.Zero)).elasticConfig.isLeft,
          local.copy(index = "Repositories").indexName.isLeft
        )
      }
    )
}
