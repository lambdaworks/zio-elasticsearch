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

package example.api

import example._
import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import sttp.client4.{UriContext, basicRequest}
import zio._
import zio.elasticsearch.{ElasticExecutor, Elasticsearch, IndexName}
import zio.http._
import zio.schema.codec.JsonCodec.{Configuration => JsonCodecConfig, JsonDecoder}
import zio.schema.{DeriveSchema, Schema}
import zio.test.TestAspect._
import zio.test._

import java.time.LocalDateTime

/**
 * Runs the routes against the Elasticsearch started with `docker/elasticsearch-{7,8,9}.x.yml`, on `localhost:9200`,
 * with an index that is created again with the fixtures before each test.
 */
trait RoutesSpec extends ZIOSpecDefault {

  /**
   * The index the suite runs on. Each suite has its own, since suites run in parallel.
   */
  def index: IndexName

  final val organization = "zio"

  /**
   * Repository `n` has `n * 10` stars, `n` forks and its last commit on January `n`, 2026. Every third one is written
   * in Java, the others in Scala, and the 15th has no language.
   */
  def repository(n: Int): GitHubRepo =
    GitHubRepo(
      id = n.toString,
      organization = organization,
      name = s"zio-repo-$n",
      url = s"https://github.com/zio/zio-repo-$n",
      description = s"Repository number $n",
      language = if (n == 15) "" else if (n % 3 == 0) "Java" else "Scala",
      archived = false,
      lastCommitAt = LocalDateTime.of(2026, 1, n, 12, 0),
      stars = n * 10,
      forks = n
    )

  final val fixtures: Chunk[GitHubRepo] = Chunk.fromIterable(1 to 15).map(repository)

  final val newRepository: GitHubRepo = repository(20)

  /**
   * A suite whose tests run on a freshly created index, one after another.
   */
  def routesSuite(
    label: String
  )(specs: Spec[SttpClient & RepositoriesElasticsearch, Throwable]*): Spec[Any, Throwable] =
    (suite(label)(specs: _*) @@ before(reset) @@ sequential @@ withLiveClock @@ timeout(2.minutes))
      .provideShared(testLayer)

  private val testLayer: TaskLayer[SttpClient & RepositoriesElasticsearch] =
    HttpClientZioBackend.layer() >+>
      (ElasticExecutor.local >>> Elasticsearch.layer >>> ZLayer.fromFunction(RepositoriesElasticsearch(_, index)))

  /**
   * Creates the index again with the fixtures. The bulk request waits for a refresh, so they can be searched at once.
   */
  private def reset: RIO[RepositoriesElasticsearch, Unit] =
    ZIO.serviceWithZIO[RepositoriesElasticsearch](repositories =>
      repositories.recreateIndex *> repositories.createAll(organization, fixtures)
    )

  /**
   * Makes Elasticsearch reject writes to the index. Deleting it before the next test removes the block.
   */
  def blockWrites: RIO[SttpClient, Unit] =
    ZIO.serviceWithZIO[SttpClient](
      basicRequest
        .put(uri"http://localhost:9200/${index.toString}/_settings")
        .contentType("application/json")
        .body("""{"index.blocks.write":true}""")
        .send(_)
        .unit
    )

  def send(request: Request): URIO[RepositoriesElasticsearch, Response] =
    ZIO.serviceWithZIO[RepositoriesElasticsearch](repositories =>
      ZIO.scoped[Any]((Repositories.routes(repositories) ++ Search.routes(repositories)).runZIO(request))
    )

  def get(path: String): URIO[RepositoriesElasticsearch, Response] =
    send(Request.get(url(path)))

  def post(path: String, body: String): URIO[RepositoriesElasticsearch, Response] =
    send(Request.post(url(path), Body.fromString(body)))

  def put(path: String, body: String): URIO[RepositoriesElasticsearch, Response] =
    send(Request.put(url(path), Body.fromString(body)))

  def delete(path: String): URIO[RepositoriesElasticsearch, Response] =
    send(Request.delete(url(path)))

  def url(path: String): URL =
    URL.decode(path).toOption.get

  def bodyString(response: Response): Task[String] =
    response.body.asString

  def bodyAs[A](response: Response)(implicit schema: Schema[A]): Task[A] =
    bodyString(response).flatMap(body =>
      ZIO
        .fromEither(JsonDecoder.decode(schema, body, JsonCodecConfig.default))
        .mapError(e => new Exception(s"${e.message}: $body"))
    )

  implicit val repositoriesSchema: Schema[Chunk[GitHubRepo]]           = Schema.chunk(GitHubRepo.schema)
  implicit val bucketCountSchema: Schema[BucketCount]                  = DeriveSchema.gen[BucketCount]
  implicit val searchResultsSchema: Schema[SearchResults]              = DeriveSchema.gen[SearchResults]
  implicit val foundRepositorySchema: Schema[FoundRepository]          = DeriveSchema.gen[FoundRepository]
  implicit val sortedPageSchema: Schema[SortedPage]                    = DeriveSchema.gen[SortedPage]
  implicit val organizationSchema: Schema[OrganizationStatistics]      = DeriveSchema.gen[OrganizationStatistics]
  implicit val statisticsSchema: Schema[Statistics]                    = DeriveSchema.gen[Statistics]
  implicit val multiGetResultsSchema: Schema[MultiGetResults]          = DeriveSchema.gen[MultiGetResults]
  implicit val overviewSchema: Schema[Overview]                        = DeriveSchema.gen[Overview]
  implicit val byQueryOutcomeSchema: Schema[ByQueryOutcome]            = DeriveSchema.gen[ByQueryOutcome]
  implicit val foundRepositoriesSchema: Schema[Chunk[FoundRepository]] = Schema.chunk(foundRepositorySchema)
}
