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

package example.config

/**
 * The configuration of the GitHub API client.
 *
 * @param organization
 *   the GitHub organization whose public repositories are indexed on startup
 * @param token
 *   an optional token sent with every request. Unauthenticated requests are limited to 60 per hour.
 */
final case class GitHubConfig(organization: String, token: Option[String])
