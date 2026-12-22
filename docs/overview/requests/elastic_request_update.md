---
id: elastic_request_update
title: "Update Request"
description: "How to update an Elasticsearch document with a script or a partial document, or upsert it, with the Update request in ZIO Elasticsearch."
---

This request is used for updating a document either with script or with other document as parameter.

In order to use the `Update` request import the following:
```scala
import zio.elasticsearch.ElasticRequest.UpdateRequest
import zio.elasticsearch.ElasticRequest._
```

You can create a `Update` request using the `update` method with specified document this way:
```scala
// this import is required for using `IndexName` and `DocumentId`
import zio.elasticsearch._
import zio.schema.Schema

// example of document
final case class User(id: String, username: String)

val user: User = User(id = "1", username = "johndoe")

implicit val schema: Schema.CaseClass2[String, String, User] = DeriveSchema.gen[User]

val request = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user)
```

You can create a `Update` request using the `updateByScript` method with specified script this way:
```scala
import zio.elasticsearch._
import zio.elasticsearch.script.Script

val request = updateByScript(index = IndexName("index"), id = DocumentId("documentId"), script = Script("ctx._source.intField += params['factor']").params("factor" -> 2))
```

If you want to change the `upsert`, you can use the `orCreate` method:
```scala
val newUser: User = User(id = "2", username = "janedoe")

val requestWithUpsert = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).orCreate(newUser)
```

If you want to change the `refresh`, you can use `refresh`, `refreshFalse`, `refreshTrue` or `refreshWaitFor` method:
```scala
val requestWithRefresh = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).refresh(true)
val requestWithRefreshFalse = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).refreshFalse
val requestWithRefreshTrue = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).refreshTrue
val requestWithRefreshWaitFor = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).refreshWaitFor
```

`refreshWaitFor` makes the request wait until its changes are visible to search, without forcing a refresh (`refresh=wait_for`). You can also pass a `RefreshPolicy` (`True`, `False` or `WaitFor`, from `zio.elasticsearch.request`) to `refresh`.

If you want to change the `routing`, you can use the `routing` method:
```scala
// this import is required for using `Routing` also
import zio.elasticsearch._

val requestWithRouting = update(index = IndexName("index"), id = DocumentId("documentId"), doc = user).routing(Routing("routing"))
```

When executed, the request returns `UpdateOutcome.Updated`, `UpdateOutcome.Created` if the document did not exist and was created from the document given to `orCreate`, or `UpdateOutcome.Noop` if Elasticsearch responds with `"result": "noop"`.
For an update with a document, that happens when the update leaves the document unchanged.
For `updateByScript`, it happens only when the script sets `ctx.op = 'none'`: a script that writes back the same values still returns `UpdateOutcome.Updated`.

You can find more information about `Update` request [here](https://www.elastic.co/guide/en/elasticsearch/reference/7.17/docs-update.html).
