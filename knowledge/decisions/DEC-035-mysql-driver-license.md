# DEC-035: License of the MySQL driver for change data capture

## What

Decide whether the service may ship MySQL Connector/J, so that changes in MySQL databases can be captured.

- Status: pending
- Conflict / relationship IDs: none
- Opened: 2026-12-26
- Decided: not yet
- Decision maker: repository owner
- Supersedes / superseded by: none; an exception to the license gate of
  [DEC-008](DEC-008-security-quality-gates.md) Q7

## Why

[PRD-020](../../docs/prd/PRD-020-etl-cdc-and-partner-streams.md) FR-001 asks for PostgreSQL and MySQL. Debezium
reads MySQL only with Oracle's driver `com.mysql:mysql-connector-j`. Its license is the GPL, version 2, with
Oracle's Universal FOSS Exception. That exception covers combining the driver with open-source programs, and
Debezium and Kafka Connect are such programs (Apache-2.0). Our gate refuses the GPL without the Classpath
exception, and FR-007 of the same PRD demands that gate.

The GPL obliges whoever passes the image on to offer the source of the driver. Nobody outside gets the image today.
This is no legal advice.

[DEC-033](DEC-033-etl-implementation-choices.md) lets Claude choose design and scope, not accept an exception to a gate.

## Where

The image `etl-connect` (`services/etl/connect/pom.xml`) and the exceptions of the license gate. The driver would
run in the process of Kafka Connect only, never in `etl`.

## When

It matters once a MySQL database is to be captured. None is planned: every source so far is synthetic.

## How

### Recommendation and question

- **A (recommended): accept the license for this one package in the image `etl-connect`**, as long as the image is not
  passed on outside the organization. Then add the driver and Debezium's MySQL plugin, and test them against a server.
- **B: no MySQL.** FR-001 stays unmet for MySQL; remove the type from the registry.
- **C: decide when the first MySQL source appears.** The settings stay in the code, unused.

Question for the owner: A, B or C?

Until then a MySQL source can be registered but is not captured, and `EtlCaptureDown` reports it once a capture
file exists.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A: accept for one image | MySQL as the PRD asks | An exception to watch if the image is ever distributed | FR-001 met; the gate has one exception |
| B: no MySQL | No GPL code | The PRD is changed | FR-001 unmet for MySQL |
| C: decide later | Nothing to do now | The first MySQL source waits for a release | FR-001 unmet for MySQL until then |

## Anti-patterns

Allowing the GPL in general, downloading the driver when the container starts so that no scan sees it, or putting
the driver into the image of the service.

## Verification

After A, `scripts/check-dependencies.sh` accepts this package only, and the integration test captures from a MySQL
server. Until then the image has no MySQL driver.
