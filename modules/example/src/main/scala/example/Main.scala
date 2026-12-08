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

import example.api.{HealthCheck, Repositories, Search}
import example.config.{AppConfig, GitHubConfig, HttpConfig}
import example.external.github.RepoFetcher
import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import zio._
import zio.config.typesafe.TypesafeConfigProvider
import zio.elasticsearch.{ElasticExecutor, Elasticsearch}
import zio.http.Server

object Main extends ZIOAppDefault {

  override val bootstrap: ULayer[Unit] =
    Runtime.setConfigProvider(TypesafeConfigProvider.fromResourcePath())

  def run: Task[Unit] =
    (prepare *> runServer).provide(
      AppConfig.live,
      AppConfig.elastic,
      ElasticExecutor.live,
      Elasticsearch.layer,
      HttpClientZioBackend.layer(),
      RepositoriesElasticsearch.live,
      ZLayer.fromFunction((http: HttpConfig) => Server.Config.default.port(http.port)),
      Server.live
    )

  /**
   * Fetches the repositories of the configured GitHub organization, and stores them in a newly created index. They are
   * fetched first, so that the index is left as it is if GitHub cannot be reached.
   */
  private[this] def prepare: RIO[SttpClient & GitHubConfig & RepositoriesElasticsearch, Unit] =
    for {
      organization <- ZIO.serviceWith[GitHubConfig](_.organization)
      repositories <- ZIO.service[RepositoriesElasticsearch]
      _            <- ZIO.logInfo(s"Fetching the GitHub repositories of '$organization'...")
      fetched      <- RepoFetcher.fetchAllByOrganization(organization)
      _            <- ZIO.logInfo(s"Creating the '${repositories.index}' index...")
      _            <- repositories.recreateIndex
      _            <- ZIO.logInfo(s"Adding ${fetched.size} GitHub repositories...")
      _            <- repositories.createAll(organization, fetched)
    } yield ()

  private[this] def runServer: RIO[HttpConfig & RepositoriesElasticsearch & Server, Nothing] =
    for {
      port         <- ZIO.serviceWith[HttpConfig](_.port)
      repositories <- ZIO.service[RepositoriesElasticsearch]
      _            <- ZIO.logInfo(s"Starting an HTTP service on port: $port")
      nothing      <- Server.serve(HealthCheck.health ++ Repositories.routes(repositories) ++ Search.routes(repositories))
    } yield nothing
}
