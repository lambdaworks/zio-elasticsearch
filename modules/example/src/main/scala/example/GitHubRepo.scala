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

import example.external.github.model.RepoResponse
import zio.elasticsearch.FieldAccessorBuilder
import zio.json.{DeriveJsonEncoder, JsonEncoder}
import zio.schema.annotation.fieldDefaultValue
import zio.schema.{DeriveSchema, Schema}

import java.time.{Instant, LocalDateTime, ZoneOffset}

/**
 * A GitHub repository, as it is stored in Elasticsearch.
 *
 * @param description
 *   the description of the repository, empty if it has none. It is not an `Option`, so that queries can use its
 *   type-safe accessor (`GitHubRepo.description`), which only exists for non-optional fields.
 * @param language
 *   the main language of the repository, empty if GitHub did not detect one (not an `Option`, for the same reason)
 * @param archived
 *   whether the repository is archived
 * @param lastCommitAt
 *   the time of the last push to the repository, in UTC
 */
final case class GitHubRepo(
  id: String,
  organization: String,
  name: String,
  url: String,
  @fieldDefaultValue("")
  description: String,
  @fieldDefaultValue("")
  language: String,
  @fieldDefaultValue(false)
  archived: Boolean,
  lastCommitAt: LocalDateTime,
  stars: Int,
  forks: Int
)

object GitHubRepo {
  def fromResponse(response: RepoResponse): GitHubRepo =
    GitHubRepo(
      id = response.id.toString,
      organization = response.owner.organization,
      name = response.name,
      url = response.htmlUrl,
      description = response.description.getOrElse(""),
      language = response.language.getOrElse(""),
      archived = response.archived,
      lastCommitAt =
        LocalDateTime.ofInstant(Instant.parse(response.pushedAt.getOrElse(response.updatedAt)), ZoneOffset.UTC),
      stars = response.stars,
      forks = response.forks
    )

  implicit val schema
    : Schema.CaseClass10[String, String, String, String, String, String, Boolean, LocalDateTime, Int, Int, GitHubRepo] =
    DeriveSchema.gen[GitHubRepo]

  // Type-safe accessors for the fields, used to build queries, e.g. `ElasticQuery.range(GitHubRepo.stars).gt(100)`.
  val (id, organization, name, url, description, language, archived, lastCommitAt, stars, forks) =
    schema.makeAccessors(FieldAccessorBuilder)

  implicit val encoder: JsonEncoder[GitHubRepo] = DeriveJsonEncoder.gen[GitHubRepo]
}
