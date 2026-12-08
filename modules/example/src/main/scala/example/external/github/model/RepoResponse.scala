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

package example.external.github.model

import zio.json.{DeriveJsonDecoder, JsonDecoder, jsonField}

final case class RepoResponse(
  id: Int,
  name: String,
  description: Option[String],
  language: Option[String],
  archived: Boolean,
  @jsonField("html_url")
  htmlUrl: String,
  @jsonField("pushed_at")
  pushedAt: Option[String],
  @jsonField("updated_at")
  updatedAt: String,
  @jsonField("stargazers_count")
  stars: Int,
  forks: Int,
  owner: RepoOwner
)

object RepoResponse {
  implicit val decoder: JsonDecoder[RepoResponse] = DeriveJsonDecoder.gen[RepoResponse]
}
