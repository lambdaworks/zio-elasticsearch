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
import zio.elasticsearch.executor.response.Hit
import zio.elasticsearch.result.Item
import zio.json.DecoderOps
import zio.json.ast.Json.{Num, Obj, Str}
import zio.test.Assertion.{equalTo, isRight, isSome}
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assert}

object ItemSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("Item")(
      test("take the metadata of a hit") {
        val item = Item.fromHit(hit, innerHits = Map.empty)

        assert(item.raw)(equalTo(Obj("name" -> Str("parent")))) &&
        assert(item.index)(equalTo("index")) &&
        assert(item.id)(equalTo(DocumentId("parent-id"))) &&
        assert(item.score)(isSome(equalTo(1.5))) &&
        assert(item.version)(isSome(equalTo(3L))) &&
        assert(item.seqNo)(isSome(equalTo(7L))) &&
        assert(item.primaryTerm)(isSome(equalTo(1L))) &&
        assert(item.routing)(isSome(equalTo(Routing("routing")))) &&
        assert(item.sort)(isSome(equalTo(Num(5)))) &&
        assert(item.explanation)(isSome(equalTo(Obj("value" -> Num(1.5))))) &&
        assert(item.matchedQueries)(equalTo(Chunk("first", "second")))
      },
      test("decode the matched queries of a hit") {
        val withMatchedQueries    = """{ "_index": "index", "_id": "id", "matched_queries": ["first", "second"] }"""
        val withoutMatchedQueries = """{ "_index": "index", "_id": "id" }"""

        def matchedQueries(json: String): Either[String, Chunk[String]] =
          json.fromJson[Hit].map(Item.fromHit(_, innerHits = Map.empty).matchedQueries)

        assert(matchedQueries(withMatchedQueries))(isRight(equalTo(Chunk("first", "second")))) &&
        assert(matchedQueries(withoutMatchedQueries))(isRight(equalTo(Chunk.empty[String])))
      },
      test("take the metadata of inner hits") {
        val innerHit =
          Hit(
            index = "child-index",
            id = "child-id",
            score = Some(0.5),
            source = Obj("name" -> Str("child")),
            innerHits = None,
            sort = Some(Num(2)),
            highlight = None,
            version = Some(4L),
            seqNo = Some(9L),
            primaryTerm = Some(2L),
            routing = Some("child-routing"),
            matchedQueries = Some(Chunk("child"))
          )
        val item = Item.fromHit(hit, innerHits = Map("children" -> Chunk(innerHit)))

        assert(item.innerHit("children"))(
          isSome(
            equalTo(
              Chunk(
                Item(
                  raw = Obj("name" -> Str("child")),
                  sort = Some(Num(2)),
                  index = "child-index",
                  id = DocumentId("child-id"),
                  score = Some(0.5),
                  version = Some(4L),
                  seqNo = Some(9L),
                  primaryTerm = Some(2L),
                  routing = Some(Routing("child-routing")),
                  matchedQueries = Chunk("child")
                )
              )
            )
          )
        )
      }
    )

  private val hit: Hit =
    Hit(
      index = "index",
      id = "parent-id",
      score = Some(1.5),
      source = Obj("name" -> Str("parent")),
      innerHits = None,
      sort = Some(Num(5)),
      highlight = None,
      version = Some(3L),
      seqNo = Some(7L),
      primaryTerm = Some(1L),
      routing = Some("routing"),
      explanation = Some(Obj("value" -> Num(1.5))),
      matchedQueries = Some(Chunk("first", "second"))
    )
}
