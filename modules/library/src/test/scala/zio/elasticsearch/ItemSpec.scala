package zio.elasticsearch

import zio.Chunk
import zio.elasticsearch.executor.response.Hit
import zio.elasticsearch.result.Item
import zio.json.ast.Json.{Num, Obj, Str}
import zio.test.Assertion.{equalTo, isSome}
import zio.test.{Spec, TestEnvironment, ZIOSpecDefault, assert}

object ItemSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("Item")(
      test("take the metadata of a hit") {
        val item = Item.fromHit(hit, innerHits = Map.empty)

        assert(item.raw)(equalTo(Obj("name" -> Str("parent")))) &&
        assert(item.index)(isSome(equalTo("index"))) &&
        assert(item.id)(isSome(equalTo(DocumentId("parent-id")))) &&
        assert(item.score)(isSome(equalTo(1.5))) &&
        assert(item.version)(isSome(equalTo(3L))) &&
        assert(item.seqNo)(isSome(equalTo(7L))) &&
        assert(item.primaryTerm)(isSome(equalTo(1L))) &&
        assert(item.routing)(isSome(equalTo(Routing("routing")))) &&
        assert(item.sort)(isSome(equalTo(Num(5))))
      },
      test("take the metadata of inner hits") {
        val innerHit = hit.copy(id = "parent-id", score = Some(0.5), source = Obj("name" -> Str("child")))
        val item     = Item.fromHit(hit, innerHits = Map("children" -> Chunk(innerHit)))

        assert(item.innerHit("children").map(_.map(child => (child.raw, child.id, child.index, child.score))))(
          isSome(
            equalTo(Chunk((Obj("name" -> Str("child")), Some(DocumentId("parent-id")), Some("index"), Some(0.5))))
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
      routing = Some("routing")
    )
}
