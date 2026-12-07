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

The configuration is in [`src/main/resources/application.conf`](src/main/resources/application.conf):

- `http.port`: the port of the HTTP service (`9000`).
- `elasticsearch.host` and `elasticsearch.port`: the Elasticsearch node (`localhost:9200`).
- `github.token`: an optional GitHub token, read from the `GITHUB_TOKEN` environment variable. Without it, the GitHub
  API allows 60 requests per hour, which is enough to start the application a few times. If GitHub cannot be reached
  or responds with an error (e.g. when the rate limit is exceeded), the application fails to start and logs the reason.

### Description

On startup, the **"repositories"** index is deleted and created again with the mapping in
[`src/main/resources/mapping.json`](src/main/resources/mapping.json). The repositories are then fetched from GitHub
(following all pages of the response) and stored with a single bulk request, routed by organization. The request waits
for a refresh, so the repositories can be searched as soon as the application has started.

### Endpoints

| Method   | Path                                           | Description                                                                                      |
|----------|------------------------------------------------|--------------------------------------------------------------------------------------------------|
| `GET`    | `/health`                                      | Health check.                                                                                    |
| `GET`    | `/api/repositories`                            | Repositories, paged with the `offset` (default `0`) and `limit` (default `10`) query parameters. |
| `GET`    | `/api/repositories/{organization}/{id}`        | A repository, or `404` if it does not exist.                                                     |
| `POST`   | `/api/repositories`                            | Creates a repository: `201`, or `409` if one with the same ID already exists.                    |
| `PUT`    | `/api/repositories/{organization}/{id}`        | Creates or updates a repository. The organization and ID of the body must match the path.        |
| `DELETE` | `/api/repositories/{organization}/{id}`        | Deletes a repository: `204`, or `404` if it does not exist.                                      |
| `POST`   | `/api/repositories/{organization}/bulk-upsert` | Creates or updates repositories in one bulk request. Their organization must match the path.     |
| `POST`   | `/api/repositories/search`                     | Searches repositories by criteria (see the Postman collection), paged like `GET /api/repositories`. |

`offset` + `limit` cannot be greater than 10,000, the default `index.max_result_window` of Elasticsearch.

Errors are returned as JSON, e.g. `{"errors":{"body":["Repository 1 does not exist."]}}`. When a request to
Elasticsearch fails, the details are logged and the response is a generic `500`. A bulk upsert in which some
repositories could not be stored responds with `500` and the IDs of those repositories.
