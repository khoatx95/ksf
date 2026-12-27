/*
 * C4 model of the KBI software factory's services (DEC-013 K8, STD-ARCH-08, STD-DOC-03).
 * Validated by scripts/check-c4.py with the Structurizr CLI; every application under services/ must be
 * a container here, with the identifier of its directory. Whether it is accurate is a review question.
 */
workspace "KBI software factory" "The services the factory builds and how they relate." {

    model {
        developer = person "Developer" "Builds services with the factory and delivers them locally (scripts/deliver-local.py)."
        agent = softwareSystem "Coding agent" "A member's MCP client, with its own model; it works on the runs of one project (PRD-004)."

        kbi = softwareSystem "KBI services" "The services delivered by the factory, run locally with Docker Compose (DEC-013 K24). Each service is a container here, with its database and relationships." {
            factory = container "factory" "Projects, members, roles and the audit trail of the AI Software Factory (PRD-001); versioned inputs and artifacts with their retention (PRD-002); pipeline runs and their job queue (PRD-003); MCP server and claims for agents (PRD-004)." "Java 21, Spring Boot" "Service"
            factoryDb = container "factory database" "Projects, members, input versions, artifact metadata and the append-only audit trail; only factory reaches it." "PostgreSQL 17" "Database"
            factoryStore = container "factory object storage" "Content of the artifacts, under project-scoped keys; only factory reaches it (DEC-017)." "SeaweedFS, S3 API" "Database"
            sandbox-runner = container "sandbox-runner" "Builds and tests submitted code in sandboxes: containers on a network without a route out, with a throwaway database. The only container with the Docker socket (PRD-009, DEC-023)." "Java 21, Spring Boot" "Service"
            sandboxMirror = container "Library mirror" "The only source of libraries of a build: Maven Central, for the approved groups (PRD-009)." "Reposilite 3" "Infrastructure"
            etl = container "etl" "The data platform: the registry of sources and its audit trail (PRD-015), the orchestrator of jobs (PRD-016); other modules run as further containers of the same image (DEC-032)." "Java 21, Spring Boot" "Service"
            etlExtractor = container "etl extractor" "Reads REST and GraphQL sources into the lake (PRD-017)." "Java 21, Spring Boot; the image of etl" "Service"
            etlIngest = container "etl ingest" "Takes webhooks, clickstream events and MQTT messages (PRD-018)." "Java 21, Spring Boot; the image of etl" "Service"
            etlStream = container "etl stream" "Turns raw events into clean ones and sets aside the others (PRD-019)." "Java 21, Spring Boot, Kafka Streams; the image of etl" "Service"
            etlConnect = container "etl connect" "Follows the changes in registered databases and mirrors streams of partners, with reviewed connectors only (PRD-020)." "Kafka Connect 4.4, Debezium 3.8" "Infrastructure"
            etlTransform = container "etl transform" "Keeps raw events in the lake and turns them and the batches into typed tables (PRD-021); loads the warehouse (PRD-022); checks the data and deletes what expired (PRD-023); serves live boards and applies shares (PRD-026)." "Java 21, Spring Boot, DuckDB; the image of etl" "Service"
            etlDataApi = container "etl data API" "Answers applications and partners that read published marts and gold tables (PRD-024)." "Java 21, Spring Boot, GraphQL Java; the image of etl" "Service"
            etlSpark = container "etl spark" "Transforms the datasets that are assigned to it (PRD-021)." "Java 21, Spark 4.3 in one process" "Service"
            etlDbt = container "etl dbt" "Builds and tests the marts, and publishes those that pass (PRD-022)." "Python 3.13, dbt 1.12" "Service"
            etlWarehouse = container "etl warehouse" "Clean events, copies of gold tables and the marts; readers see only the marts (PRD-022)." "PostgreSQL 17" "Database"
            schemaRegistry = container "Schema registry" "The schemas of the topics, for their readers (PRD-018)." "Apicurio Registry 3.4" "Infrastructure"
            directory = container "Directory" "The people of the deployment; membership in the group people enables them (PRD-026)." "LLDAP 0.6" "Infrastructure"
            metabase = container "Metabase" "Dashboards on the marts (PRD-026)." "Metabase 0.66, open source edition" "Infrastructure"
            metabaseDb = container "Metabase database" "Dashboards and connections; no data of the marts." "PostgreSQL 17" "Database"
            etlLake = container "etl lake" "The records and events as the sources gave them, and the Delta tables made of them; only the containers of etl reach it." "SeaweedFS 4.59, S3 API" "Database"
            etlDb = container "etl database" "Sources, jobs, runs and the append-only audit trail; only the containers of etl reach it." "PostgreSQL 17, pgvector" "Database"
            vault = container "Vault" "Credentials of the sources; only the containers of etl reach it (PRD-015)." "HashiCorp Vault 1.21" "Infrastructure"
            keycloak = container "Keycloak" "Single sign-on: signs people in and issues access tokens (DEC-016)." "Keycloak 26" "Infrastructure"
            keycloakDb = container "Keycloak database" "Users and sessions of Keycloak; only Keycloak reaches it." "PostgreSQL 17" "Database"
            kafka = container "Kafka" "Carries the services' events; one KRaft node, no authentication until a hosted environment exists (DEC-010 Q5, Q7)." "Apache Kafka 4.4" "Infrastructure"
            jaeger = container "Jaeger" "Collects and shows the services' traces (DEC-013 K26 Q3)." "Jaeger 2" "Infrastructure"
            prometheus = container "Prometheus" "Receives the services' metrics over OTLP and evaluates their SLO rules (DEC-013 K38 Q2)." "Prometheus 3" "Infrastructure"
            alertmanager = container "Alertmanager" "Mails alerts to the owners of the data and tells them when one is over (PRD-023)." "Alertmanager 0.35" "Infrastructure"
            registry = container "Local registry" "Holds the signed images that delivery deploys by digest (DEC-013 K24 Q3)." "OCI registry" "Infrastructure"
        }

        developer -> registry "Pushes signed images through local delivery" "OCI"
        developer -> keycloak "Signs in and gets an access token" "OAuth 2.0 device authorization grant"
        developer -> factory "Manages projects and members" "HTTPS API, plain HTTP on this machine"
        agent -> keycloak "Signs a person in for one project" "OAuth 2.0 authorization code with PKCE"
        agent -> factory "Takes tasks and reports on them" "MCP over HTTP"
        factory -> keycloak "Creates the client scope of a project" "Admin REST API"
        factory -> factoryDb "Reads and writes" "JDBC"
        factory -> factoryStore "Stores, reads and deletes artifact content" "S3 API over HTTP"
        factory -> keycloak "Fetches the token signing keys" "JWKS over HTTP"
        developer -> etl "Registers sources, runs jobs" "HTTPS API, plain HTTP on this machine"
        etl -> etlDb "Reads and writes" "JDBC"
        etl -> vault "Reads credentials" "HTTP API, AppRole"
        etl -> keycloak "Fetches the token signing keys" "JWKS over HTTP"
        etl -> jaeger "Sends traces" "OTLP"
        etl -> prometheus "Sends metrics" "OTLP"
        etlExtractor -> etlDb "Takes runs, keeps cursors" "JDBC"
        etlExtractor -> vault "Reads credentials" "HTTP API, AppRole"
        etlExtractor -> etlLake "Stores records and manifests" "S3 API"
        etlExtractor -> jaeger "Sends traces" "OTLP"
        etlExtractor -> prometheus "Sends metrics" "OTLP"
        etlIngest -> etlDb "Reads sources" "JDBC"
        etlIngest -> vault "Reads credentials" "HTTP API, AppRole"
        etlIngest -> kafka "Stores events" "Kafka protocol"
        etlIngest -> schemaRegistry "Registers schemas" "HTTP API"
        etlIngest -> jaeger "Sends traces" "OTLP"
        etlIngest -> prometheus "Sends metrics" "OTLP"
        etlIngest -> etlConnect "Starts, changes and stops connectors" "HTTP API"
        etlConnect -> vault "Reads credentials of captured sources" "HTTP API, AppRole"
        etlConnect -> kafka "Stores changes and positions" "Kafka protocol"
        developer -> etlStream "Reads and replays dead letters" "HTTPS API, plain HTTP on this machine"
        etlStream -> kafka "Reads raw events, writes clean ones and dead letters" "Kafka protocol"
        etlStream -> schemaRegistry "Registers schemas" "HTTP API"
        etlStream -> etlDb "Records replays" "JDBC"
        etlStream -> keycloak "Fetches the token signing keys" "JWKS over HTTP"
        etlStream -> jaeger "Sends traces" "OTLP"
        etlStream -> prometheus "Sends metrics" "OTLP"
        developer -> etlTransform "Restores tables, asks for the erasure of a person" "HTTPS API, plain HTTP on this machine"
        etlTransform -> kafka "Reads raw events" "Kafka protocol"
        etlTransform -> etlLake "Stores events, reads batches, writes tables" "S3 API"
        etlTransform -> etlSpark "Gives it files and SQL" "HTTP API, password"
        etlSpark -> etlLake "Reads and writes files of tables" "S3 API"
        etlTransform -> etlWarehouse "Loads clean events and gold tables, watches size and queries" "JDBC"
        developer -> etlDataApi "Reads published data" "REST and GraphQL, plain HTTP on this machine"
        etlDataApi -> etlWarehouse "Reads marts, as a role that sees nothing else" "JDBC"
        etlDataApi -> keycloak "Fetches the token signing keys" "JWKS over HTTP"
        etlDataApi -> jaeger "Sends traces" "OTLP"
        etlDataApi -> prometheus "Sends metrics" "OTLP"
        etlTransform -> keycloak "Gives recipients the scopes of their shares and takes them away" "HTTP API, client secret"
        developer -> metabase "Looks at dashboards" "Plain HTTP on this machine"
        developer -> etlWarehouse "Reads marts in notebooks, writes to a workspace" "PostgreSQL protocol on this machine"
        metabase -> etlWarehouse "Reads marts without restricted columns" "JDBC"
        metabase -> metabaseDb "Keeps dashboards" "JDBC"
        metabase -> directory "Signs people in" "LDAP"
        keycloak -> directory "Signs people in" "LDAP"
        etlWarehouse -> directory "Signs analysts in" "LDAP"
        etlTransform -> etlDbt "Starts builds" "HTTP API, password"
        etlDbt -> etlWarehouse "Builds, tests and publishes marts" "PostgreSQL protocol"
        etlTransform -> etlDb "Takes runs, reads sources, records restores" "JDBC"
        etlTransform -> keycloak "Fetches the token signing keys" "JWKS over HTTP"
        etlTransform -> jaeger "Sends traces" "OTLP"
        etlTransform -> prometheus "Sends metrics" "OTLP"
        prometheus -> alertmanager "Sends alerts" "HTTP API"
        schemaRegistry -> kafka "Keeps the schemas" "Kafka protocol"
        keycloak -> keycloakDb "Reads and writes" "JDBC"
        sandbox-runner -> factory "Takes builds and reports their verdicts" "HTTPS API, plain HTTP on this machine"
        sandbox-runner -> keycloak "Gets its access token" "OAuth 2.0 client credentials"
        sandbox-runner -> sandboxMirror "Asks for the requested libraries, and gives each build its libraries from it" "Maven repository over HTTP"
        sandbox-runner -> jaeger "Sends traces" "OTLP"
        sandbox-runner -> prometheus "Sends metrics" "OTLP"
        factory -> jaeger "Sends traces" "OTLP"
        factory -> prometheus "Sends metrics" "OTLP"
    }

    views {
        systemContext kbi "Context" "The people who use the KBI services." {
            include *
            autoLayout lr
        }

        container kbi "Containers" "The services, their databases and the infrastructure they use." {
            include *
            autoLayout lr
        }

        styles {
            element "Person" {
                shape Person
            }
            element "Database" {
                shape Cylinder
            }
        }
    }

    configuration {
        scope softwaresystem
    }
}
