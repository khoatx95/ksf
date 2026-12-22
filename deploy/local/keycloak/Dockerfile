# The single sign-on provider of the local deployment (DEC-016): Keycloak with its configuration
# built in and the factory realm to import, so the container runs with a read-only root file system
# and no host mount (DEC-013 K24).
FROM quay.io/keycloak/keycloak:26.8.4@sha256:787cf57bff6f1b363a17e15bb87e08b9807159c67c22dc643cf794b740157504 AS build
COPY keycloak.conf /opt/keycloak/conf/keycloak.conf
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.4@sha256:787cf57bff6f1b363a17e15bb87e08b9807159c67c22dc643cf794b740157504
COPY --from=build /opt/keycloak/ /opt/keycloak/
# Imported when the realm does not exist yet; an existing realm is left as it is.
COPY factory-realm.json /opt/keycloak/data/import/factory-realm.json
USER 1000
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
CMD ["start", "--optimized", "--import-realm"]
