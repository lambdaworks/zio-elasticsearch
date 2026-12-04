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
package example.external.github

import example.GitHubRepo
import example.config.GitHubConfig
import sttp.client4.GenericRequest
import sttp.client4.httpclient.zio.HttpClientZioBackend
import sttp.client4.testing.ResponseStub
import sttp.model.{Header, StatusCode}
import zio._
import zio.test._

import java.time.LocalDateTime

object RepoFetcherSpec extends ZIOSpecDefault {

  private def repo(id: Int, pushedAt: String = "\"2026-01-02T03:04:05Z\""): String =
    s"""{"id":$id,"name":"repo-$id","description":null,"language":"Scala","archived":false,"html_url":"https://github.com/zio/repo-$id",
       |"pushed_at":$pushedAt,"updated_at":"2026-06-01T00:00:00Z","stargazers_count":$id,"forks":1,
       |"owner":{"login":"zio"}}""".stripMargin

  private def page(request: GenericRequest[_, _]): Option[String] =
    request.uri.params.get("page")

  private val Next = "https://api.github.com/organizations/1/repos?per_page=100&page=2"

  private val stub =
    HttpClientZioBackend.stub
      .whenRequestMatches(page(_).isEmpty)
      .thenRespond(
        ResponseStub
          .adjust(s"[${repo(1)},${repo(2, pushedAt = "null")}]")
          .copy(headers = List(Header("Link", s"""<$Next>; rel="next", <$Next>; rel="last"""")))
      )
      .whenRequestMatches(page(_).contains("2"))
      .thenRespond(ResponseStub.adjust(s"[${repo(3)}]"))

  def spec: Spec[TestEnvironment & Scope, Any] =
    suite("RepoFetcher")(
      test("follows the pages of the response") {
        for {
          repositories <- RepoFetcher
                            .fetchAllByOrganization("zio")
                            .provide(
                              ZLayer.succeed(stub),
                              ZLayer.succeed(GitHubConfig("zio", token = None))
                            )
        } yield assertTrue(
          repositories.map(_.id) == Chunk("1", "2", "3"),
          repositories.head == GitHubRepo(
            id = "1",
            organization = "zio",
            name = "repo-1",
            url = "https://github.com/zio/repo-1",
            description = "",
            language = "Scala",
            archived = false,
            lastCommitAt = LocalDateTime.of(2026, 1, 2, 3, 4, 5),
            stars = 1,
            forks = 1
          ),
          repositories(1).lastCommitAt == LocalDateTime.of(2026, 6, 1, 0, 0)
        )
      },
      test("sends the token") {
        val backend =
          HttpClientZioBackend.stub
            .whenRequestMatches(_.headers.exists(h => h.name == "Authorization" && h.value == "Bearer secret"))
            .thenRespond(ResponseStub.adjust(s"[${repo(1)}]"))
            .whenAnyRequest
            .thenRespond(ResponseStub.adjust("""{"message":"Bad credentials"}""", StatusCode.Unauthorized))
        for {
          repositories <- RepoFetcher
                            .fetchAllByOrganization("zio")
                            .provide(
                              ZLayer.succeed(backend),
                              ZLayer.succeed(GitHubConfig("zio", token = Some("secret")))
                            )
        } yield assertTrue(repositories.size == 1)
      },
      test("fails if GitHub responds with an error") {
        val body    = """{"message":"API rate limit exceeded"}"""
        val backend =
          HttpClientZioBackend.stub.whenAnyRequest.thenRespond(ResponseStub.adjust(body, StatusCode.Forbidden))
        for {
          error <- RepoFetcher
                     .fetchAllByOrganization("zio")
                     .provide(ZLayer.succeed(backend), ZLayer.succeed(GitHubConfig("zio", token = None)))
                     .flip
        } yield assertTrue(error == GitHubApiError(403, body))
      },
      test("fails if the response cannot be decoded") {
        val backend = HttpClientZioBackend.stub.whenAnyRequest.thenRespond(ResponseStub.adjust("""{"unexpected":1}"""))
        for {
          error <- RepoFetcher
                     .fetchAllByOrganization("zio")
                     .provide(ZLayer.succeed(backend), ZLayer.succeed(GitHubConfig("zio", token = None)))
                     .flip
        } yield assertTrue(error.isInstanceOf[GitHubDecodingError])
      }
    )
}
