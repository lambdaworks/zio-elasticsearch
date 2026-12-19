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

package zio.elasticsearch.request

import zio.elasticsearch.ElasticPrimitive.{ElasticPrimitive, ElasticPrimitiveOps}
import zio.json.ast.Json
import zio.json.ast.Json.Obj
import zio.{Chunk, Duration}

/**
 * The settings of an index, used when creating an index with [[zio.elasticsearch.ElasticRequest.createIndex]] or when
 * updating the settings of existing indices with [[zio.elasticsearch.ElasticRequest.updateSettings]].
 *
 * Settings are encoded with their full names (e.g. `index.number_of_replicas`), and a name given without the `index.`
 * prefix gets it. When the same setting is set more than once, the last value wins.
 */
sealed trait IndexSettings {

  /**
   * Disables the periodic refresh of the index, which speeds up bulk indexing. Documents become visible to search only
   * after an explicit refresh. Sets `index.refresh_interval` to `-1`.
   *
   * @return
   *   an instance of [[IndexSettings]] with the periodic refresh disabled.
   */
  def disableRefresh: IndexSettings

  /**
   * Sets `index.max_result_window`, the maximum value of `from + size` for searches on the index.
   *
   * @param value
   *   the maximum value of `from + size`
   * @return
   *   an instance of [[IndexSettings]] enriched with the `index.max_result_window` setting.
   */
  def maxResultWindow(value: Int): IndexSettings

  /**
   * Sets `index.number_of_replicas`, the number of replicas each primary shard has.
   *
   * @param value
   *   the number of replicas
   * @return
   *   an instance of [[IndexSettings]] enriched with the `index.number_of_replicas` setting.
   */
  def numberOfReplicas(value: Int): IndexSettings

  /**
   * Sets `index.number_of_shards`, the number of primary shards of the index. This is a static setting: it can only be
   * set when the index is created.
   *
   * @param value
   *   the number of primary shards
   * @return
   *   an instance of [[IndexSettings]] enriched with the `index.number_of_shards` setting.
   */
  def numberOfShards(value: Int): IndexSettings

  /**
   * Sets `index.refresh_interval`, how often the index is refreshed to make recent changes visible to search. A
   * negative or infinite interval disables the periodic refresh, like [[disableRefresh]].
   *
   * @param value
   *   the interval between two refreshes
   * @return
   *   an instance of [[IndexSettings]] enriched with the `index.refresh_interval` setting.
   */
  def refreshInterval(value: Duration): IndexSettings

  /**
   * Sets a setting that has no dedicated method, for example `index.blocks.write` or `index.codec`.
   *
   * @param name
   *   the name of the setting (e.g. `index.blocks.write`), with or without the `index.` prefix
   * @param value
   *   the value of the setting
   * @tparam A
   *   the type of the value, for which an implicit [[zio.elasticsearch.ElasticPrimitive.ElasticPrimitive]] is required
   * @return
   *   an instance of [[IndexSettings]] enriched with the given setting.
   */
  def setting[A: ElasticPrimitive](name: String, value: A): IndexSettings

  private[elasticsearch] def toJson: Json
}

object IndexSettings {

  /**
   * Index settings with no setting set: Elasticsearch uses its defaults.
   */
  val empty: IndexSettings = Settings(Chunk.empty)

  private final case class Settings(settings: Chunk[(String, Json)]) extends IndexSettings { self =>

    def disableRefresh: IndexSettings =
      set(RefreshInterval, Json.Str("-1"))

    def maxResultWindow(value: Int): IndexSettings =
      set("index.max_result_window", value.toJson)

    def numberOfReplicas(value: Int): IndexSettings =
      set("index.number_of_replicas", value.toJson)

    def numberOfShards(value: Int): IndexSettings =
      set("index.number_of_shards", value.toJson)

    def refreshInterval(value: Duration): IndexSettings =
      if (value.isNegative || value == Duration.Infinity) disableRefresh
      else set(RefreshInterval, Json.Str(timeValue(value)))

    def setting[A: ElasticPrimitive](name: String, value: A): IndexSettings =
      set(if (name.startsWith(IndexPrefix)) name else IndexPrefix + name, value.toJson)

    private[elasticsearch] def toJson: Json =
      Obj(settings)

    private def set(name: String, value: Json): IndexSettings =
      settings.indexWhere(_._1 == name) match {
        case -1    => Settings(settings :+ (name -> value))
        case index => Settings(settings.updated(index, name -> value))
      }
  }

  private final val IndexPrefix = "index."

  private final val RefreshInterval = "index.refresh_interval"

  private final val TimeUnits: Chunk[(Long, String)] =
    Chunk(
      86400000000000L -> "d",
      3600000000000L  -> "h",
      60000000000L    -> "m",
      1000000000L     -> "s",
      1000000L        -> "ms",
      1000L           -> "micros"
    )

  /**
   * Encodes the duration as an Elasticsearch time value, in the largest unit that represents it exactly.
   */
  private[elasticsearch] def timeValue(value: Duration): String = {
    val nanos = value.toNanos

    if (nanos == 0) "0s"
    else
      TimeUnits.collectFirst { case (unit, suffix) if nanos % unit == 0 => s"${nanos / unit}$suffix" }
        .getOrElse(s"${nanos}nanos")
  }
}
