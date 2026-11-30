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

package zio.elasticsearch.executor

import zio.elasticsearch.Elasticsearch

/**
 * The service provided by the [[zio.elasticsearch.ElasticExecutor]] layers, which
 * [[zio.elasticsearch.Elasticsearch.layer]] exposes as [[zio.elasticsearch.Elasticsearch]].
 *
 * It is not a subtype of [[zio.elasticsearch.Elasticsearch]], so that both layers can be passed to `ZLayer.make`
 * without providing [[zio.elasticsearch.Elasticsearch]] twice.
 */
private[elasticsearch] final class Executor private[elasticsearch] (
  private[elasticsearch] val elasticsearch: Elasticsearch
)
