# ZIO Elasticsearch Example Application

An HTTP service that shows how to use the `zio-elasticsearch` library. On startup, it fetches the public GitHub
repositories of the [`zio`](https://github.com/zio) organization, stores them in Elasticsearch, and exposes endpoints
to read, write and search them.

It works with **Elasticsearch 7.x, 8.x and 9.x**.

### Running

1. Start Elasticsearch with one of the Docker Compose files in the [`docker`](../../docker) directory of this
   repository, e.g. for Elasticsearch 8.x:
   ```shell
   docker compose -f docker/elasticsearch-8.x.yml up -d
   ```
   Use `docker/elasticsearch-7.x.yml` or `docker/elasticsearch-9.x.yml` for the other versions. Elasticsearch listens
   on `localhost:9200`, and takes about 30 seconds to start.
2. Start the application from the root of this repository:
   ```shell
   ./sbt example/run
   ```
3. Check that the application is running at http://localhost:9000/health.
4. Explore the endpoints with the Postman collection
   ([`zio-elasticsearch-example.postman_collection.json`](zio-elasticsearch-example.postman_collection.json)).

### Configuration

The configuration is in [`src/main/resources/application.conf`](src/main/resources/application.conf). The defaults
match the local Docker setup above.

- `http.port`: the port of the HTTP service (`9000`).
- `elasticsearch`: the connection to Elasticsearch, turned into the library's `ElasticConfig`:
  - `nodes`: the nodes of the cluster (`host`, `port` and `useSSL`). Requests are spread over them, and sent to the
    next node if one cannot be connected to.
  - `index`: the index the repositories are stored in (`repositories`), validated with `IndexName.make`.
  - `username` and `password` (from `ELASTICSEARCH_USERNAME` and `ELASTICSEARCH_PASSWORD`), or `apiKey` (from
    `ELASTICSEARCH_API_KEY`): optional credentials.
  - `pathPrefix` (from `ELASTICSEARCH_PATH_PREFIX`): optional path under which Elasticsearch is available, e.g. `es`
    when it runs behind a reverse proxy at `https://host/es`.
  - `requestTimeout`: the maximum time to wait for a response from a node (`30 seconds`).
- `github.organization`: the GitHub organization whose repositories are indexed (`zio`).
- `github.token`: an optional GitHub token, read from the `GITHUB_TOKEN` environment variable. Without it, the GitHub
  API allows 60 requests per hour, which is enough to start the application a few times. If GitHub cannot be reached
  or responds with an error (e.g. when the rate limit is exceeded), the application fails to start and logs the reason.

### Code structure

- [`GitHubRepo`](src/main/scala/example/GitHubRepo.scala): the stored document. Its type-safe field accessors
  (`GitHubRepo.stars`, `GitHubRepo.lastCommitAt`, ...) are derived with `makeAccessors`, and used to build queries.
- [`RepositoriesElasticsearch`](src/main/scala/example/RepositoriesElasticsearch.scala): the requests sent to
  Elasticsearch through the `Elasticsearch` service. Start here to see how the library is used.
- [`Results`](src/main/scala/example/Results.scala): what the search and aggregation endpoints return.
- [`api/Repositories`](src/main/scala/example/api/Repositories.scala) and
  [`api/Search`](src/main/scala/example/api/Search.scala): the routes. Each handler is a single for-comprehension that
  fails with the error response to return; the helpers in [`api/package.scala`](src/main/scala/example/api/package.scala)
  decode the request and map failures.
- [`api/ErrorMapping`](src/main/scala/example/api/ErrorMapping.scala): maps the structured exceptions of the library
  (`VersionConflictException`, `UnauthorizedException`, `ElasticHttpException`, ...) to status codes.
- [`config`](src/main/scala/example/config): the configuration.

### Description

On startup, the repositories are fetched from GitHub (following all pages of the response). The **"repositories"**
index is then deleted and created again with the mapping in
[`src/main/resources/mapping.json`](src/main/resources/mapping.json), and the repositories are stored with a single
bulk request, routed by organization. The request waits
for a refresh, so the repositories can be searched as soon as the application has started.

### Endpoints

Each endpoint shows a part of the library. All paths start with `/api/repositories`, except `/health`. The
[Postman collection](zio-elasticsearch-example.postman_collection.json) has a request for each of them.

#### Documents

| Method   | Path                                 | Description                                                                                         | Library                                         |
|----------|--------------------------------------|-----------------------------------------------------------------------------------------------------|-------------------------------------------------|
| `GET`    | `/health`                            | Health check.                                                                                       |                                                 |
| `GET`    | `/`                                  | Repositories, paged with `offset` (default `0`) and `limit` (default `10`).                         | `search` with `from` / `size`                   |
| `GET`    | `/{organization}/{id}`               | A repository, or `404`.                                                                             | `getById` with `routing`                        |
| `HEAD`   | `/{organization}/{id}`               | `200` if the repository exists, `404` otherwise.                                                    | `exists`                                        |
| `POST`   | `/{organization}/multi-get`          | The repositories with the IDs of the body (a JSON array), and the IDs that were not found.          | `multiGet`                                      |
| `POST`   | `/`                                  | Creates a repository: `201`, or `409` if one with the same ID already exists.                       | `create`, `refreshWaitFor`                      |
| `PUT`    | `/{organization}/{id}`               | Creates or updates a repository. The organization and ID of the body must match the path.           | `upsert`, `refreshWaitFor`                      |
| `PUT`    | `/{organization}/{id}/archived`      | Sets whether a repository is archived (`{"archived": true}`), leaving the other fields as they are. | `update` with a partial document                |
| `POST`   | `/{organization}/{id}/stars`         | Adds `count` (default `1`) stars to a repository.                                                   | `updateByScript`                                |
| `DELETE` | `/{organization}/{id}`               | Deletes a repository: `204`, or `404`.                                                              | `deleteById`                                    |
| `POST`   | `/{organization}/bulk-upsert`        | Creates or updates repositories in one request. Their organization must match the path.             | `bulk`, with the result of each item checked    |
| `POST`   | `/archive-inactive?before=<date>`    | Archives the repositories without a commit since the date, e.g. `2025-01-01T00:00:00`.              | `updateByQuery` with a script                   |
| `DELETE` | `/archived`                          | Deletes the archived repositories.                                                                  | `deleteByQuery`                                 |
| `POST`   | `/refresh`                           | Makes the latest changes searchable.                                                                | `refresh`                                       |

#### Search and aggregations

| Method | Path                    | Description                                                                                                                                   | Library                                                                            |
|--------|-------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------|
| `POST` | `/search`               | Repositories that match the criteria of the body, paged like `GET /`, with their total and their number per language.                       | queries with type-safe fields, `search` with a `terms` aggregation                 |
| `GET`  | `/full-text?q=<text>`   | Repositories whose name or description match the text, with their `_id`, `_score` and highlighted description. More stars rank higher. A typo is only corrected when the text is a single word, e.g. `jsno`.       | `multiMatch`, `matchPhrase`, `fuzzy`, `functionScore`, `highlight`, hit metadata   |
| `GET`  | `/query-string?q=<text>`| Repositories that match a [simple query string](https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-simple-query-string-query.html), e.g. `json \| yaml`. | `simpleQueryString`                                                       |
| `GET`  | `/sorted`               | Repositories sorted by `by` (`stars`, `forks` or `lastCommitAt`), `size` at a time. Pass the `next` value of a page as `after` to get the next one. | `sort`, `searchAfter`                                                |
| `GET`  | `/export`               | All repositories as newline-delimited JSON, read `pageSize` at a time with the scroll API (`mode=scroll`) or with `search_after` and a point in time (`mode=search-after`). | `streamAs` with `StreamConfig`                  |
| `GET`  | `/count`                | The number of repositories, or of the repositories of a `language`.                                                                         | `count`                                                                            |
| `GET`  | `/statistics`           | The star statistics of the organizations with the most stars, and the number of repositories per language, per year of their last commit and per range of stars. | `aggregate` with `terms` (ordered by a sub-aggregation), `stats`, `avg`, `dateHistogram` and `range` aggregations, read with the typed accessors |
| `GET`  | `/overview`             | The most starred and the most recently pushed repositories (`size` of each).                                                                 | `multiSearch`                                                                      |

`offset` + `limit` cannot be greater than 10,000, the default `index.max_result_window` of Elasticsearch.

In the body of a repository, `description` and `language` can be left out, and are then stored as empty strings.
Unlike in the responses of the GitHub API, they cannot be `null`: such a body is rejected with `400`.

`GET /export` streams the response as the repositories are read. If reading fails after the first repositories were
sent, the status cannot change anymore: the error is logged, and the response ends early with status `200`.

Errors are returned as JSON, e.g. `{"errors":{"body":["Repository 1 does not exist."]}}`. When a request to
Elasticsearch fails, the details are logged, and the response only says what went wrong:

| Failure                                                       | Status |
|---------------------------------------------------------------|--------|
| Version conflict (`VersionConflictException`)                 | `409`  |
| Elasticsearch responded with `429 Too Many Requests`          | `503`  |
| Wrong credentials or missing privileges                       | `502`  |
| Any other error response (`ElasticHttpException`)             | `502`  |
| Elasticsearch cannot be connected to                          | `503`  |
| Elasticsearch did not respond within `requestTimeout`         | `504`  |
| Anything else, or some repositories of a bulk upsert failed   | `500`  |

### Tests

The tests send requests to the routes, which use an Elasticsearch running on `localhost:9200` (see
[Running](#running)). Each suite creates its own index (`example-test-repositories` and `example-test-search`) before
each test:

```shell
./sbt example/test
```
