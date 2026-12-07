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
import example.external.github.model.RepoResponse
import sttp.client4.httpclient.zio.SttpClient
import sttp.client4.{UriContext, basicRequest}
import sttp.model.Uri
import zio.json.DecoderOps
import zio.{&, Chunk, RIO, ZIO}

object RepoFetcher {

  private final val PerPage = 100

  private final val NextLink = """<([^>]+)>;\s*rel="next"""".r

  /**
   * Fetches all public repositories of the given GitHub organization, following the pages of the response.
   *
   * Fails with [[GitHubApiError]] if GitHub responds with an error (e.g. when the rate limit is exceeded), and with
   * [[GitHubDecodingError]] if a response cannot be decoded.
   */
  def fetchAllByOrganization(organization: String): RIO[SttpClient & GitHubConfig, Chunk[GitHubRepo]] = {
    def fetch(uri: Uri, acc: Chunk[GitHubRepo]): RIO[SttpClient & GitHubConfig, Chunk[GitHubRepo]] =
      for {
        client <- ZIO.service[SttpClient]
        token  <- ZIO.serviceWith[GitHubConfig](_.token)
        request = basicRequest
                    .get(uri)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
        res    <- client.send(token.fold(request)(request.auth.bearer(_)))
        body   <- ZIO.fromEither(res.body).mapError(GitHubApiError(res.code.code, _))
        repos  <- ZIO.fromEither(body.fromJson[Chunk[RepoResponse]]).mapError(GitHubDecodingError(_))
        all     = acc ++ repos.map(GitHubRepo.fromResponse)
        next    = res.header("Link").flatMap(NextLink.findFirstMatchIn(_)).map(_.group(1))
        result <- next.fold[RIO[SttpClient & GitHubConfig, Chunk[GitHubRepo]]](ZIO.succeed(all)) { link =>
                    ZIO.fromEither(Uri.parse(link)).mapError(GitHubDecodingError(_)).flatMap(fetch(_, all))
                  }
      } yield result

    fetch(uri"https://api.github.com/orgs/$organization/repos?per_page=$PerPage", Chunk.empty)
  }
}

final case class GitHubApiError(status: Int, body: String)
    extends RuntimeException(s"GitHub API responded with status $status: $body")

final case class GitHubDecodingError(message: String)
    extends RuntimeException(s"Failed to decode the GitHub API response: $message")
