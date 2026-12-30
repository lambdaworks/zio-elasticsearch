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

import zio.Chunk
import zio.elasticsearch.executor.response.{BulkOperation, BulkResponse, BulkResponseItem, Error, Shards}
import zio.elasticsearch.result.ErrorCause
import zio.json.DecoderOps
import zio.test.Assertion.{equalTo, isLeft, isRight}
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assert}

object BulkResponseSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("BulkResponse")(
      suite("decoding")(
        test("items of every operation") {
          val json =
            """
              |{
              |  "took": 5,
              |  "errors": false,
              |  "items": [
              |    { "create": { "_index": "index", "_id": "1", "_version": 1, "result": "created", "status": 201 } },
              |    { "delete": { "_index": "index", "_id": "2", "_version": 2, "result": "deleted", "status": 200 } },
              |    {
              |      "index": {
              |        "_index": "index",
              |        "_id": "3",
              |        "_version": 3,
              |        "result": "updated",
              |        "_shards": { "total": 2, "successful": 1, "failed": 0 },
              |        "status": 200
              |      }
              |    },
              |    { "update": { "_index": "index", "_id": "4", "_version": 4, "result": "noop", "status": 200 } }
              |  ]
              |}
              |""".stripMargin

          def item(operation: BulkOperation, id: String, version: Long, result: String, status: Int) =
            BulkResponseItem(
              operation = operation,
              index = "index",
              id = Some(id),
              version = Some(version),
              result = Some(result),
              shards = None,
              status = Some(status),
              error = None
            )

          assert(json.fromJson[BulkResponse])(
            isRight(
              equalTo(
                BulkResponse(
                  took = 5,
                  errors = false,
                  items = Chunk(
                    item(BulkOperation.Create, "1", 1L, "created", 201),
                    item(BulkOperation.Delete, "2", 2L, "deleted", 200),
                    item(BulkOperation.Index, "3", 3L, "updated", 200)
                      .copy(shards = Some(Shards(total = 2, successful = 1, failed = 0))),
                    item(BulkOperation.Update, "4", 4L, "noop", 200)
                  )
                )
              )
            )
          )
        },
        test("a failed item") {
          val json =
            """
              |{
              |  "update": {
              |    "_index": "index",
              |    "_id": "1",
              |    "status": 404,
              |    "error": {
              |      "type": "document_missing_exception",
              |      "reason": "[1]: document missing",
              |      "index_uuid": "uuid",
              |      "shard": "0",
              |      "index": "index"
              |    }
              |  }
              |}
              |""".stripMargin

          assert(json.fromJson[BulkResponseItem])(
            isRight(
              equalTo(
                BulkResponseItem(
                  operation = BulkOperation.Update,
                  index = "index",
                  id = Some("1"),
                  version = None,
                  result = None,
                  shards = None,
                  status = Some(404),
                  error = Some(
                    Error(
                      `type` = "document_missing_exception",
                      reason = Some("[1]: document missing"),
                      indexUuid = Some("uuid"),
                      shard = Some("0"),
                      index = Some("index"),
                      causedBy = None
                    )
                  )
                )
              )
            )
          )
        },
        test("items without an id or an error reason next to a successful item") {
          val json =
            """
              |{
              |  "took": 5,
              |  "errors": true,
              |  "items": [
              |    {
              |      "create": {
              |        "_index": "closed",
              |        "_id": null,
              |        "status": 400,
              |        "error": { "type": "index_closed_exception", "reason": "closed" }
              |      }
              |    },
              |    {
              |      "index": {
              |        "_index": "index",
              |        "_id": "1",
              |        "status": 500,
              |        "error": { "type": "null_pointer_exception", "reason": null }
              |      }
              |    },
              |    { "create": { "_index": "index", "_id": "2", "_version": 1, "result": "created", "status": 201 } }
              |  ]
              |}
              |""".stripMargin

          def error(errorType: String, reason: Option[String]) =
            Error(`type` = errorType, reason = reason, indexUuid = None, shard = None, index = None, causedBy = None)

          assert(json.fromJson[BulkResponse].map(_.items.map(item => (item.id, item.status, item.error))))(
            isRight(
              equalTo(
                Chunk(
                  (None, Some(400), Some(error("index_closed_exception", Some("closed")))),
                  (Some("1"), Some(500), Some(error("null_pointer_exception", None))),
                  (Some("2"), Some(201), None)
                )
              )
            )
          )
        },
        test("the cause of an error") {
          val json =
            """
              |{
              |  "type": "document_parsing_exception",
              |  "reason": "failed to parse field [age] of type [integer]",
              |  "caused_by": {
              |    "type": "illegal_argument_exception",
              |    "reason": null,
              |    "caused_by": { "type": "number_format_exception", "reason": "For input string: \"abc\"" }
              |  }
              |}
              |""".stripMargin

          val expected =
            ErrorCause(
              `type` = "illegal_argument_exception",
              reason = None,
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

          assert(json.fromJson[Error].map(_.causedBy))(isRight(equalTo(Option(expected))))
        },
        test("an error with a cause that cannot be read") {
          val json = """{ "type": "exception", "reason": "failed", "caused_by": { "reason": "unknown" } }"""

          assert(json.fromJson[Error].map(_.causedBy))(isRight(equalTo(Option.empty[ErrorCause])))
        },
        test("a version larger than an Int") {
          val json = """{ "index": { "_index": "index", "_id": "1", "_version": 3000000000 } }"""

          assert(json.fromJson[BulkResponseItem].map(_.version))(isRight(equalTo(Option(3000000000L))))
        },
        test("fail on an unknown operation") {
          val json = """{ "upsert": { "_index": "index" } }"""

          assert(json.fromJson[BulkResponseItem])(isLeft(equalTo("(Unknown bulk operation: upsert)")))
        },
        test("fail on an item with more than one operation") {
          val json = """{ "index": { "_index": "index", "_id": "1" }, "create": { "_index": "index", "_id": "1" } }"""

          assert(json.fromJson[BulkResponseItem])(isLeft)
        }
      )
    )
}
