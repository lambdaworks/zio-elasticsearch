---
id: overview_bulkable
title: "Bulkable"
description: "How to send multiple index, update and delete operations in one Elasticsearch Bulk API call with ZIO Elasticsearch."
---

If you want to use Elasticsearch's Bulk API you can do so using the `bulk` method.
The `bulk` method accepts a sequence of bulkable requests which are `ElasticRequest` that inherit the `BulkableRequest` trait.
Bulk API for Elasticsearch supports only index, create, delete, and update actions and for that reason,
you can use only `Create`, `CreateOrUpdate`, `CreateWithId`, `DeleteById`, and `Update` in your bulkable requests.
The `refresh` parameter applies to the whole bulk operation, so it is ignored when set on the individual requests.
A bulk without requests succeeds without being sent to Elasticsearch.


```scala
final case class User(id: Int, name: String)

object User {
  implicit val schema: Schema.CaseClass2[Int, String, User] =
    DeriveSchema.gen[User]

  val (id, name) = schema.makeAccessors(FieldAccessorBuilder)
}

val request: BulkRequest = ElasticRequest.bulk(
  ElasticRequest.create[User](indexName, User(1, "John Doe")),
  ElasticRequest.create[User](indexName, DocumentId("documentId2"), User(2, "Jane Doe")),
  ElasticRequest.upsert[User](indexName, DocumentId("documentId3"), User(3, "Richard Roe")),
  ElasticRequest.deleteById(indexName, DocumentId("documentId2"))
)

Elasticsearch.execute(request)
```

When the bulk request has a global index, the bulkable requests can leave it out, including updates by script:

```scala
val requestWithIndex: BulkRequest = ElasticRequest.bulk(
  indexName,
  ElasticRequest.create[User](User(4, "John Smith")),
  ElasticRequest.updateByScript(DocumentId("documentId3"), Script("ctx._source.name = params['name']").params("name" -> "Richard Doe"))
)
```
