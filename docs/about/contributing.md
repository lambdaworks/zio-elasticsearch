---
id: about_contributing
title: "Contributing"
description: "How to contribute to ZIO Elasticsearch: the workflow, the checks to run, the binary compatibility policy and the code guidelines."
---

We welcome contributions from anybody wishing to participate. All code or documentation that is provided must be licensed under [Apache 2.0](https://github.com/lambdaworks/zio-elasticsearch/blob/main/LICENSE).

## General Workflow

1. Make sure you can license your work under Apache 2.0.

2. Before starting work, make sure there is an issue for it, and if not, make sure to create one. It can help accelerate the acceptance process if the change is agreed upon.

3. If you don't have write access to the repository, you should do your work on a local branch of your own fork. If you do have write access to the repository, you should avoid working directly on the main branch.
   
4. When your work is completed, verify it with following commands:

    ```shell
    sbt check
    sbt +test
    ```

    The integration and example tests need Elasticsearch on port 9200, which you can start with
    `docker compose -f docker/elasticsearch-8.x.yml up -d --wait`. To run only the unit tests, use `sbt library/test`.

5. Submit a Pull Request.

6. Anyone can comment on a Pull Request, and you are expected to answer questions or to incorporate feedback.

## Versioning

Until 1.0.0, a release that breaks binary compatibility (e.g. changes a type such as `Int` to `Long`, or removes a public method) bumps the minor version (0.6.x to 0.7.0), and a patch release (0.7.0 to 0.7.1) stays binary compatible with the previous release of the same minor version.

Binary compatibility is checked with [MiMa](https://github.com/lightbend-labs/mima) in CI:

```shell
sbt +library/mimaReportBinaryIssues
```

MiMa compares the library against the latest release tag before the current commit when the tag belongs to the minor series set by `mimaSeries` in `build.sbt`. Bump `mimaSeries` when starting work on a minor release with breaking changes. The first release tag in that series automatically enables the check for subsequent changes.

The published POM declares the same policy with `versionScheme := Some("early-semver")`, so sbt and Coursier can warn downstream projects about incompatible versions.

MiMa also checks `private[elasticsearch]` members, because they are public in bytecode, so an internal change that users can't see (e.g. a new package-private abstract method on a sealed trait such as `ElasticQuery`) can fail the check. If you are sure a reported problem doesn't affect users, exclude it in `mimaBinaryIssueFilters` of the `library` project, with a comment saying why it's safe.

Add these imports at the top of `build.sbt`:

```scala
import com.typesafe.tools.mima.core.{ProblemFilters, ReversedMissingMethodProblem}
```

Then add the filter to the library settings. This example uses a hypothetical new method:

```scala
mimaBinaryIssueFilters ++= List(
  // newInternalMethod is package-private and ElasticQuery is sealed.
  ProblemFilters.exclude[ReversedMissingMethodProblem]("zio.elasticsearch.query.ElasticQuery.newInternalMethod")
)
```

## General Guidelines

- We recommend for the work to be accompanied by unit tests.

- The commit messages should be clear and short, and if more details are needed, specify a body.

- Follow the structure of the code in this repository, and the formatting rules used. You can format your code properly with the following command:

    ```shell
    sbt prepare
    ```

- Keep the members of a class, trait or object in alphabetical order (ignoring case), with public members before private ones. Keep a natural order where there is one, such as units ordered by size, and `apply` first in companion objects.

- `README.md` is generated from `modules/docs/readme/README.md`. Edit the template, never `README.md` directly, and regenerate the README with the following commands:

    ```shell
    git fetch upstream --tags
    sbt docs/generateReadme
    ```

    The version in the README comes from the latest Git tag, so fetch the tags from the upstream repository first. Forks don't sync new tags, and a stale clone would downgrade the version in the README.
