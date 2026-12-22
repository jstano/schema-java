# Agent Instructions for java-schema

## Project Overview

**java-schema** is a vendor-neutral relational database schema library. It provides:
- XML-based schema definition format (database-agnostic)
- SQL DDL generation for PostgreSQL, MySQL, SQL Server, and H2
- Live database schema installation via Flyway or Liquibase
- Reverse-engineering of existing databases into XML schemas
- ER diagram generation (Mermaid and PlantUML formats)
- JDBC migration utilities (existence checks, safe table drops, etc.)

**Group ID:** `com.stano` | **Version:** `0.64.0` | **Language:** Java 21

---

## Commit Policy

**DO NOT commit code changes without explicit user approval.**

When you complete implementation work:
1. Verify that tests pass
2. Summarize what was implemented
3. Wait for user confirmation before creating a commit

This ensures the user has the final say on what gets committed to the repository.

---

## Build & Test

### Quick Commands

```bash
./gradlew build              # compile + test + jacoco coverage (full build)
./gradlew test               # run all tests only
./gradlew :schema-<module>:test  # run tests for a specific module
./gradlew check              # tests + static analysis
```

### Build System
- **Tool:** Gradle 9.6.1 (wrapper) with Kotlin DSL
- **Java Version:** 21 (source and target compatibility)
- **Compiler Flags:** `-parameters` enabled, `-Xlint:unchecked`, `-Xlint:deprecation` (via the `com.stano.java-library` plugin)

---

## Module Structure

All modules are under the `com.stano.schema` package. **Important:** `schema-bom`, `schema-platform-dependencies` and `test-platform-dependencies` are BOMs (platform POMs) and do not contain compiled Java code.

| Module | Purpose |
|---|---|
| `schema-model` | Core domain model: `Schema`, `Table`, `Column`, `Constraint`, `Index`, `View`, `Function`, `Procedure`, `Trigger`, `InitialData`, etc. Minimal dependencies. |
| `schema-parser` | Parses XML schema definition files into the object model. |
| `schema-sql-generator` | Generates SQL DDL statements for multiple database dialects. Per-dialect implementations in `impl/postgresql/`, `impl/mysql/`, `impl/sqlserver/`, `impl/h2/`. |
| `schema-installer` | Abstract base classes and interfaces for schema installation: `SchemaInstaller`, `SchemaContext`, exception types. |
| `schema-installer-flyway` | Concrete `SchemaInstaller` implementation using Flyway for live database installation. |
| `schema-installer-liquibase` | Concrete `SchemaInstaller` implementation using Liquibase for live database installation. |
| `schema-migrations` | JDBC utility helpers: `MigrationServices`, table existence checks, safe drops, migration tracking. |
| `schema-reverse-engineer` | Reverse-engineers a live PostgreSQL or SQL Server schema into XML (JDBC metadata plus catalog queries; SQL Server in `SqlServerSchemaReader`). |
| `schema-diagram-generator` | Generates ER diagrams in Mermaid and PlantUML formats. Per-format implementations in `impl/`. |
| `schema-diff` | Computes structural differences between two `Schema` models and produces a `ChangeSet`. |
| `schema-migration-generator` | Generates dialect-specific migration SQL from a `ChangeSet` (`GenMigration`). Pass the new `Schema` so enum columns and column checks are generated correctly. Per-dialect implementations in `impl/`. |
| `schema-diff-git` | Reads schema XML from git HEAD and the working tree; `GitSchemaDiffCli` diffs them and writes migration SQL. |
| `schema-bom` | Bill of Materials (BOM) for version-aligned dependency management. |
| `schema-platform-dependencies` | Internal platform BOM defining third-party version constraints. |
| `test-platform-dependencies` | Aggregated test dependencies (JUnit 5, Mockito, Logback, etc.). |

---

## Dependency Management Rules

- **Never declare version numbers in module `build.gradle.kts` files.** All versions are pinned in `schema-platform-dependencies/build.gradle.kts`.
- When adding a new third-party library, add the version constraint to `schema-platform-dependencies/build.gradle.kts` first, then reference it by name only in the consuming module.
- When adding a new `schema-*` module, add a constraint for it in `schema-bom/build.gradle.kts`.
- **`commons-logging` is globally excluded** from all configurations — do not add it. Use SLF4J bridges instead.

---

## Code Conventions

### Language
- All implementation is **Java 21**. Do not add Kotlin source files.
- Gradle build scripts use **Kotlin DSL** (`build.gradle.kts`, `settings.gradle.kts`).

### Package Naming
Use `com.stano.schema.*` with clear domain hierarchy. Per-module packages:
- `com.stano.schema.model` — core model
- `com.stano.schema.parser` — parsing logic
- `com.stano.schema.gensql` — SQL generation (with `impl.postgresql`, `impl.mysql`, etc. sub-packages for dialects)
- `com.stano.schema.installer` — schema installation
- `com.stano.schema.migrations` — migration utilities
- `com.stano.schema.reverseengineer` — reverse-engineering
- `com.stano.schema.gendiagram` — diagram generation

### Code Style

Enforced by `.editorconfig`:
- 2-space indentation (no tabs)
- LF line endings, UTF-8 encoding
- No trailing whitespace, final newline required
- Standard Maven layout: `src/main/java/`, `src/main/resources/`, `src/test/java/`, `src/test/resources/`

**Class design:**
- Plain Java POJOs with mutable state and getters/setters (no Lombok, no records)
- **Build config:** There is no `buildSrc`. Java, JaCoCo and publishing config comes from the external `com.stano.*` Gradle plugins (`com.stano.java-library`, `com.stano.maven-central-publish`, `com.stano.sonar`, `com.stano.settings`), whose source is in the separate `gradle-plugins` repo. The root `build.gradle.kts` applies them to every Java module and sets the per-module POM metadata (`mavenCentralPublish { ... }`, with descriptions in `moduleDescriptions`). Module `build.gradle.kts` files are thin—just dependencies.

### Design Patterns in Use
- **Factory Pattern:** `SQLGeneratorFactory` creates per-database `SQLGenerator` implementations; `DiagramGeneratorFactory` for diagram generators.
- **Strategy/Options Object:** `SQLGeneratorOptions` bundles configuration; passed to factories.
- **Template Method:** `SchemaInstaller` abstract base with concrete Flyway/Liquibase subclasses.
- **Interface + Default Implementation:** `SchemaContext` interface with `DefaultSchemaContext` abstract base and `FileSchemaContext` concrete impl.
- **Per-Database Sub-Packages:** Each database dialect has its own sub-package under `impl/` (e.g., `impl.postgresql`, `impl.h2`, `impl.sqlserver`).

---

## Testing Conventions

### Java Unit Tests (`*Test.java` in `src/test/java/`)
- Framework: JUnit 5 (Jupiter) + Mockito
- Annotation: `@DisplayName` on every test class and method (natural language sentences describing intent in camelCase)
- Parameterization: `@ParameterizedTest` with `@CsvSource` for table-driven assertions
- Mocking: `@Mock`, `@ExtendWith(MockitoExtension.class)` for behavior verification
- Assertions: JUnit 5 `Assertions` or Hamcrest matchers

### Container Tests
`*MigrationContainerTest` in `schema-migration-generator` applies generated migrations to real PostgreSQL and SQL Server containers (Testcontainers). They are skipped, not failed, when Docker isn't found, so check the test report before assuming they ran. SQL Server has no ARM image: on Apple Silicon the Docker VM needs Rosetta, or that test fails. With Colima, set first:
```bash
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

### Test Execution
- **Run under JUnit Platform:** `useJUnitPlatform()` configured in the convention plugin
- **JVM Args for Tests:** `--add-opens java.base/java.lang.reflect` and `java.base/java.lang` (required by Mockito)
- **Code Coverage:** JaCoCo HTML and XML reports generated per module and aggregated at the root (`jacocoRootReport`)

---

## Key File Locations

| File/Directory | Purpose |
|---|---|
| `settings.gradle.kts` | Gradle multi-project declaration |
| `build.gradle.kts` (root) | Applies the `com.stano.*` plugins to the Java modules; POM metadata and module descriptions |
| `gradle.properties` | Project `version` (keep in sync with the version in this file) |
| `.editorconfig` | Enforces 2-space indent, LF, UTF-8 |
| `.serena/project.yml` | Serena LSP configuration (Java language) |
| `README.md` | User-facing documentation (comprehensive) |
| `docs/plans/` | Architecture decision records and planning docs |

---

## Common Tasks

### Build a single module
```bash
./gradlew :schema-sql-generator:build
./gradlew :schema-parser:test
```

### Run tests with verbose output
```bash
./gradlew test --info
```

### Check test coverage
```bash
./gradlew build && open schema-model/build/reports/jacoco/test/html/index.html
```

### Publish locally (for testing)
```bash
./gradlew publishToMavenLocal
```

### Release to Maven Central
Publishing is done by the `com.stano.maven-central-publish` plugin (docs: `gradle-plugins/docs/maven-central-publish.md`). Per module it GPG-signs the publication into `build/staging-deploy`, zips it (`zipStagingDeploy`), and uploads the zip to the Central Portal with `publishingType=AUTOMATIC` (no manual release click).

1. Bump `version` in `gradle.properties` and the version at the top of this file; get the commit approved and pushed.
2. Run from the repo root:
```bash
MAVEN_TOKEN=<central-portal-token> ./gradlew publishToMavenCentral
```
- The token comes from the `com.stano.maven.central.token` project property, or else the `MAVEN_TOKEN` environment variable.
- Signing uses the standard Gradle `signing.*` properties (or in-memory PGP keys). Central rejects unsigned uploads.
- Releasing publishes outward and can't be undone: only do it with explicit user approval.

### Add a new module
1. Create directory: `mkdir schema-new-module`
2. Add `build.gradle.kts` with standard Java library setup
3. Add to `settings.gradle.kts`: `include("schema-new-module")`
4. Follow the convention: thin build config + dependencies; the root `build.gradle.kts` applies the plugins, so add a `moduleDescriptions` entry there (and a constraint in `schema-bom`)

---

## Notes for AI Agents

- **Reuse patterns:** When adding SQL generation, extend `SQLGenerator` or use `SQLGeneratorFactory`. For diagrams, use `DiagramGeneratorFactory`.
- **Per-dialect code:** Database-specific logic goes in `impl.<dialect>` sub-packages (e.g., `impl.postgresql`).
- **Test fixtures:** XML schemas are golden fixtures in `src/test/resources/`—update them carefully.
- **Compatibility:** This library supports Java 21+. Do not introduce Java 11-era patterns.
- **No external CLI dependencies:** The library itself is a pure library; CLI tools are separate (if any).
- **Platform BOM pattern:** Use `schema-platform-dependencies` to pin third-party versions; modules depend on `schema-bom` for transitive alignment.
