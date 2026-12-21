package zio.elasticsearch

import sttp.client4.httpclient.zio.{HttpClientZioBackend, SttpClient}
import sttp.client4.testing.{ResponseStub, StubBody, WebSocketStreamBackendStub}
import sttp.client4.{GenericRequest, Response, StringBody}
import sttp.model.{Method, StatusCode}
import zio.elasticsearch.data.GeoPoint
import zio.elasticsearch.domain._
import zio.elasticsearch.executor.ElasticCredentials
import zio.test.ZIOSpecDefault
import zio.{Task, TaskLayer, ULayer, ZLayer}

import java.time.LocalDate

trait SttpBackendStubSpec extends ZIOSpecDefault {

  final case class StubMapping(request: GenericRequest[_, _] => Boolean, response: Response[StubBody])

  final implicit class SttpBackendStubOps[A](sttpBackendStub: WebSocketStreamBackendStub[Task, A]) {
    def addStubMapping(stubMapping: StubMapping): WebSocketStreamBackendStub[Task, A] =
      sttpBackendStub
        .whenRequestMatches(stubMapping.request)
        .thenRespond(stubMapping.response)
  }

  val index: IndexName = IndexName("repositories")

  val largeCountsIndex: IndexName = IndexName("large-counts")

  val nestedField: TestNestedField = TestNestedField("StringField", 1)

  val subDoc: TestSubDocument =
    TestSubDocument(
      stringField = "StringField",
      nestedField = nestedField,
      intField = 132,
      intFieldList = Nil
    )

  val doc: TestDocument =
    TestDocument(
      stringField = "StringField",
      subDocumentList = List(subDoc),
      dateField = LocalDate.parse("2020-10-11"),
      intField = 10,
      doubleField = 10.0,
      booleanField = true,
      geoPointField = GeoPoint(1.0, 1.0),
      vectorField = List(1, 5, -20)
    )

  val secondDoc: TestDocument =
    TestDocument(
      stringField = "StringField2",
      subDocumentList = Nil,
      dateField = LocalDate.parse("2020-12-12"),
      intField = 12,
      doubleField = 12.0,
      booleanField = true,
      geoPointField = GeoPoint(1.0, 1.0),
      vectorField = List()
    )

  private val url = "http://localhost:9200"

  private val acknowledged: String = """{"acknowledged":true}"""

  private val indexNotFoundResponse: Response[StubBody] = ResponseStub.adjust(
    """
      |{
      |  "error": {
      |    "root_cause": [
      |      {
      |        "type": "index_not_found_exception",
      |        "reason": "no such index [missing-index]",
      |        "index_uuid": "_na_",
      |        "index": "missing-index"
      |      }
      |    ],
      |    "type": "index_not_found_exception",
      |    "reason": "no such index [missing-index]",
      |    "index_uuid": "_na_",
      |    "index": "missing-index"
      |  },
      |  "status": 404
      |}""".stripMargin,
    StatusCode.NotFound
  )

  private val closeIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_close",
    response = ResponseStub.adjust("""{"acknowledged":true,"shards_acknowledged":true,"indices":{}}""")
  )

  private val closeIndexUnacknowledgedRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/unacknowledged-index/_close",
    response = ResponseStub.adjust("""{"acknowledged":false,"shards_acknowledged":false,"indices":{}}""")
  )

  private val getMappingRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_mapping",
    response = ResponseStub.adjust(
      """
        |{
        |  "repositories": {
        |    "mappings": {
        |      "properties": {
        |        "stringField": { "type": "keyword" }
        |      }
        |    }
        |  }
        |}""".stripMargin
    )
  )

  private val getMappingMissingIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/missing-index/_mapping",
    response = ResponseStub.adjust(
      """
        |{
        |  "error": {
        |    "root_cause": [
        |      {
        |        "type": "index_not_found_exception",
        |        "reason": "no such index [missing-index]",
        |        "index": "missing-index"
        |      }
        |    ],
        |    "type": "index_not_found_exception",
        |    "reason": "no such index [missing-index]",
        |    "index": "missing-index"
        |  },
        |  "status": 404
        |}""".stripMargin,
      StatusCode.NotFound
    )
  )

  private val getMappingUndecodableRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/undecodable-index/_mapping",
    response = ResponseStub.adjust("""{"undecodable-index":{}}""")
  )

  private val getSettingsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_settings",
    response = ResponseStub.adjust(
      """
        |{
        |  "repositories": {
        |    "settings": {
        |      "index": {
        |        "number_of_replicas": "1",
        |        "refresh_interval": "30s"
        |      }
        |    }
        |  }
        |}""".stripMargin
    )
  )

  private val openIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_open",
    response = ResponseStub.adjust("""{"acknowledged":true,"shards_acknowledged":true}""")
  )

  private val aliasExistsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.HEAD && r.uri.toString == s"$url/_alias/alias",
    response = ResponseStub.exact("Ok")
  )

  private val aliasExistsMissingRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.HEAD && r.uri.toString == s"$url/repositories/_alias/missing-alias",
    response = ResponseStub.exact("Not Found", StatusCode.NotFound)
  )

  private val deleteAliasRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.DELETE && r.uri.toString == s"$url/repositories/_alias/alias",
    response = ResponseStub.adjust("""{"acknowledged":true}""")
  )

  private val deleteAliasMissingRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.DELETE && r.uri.toString == s"$url/repositories/_alias/missing-alias",
    response = ResponseStub.adjust(
      """
        |{
        |  "error": {
        |    "root_cause": [
        |      {
        |        "type": "aliases_not_found_exception",
        |        "reason": "aliases [missing-alias] missing",
        |        "resource.type": "aliases",
        |        "resource.id": "missing-alias"
        |      }
        |    ],
        |    "type": "aliases_not_found_exception",
        |    "reason": "aliases [missing-alias] missing",
        |    "resource.type": "aliases",
        |    "resource.id": "missing-alias"
        |  },
        |  "status": 404
        |}""".stripMargin,
      StatusCode.NotFound
    )
  )

  private val getAliasRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/_alias/alias",
    response = ResponseStub.adjust(
      """
        |{
        |  "repositories-2": {
        |    "aliases": {
        |      "alias": {}
        |    }
        |  },
        |  "repositories": {
        |    "aliases": {
        |      "alias": {
        |        "filter": {
        |          "term": {
        |            "booleanField": true
        |          }
        |        },
        |        "index_routing": "routing",
        |        "search_routing": "routing",
        |        "is_write_index": true
        |      }
        |    }
        |  }
        |}""".stripMargin
    )
  )

  private val getAliasMissingRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_alias/missing-alias",
    response = ResponseStub.adjust("""{"error":"alias [missing-alias] missing","status":404}""", StatusCode.NotFound)
  )

  private val getAliasesRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_alias",
    response = ResponseStub.adjust("""{"repositories":{"aliases":{"second":{},"first":{"index_routing":"routing"}}}}""")
  )

  private val getAliasesMissingIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/missing-index/_alias",
    response = ResponseStub.adjust(
      """
        |{
        |  "error": {
        |    "root_cause": [
        |      {
        |        "type": "index_not_found_exception",
        |        "reason": "no such index [missing-index]",
        |        "index_uuid": "_na_",
        |        "index": "missing-index"
        |      }
        |    ],
        |    "type": "index_not_found_exception",
        |    "reason": "no such index [missing-index]",
        |    "index_uuid": "_na_",
        |    "index": "missing-index"
        |  },
        |  "status": 404
        |}""".stripMargin,
      StatusCode.NotFound
    )
  )

  private val getAliasesOfIndexNamedStatusRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/status/_alias",
    response = ResponseStub.adjust("""{"status":{"aliases":{"alias":{}}}}""")
  )

  private val getAliasesUndecodableRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/undecodable-aliases/_alias",
    response = ResponseStub.adjust("""{"undecodable-aliases":{"aliases":{"alias":{"is_write_index":"yes"}}}}""")
  )

  private val updateAliasesRequestStub: StubMapping = StubMapping(
    request =
      r => r.method == Method.POST && r.uri.toString == s"$url/_aliases" && !requestBodyContains(r, "missing-alias"),
    response = ResponseStub.adjust("""{"acknowledged":true,"errors":false}""")
  )

  private val updateAliasesWithFailedActionRequestStub: StubMapping = StubMapping(
    request =
      r => r.method == Method.POST && r.uri.toString == s"$url/_aliases" && requestBodyContains(r, "missing-alias"),
    response = ResponseStub.adjust(
      """
        |{
        |  "acknowledged": true,
        |  "errors": true,
        |  "action_results": [
        |    {
        |      "action": { "type": "add", "indices": ["repositories"], "aliases": ["alias"] },
        |      "status": 200
        |    },
        |    {
        |      "action": { "type": "remove", "indices": ["repositories"], "aliases": ["missing-alias"] },
        |      "status": 404,
        |      "error": {
        |        "type": "aliases_not_found_exception",
        |        "reason": "aliases [missing-alias] missing",
        |        "resource.type": "aliases",
        |        "resource.id": "missing-alias"
        |      }
        |    }
        |  ]
        |}""".stripMargin
    )
  )

  private val putMappingRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.PUT && r.uri.toString == s"$url/repositories/_mapping" &&
        r.body == StringBody("""{"properties":{"stringField":{"type":"keyword"}}}""", "utf-8"),
    response = ResponseStub.adjust(acknowledged)
  )

  private val updateSettingsRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.PUT && r.uri.toString == s"$url/repositories/_settings" &&
        r.body == StringBody("""{"index.number_of_replicas":2}""", "utf-8"),
    response = ResponseStub.adjust(acknowledged)
  )

  private val bulkRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/_bulk?refresh=true",
    response = ResponseStub.adjust(
      """
        |{
        | "took" : 3,
        | "errors" : false,
        | "items" : [
        |   {
        |     "create": {
        |       "_index": "repositories",
        |       "_type": "_doc",
        |       "_id": "123",
        |       "_version": 1,
        |       "result": "created",
        |       "_shards": {
        |         "total": 1,
        |         "successful": 1,
        |         "failed": 0
        |       },
        |       "_seq_no": 0,
        |       "_primary_term": 1,
        |       "status": 201
        |     }
        |   }
        | ]
        |}""".stripMargin
    )
  )

  private val bulkWithErrorRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/_bulk",
    response = ResponseStub.adjust(
      """
        |{
        | "took" : 3,
        | "errors" : true,
        | "items" : [
        |   {
        |     "update": {
        |       "_index": "repositories",
        |       "_id": "123",
        |       "status": 400,
        |       "error": {
        |         "type": "mapper_parsing_exception",
        |         "reason": "failed to parse field [name] of type [integer]"
        |       }
        |     }
        |   }
        | ]
        |}""".stripMargin
    )
  )

  private val countRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_count?routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "count": 2,
        |  "_shards": {
        |    "total": 2,
        |    "successful": 2,
        |    "failed": 0
        |  }
        |}""".stripMargin
    )
  )

  private val countLargeCountsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/large-counts/_count",
    response = ResponseStub.adjust(
      """
        |{
        |  "count": 3000000000,
        |  "_shards": {
        |    "total": 2,
        |    "successful": 2,
        |    "failed": 0
        |  }
        |}""".stripMargin
    )
  )

  private val createDocumentRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_doc?refresh=true&routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "_id": "V4x8q4UB3agN0z75fv5r"
        |}""".stripMargin,
      StatusCode.Created
    )
  )

  private val createIndexRequestWithoutMappingStub: StubMapping = StubMapping(
    request = r => r.method == Method.PUT && r.uri.toString == s"$url/repositories",
    response = ResponseStub.exact("Ok")
  )

  private val createIndexRequestWithMappingStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.PUT && r.uri.toString == s"$url/repositories" && r.body == StringBody(
        """
          |{
          |  "settings": {
          |    "index": {
          |      "number_of_shards": 1
          |    }
          |  },
          |  "mappings": {
          |    "_routing": {
          |      "required": true
          |    },
          |    "properties": {
          |      "id": {
          |        "type": "keyword"
          |      }
          |    }
          |  }
          |}
          |""".stripMargin,
        "utf-8"
      ),
    response = ResponseStub.exact("Ok")
  )

  private val createIndexAlreadyExistsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.PUT && r.uri.toString == s"$url/existing-index",
    response = ResponseStub.adjust(
      """
        |{
        |  "error": {
        |    "root_cause": [
        |      {
        |        "type": "resource_already_exists_exception",
        |        "reason": "index [existing-index/8mXGZ0lbQe6Ckn1j1Y1lDw] already exists",
        |        "index_uuid": "8mXGZ0lbQe6Ckn1j1Y1lDw",
        |        "index": "existing-index"
        |      }
        |    ],
        |    "type": "resource_already_exists_exception",
        |    "reason": "index [existing-index/8mXGZ0lbQe6Ckn1j1Y1lDw] already exists",
        |    "index_uuid": "8mXGZ0lbQe6Ckn1j1Y1lDw",
        |    "index": "existing-index"
        |  },
        |  "status": 400
        |}""".stripMargin,
      StatusCode.BadRequest
    )
  )

  private val createIndexInvalidMappingRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.PUT && r.uri.toString == s"$url/invalid-mapping-index",
    response = ResponseStub.adjust(
      """
        |{
        |  "error": {
        |    "root_cause": [
        |      {
        |        "type": "mapper_parsing_exception",
        |        "reason": "No handler for type [not_a_type] declared on field [id]"
        |      }
        |    ],
        |    "type": "mapper_parsing_exception",
        |    "reason": "Failed to parse mapping: No handler for type [not_a_type] declared on field [id]",
        |    "caused_by": {
        |      "type": "mapper_parsing_exception",
        |      "reason": "No handler for type [not_a_type] declared on field [id]"
        |    }
        |  },
        |  "status": 400
        |}""".stripMargin,
      StatusCode.BadRequest
    )
  )

  private val createOrUpdateRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.PUT && r.uri.toString == s"$url/repositories/_doc/V4x8q4UB3agN0z75fv5r?refresh=true&routing=routing",
    response = ResponseStub.exact("Created", StatusCode.Created)
  )

  private val createRequestWithGivenIdStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/repositories/_create/V4x8q4UB3agN0z75fv5r?refresh=true&routing=routing",
    response = ResponseStub.exact("Created", StatusCode.Created)
  )

  private val createRequestWithGivenIdAndWaitForRefreshStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/repositories/_create/V4x8q4UB3agN0z75fv5r?refresh=wait_for&routing=routing",
    response = ResponseStub.exact("Created", StatusCode.Created)
  )

  private val deleteByIdRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.DELETE && r.uri.toString == s"$url/repositories/_doc/V4x8q4UB3agN0z75fv5r?refresh=true&routing=routing",
    response = ResponseStub.exact("Ok")
  )

  private val deleteByIdMissingIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.DELETE && r.uri.toString == s"$url/missing-index/_doc/V4x8q4UB3agN0z75fv5r",
    response = indexNotFoundResponse
  )

  private val deleteByQueryRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/repositories/_delete_by_query?refresh=true&routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 2,
        |  "timed_out" : false,
        |  "total" : 3,
        |  "deleted" : 3,
        |  "batches" : 1,
        |  "version_conflicts" : 0,
        |  "noops" : 0,
        |  "failures" : []
        |}
        |""".stripMargin
    )
  )

  private val deleteByQueryProceedOnConflictsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_delete_by_query?conflicts=proceed",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 2,
        |  "timed_out" : false,
        |  "total" : 3,
        |  "deleted" : 1,
        |  "version_conflicts" : 2,
        |  "failures" : []
        |}
        |""".stripMargin
    )
  )

  private val deleteByQueryVersionConflictRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_delete_by_query",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 2,
        |  "timed_out" : false,
        |  "total" : 3,
        |  "deleted" : 1,
        |  "version_conflicts" : 2,
        |  "failures" : []
        |}
        |""".stripMargin,
      StatusCode.Conflict
    )
  )

  private val deleteIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.DELETE && r.uri.toString == s"$url/repositories",
    response = ResponseStub.exact("Ok")
  )

  private val existsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.HEAD && r.uri.toString == s"$url/repositories/_doc/example-id?routing=routing",
    response = ResponseStub.exact("Ok")
  )

  private val getByIdRequestStub: StubMapping = StubMapping(
    request =
      r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_doc/V4x8q4UB3agN0z75fv5r?routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "_index": "repositories",
        |  "_id": "V4x8q4UB3agN0z75fv5r",
        |  "_version": 3,
        |  "_seq_no": 7,
        |  "_primary_term": 1,
        |  "_routing": "routing",
        |  "found": true,
        |  "_source": {
        |    "stringField": "StringField",
        |    "subDocumentList": [
        |      {
        |        "stringField": "StringField",
        |        "nestedField": {
        |          "stringField": "StringField",
        |          "longField": 1
        |        },
        |        "intField": 132,
        |        "intFieldList": []
        |      }
        |    ],
        |    "dateField": "2020-10-11",
        |    "intField": 10,
        |    "doubleField": 10.0,
        |    "booleanField": true,
        |    "geoPointField": {
        |      "lat": 1.0,
        |      "lon": 1.0
        |    },
        |    "vectorField": [
        |      1,
        |      5,
        |      -20
        |    ]
        |  }
        |}""".stripMargin
    )
  )

  private val getByIdMissingIndexRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/missing-index/_doc/V4x8q4UB3agN0z75fv5r",
    response = indexNotFoundResponse
  )

  private val getByIdWithoutSourceRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_doc/no-source-id",
    response = ResponseStub.adjust("""{"_index":"repositories","_id":"no-source-id","found":true}""")
  )

  private val getByIdUndecodableRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_doc/undecodable-id",
    response = ResponseStub.adjust(
      """
        |{
        |  "_index": "repositories",
        |  "_id": 1,
        |  "found": true
        |}""".stripMargin
    )
  )

  private val multiGetRequestStub: StubMapping = StubMapping(
    request =
      r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_mget?realtime=false&routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "docs": [
        |    {
        |      "_index": "repositories",
        |      "_id": "V4x8q4UB3agN0z75fv5r",
        |      "_version": 1,
        |      "found": true,
        |      "_source": {
        |        "stringField": "StringField",
        |        "subDocumentList": [
        |          {
        |            "stringField": "StringField",
        |            "nestedField": {
        |              "stringField": "StringField",
        |              "longField": 1
        |            },
        |            "intField": 132,
        |            "intFieldList": []
        |          }
        |        ],
        |        "dateField": "2020-10-11",
        |        "intField": 10,
        |        "doubleField": 10.0,
        |        "booleanField": true,
        |        "geoPointField": {
        |          "lat": 1.0,
        |          "lon": 1.0
        |        },
        |        "vectorField": [
        |          1,
        |          5,
        |          -20
        |        ]
        |      }
        |    },
        |    {
        |      "_index": "repositories",
        |      "_id": "missing-id",
        |      "found": false
        |    }
        |  ]
        |}""".stripMargin
    )
  )

  private val multiGetAcrossIndicesRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/_mget",
    response = ResponseStub.adjust(
      """
        |{
        |  "docs": [
        |    {
        |      "_index": "repositories",
        |      "_id": "V4x8q4UB3agN0z75fv5r",
        |      "_version": 1,
        |      "found": true
        |    },
        |    {
        |      "_index": "missing-index",
        |      "_id": "V4x8q4UB3agN0z75fv5r",
        |      "error": {
        |        "root_cause": [
        |          {
        |            "type": "index_not_found_exception",
        |            "reason": "no such index [missing-index]",
        |            "resource.type": "index_or_alias",
        |            "resource.id": "missing-index",
        |            "index_uuid": "_na_",
        |            "index": "missing-index"
        |          }
        |        ],
        |        "type": "index_not_found_exception",
        |        "reason": "no such index [missing-index]",
        |        "resource.type": "index_or_alias",
        |        "resource.id": "missing-index",
        |        "index_uuid": "_na_",
        |        "index": "missing-index"
        |      }
        |    }
        |  ]
        |}""".stripMargin
    )
  )

  private val multiSearchRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/_msearch?max_concurrent_searches=2&typed_keys=true" &&
        r.header("Content-Type").contains("application/x-ndjson"),
    response = ResponseStub.adjust(
      """
        |{
        |  "took": 7,
        |  "responses": [
        |    {
        |      "took": 5,
        |      "timed_out": false,
        |      "_shards": {
        |        "total": 1,
        |        "successful": 1,
        |        "skipped": 0,
        |        "failed": 0
        |      },
        |      "hits": {
        |        "total": {
        |          "value": 1,
        |          "relation": "eq"
        |        },
        |        "max_score": 1,
        |        "hits": [
        |          {
        |            "_index": "repositories",
        |            "_id": "111",
        |            "_score": 1,
        |            "_source": {
        |              "stringField": "StringField",
        |              "subDocumentList": [
        |                {
        |                  "stringField": "StringField",
        |                  "nestedField": {
        |                    "stringField": "StringField",
        |                    "longField": 1
        |                  },
        |                  "intField": 132,
        |                  "intFieldList": []
        |                }
        |              ],
        |              "dateField": "2020-10-11",
        |              "intField": 10,
        |              "doubleField": 10.0,
        |              "booleanField": true,
        |              "geoPointField": {
        |                "lat": 1.0,
        |                "lon": 1.0
        |              },
        |              "vectorField": [
        |                1,
        |                5,
        |                -20
        |              ]
        |            }
        |          }
        |        ]
        |      },
        |      "aggregations": {
        |        "sterms#aggregation1": {
        |          "doc_count_error_upper_bound": 0,
        |          "sum_other_doc_count": 0,
        |          "buckets": [
        |            {
        |              "key": "name",
        |              "doc_count": 5
        |            }
        |          ]
        |        }
        |      },
        |      "status": 200
        |    },
        |    {
        |      "error": {
        |        "root_cause": [
        |          {
        |            "type": "index_not_found_exception",
        |            "reason": "no such index [missing-index]",
        |            "resource.type": "index_or_alias",
        |            "resource.id": "missing-index",
        |            "index_uuid": "_na_",
        |            "index": "missing-index"
        |          }
        |        ],
        |        "type": "index_not_found_exception",
        |        "reason": "no such index [missing-index]",
        |        "resource.type": "index_or_alias",
        |        "resource.id": "missing-index",
        |        "index_uuid": "_na_",
        |        "index": "missing-index"
        |      },
        |      "status": 404
        |    },
        |    {
        |      "error": {
        |        "root_cause": [
        |          {
        |            "type": "null_pointer_exception",
        |            "reason": null
        |          }
        |        ],
        |        "type": "null_pointer_exception",
        |        "reason": null
        |      },
        |      "status": 500
        |    },
        |    {
        |      "took": 1,
        |      "status": 200
        |    }
        |  ]
        |}""".stripMargin
    )
  )

  private val refreshRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.GET && r.uri.toString == s"$url/repositories/_refresh",
    response = ResponseStub.exact("OK")
  )

  private val reindexRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/_reindex?refresh=true&requests_per_second=500.0&slices=auto",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 1,
        |  "timed_out" : false,
        |  "total" : 3000000000,
        |  "created" : 1500000000,
        |  "updated" : 1000000000,
        |  "deleted" : 0,
        |  "batches" : 1,
        |  "version_conflicts" : 500000000,
        |  "noops" : 0,
        |  "failures" : []
        |}
        |""".stripMargin
    )
  )

  private val reindexInBackgroundRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/_reindex?wait_for_completion=false",
    response = ResponseStub.adjust("""{"task":"oTUltX4IQMOUUVeiohTt8A:12345"}""")
  )

  private val reindexVersionConflictRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/_reindex" && (r.body match {
        case StringBody(body, _, _) => body.contains("\"op_type\":\"create\"")
        case _                      => false
      }),
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 1,
        |  "timed_out" : false,
        |  "total" : 10,
        |  "created" : 7,
        |  "updated" : 0,
        |  "deleted" : 0,
        |  "version_conflicts" : 3,
        |  "failures" : []
        |}
        |""".stripMargin,
      StatusCode.Conflict
    )
  )

  private val searchRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && Set(
        s"$url/repositories/_search",
        s"$url/repositories/_search?allow_partial_search_results=false&preference=_local&routing=routing&search_type=dfs_query_then_fetch"
      ).contains(r.uri.toString),
    response = ResponseStub.adjust(
      """
        |{
        |  "took": 5,
        |  "timed_out": false,
        |  "terminated_early": true,
        |  "_shards": {
        |    "total": 8,
        |    "successful": 8,
        |    "failed": 0
        |  },
        |  "hits": {
        |    "total": {
        |      "value": 2,
        |      "relation": "relation"
        |    },
        |    "max_score": 1,
        |    "hits": [
        |      {
        |        "_index": "repositories",
        |        "_type": "type",
        |        "_id": "111",
        |        "_score": 1,
        |        "_explanation": {
        |          "value": 1,
        |          "description": "*:*",
        |          "details": []
        |        },
        |        "_source": {
        |          "stringField": "StringField",
        |          "subDocumentList": [
        |            {
        |              "stringField": "StringField",
        |              "nestedField": {
        |                "stringField": "StringField",
        |                "longField": 1
        |              },
        |              "intField": 132,
        |              "intFieldList": []
        |            }
        |          ],
        |          "dateField": "2020-10-11",
        |          "intField": 10,
        |          "doubleField": 10.0,
        |          "booleanField": true,
        |          "geoPointField": {
        |            "lat": 1.0,
        |            "lon": 1.0
        |          },
        |          "vectorField": [
        |            1,
        |            5,
        |            -20
        |          ]
        |        }
        |      }
        |    ]
        |  }
        |}""".stripMargin
    )
  )

  private val searchWithSuggestersRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/suggestions/_search?typed_keys=true",
    response = ResponseStub.adjust(
      """
        |{
        |  "took": 2,
        |  "timed_out": false,
        |  "_shards": {
        |    "total": 1,
        |    "successful": 1,
        |    "failed": 0
        |  },
        |  "hits": {
        |    "total": {
        |      "value": 0,
        |      "relation": "eq"
        |    },
        |    "max_score": null,
        |    "hits": []
        |  },
        |  "suggest": {
        |    "term#spelling": [
        |      {
        |        "text": "tset",
        |        "offset": 0,
        |        "length": 4,
        |        "options": [
        |          {
        |            "text": "test",
        |            "score": 0.75,
        |            "freq": 3
        |          }
        |        ]
        |      }
        |    ]
        |  }
        |}""".stripMargin
    )
  )

  private val searchWithAggregationRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && Set(
        s"$url/repositories/_search?typed_keys=true",
        s"$url/repositories/_search?routing=routing&typed_keys=true"
      ).contains(r.uri.toString),
    response = ResponseStub.adjust(
      """
        |{
        |  "took": 5,
        |  "timed_out": false,
        |  "_shards": {
        |    "total": 8,
        |    "successful": 8,
        |    "failed": 0
        |  },
        |  "hits": {
        |    "total": {
        |      "value": 2,
        |      "relation": "relation"
        |    },
        |    "max_score": 1,
        |    "hits": [
        |      {
        |        "_index": "repositories",
        |        "_type": "type",
        |        "_id": "111",
        |        "_score": 1,
        |        "_source": {
        |          "stringField": "StringField",
        |          "subDocumentList": [
        |            {
        |              "stringField": "StringField",
        |              "nestedField": {
        |                "stringField": "StringField",
        |                "longField": 1
        |              },
        |              "intField": 132,
        |              "intFieldList": []
        |            }
        |          ],
        |          "dateField": "2020-10-11",
        |          "intField": 10,
        |          "doubleField": 10.0,
        |          "booleanField": true,
        |          "geoPointField": {
        |            "lat": 1.0,
        |            "lon": 1.0
        |          },
        |          "vectorField": [
        |            1,
        |            5,
        |            -20
        |          ]
        |        }
        |      }
        |    ]
        |  },
        |  "aggregations": {
        |    "sterms#aggregation1": {
        |      "doc_count_error_upper_bound": 0,
        |      "sum_other_doc_count": 0,
        |      "buckets": [
        |        {
        |          "key": "name",
        |          "doc_count": 5
        |        }
        |      ]
        |    }
        |  }
        |}""".stripMargin
    )
  )

  private val updateRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/repositories/_update/V4x8q4UB3agN0z75fv5r?refresh=true&routing=routing",
    response = ResponseStub.exact("Updated")
  )

  private val updateNoopRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_update/noop-id",
    response = ResponseStub.adjust("""{"_index":"repositories","_id":"noop-id","_version":1,"result":"noop"}""")
  )

  private val updateByQueryRequestStub: StubMapping = StubMapping(
    request = r =>
      r.method == Method.POST && r.uri.toString == s"$url/repositories/_update_by_query?conflicts=proceed&refresh=true&routing=routing",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 1,
        |  "total" : 10,
        |  "updated" : 8,
        |  "deleted" : 0,
        |  "version_conflicts" : 2
        |}
        |""".stripMargin
    )
  )

  private val updateByQueryVersionConflictRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/repositories/_update_by_query?conflicts=abort",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 1,
        |  "total" : 10,
        |  "updated" : 7,
        |  "deleted" : 1,
        |  "version_conflicts" : 2
        |}
        |""".stripMargin,
      StatusCode.Conflict
    )
  )

  private val updateByQueryLargeCountsRequestStub: StubMapping = StubMapping(
    request = r => r.method == Method.POST && r.uri.toString == s"$url/large-counts/_update_by_query",
    response = ResponseStub.adjust(
      """
        |{
        |  "took" : 1,
        |  "total" : 3000000000,
        |  "updated" : 1500000000,
        |  "deleted" : 1000000000,
        |  "version_conflicts" : 500000000
        |}
        |""".stripMargin
    )
  )

  private val stubs: List[StubMapping] = List(
    aliasExistsRequestStub,
    aliasExistsMissingRequestStub,
    bulkRequestStub,
    bulkWithErrorRequestStub,
    countRequestStub,
    countLargeCountsRequestStub,
    closeIndexRequestStub,
    closeIndexUnacknowledgedRequestStub,
    createDocumentRequestStub,
    createIndexAlreadyExistsRequestStub,
    createIndexInvalidMappingRequestStub,
    createIndexRequestWithMappingStub,
    createIndexRequestWithoutMappingStub,
    createOrUpdateRequestStub,
    createRequestWithGivenIdStub,
    createRequestWithGivenIdAndWaitForRefreshStub,
    deleteAliasRequestStub,
    deleteAliasMissingRequestStub,
    deleteByIdRequestStub,
    deleteByIdMissingIndexRequestStub,
    deleteByQueryRequestStub,
    deleteByQueryProceedOnConflictsRequestStub,
    deleteByQueryVersionConflictRequestStub,
    deleteIndexRequestStub,
    existsRequestStub,
    getAliasRequestStub,
    getAliasMissingRequestStub,
    getAliasesRequestStub,
    getAliasesMissingIndexRequestStub,
    getAliasesOfIndexNamedStatusRequestStub,
    getAliasesUndecodableRequestStub,
    getByIdRequestStub,
    getByIdMissingIndexRequestStub,
    getByIdWithoutSourceRequestStub,
    getByIdUndecodableRequestStub,
    getMappingRequestStub,
    getMappingMissingIndexRequestStub,
    getMappingUndecodableRequestStub,
    getSettingsRequestStub,
    multiGetRequestStub,
    multiGetAcrossIndicesRequestStub,
    multiSearchRequestStub,
    openIndexRequestStub,
    putMappingRequestStub,
    refreshRequestStub,
    reindexRequestStub,
    reindexInBackgroundRequestStub,
    reindexVersionConflictRequestStub,
    searchRequestStub,
    searchWithAggregationRequestStub,
    searchWithSuggestersRequestStub,
    updateRequestStub,
    updateNoopRequestStub,
    updateAliasesRequestStub,
    updateAliasesWithFailedActionRequestStub,
    updateByQueryRequestStub,
    updateByQueryLargeCountsRequestStub,
    updateByQueryVersionConflictRequestStub,
    updateSettingsRequestStub
  )

  private def requestBodyContains(request: GenericRequest[_, _], value: String): Boolean =
    request.body match {
      case StringBody(body, _, _) => body.contains(value)
      case _                      => false
    }

  private val sttpBackendStubLayer: ULayer[SttpClient] =
    ZLayer.succeed(stubs.foldLeft(HttpClientZioBackend.stub)(_.addStubMapping(_)))

  val elasticsearchSttpLayer: TaskLayer[Elasticsearch] =
    (sttpBackendStubLayer ++ ZLayer.succeed(ElasticConfig.Default)) >>> ElasticExecutor.live >>> Elasticsearch.layer

  val credentials: ElasticCredentials.Basic =
    ElasticCredentials.Basic(username = "elastic", password = "secret-password")

  val elasticsearchSttpLayerWithCredentials: TaskLayer[Elasticsearch] =
    (sttpBackendStubLayer ++ ZLayer.succeed(ElasticConfig.Default.copy(credentials = Some(credentials)))) >>>
      ElasticExecutor.live >>> Elasticsearch.layer

}
