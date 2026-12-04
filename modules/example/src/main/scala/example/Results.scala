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

import zio.Chunk
import zio.json.{DeriveJsonEncoder, JsonEncoder}
import zio.schema.{DeriveSchema, Schema}

/**
 * A repository found by a full-text search, with the metadata of its search hit: its `_id`, its `_score`, and the
 * highlighted fragments of its description.
 */
final case class FoundRepository(id: String, score: Option[Double], highlights: Chunk[String], repository: GitHubRepo)

object FoundRepository {
  implicit val encoder: JsonEncoder[FoundRepository] = DeriveJsonEncoder.gen[FoundRepository]
}

/**
 * The number of repositories in a bucket of an aggregation, e.g. per language.
 */
final case class BucketCount(key: String, count: Long)

object BucketCount {
  implicit val encoder: JsonEncoder[BucketCount] = DeriveJsonEncoder.gen[BucketCount]
}

/**
 * A page of search results, with the number of repositories per language among all matching ones.
 */
final case class SearchResults(total: Long, repositories: Chunk[GitHubRepo], languages: Chunk[BucketCount])

object SearchResults {
  implicit val encoder: JsonEncoder[SearchResults] = DeriveJsonEncoder.gen[SearchResults]
}

/**
 * A page of sorted repositories. `next` is the `search_after` value to read the next page with, if there may be one.
 */
final case class SortedPage(repositories: Chunk[GitHubRepo], next: Option[String])

object SortedPage {
  implicit val encoder: JsonEncoder[SortedPage] = DeriveJsonEncoder.gen[SortedPage]
}

/**
 * Statistics of the stars of the repositories of an organization.
 */
final case class OrganizationStatistics(
  organization: String,
  repositories: Long,
  totalStars: Double,
  maxStars: Option[Double],
  averageStars: Option[Double],
  averageForks: Option[Double]
)

object OrganizationStatistics {
  implicit val encoder: JsonEncoder[OrganizationStatistics] = DeriveJsonEncoder.gen[OrganizationStatistics]
}

/**
 * The aggregations of `GET /api/repositories/statistics`.
 *
 * @param organizations
 *   the organizations with the most stars in total
 * @param languages
 *   the number of repositories per language
 * @param activity
 *   the number of repositories per year of their last commit
 * @param stars
 *   the number of repositories per range of stars
 */
final case class Statistics(
  organizations: Chunk[OrganizationStatistics],
  languages: Chunk[BucketCount],
  activity: Chunk[BucketCount],
  stars: Chunk[BucketCount]
)

object Statistics {
  implicit val encoder: JsonEncoder[Statistics] = DeriveJsonEncoder.gen[Statistics]
}

/**
 * The repositories that `POST /api/repositories/{organization}/multi-get` found, and the IDs it did not find.
 */
final case class MultiGetResults(found: Chunk[GitHubRepo], missing: Chunk[String])

object MultiGetResults {
  implicit val encoder: JsonEncoder[MultiGetResults] = DeriveJsonEncoder.gen[MultiGetResults]
}

/**
 * The results of the two searches that `GET /api/repositories/overview` sends in one multi search request.
 */
final case class Overview(mostStarred: Chunk[GitHubRepo], recentlyPushed: Chunk[GitHubRepo])

object Overview {
  implicit val encoder: JsonEncoder[Overview] = DeriveJsonEncoder.gen[Overview]
}

/**
 * The partial document sent by `PUT /api/repositories/{organization}/{id}/archived`: an update only changes the fields
 * it contains.
 */
final case class ArchivedUpdate(archived: Boolean)

object ArchivedUpdate {
  implicit val schema: Schema[ArchivedUpdate] = DeriveSchema.gen[ArchivedUpdate]
}

/**
 * The number of repositories an update or delete by query changed.
 */
final case class ByQueryOutcome(total: Long, changed: Long)

object ByQueryOutcome {
  implicit val encoder: JsonEncoder[ByQueryOutcome] = DeriveJsonEncoder.gen[ByQueryOutcome]
}

/**
 * The field that `GET /api/repositories/sorted` sorts by, in descending order.
 */
sealed trait SortField

object SortField {
  case object Stars        extends SortField
  case object Forks        extends SortField
  case object LastCommitAt extends SortField

  def fromString(value: String): Option[SortField] =
    value match {
      case "stars"        => Some(Stars)
      case "forks"        => Some(Forks)
      case "lastCommitAt" => Some(LastCommitAt)
      case _              => None
    }
}
