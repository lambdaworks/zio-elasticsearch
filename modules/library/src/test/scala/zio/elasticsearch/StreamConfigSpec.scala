package zio.elasticsearch

import zio.test.Assertion.{anything, equalTo, isSubtype, throws}
import zio.test._
import zio.{Duration, durationInt}

object StreamConfigSpec extends ZIOSpecDefault {
  def spec: Spec[TestEnvironment, Any] =
    suite("StreamConfig")(
      test("keepAliveFor encodes the duration as an Elasticsearch time value") {
        def keepAlive(value: Duration): String = StreamConfig.Scroll.keepAliveFor(value).keepAlive

        assert(keepAlive(90.seconds))(equalTo("90s")) &&
        assert(keepAlive(1500.millis))(equalTo("1500ms")) &&
        assert(keepAlive(5.minutes))(equalTo("5m")) &&
        assert(keepAlive(2.hours))(equalTo("2h"))
      },
      test("keepAliveFor rejects durations that are not positive and finite") {
        assert(StreamConfig.Scroll.keepAliveFor(Duration.Infinity))(
          throws(isSubtype[IllegalArgumentException](anything))
        ) &&
        assert(StreamConfig.Scroll.keepAliveFor(200000.days))(
          throws(isSubtype[IllegalArgumentException](anything))
        ) &&
        assert(StreamConfig.Scroll.keepAliveFor(Duration.Zero))(
          throws(isSubtype[IllegalArgumentException](anything))
        ) &&
        assert(StreamConfig.Scroll.keepAliveFor(Duration.fromSeconds(-5)))(
          throws(isSubtype[IllegalArgumentException](anything))
        )
      }
    )
}
