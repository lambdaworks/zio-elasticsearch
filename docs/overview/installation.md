---
id: overview_installation
title: "Installation"
description: "How to add ZIO Elasticsearch to an sbt project, with the dependency for the latest stable release and for snapshot versions."
---

To use the latest stable version of ZIO Elasticsearch, add the following line to your `build.sbt` file:

```scala mdoc:passthrough
println(s"""```scala""")
println(s"""libraryDependencies += "${zio.elasticsearch.BuildInfo.organization}" %% "${zio.elasticsearch.BuildInfo.name}" % "${"[^+]*".r.findFirstIn(zio.elasticsearch.BuildInfo.version).getOrElse("x.y.z")}"""")
println(s"""```""")
```

However, if you want to use the latest version of the ZIO Elasticsearch library, add the following to your `build.sbt` file:

```scala mdoc:passthrough
println(s"""```scala""")
println(s"""resolvers += "Sonatype Central Snapshots" at "https://central.sonatype.com/repository/maven-snapshots"""")
println()
println(s"""libraryDependencies += "${zio.elasticsearch.BuildInfo.organization}" %% "${zio.elasticsearch.BuildInfo.name}" % "${zio.elasticsearch.BuildInfo.version.replaceAll("\\+[0-9]{8}-[0-9]{4}", "")}"""")
println(s"""```""")
```
