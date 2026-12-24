# Rules for the code of this product

1. Read the factory's locked list before writing. A submission that touches a locked path is refused:
   the build, the Dockerfile, the CI workflow, the quality rules, the contract, the approved
   migrations, the API tests, the architecture test and the settings of the test tools.
2. Implement `api/openapi.yaml` exactly: every operation, its status codes and its schemas.
3. Keep the layers: dependencies point inwards, and `domain` and `application` use no framework.
4. Every class and package is null-marked (`@NullMarked`); warnings fail the build.
5. Format with google-java-format and follow Google Java Style.
6. Name each business rule in a test with `@Tag`, for example `@Tag("BR-001")`, and test it so that
   the test fails when the rule is broken.
7. Never write a secret into a file. Settings that differ between environments come from
   environment variables.
8. Name a library you need in `libraries` of `submit_code`; do not work around the locked build.
