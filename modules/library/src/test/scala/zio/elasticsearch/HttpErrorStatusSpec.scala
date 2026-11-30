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

import sttp.client4.httpclient.zio.HttpClientZioBackend
import sttp.client4.testing.ResponseStub
import sttp.model.StatusCode
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.domain.TestDocument
import zio.elasticsearch.result.{
  ElasticHttpException,
  ErrorCause,
  ForbiddenException,
  UnauthorizedException,
  VersionConflictException
}
import zio.elasticsearch.script.Script
import zio.test.Assertion._
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assertZIO}
import zio.{Chunk, TaskLayer, ZLayer}

object HttpErrorStatusSpec extends ZIOSpecDefault {

  private val index: IndexName = IndexName("repositories")

  private val indexNotFound: String =
    """{"error":{"root_cause":[{"type":"index_not_found_exception","reason":"no such index [repositories]","index":"repositories"}],"type":"index_not_found_exception","reason":"no such index [repositories]","index":"repositories"},"status":404}"""

  private val searchPhaseFailed: String =
    """{"error":{"root_cause":[{"type":"query_shard_exception","reason":"failed to create query"}],"type":"search_phase_execution_exception","reason":"all shards failed","phase":"query","caused_by":{"type":"query_shard_exception","reason":"failed to create query","caused_by":{"type":"number_format_exception","reason":"For input string: \"abc\""}}},"status":400}"""

  private def executorLayer(code: StatusCode): TaskLayer[Elasticsearch] =
    executorLayer(code, s"""{"error":{"type":"security_exception"},"status":${code.code}}""")

  private def executorLayer(code: StatusCode, body: String): TaskLayer[Elasticsearch] =
    (ZLayer.succeed(
      HttpClientZioBackend.stub.whenAnyRequest.thenRespond(ResponseStub.adjust(body, code))
    ) ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer

  def spec: Spec[TestEnvironment, Any] =
    suite("HttpExecutor error status")(
      suite("401 Unauthorized")(
        test("fail with UnauthorizedException") {
          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(equalTo(UnauthorizedException))
          )
        },
        test("fail with UnauthorizedException for a request with a decoded response") {
          assertZIO(
            Elasticsearch.execute(ElasticRequest.getById(index, DocumentId("1"))).documentAs[TestDocument].exit
          )(
            fails(equalTo(UnauthorizedException))
          )
        }
      ).provideShared(executorLayer(StatusCode.Unauthorized)),
      suite("403 Forbidden")(
        test("fail with ForbiddenException") {
          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(equalTo(ForbiddenException))
          )
        },
        test("fail with ForbiddenException for a request with a decoded response") {
          assertZIO(
            Elasticsearch.execute(ElasticRequest.getById(index, DocumentId("1"))).documentAs[TestDocument].exit
          )(
            fails(equalTo(ForbiddenException))
          )
        }
      ).provideShared(executorLayer(StatusCode.Forbidden)),
      suite("404 Not Found")(
        test("fail with ElasticHttpException holding the error of the response") {
          assertZIO(Elasticsearch.execute(ElasticRequest.search(selectors = index, query = matchAll)).exit)(
            fails(
              isSubtype[ElasticHttpException](
                equalTo(
                  ElasticHttpException(
                    status = 404,
                    `type` = Some("index_not_found_exception"),
                    reason = Some("no such index [repositories]"),
                    rootCause = Chunk(
                      ErrorCause(
                        `type` = "index_not_found_exception",
                        reason = Some("no such index [repositories]"),
                        causedBy = None
                      )
                    ),
                    causedBy = None,
                    body = indexNotFound
                  )
                )
              ) && hasMessage(
                equalTo(
                  "Elasticsearch responded with status 404, index_not_found_exception: no such index [repositories]"
                )
              )
            )
          )
        },
        test("fail with ElasticHttpException for delete by query on a missing index") {
          assertZIO(Elasticsearch.execute(ElasticRequest.deleteByQuery(index = index, query = matchAll)).exit)(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Int]("status", _.status, equalTo(404)) &&
                  hasField[ElasticHttpException, Option[String]](
                    "type",
                    _.`type`,
                    isSome(equalTo("index_not_found_exception"))
                  )
              )
            )
          )
        }
      ).provideShared(executorLayer(StatusCode.NotFound, indexNotFound)),
      suite("400 Bad Request")(
        test("fail with ElasticHttpException holding the root and nested causes of the error") {
          val causedBy =
            ErrorCause(
              `type` = "query_shard_exception",
              reason = Some("failed to create query"),
              causedBy = Some(
                ErrorCause(
                  `type` = "number_format_exception",
                  reason = Some("For input string: \"abc\""),
                  causedBy = None
                )
              )
            )

          assertZIO(Elasticsearch.execute(ElasticRequest.search(selectors = index, query = matchAll)).exit)(
            fails(
              isSubtype[ElasticHttpException](
                equalTo(
                  ElasticHttpException(
                    status = 400,
                    `type` = Some("search_phase_execution_exception"),
                    reason = Some("all shards failed"),
                    rootCause = Chunk(
                      ErrorCause(
                        `type` = "query_shard_exception",
                        reason = Some("failed to create query"),
                        causedBy = None
                      )
                    ),
                    causedBy = Some(causedBy),
                    body = searchPhaseFailed
                  )
                )
              )
            )
          )
        }
      ).provideShared(executorLayer(StatusCode.BadRequest, searchPhaseFailed)),
      suite("409 Conflict")(
        test("fail with ElasticHttpException when the response holds no update by query counts") {
          assertZIO(
            Elasticsearch
              .execute(ElasticRequest.updateAllByQuery(index = index, script = Script("ctx._source.a++")))
              .exit
          )(
            fails(
              isSubtype[ElasticHttpException](
                hasField[ElasticHttpException, Option[String]](
                  "type",
                  _.`type`,
                  isSome(equalTo("version_conflict_engine_exception"))
                )
              ) && not(isSubtype[VersionConflictException](anything))
            )
          )
        }
      ).provideShared(
        executorLayer(
          StatusCode.Conflict,
          """{"error":{"type":"version_conflict_engine_exception","reason":"version conflict"},"status":409}"""
        )
      ),
      suite("405 Method Not Allowed")(
        test("fail with ElasticHttpException holding the error message of the response") {
          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(
              isSubtype[ElasticHttpException](
                equalTo(
                  ElasticHttpException(
                    status = 405,
                    `type` = None,
                    reason = Some("Incorrect HTTP method for uri [/repositories/_refresh]"),
                    rootCause = Chunk.empty,
                    causedBy = None,
                    body = """{"error":"Incorrect HTTP method for uri [/repositories/_refresh]","status":405}"""
                  )
                )
              )
            )
          )
        }
      ).provideShared(
        executorLayer(
          StatusCode.MethodNotAllowed,
          """{"error":"Incorrect HTTP method for uri [/repositories/_refresh]","status":405}"""
        )
      ),
      suite("502 Bad Gateway")(
        test("fail with ElasticHttpException holding the response body") {
          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(
              isSubtype[ElasticHttpException](
                equalTo(
                  ElasticHttpException(
                    status = 502,
                    `type` = None,
                    reason = None,
                    rootCause = Chunk.empty,
                    causedBy = None,
                    body = "<html>Bad Gateway</html>"
                  )
                )
              ) && hasMessage(
                equalTo("Elasticsearch responded with status 502, response body: <html>Bad Gateway</html>")
              )
            )
          )
        }
      ).provideShared(executorLayer(StatusCode.BadGateway, "<html>Bad Gateway</html>"))
    )
}
