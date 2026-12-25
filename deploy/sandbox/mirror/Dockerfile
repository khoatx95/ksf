# The library mirror of the sandbox (PRD-009 FR-002, DEC-023): a Reposilite proxy of Maven Central
# that serves only the groups listed in shared.json. A library is approved by adding its group there
# in a pull request.
FROM dzikoysk/reposilite:3.6.9@sha256:324bf49d9ef869230469a5302d0474dfd4f1cc8481802fdb2e88990a0e76f22a
COPY shared.json /app/shared.json
# The base image declares /app/data as a volume, and a builder may drop what a later step does
# there: the mirror keeps its data in a directory of its own, which its user owns.
RUN mkdir -p /app/mirror /var/log/reposilite && chown 977:977 /app/mirror /var/log/reposilite
ENV REPOSILITE_OPTS="--working-directory=/app/mirror --shared-configuration=/app/shared.json"
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=3 \
  CMD ["curl", "-sf", "-o", "/dev/null", "http://127.0.0.1:8080/"]
USER 977:977
