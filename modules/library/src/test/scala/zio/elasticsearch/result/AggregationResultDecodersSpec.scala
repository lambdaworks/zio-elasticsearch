package zio.elasticsearch.result

import zio.Chunk
import zio.test.Assertion.{contains, isEmpty}
import zio.test._

import java.io.File
import java.lang.reflect.Modifier
import java.util.jar.JarFile

object AggregationResultDecodersSpec extends ZIOSpecDefault {

  def spec: Spec[TestEnvironment, Any] =
    suite("AggregationResult decoders")(
      test("every aggregation result has a companion decoder registered for all of its typed keys") {
        val unregistered =
          resultClasses.filterNot(resultClass =>
            companionDecoder(resultClass).exists(decoder =>
              decoder.typedKeys.nonEmpty && decoder.typedKeys.forall(AggregationResult.decoders.contains)
            )
          )

        assert(resultClasses.map(_.getName))(contains(classOf[AvgAggregationResult].getName)) &&
        assert(unregistered.map(_.getName))(isEmpty)
      },
      test("no typed key is used by more than one aggregation result") {
        val typedKeys = resultClasses.flatMap(companionDecoder(_).toList.flatMap(_.typedKeys))

        assert(typedKeys.diff(typedKeys.distinct))(isEmpty)
      }
    )

  private val packagePath: String = "zio/elasticsearch/result/"

  /**
   * All concrete classes in this package that extend [[AggregationResult]], found on the classpath, so that a new
   * result type is checked without being listed here.
   */
  private lazy val resultClasses: Chunk[Class[_]] = {
    val location = new File(classOf[AggregationResult].getProtectionDomain.getCodeSource.getLocation.toURI)

    val classFiles: Chunk[String] =
      if (location.isDirectory)
        Chunk
          .fromArray(Option(new File(location, packagePath).listFiles).getOrElse(Array.empty[File]))
          .map(_.getName)
      else {
        val jar = new JarFile(location)
        try {
          val entries = jar.entries
          Chunk
            .fromIterator(Iterator.continually(entries).takeWhile(_.hasMoreElements).map(_.nextElement.getName))
            .collect { case name if name.startsWith(packagePath) => name.stripPrefix(packagePath) }
            .filterNot(_.contains('/'))
        } finally jar.close()
      }

    classFiles
      .filter(_.endsWith(".class"))
      .map(file => Class.forName(packagePath.replace('/', '.') + file.stripSuffix(".class"), false, loader))
      .filter(resultClass =>
        classOf[AggregationResult].isAssignableFrom(resultClass) &&
          !resultClass.isInterface &&
          !Modifier.isAbstract(resultClass.getModifiers)
      )
  }

  private def loader: ClassLoader = classOf[AggregationResult].getClassLoader

  private def companionDecoder(resultClass: Class[_]): Option[AggregationResultDecoder[_]] =
    scala.util
      .Try(Class.forName(resultClass.getName + "$", true, loader).getField("MODULE$").get(null))
      .toOption
      .collect { case decoder: AggregationResultDecoder[_] => decoder }
}
