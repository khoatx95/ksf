# Performance: k6

`./scripts/check-performance.sh [services-directory]` runs every
`services/<name>/performance/*.js` script with k6 2.4.0.

- **Thresholds are required.** A script must declare thresholds (`options.thresholds`),
  which are its pass/fail criteria. A script without them is rejected; `k6 inspect`
  checks this before the run.
- **Breaches fail.** A breached threshold fails the check (k6 exit code 99).
- **The service profile sets the numbers.** Thresholds belong in each service's
  script. This repository sets none.
- **No usage reporting.** Reporting to Grafana is disabled.

Scripts read their target from `__ENV`, for example
`const base = __ENV.BASE_URL;`. They therefore run where the service is started or
deployed, usually in that service's delivery pipeline. Repository CI verifies only the
harness:

```sh
python3 scripts/test-performance.py   # network-free fixtures: pass, breach, missing thresholds
BASE_URL=http://localhost:8080 ./scripts/check-performance.sh services/orders
```

Limits:

- Results depend on the environment and the test data.
- Compare runs only on the same environment and dataset.
