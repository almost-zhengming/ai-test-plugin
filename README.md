# AI Test Plugin

AI Test Plugin is an IntelliJ IDEA plugin for inspecting Spring Boot APIs from source code, detecting datasource configuration, and reading database schema metadata through readonly JDBC connections.

This repository contains both:

- `ai-test-core`: the standalone parser and schema analysis engine
- `idea-plugin`: the IntelliJ IDEA plugin integration

The current release model is simple:

- source code is published in this repository
- installable plugin ZIP files are attached to GitHub Releases
- the plugin is installed manually with `Install Plugin from Disk...`

## Features

- Parse Spring Boot controllers and endpoint mappings
- Infer request DTOs and validation constraints
- Detect datasource configuration from `application.yml` or `application.properties`
- Read database schema metadata through readonly JDBC connections
- Show analysis results in an IntelliJ IDEA tool window

## Repository Layout

- `ai-test-core/`: parser, schema reader, completion planner, and CLI entry points
- `idea-plugin/`: IntelliJ plugin sources and `plugin.xml`
- `samples/springboot-demo/`: deterministic sample project used for checks
- `scripts/`: local build helpers
- `docs/`: MVP scope and planning notes

## Requirements

- JDK 17 for core compilation and self-checks
- JDK 21 for IntelliJ plugin packaging
- IntelliJ IDEA 2024.3 installation for the current packaging script
- Local JDBC drivers when building the plugin ZIP

Current local packaging script defaults:

- IntelliJ IDEA: `/Applications/IntelliJ IDEA.app`
- JDK 21: `~/.sdkman/candidates/java/21.0.6-amzn`
- JDK 17: `~/.sdkman/candidates/java/17.0.14-amzn`
- PostgreSQL JDBC: `~/.m2/repository/org/postgresql/postgresql/42.7.8/postgresql-42.7.8.jar`
- MySQL JDBC: `~/.m2/repository/mysql/mysql-connector-java/8.0.30/mysql-connector-java-8.0.30.jar`

## Local Development

Compile the core module:

```bash
mkdir -p out
find ai-test-core/src/main/java -name "*.java" | xargs javac -d out
```

Run the sample analyzer:

```bash
java -cp out com.aitest.plugin.core.Main samples/springboot-demo
```

Run schema reading against the detected sample datasource:

```bash
java -cp out com.aitest.plugin.core.Main samples/springboot-demo --schema
```

Run the current regression suite:

```bash
java -cp out com.aitest.plugin.core.SelfTest
```

Probe a database without storing credentials in the repository:

```bash
java -cp "out:/path/to/jdbc-driver.jar" \
  com.aitest.plugin.core.SchemaProbeMain \
  "jdbc:postgresql://host:5432/db" \
  username \
  password \
  org.postgresql.Driver
```

Plan field completion rules for a project against a database:

```bash
java -cp "out:/path/to/jdbc-driver.jar" \
  com.aitest.plugin.core.CompletionProbeMain \
  samples/springboot-demo \
  "jdbc:postgresql://host:5432/db" \
  username \
  password \
  org.postgresql.Driver
```

## Build The Plugin ZIP

Build an installable IntelliJ plugin ZIP:

```bash
zsh scripts/build-idea-plugin.sh
```

Output:

```bash
build/distributions/ai-test-plugin.zip
```

The current script also increments the patch version stored in `idea-plugin/version.txt` after a successful build.

## Install From A Release ZIP

1. Download `ai-test-plugin.zip` from the repository Releases page.
2. Open IntelliJ IDEA.
3. Go to `Settings` -> `Plugins`.
4. Click the gear icon.
5. Choose `Install Plugin from Disk...`.
6. Select the downloaded ZIP file.
7. Restart IntelliJ IDEA.

After restart:

1. Open a Spring Boot project.
2. Open the `AI 测试` tool window from the right tool window stripe.
3. Choose either project datasource auto-detection or manual JDBC input.
4. Run project analysis from the tool window.

If needed, `Tools` -> `打开 AI 测试窗口` opens the same tool window.

## Release Process

For the initial open-source release, the intended flow is:

1. Build `build/distributions/ai-test-plugin.zip`
2. Create a Git tag for the release version
3. Create a GitHub Release
4. Upload the ZIP as a release asset

This repository does not currently publish to JetBrains Marketplace.

## Security Notes

- Do not commit database credentials.
- Use readonly database accounts for schema inspection whenever possible.
- Keep local JDBC driver versions aligned with `scripts/build-idea-plugin.sh`.

## License

This project is licensed under the Apache License 2.0. See `LICENSE`.
