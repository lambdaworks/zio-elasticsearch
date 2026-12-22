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

package zio.elasticsearch.script

import zio.Chunk
import zio.elasticsearch.ElasticPrimitive.ElasticPrimitiveOps
import zio.elasticsearch.script.options._
import zio.json.ast.Json
import zio.json.ast.Json.{Arr, Obj, Str}

final case class Script private[elasticsearch] (
  private val source: String,
  private val params: Map[String, Any],
  private val lang: Option[ScriptLang]
) extends HasLang[Script]
    with HasParams[Script] { self =>

  def lang(value: ScriptLang): Script =
    self.copy(lang = Some(value))

  def params(values: (String, Any)*): Script =
    self.copy(params = params ++ values.toMap)

  private[elasticsearch] def toJson: Json =
    Obj(
      Chunk(
        self.lang.map(lang => "lang" -> Str(lang.toString)),
        Some("source" -> source.toJson),
        if (params.nonEmpty) {
          Some("params" -> Obj(Chunk.fromIterable(params).map { case (key, value) =>
            key -> Script.paramToJson(value)
          }))
        } else {
          None
        }
      ).flatten
    )
}

object Script {
  def apply(source: String): Script =
    Script(source = source, params = Map.empty, lang = None)

  private def paramToJson(value: Any): Json =
    value match {
      case null | None       => Json.Null
      case Some(value)       => paramToJson(value)
      case value: Json       => value
      case value: BigDecimal => value.toJson
      case value: BigInt     => value.toJson
      case value: Boolean    => value.toJson
      case value: Byte       => value.toJson
      case value: Double     => value.toJson
      case value: Float      => value.toJson
      case value: Int        => value.toJson
      case value: Long       => value.toJson
      case value: Short      => value.toJson
      case value: Map[_, _]  =>
        Obj(Chunk.fromIterable(value).map { case (key, value) => key.toString -> paramToJson(value) })
      case value: Iterable[_] => Arr(Chunk.fromIterable(value).map(paramToJson))
      case value: Array[_]    => Arr(Chunk.fromIterable(value.toSeq).map(paramToJson))
      case _                  => value.toString.toJson
    }
}

sealed trait ScriptLang

case object Expression extends ScriptLang {
  override def toString: String = "expression"
}

@deprecated("Elasticsearch does not support `java` as a script language. Use `Painless` instead.", "0.7.0")
case object Java extends ScriptLang {
  override def toString: String = "java"
}

case object Mustache extends ScriptLang {
  override def toString: String = "mustache"
}

case object Painless extends ScriptLang {
  override def toString: String = "painless"
}
