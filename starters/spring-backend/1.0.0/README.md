# Application

A Spring Boot backend that the software factory scaffolded from the starter `spring-backend` 1.0.0.
`api/openapi.yaml` is the approved contract and `src/main/resources/db/migration` the approved schema.

## Layout

The code is hexagonal, under the base package `app`:

| Package | Holds |
|---|---|
| `domain` | business rules, without a framework |
| `application` | use cases and the ports they need |
| `adapter.in.web` | controllers that serve the contract |
| `adapter.out.persistence` | JPA entities and repositories |
| `bootstrap` | wiring and configuration |

## Build and test

Java 21 is required. The API tests run the packaged application against a PostgreSQL database that
may be thrown away, named by `SPRING_DATASOURCE_URL`, `_USERNAME` and `_PASSWORD`.

```sh
sh ./mvnw verify
sh ./mvnw -f api-tests/pom.xml verify
```

## Run

The service accepts access tokens of one sign-on provider: set `APP_SECURITY_ISSUER`,
`APP_SECURITY_JWK_SET_URI` and `APP_SECURITY_AUDIENCE`, and the database variables above.

## Checks

Every check fails the run or the pull request when it finds a violation. The sandbox of the factory
has no Docker and no network beyond the library mirror; the other checks run in the CI of this
repository (`.github/workflows/pull-request.yml`, `quality/ci-checks.sh`).

| Check | Sandbox | CI |
|---|---|---|
| Java 21 compile with every warning as an error, Error Prone, NullAway | yes | yes |
| google-java-format and Google Java Style (Checkstyle) | yes | yes |
| Structure, principle and standards rules and duplicated code (PMD) | yes | yes |
| Dependency rules of the build (Maven Enforcer) | yes | yes |
| Unit tests and the architecture test (ArchUnit) | yes | yes |
| Database migrations and the API tests of the contract | yes | yes |
| Secrets in the history (gitleaks) | no | yes |
| Security rules (Semgrep) | no | yes |
| Vulnerabilities and licenses of the libraries and the image (Trivy) | no | yes |
| Dockerfile and configuration policies (Conftest) | no | yes |
| Image build | no | yes |
