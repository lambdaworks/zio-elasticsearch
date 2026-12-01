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

  private val unauthorized: String =
    """{"error":{"root_cause":[{"type":"security_exception","reason":"unable to authenticate user [elastic] for REST request [/repositories/_refresh]"}],"type":"security_exception","reason":"unable to authenticate user [elastic] for REST request [/repositories/_refresh]"},"status":401}"""

  private val forbidden: String =
    """{"error":{"root_cause":[{"type":"security_exception","reason":"action [indices:admin/refresh] is unauthorized for user [reader] with effective roles [viewer] on indices [repositories]"}],"type":"security_exception","reason":"action [indices:admin/refresh] is unauthorized for user [reader] with effective roles [viewer] on indices [repositories]"},"status":403}"""

  private def securityError(status: Int, reason: String, body: String): ElasticHttpException =
    ElasticHttpException(
      status = status,
      `type` = Some("security_exception"),
      reason = Some(reason),
      index = None,
      rootCause =
        Chunk(ErrorCause(`type` = "security_exception", reason = Some(reason), index = None, causedBy = None)),
      causedBy = None,
      body = body
    )

  private def executorLayer(code: StatusCode, body: String): TaskLayer[Elasticsearch] =
    (ZLayer.succeed(
      HttpClientZioBackend.stub.whenAnyRequest.thenRespond(ResponseStub.adjust(body, code))
    ) ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer

  def spec: Spec[TestEnvironment, Any] =
    suite("HttpExecutor error status")(
      suite("401 Unauthorized")(
        test("fail with UnauthorizedException holding the error of the response") {
          val reason = "unable to authenticate user [elastic] for REST request [/repositories/_refresh]"

          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(
              isSubtype[UnauthorizedException](
                equalTo(UnauthorizedException(securityError(401, reason, unauthorized)))
              ) &&
                hasMessage(
                  equalTo(
                    s"Wrong credentials provided. Elasticsearch responded with status 401, security_exception: $reason"
                  )
                )
            )
          )
        },
        test("fail with UnauthorizedException for a request with a decoded response") {
          assertZIO(
            Elasticsearch.execute(ElasticRequest.getById(index, DocumentId("1"))).documentAs[TestDocument].exit
          )(
            fails(isSubtype[UnauthorizedException](anything))
          )
        }
      ).provideShared(executorLayer(StatusCode.Unauthorized, unauthorized)),
      suite("403 Forbidden")(
        test("fail with ForbiddenException holding the error of the response") {
          val reason =
            "action [indices:admin/refresh] is unauthorized for user [reader] with effective roles [viewer] on indices [repositories]"

          assertZIO(Elasticsearch.execute(ElasticRequest.refresh(selectors = index)).exit)(
            fails(
              isSubtype[ForbiddenException](equalTo(ForbiddenException(securityError(403, reason, forbidden)))) &&
                hasMessage(
                  equalTo(
                    s"Insufficient privileges to perform the request. Elasticsearch responded with status 403, security_exception: $reason"
                  )
                )
            )
          )
        },
        test("fail with ForbiddenException for a request with a decoded response") {
          assertZIO(
            Elasticsearch.execute(ElasticRequest.getById(index, DocumentId("1"))).documentAs[TestDocument].exit
          )(
            fails(isSubtype[ForbiddenException](anything))
          )
        }
      ).provideShared(executorLayer(StatusCode.Forbidden, forbidden)),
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
                    index = Some("repositories"),
                    rootCause = Chunk(
                      ErrorCause(
                        `type` = "index_not_found_exception",
                        reason = Some("no such index [repositories]"),
                        index = Some("repositories"),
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
              index = None,
              causedBy = Some(
                ErrorCause(
                  `type` = "number_format_exception",
                  reason = Some("For input string: \"abc\""),
                  index = None,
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
                    index = None,
                    rootCause = Chunk(
                      ErrorCause(
                        `type` = "query_shard_exception",
                        reason = Some("failed to create query"),
                        index = None,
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
                    index = None,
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
                    index = None,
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
