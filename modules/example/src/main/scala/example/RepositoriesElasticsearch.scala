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
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch._
import zio.elasticsearch.executor.response.BulkResponse
import zio.elasticsearch.query.ElasticQuery
import zio.elasticsearch.request.{CreationOutcome, DeletionOutcome}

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
    search(matchAll, from, size)

  def findById(organization: String, id: String): IO[RepositoryError, Option[GitHubRepo]] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.getById(index, DocumentId(id)).routing(routing))
               .documentAs[GitHubRepo]
               .mapError(ElasticsearchError(_))
    } yield res

  def create(repository: GitHubRepo): IO[RepositoryError, CreationOutcome] =
    for {
      routing <- routingOf(repository.organization)
      res     <- elasticsearch
               .execute(
                 ElasticRequest.create(index, DocumentId(repository.id), repository).routing(routing).refreshTrue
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
                    .execute(ElasticRequest.bulk(index, requests: _*).routing(routing))
                    .mapError(ElasticsearchError(_))
      _ <- failOnItemErrors(response)
    } yield ()

  def upsert(repository: GitHubRepo): IO[RepositoryError, Unit] =
    for {
      routing <- routingOf(repository.organization)
      _       <- elasticsearch
             .execute(
               ElasticRequest.upsert(index, DocumentId(repository.id), repository).routing(routing).refreshTrue
             )
             .mapError(ElasticsearchError(_))
    } yield ()

  def remove(organization: String, id: String): IO[RepositoryError, DeletionOutcome] =
    for {
      routing <- routingOf(organization)
      res     <- elasticsearch
               .execute(ElasticRequest.deleteById(index, DocumentId(id)).routing(routing).refreshFalse)
               .mapError(ElasticsearchError(_))
    } yield res

  def search(query: ElasticQuery[GitHubRepo], from: Int, size: Int): IO[RepositoryError, Chunk[GitHubRepo]] =
    elasticsearch
      .execute(ElasticRequest.search(index, query).from(from).size(size))
      .documentAs[GitHubRepo]
      .mapError(ElasticsearchError(_))

  private def failOnItemErrors(response: BulkResponse): IO[RepositoryError, Unit] = {
    val failures = response.items.flatMap(item => item.error.map(error => item.id -> error.reason))
    ZIO.fail(BulkItemsFailed(failures)).when(failures.nonEmpty).unit
  }

  private def routingOf(value: String): IO[RepositoryError, Routing.Type] =
    Routing.make(value).toZIO.mapError(InvalidRouting(_))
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
