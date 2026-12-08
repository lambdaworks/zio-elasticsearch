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

import example.RepositoryError.{BulkItemsFailed, ElasticsearchError, InvalidRouting}
import example.config.ElasticsearchConfig
import zio._
import zio.elasticsearch.ElasticAggregation._
import zio.elasticsearch.ElasticHighlight.highlight
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.ElasticSort.sortBy
import zio.elasticsearch._
import zio.elasticsearch.aggregation.{AggregationOrder, CalendarInterval, RangeBound}
import zio.elasticsearch.executor.response.BulkResponse
import zio.elasticsearch.query.FunctionScoreFunction.fieldValueFactor
import zio.elasticsearch.query.sort.SortOrder.{Asc, Desc}
import zio.elasticsearch.query.{ElasticQuery, FieldValueFactorFunctionModifier, Fuzziness}
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome}
import zio.elasticsearch.result._
import zio.elasticsearch.script.Script
import zio.json.ast.Json
import zio.stream.Stream

import java.time.LocalDateTime
import scala.io.Source
import scala.util.Using

/**
 * Stores GitHub repositories in an Elasticsearch index, routed by their organization.
 */
final case class RepositoriesElasticsearch(elasticsearch: Elasticsearch, index: IndexName) {

  /**
   * Deletes the index if it exists, and creates it again with the mapping from `mapping.json`.
   */
  def recreateIndex: IO[RepositoryError, Unit] =
    (for {
      mapping <- ZIO.fromTry(Using(Source.fromURL(getClass.getResource("/mapping.json")))(_.mkString))
      _       <- elasticsearch.execute(ElasticRequest.deleteIndex(index))
      _       <- elasticsearch.execute(ElasticRequest.createIndex(index, mapping))
    } yield ()).mapError(ElasticsearchError(_))

  def findAll(from: Int, size: Int): IO[RepositoryError, Chunk[GitHubRepo]] =
    elasticsearch
      .execute(ElasticRequest.search(index, matchAll).from(from).size(size))
      .documentAs[GitHubRepo]
      .mapError(ElasticsearchError(_))

  def findById(organization: String, id: String): IO[RepositoryError, Option[GitHubRepo]] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.getById(index, DocumentId(id)).routing(routing))
               .documentAs[GitHubRepo]
               .mapError(ElasticsearchError(_))
    } yield res

  /**
   * Finds the repositories with the given IDs with one multi get request, in the order of the IDs. `None` stands for a
   * repository that does not exist.
   */
  def findAllById(
    organization: String,
    id: String,
    ids: Chunk[String]
  ): IO[RepositoryError, Chunk[Option[GitHubRepo]]] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.multiGet(index, DocumentId(id), ids.map(DocumentId(_)): _*).routing(routing))
               .documentAs[GitHubRepo]
               .mapError(ElasticsearchError(_))
    } yield res

  def exists(organization: String, id: String): IO[RepositoryError, Boolean] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.exists(index, DocumentId(id)).routing(routing))
               .mapError(ElasticsearchError(_))
    } yield res

  /**
   * Counts the repositories, or only those of the given language.
   */
  def count(language: Option[String]): IO[RepositoryError, Long] =
    elasticsearch
      .execute(
        language.fold(ElasticRequest.count(index))(language =>
          ElasticRequest.count(index, ElasticQuery.term(GitHubRepo.language, language))
        )
      )
      .mapError(ElasticsearchError(_))

  def create(repository: GitHubRepo): IO[RepositoryError, CreationOutcome] =
    for {
      routing <- routingOf(repository.organization)
      res     <- elasticsearch
               .execute(
                 ElasticRequest.create(index, DocumentId(repository.id), repository).routing(routing).refreshWaitFor
               )
               .mapError(ElasticsearchError(_))
    } yield res

  /**
   * Creates the repositories of an organization with one bulk request, which waits for a refresh so that they can be
   * searched as soon as it completes. Fails with [[RepositoryError.BulkItemsFailed]] if any of them is not created.
   */
  def createAll(organization: String, repositories: Chunk[GitHubRepo]): IO[RepositoryError, Unit] =
    for {
      routing  <- routingOf(organization)
      requests  = repositories.map(repository => ElasticRequest.create(DocumentId(repository.id), repository))
      response <- elasticsearch
                    .execute(ElasticRequest.bulk(index, requests: _*).routing(routing).refreshWaitFor)
                    .mapError(ElasticsearchError(_))
      _ <- failOnItemErrors(response)
    } yield ()

  /**
   * Creates or updates the repositories of an organization with one bulk request. Fails with
   * [[RepositoryError.BulkItemsFailed]] if any of them is not stored.
   */
  def upsertAll(organization: String, repositories: Chunk[GitHubRepo]): IO[RepositoryError, Unit] =
    for {
      routing  <- routingOf(organization)
      requests  = repositories.map(repository => ElasticRequest.upsert(DocumentId(repository.id), repository))
      response <- elasticsearch
                    .execute(ElasticRequest.bulk(index, requests: _*).routing(routing).refreshWaitFor)
                    .mapError(ElasticsearchError(_))
      _ <- failOnItemErrors(response)
    } yield ()

  def upsert(repository: GitHubRepo): IO[RepositoryError, Unit] =
    for {
      routing <- routingOf(repository.organization)
      _       <- elasticsearch
             .execute(
               ElasticRequest.upsert(index, DocumentId(repository.id), repository).routing(routing).refreshWaitFor
             )
             .mapError(ElasticsearchError(_))
    } yield ()

  /**
   * Sets whether a repository is archived with a partial update, which leaves the other fields as they are. Returns
   * `false` if the repository does not exist.
   */
  def setArchived(organization: String, id: String, archived: Boolean): IO[RepositoryError, Boolean] =
    for {
      routing <- routingOf(organization)
      res     <- whenFound(
               elasticsearch.execute(
                 ElasticRequest.update(index, DocumentId(id), ArchivedUpdate(archived)).routing(routing).refreshWaitFor
               )
             )
    } yield res

  /**
   * Adds stars to a repository with a script, which Elasticsearch runs on the stored document, so concurrent requests
   * do not overwrite each other. Returns `false` if the repository does not exist.
   */
  def addStars(organization: String, id: String, count: Int): IO[RepositoryError, Boolean] =
    for {
      routing <- routingOf(organization)
      script   = Script("ctx._source.stars += params.count").params("count" -> count)
      res     <- whenFound(
               elasticsearch.execute(
                 ElasticRequest.updateByScript(index, DocumentId(id), script).routing(routing).refreshWaitFor
               )
             )
    } yield res

  /**
   * Archives the repositories without a commit since the given time, with one update by query request. Fails with a
   * [[zio.elasticsearch.result.VersionConflictException]] if a repository is changed while it runs.
   */
  def archiveInactive(since: LocalDateTime): IO[RepositoryError, ByQueryOutcome] =
    elasticsearch
      .execute(
        ElasticRequest
          .updateByQuery(
            index,
            ElasticQuery.must(
              ElasticQuery.range(GitHubRepo.lastCommitAt).lt(since),
              ElasticQuery.term(GitHubRepo.archived, false)
            ),
            Script("ctx._source.archived = true")
          )
          .refreshTrue
      )
      .map(result => ByQueryOutcome(result.total, result.updated))
      .mapError(ElasticsearchError(_))

  /**
   * Deletes the archived repositories with one delete by query request.
   */
  def deleteArchived: IO[RepositoryError, ByQueryOutcome] =
    elasticsearch
      .execute(ElasticRequest.deleteByQuery(index, ElasticQuery.term(GitHubRepo.archived, true)).refreshTrue)
      .map(result => ByQueryOutcome(result.total, result.deleted))
      .mapError(ElasticsearchError(_))

  def remove(organization: String, id: String): IO[RepositoryError, DeletionOutcome] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.deleteById(index, DocumentId(id)).routing(routing).refreshWaitFor)
               .mapError(ElasticsearchError(_))
    } yield res

  /**
   * Makes the changes made since the last refresh searchable.
   */
  def refresh: IO[RepositoryError, Unit] =
    elasticsearch.execute(ElasticRequest.refresh(index)).unit.mapError(ElasticsearchError(_))

  /**
   * Searches the repositories, and counts the matching ones per language in the same request.
   */
  def search(query: ElasticQuery[GitHubRepo], from: Int, size: Int): IO[RepositoryError, SearchResults] =
    (for {
      result <- elasticsearch.execute(
                  ElasticRequest
                    .search(index, query, termsAggregation("languages", GitHubRepo.language).size(20))
                    .from(from)
                    .size(size)
                )
      repositories <- result.documentAs[GitHubRepo]
      total        <- result.total
      languages    <- result.asTermsAggregation("languages")
    } yield SearchResults(total, repositories, counts(languages.toList.flatMap(_.buckets))))
      .mapError(ElasticsearchError(_))

  /**
   * Searches the name and the description of the repositories for the given text, and returns them with their search
   * hit metadata. Matches of the whole text in the description rank higher, a word with a typo still matches a word of
   * the name, and more stars give a higher score.
   */
  def searchText(text: String, size: Int): IO[RepositoryError, Chunk[FoundRepository]] = {
    val nameText = GitHubRepo.name.suffix("text")

    val matching: ElasticQuery[GitHubRepo] =
      ElasticQuery.should(
        ElasticQuery.multiMatch(text).fields(nameText, GitHubRepo.description),
        ElasticQuery.matchPhrase(GitHubRepo.description, text).boost(2.0),
        ElasticQuery.fuzzy(nameText, text.toLowerCase).fuzziness(Fuzziness.Auto)
      )

    val query =
      ElasticQuery
        .functionScore(
          fieldValueFactor(GitHubRepo.stars).modifier(FieldValueFactorFunctionModifier.Log2p).missing(0)
        )
        .query(matching)

    (for {
      result <- elasticsearch.execute(
                  ElasticRequest.search(index, query).highlights(highlight(GitHubRepo.description)).size(size)
                )
      items <- result.items
      found <- ZIO.foreach(items) { item =>
                 ZIO
                   .fromEither(item.documentAs[GitHubRepo])
                   .mapError(e => DecodingException(e.message))
                   .map(repository =>
                     FoundRepository(
                       id = item.id.toString,
                       score = item.score,
                       highlights = item.highlight(GitHubRepo.description).getOrElse(Chunk.empty),
                       repository = repository
                     )
                   )
               }
    } yield found).mapError(ElasticsearchError(_))
  }

  /**
   * Searches the repositories with the simple query string syntax, e.g. `json | yaml -scala`.
   */
  def searchSimpleQueryString(text: String, size: Int): IO[RepositoryError, Chunk[GitHubRepo]] =
    elasticsearch
      .execute(
        ElasticRequest
          .search(index, ElasticQuery.simpleQueryString(text, GitHubRepo.name.suffix("text"), GitHubRepo.description))
          .size(size)
      )
      .documentAs[GitHubRepo]
      .mapError(ElasticsearchError(_))

  /**
   * Reads the repositories sorted by a field in descending order, a page at a time. The ID breaks ties, so every
   * repository has a unique position, and `after` (the sort values of the last repository of the previous page) gives
   * the next page, without the `from` + `size` limit of 10,000.
   */
  def sorted(by: SortField, after: Option[Json], size: Int): IO[RepositoryError, (Chunk[GitHubRepo], Option[Json])] = {
    val sort = by match {
      case SortField.Stars        => sortBy(GitHubRepo.stars)
      case SortField.Forks        => sortBy(GitHubRepo.forks)
      case SortField.LastCommitAt => sortBy(GitHubRepo.lastCommitAt)
    }
    val request =
      ElasticRequest.search(index, matchAll).sort(sort.order(Desc), sortBy(GitHubRepo.id).order(Asc)).size(size)

    (for {
      result       <- elasticsearch.execute(after.fold(request)(request.searchAfter))
      repositories <- result.documentAs[GitHubRepo]
      last         <- result.lastSortValue
    } yield (repositories, last.filter(_ => repositories.size == size))).mapError(ElasticsearchError(_))
  }

  /**
   * Streams all repositories, sorted by ID, a page at a time, with the scroll API or with `search_after` and a point in
   * time, depending on the `config`.
   */
  def streamAll(config: StreamConfig): Stream[RepositoryError, GitHubRepo] =
    elasticsearch
      .streamAs[GitHubRepo](ElasticRequest.search(index, matchAll).sort(sortBy(GitHubRepo.id)), config)
      .mapError(ElasticsearchError(_))

  /**
   * Finds the most starred and the most recently pushed repositories with one multi search request.
   */
  def overview(size: Int): IO[RepositoryError, Overview] =
    (for {
      result <- elasticsearch.execute(
                  ElasticRequest.multiSearch(
                    ElasticRequest.search(index, matchAll).sort(sortBy(GitHubRepo.stars).order(Desc)).size(size),
                    ElasticRequest.search(index, matchAll).sort(sortBy(GitHubRepo.lastCommitAt).order(Desc)).size(size)
                  )
                )
      results <- result.results
      found   <- ZIO.foreach(results)(_.documentAs[GitHubRepo])
    } yield Overview(mostStarred = found(0), recentlyPushed = found(1))).mapError(ElasticsearchError(_))

  /**
   * Aggregates the repositories with one aggregate request: the star statistics of the organizations with the most
   * stars, and the number of repositories per language, per year of their last commit and per range of stars. The
   * organizations are ordered by the sum of their stars in the `terms` aggregation itself, so that it returns the ten
   * with the most stars (a `bucket_sort` sub-aggregation would only reorder the ten with the most repositories).
   */
  def statistics: IO[RepositoryError, Statistics] = {
    val aggregation =
      termsAggregation("organizations", GitHubRepo.organization)
        .orderBy(AggregationOrder("stars.sum", Desc))
        .size(10)
        .withSubAgg(statsAggregation("stars", GitHubRepo.stars))
        .withSubAgg(avgAggregation("forks", GitHubRepo.forks))
        .withAgg(termsAggregation("languages", GitHubRepo.language).size(20))
        .withAgg(
          dateHistogramAggregation("activity", GitHubRepo.lastCommitAt, CalendarInterval.Year)
            .format("yyyy")
            .minDocCount(1)
        )
        .withAgg(
          rangeAggregation(
            "stars",
            GitHubRepo.stars,
            RangeBound().to(10),
            RangeBound().from(10).to(100),
            RangeBound().from(100).to(1000),
            RangeBound().from(1000)
          )
        )

    (for {
      result        <- elasticsearch.execute(ElasticRequest.aggregate(index, aggregation))
      organizations <- result.asTermsAggregation("organizations")
      languages     <- result.asTermsAggregation("languages")
      activity      <- result.asDateHistogramAggregation("activity")
      stars         <- result.asRangeAggregation("stars")
      perOrg        <- ZIO.foreach(Chunk.fromIterable(organizations.toList.flatMap(_.buckets))) { bucket =>
                  for {
                    stats <- ZIO.fromEither(bucket.subAggregationAs[StatsAggregationResult]("stars"))
                    forks <- ZIO.fromEither(bucket.subAggregationAs[AvgAggregationResult]("forks"))
                  } yield OrganizationStatistics(
                    organization = bucket.key,
                    repositories = bucket.docCount,
                    totalStars = stats.fold(0.0)(_.sum),
                    maxStars = stats.flatMap(_.max),
                    averageStars = stats.flatMap(_.avg),
                    averageForks = forks.flatMap(_.value)
                  )
                }
    } yield Statistics(
      organizations = perOrg,
      languages = counts(languages.toList.flatMap(_.buckets)),
      activity = Chunk
        .fromIterable(activity.toList.flatMap(_.buckets))
        .map(bucket => BucketCount(bucket.keyAsString.getOrElse(bucket.key.toString), bucket.docCount)),
      stars =
        Chunk.fromIterable(stars.toList.flatMap(_.buckets)).map(bucket => BucketCount(bucket.key, bucket.docCount))
    )).mapError(ElasticsearchError(_))
  }

  /**
   * The number of repositories per term, without the repositories that have no value (an empty string).
   */
  private def counts(buckets: Iterable[TermsAggregationBucketResult]): Chunk[BucketCount] =
    Chunk.fromIterable(buckets).collect {
      case bucket if bucket.key.nonEmpty => BucketCount(bucket.key, bucket.docCount)
    }

  private def failOnItemErrors(response: BulkResponse): IO[RepositoryError, Unit] = {
    val failures = response.items.flatMap(item => item.error.map(error => item.id -> error.reason))
    ZIO.fail(BulkItemsFailed(failures)).when(failures.nonEmpty).unit
  }

  private def routingOf(value: String): IO[RepositoryError, Routing.Type] =
    Routing.make(value).toZIO.mapError(InvalidRouting(_))

  /**
   * Runs an update, and returns `false` instead of failing if the document does not exist.
   */
  private def whenFound(update: Task[_]): IO[RepositoryError, Boolean] =
    update
      .as(true)
      .catchSome {
        case e: ElasticHttpException if e.status == 404 => ZIO.succeed(false)
      }
      .mapError(ElasticsearchError(_))
}

object RepositoriesElasticsearch {

  /**
   * Stores the repositories in the index from [[ElasticsearchConfig]].
   */
  lazy val live: ZLayer[Elasticsearch & ElasticsearchConfig, Config.Error, RepositoriesElasticsearch] =
    ZLayer {
      for {
        elasticsearch <- ZIO.service[Elasticsearch]
        index         <-
          ZIO.serviceWithZIO[ElasticsearchConfig](config =>
            ZIO.fromEither(config.indexName).mapError(Config.Error.InvalidData(Chunk("elasticsearch", "index"), _))
          )
      } yield RepositoriesElasticsearch(elasticsearch, index)
    }

}
