package zio.elasticsearch

import zio.elasticsearch.request.IndexSettings
import zio.elasticsearch.utils._
import zio.test.Assertion.equalTo
import zio.test._
import zio.{Duration, durationInt}

object IndexSettingsSpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("IndexSettings")(
      suite("encoding as JSON")(
        test("empty") {
          assert(IndexSettings.empty.toJson)(equalTo("{}".toJson))
        },
        test("numberOfShards, numberOfReplicas and maxResultWindow") {
          val settings = IndexSettings.empty.numberOfShards(3).numberOfReplicas(2).maxResultWindow(20000)

          val expected =
            """
              |{
              |  "index.number_of_shards": 3,
              |  "index.number_of_replicas": 2,
              |  "index.max_result_window": 20000
              |}
              |""".stripMargin

          assert(settings.toJson)(equalTo(expected.toJson))
        },
        test("refreshInterval") {
          def refreshInterval(value: Duration): String =
            IndexSettings.empty.refreshInterval(value).toJson.toString

          assert(refreshInterval(30.seconds))(equalTo("""{"index.refresh_interval":"30s"}""")) &&
          assert(refreshInterval(1500.millis))(equalTo("""{"index.refresh_interval":"1500ms"}""")) &&
          assert(refreshInterval(2.minutes))(equalTo("""{"index.refresh_interval":"2m"}""")) &&
          assert(refreshInterval(3.hours))(equalTo("""{"index.refresh_interval":"3h"}""")) &&
          assert(refreshInterval(2.days))(equalTo("""{"index.refresh_interval":"2d"}""")) &&
          assert(refreshInterval(90.seconds))(equalTo("""{"index.refresh_interval":"90s"}""")) &&
          assert(refreshInterval(Duration.Zero))(equalTo("""{"index.refresh_interval":"0s"}""")) &&
          assert(refreshInterval(Duration.fromSeconds(-5)))(equalTo("""{"index.refresh_interval":"-1"}""")) &&
          assert(refreshInterval(Duration.Infinity))(equalTo("""{"index.refresh_interval":"-1"}""")) &&
          assert(refreshInterval(200000.days))(equalTo("""{"index.refresh_interval":"-1"}"""))
        },
        test("disableRefresh") {
          assert(IndexSettings.empty.disableRefresh.toJson)(equalTo("""{"index.refresh_interval":"-1"}""".toJson))
        },
        test("setting") {
          val settings = IndexSettings.empty.setting("index.blocks.write", true).setting("index.codec", "default")

          assert(settings.toJson)(equalTo("""{"index.blocks.write":true,"index.codec":"default"}""".toJson))
        },
        test("setting adds the index prefix to names without it") {
          val settings =
            IndexSettings.empty.numberOfReplicas(2).setting("number_of_replicas", 3).setting("codec", "default")

          assert(settings.toJson.toString)(
            equalTo("""{"index.number_of_replicas":3,"index.codec":"default"}""")
          )
        },
        test("the last value set for a setting wins") {
          val settings =
            IndexSettings.empty
              .numberOfReplicas(1)
              .refreshInterval(1.second)
              .numberOfReplicas(2)
              .disableRefresh
              .setting("index.number_of_replicas", 3)

          assert(settings.toJson.toString)(
            equalTo("""{"index.number_of_replicas":3,"index.refresh_interval":"-1"}""")
          )
        }
      )
    )
}
