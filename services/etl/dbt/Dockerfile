# Built from the repository root: docker build -f services/etl/dbt/Dockerfile .
# dbt behind POST /builds (PRD-022 FR-003), with the packages that requirements.txt pins by hash.
FROM python:3.13-slim-trixie@sha256:8ecf205d1da0963036b80808e1d91b2a92c6eb305ecf9e663b5b4934e33d0f1f AS build
WORKDIR /build
COPY services/etl/dbt/requirements.txt services/etl/dbt/sbom.py ./
# Only wheels and no look at dependencies, so that nothing of a package runs while it is installed.
RUN pip install --no-cache-dir --disable-pip-version-check --no-deps --only-binary=:all: --require-hashes \
        --target /packages --requirement requirements.txt \
    && python -m compileall -q /packages \
    && python sbom.py /packages /sbom/application.cdx.json

FROM gcr.io/distroless/python3-debian13:nonroot@sha256:ea9e345788506e3b546f48ac256f461ab4c98bd08360878ae27fb1ec500304f0
COPY --from=build /packages/ /packages/
# The SBOM that delivery attests (scripts/deliver-local.py).
COPY --from=build /sbom/ /app/META-INF/sbom/
COPY services/etl/dbt/dbt_project.yml services/etl/dbt/profiles.yml services/etl/dbt/server.py /app/dbt/
COPY services/etl/dbt/macros/ /app/dbt/macros/
COPY services/etl/dbt/models/ /app/dbt/models/
COPY services/etl/dbt/tests/ /app/dbt/tests/
ENV PYTHONPATH=/packages PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
USER nonroot
EXPOSE 8080
ENTRYPOINT ["/usr/bin/python3.13", "/app/dbt/server.py"]
