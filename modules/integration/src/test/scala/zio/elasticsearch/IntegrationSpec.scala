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
import sttp.client4.{UriContext, asStringAlways, basicRequest}
import zio._
import zio.elasticsearch.ElasticQuery.matchAll
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.domain._
import zio.elasticsearch.utils.unsafeWrap
import zio.json.DecoderOps
import zio.json.ast.Json.Num
import zio.json.ast.{Json, JsonCursor}
import zio.test.Assertion.{containsString, hasMessage}
import zio.test.CheckVariants.CheckN
import zio.test.TestAspect.beforeAll
import zio.test.{Annotations, Assertion, Gen, Spec, TestAspect, TestAspectAtLeastR, ZIOSpecDefault, checkN}

import java.time.LocalDate

trait IntegrationSpec extends ZIOSpecDefault {

  val elasticsearchLayer: TaskLayer[Elasticsearch] =
    HttpClientZioBackend.layer() >>> ElasticExecutor.local >>> Elasticsearch.layer

  val index: IndexName = IndexName("users")

  val firstAliasIndex: IndexName = IndexName("alias-index-1")

  val secondAliasIndex: IndexName = IndexName("alias-index-2")

  val testAlias: IndexName = IndexName("alias-test")

  val closedIndex: IndexName = IndexName("closed-index")

  val deleteByQueryIndex: IndexName = IndexName("delete-by-query-index")

  val firstSearchIndex: IndexName = IndexName("search-index-1")

  val secondSearchIndex: IndexName = IndexName("search-index-2")

  val createIndexTestName: IndexName = IndexName("create-index-test-name")

  val firstMappingSettingsIndex: IndexName = IndexName("mapping-settings-index-1")

  val secondMappingSettingsIndex: IndexName = IndexName("mapping-settings-index-2")

  val firstCountIndex: IndexName = IndexName("count-index-1")

  val secondCountIndex: IndexName = IndexName("count-index-2")

  val firstSelectorIndex: IndexName = IndexName("selector-index-1")

  val secondSelectorIndex: IndexName = IndexName("selector-index-2")

  val updateByQueryIndex: IndexName = IndexName("update-by-query-index")

  val firstReindexSourceIndex: IndexName = IndexName("reindex-source-index-1")

  val secondReindexSourceIndex: IndexName = IndexName("reindex-source-index-2")

  val reindexDestIndex: IndexName = IndexName("reindex-dest-index")

  val geoBoundingBoxIndex: IndexName = IndexName("geo-bounding-box-index")

  val geoDistanceIndex: IndexName = IndexName("geo-distance-index")

  val ipRangeIndex: IndexName = IndexName("ip-range-index")

  val primitivesIndex: IndexName = IndexName("primitives-index")

  val refreshFailIndex: IndexName = IndexName("refresh-fail")

  val IndexPatternAll: IndexPattern = IndexPattern("_all")

  val geoPolygonIndex: IndexName = IndexName("geo-polygon-index")

  val geoShapeIndex: IndexName = IndexName("geo-shape-index")

  val geoShapeSourceIndex: IndexName = IndexName("geo-shape-source-index")

  val joinIndex: IndexName = IndexName("join-index")

  val suggesterIndex: IndexName = IndexName("suggester-index")

  val prepareElasticsearchIndexForTests: TestAspect[Nothing, Any, Throwable, Any] = beforeAll((for {
    _ <- Elasticsearch.execute(ElasticRequest.createIndex(index))
    _ <- Elasticsearch.execute(ElasticRequest.deleteByQuery(index, matchAll).refreshTrue)
  } yield ()).provide(elasticsearchLayer))

  def genIndexName: Gen[Any, IndexName] =
    Gen.stringBounded(10, 40)(Gen.alphaChar).map(name => unsafeWrap(name.toLowerCase)(IndexName))

  def genDocumentId: Gen[Any, DocumentId] =
    Gen.stringBounded(10, 40)(Gen.alphaNumericChar).map(DocumentId(_))

  def genGeoPoint: Gen[Any, GeoPoint] =
    for {
      latitude  <- Gen.bigDecimal(10, 90).map(_.setScale(2, BigDecimal.RoundingMode.HALF_UP).toDouble)
      longitude <- Gen.bigDecimal(10, 90).map(_.setScale(2, BigDecimal.RoundingMode.HALF_UP).toDouble)
    } yield GeoPoint(latitude, longitude)

  def genMultiWordString(minWords: Int = 2, maxWords: Int = 5): Gen[Any, String] =
    for {
      wordCount <- Gen.int(minWords, maxWords)
      words     <- Gen.listOfN(wordCount)(Gen.stringBounded(5, 10)(Gen.alphaChar))
    } yield words.mkString(" ")

  def genTestDocument: Gen[Any, TestDocument] = for {
    stringField     <- Gen.stringBounded(5, 10)(Gen.alphaChar)
    dateField       <- Gen.localDate(LocalDate.parse("2010-12-02"), LocalDate.parse("2022-12-05"))
    subDocumentList <- Gen.listOfBounded(1, 3)(genTestSubDocument)
    intField        <- Gen.int(1, 2000)
    doubleField     <- Gen.double(100, 2000)
    booleanField    <- Gen.boolean
    geoPointField   <- genGeoPoint
    vectorField     <- Gen.listOfN(5)(Gen.int(-10, 10))
  } yield TestDocument(
    stringField = stringField,
    dateField = dateField,
    subDocumentList = subDocumentList,
    intField = intField,
    doubleField = doubleField,
    booleanField = booleanField,
    geoPointField = geoPointField,
    vectorField = vectorField
  )

  def genTestSubDocument: Gen[Any, TestSubDocument] = for {
    stringField1 <- Gen.stringBounded(5, 10)(Gen.alphaChar)
    stringField2 <- Gen.stringBounded(5, 10)(Gen.alphaChar)
    longField    <- Gen.long(1, 75)
    intField     <- Gen.int(1, 200)
  } yield TestSubDocument(
    stringField = stringField1,
    nestedField = TestNestedField(stringField2, longField),
    intField = intField,
    intFieldList = Nil
  )

  def checkOnce: CheckN = checkN(1)

  /**
   * Elasticsearch 9.2 and later exclude dense vectors from `_source` by default for newly created indices. Ignore the
   * vector field when comparing the returned documents.
   */
  def withoutVectors(documents: Chunk[TestDocument]): Chunk[TestDocument] =
    documents.map(_.copy(vectorField = Nil))

  /**
   * Returns the number of search contexts (scroll contexts and point in times) currently open in the cluster.
   */
  def openSearchContexts: Task[Long] =
    getJson("_nodes/stats/indices/search").flatMap { json =>
      val openContexts = json
        .get(JsonCursor.field("nodes").isObject)
        .map(_.fields.map { case (_, node) =>
          node.get(OpenContexts) match {
            case Right(Num(value)) => value.longValue
            case _                 => 0L
          }
        }.sum)

      ZIO.fromEither(openContexts).mapError(error => new RuntimeException(s"Could not read node stats: $error"))
    }

  def assertException(substring: String): Assertion[Throwable] = hasMessage(containsString(substring))

  /**
   * Ignores the tests it is applied to if the Elasticsearch server is older than the given version.
   */
  def requiresElasticsearch(major: Int, minor: Int): TestAspectAtLeastR[Annotations] =
    new TestAspectAtLeastR[Annotations] {
      def some[R <: Annotations, E](spec: Spec[R, E])(implicit trace: Trace): Spec[R, E] =
        Spec.scoped[R](
          elasticsearchVersion.orDie.map { case (serverMajor, serverMinor) =>
            if (serverMajor > major || (serverMajor == major && serverMinor >= minor)) spec
            else spec @@ TestAspect.ignore
          }
        )
    }

  /**
   * The major and minor version of the Elasticsearch server, read once and shared by every test that needs it.
   */
  private lazy val elasticsearchVersion: Task[(Int, Int)] =
    Unsafe.unsafe { implicit unsafe =>
      Runtime.default.unsafe.run {
        getJson("").flatMap { json =>
          json.get(VersionNumber).map(_.value.split('.').toList) match {
            case Right(major :: minor :: _) if major.forall(_.isDigit) && minor.forall(_.isDigit) =>
              ZIO.succeed((major.toInt, minor.toInt))
            case other =>
              ZIO.fail(new RuntimeException(s"Could not read the Elasticsearch version: $other"))
          }
        }.memoize
      }.getOrThrowFiberFailure()
    }

  /**
   * Sends a GET request to the local Elasticsearch server and parses the response body as JSON, failing if the response
   * is not successful.
   */
  private def getJson(path: String): Task[Json] =
    ZIO.scoped {
      HttpClientZioBackend.scoped().flatMap { backend =>
        basicRequest
          .get(ElasticsearchUri.addPath(path.split('/').filter(_.nonEmpty).toSeq))
          .response(asStringAlways)
          .send(backend)
          .flatMap { response =>
            if (response.code.isSuccess)
              ZIO
                .fromEither(response.body.fromJson[Json])
                .mapError(error => new RuntimeException(s"Could not parse the response of GET /$path: $error"))
            else
              ZIO.fail(
                new RuntimeException(s"GET /$path failed with status ${response.code.code}: ${response.body}")
              )
          }
      }
    }

  private val ElasticsearchUri = uri"http://localhost:9200"

  private val OpenContexts =
    JsonCursor.field("indices").isObject.field("search").isObject.field("open_contexts")

  private val VersionNumber =
    JsonCursor.field("version").isObject.field("number").isString
}
