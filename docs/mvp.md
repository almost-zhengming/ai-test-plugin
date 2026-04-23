# MVP Plan

## Product definition

The first version is not a fully automatic testing agent. It is an AI-assisted request generator for Spring Boot projects.

Target scope:

- IntelliJ IDEA first
- Spring Boot projects
- MySQL and PostgreSQL later in phase two
- request payload draft generation
- dictionary and relation value completion after database support is added

## Phase order

1. Parse Spring Boot controllers and request DTOs
2. Detect datasource configuration from local project files
3. Read schema metadata from MySQL and PostgreSQL
4. Fill dictionary values and relation ids through configurable rules
5. Wrap the core engine inside an IDEA plugin UI

## Architecture

Core modules planned:

- `ai-test-core`
  - source scanning
  - Spring MVC annotation parsing
  - DTO and validation extraction
  - datasource parsing
  - schema lookup
  - test data completion
- `idea-plugin`
  - action entry
  - result panel
  - user prompts for readonly database access

The current repository only contains `ai-test-core`.

## Phase one deliverables

- scan a project directory for Spring Boot controllers
- extract HTTP method and route
- detect `@RequestBody`, `@RequestParam`, `@PathVariable`, `@RequestHeader`
- parse request DTO fields
- capture common validation annotations such as `@NotNull`, `@NotBlank`, `@NotEmpty`, `@Size`, `@Pattern`
- resolve nested DTOs without external libraries

## Phase two deliverables

- detect datasource settings from `application.yml`, `application.yaml`, and `application.properties`
- support `spring.datasource.url`, `username`, `password`, and `driver-class-name`
- recognize profile-specific files such as `application-dev.yml`
- report unresolved placeholders that still need user input

## Phase three deliverables

- connect with readonly JDBC settings
- inspect tables, columns, primary keys, and imported keys
- support MySQL and PostgreSQL metadata flows
- degrade cleanly when the JDBC driver is not on the classpath or the connection is incomplete

## Known limits in the current parser

- Java source parsing is heuristic, not full AST parsing yet
- annotation expressions are simplified
- duplicate class names across packages resolve to the first match
- Kotlin sources are not supported

These tradeoffs are acceptable for the first slice because the goal is to prove the extraction flow before investing in PSI-based IDE integration.
