# HashiCorp Vault of the local deployment (PRD-015, DEC-033): the credentials of the sources, with
# its configuration built in, so the container runs with a read-only root file system and no mount.
FROM hashicorp/vault:1.21@sha256:4e33b126a59c0c333b76fb4e894722462659a6bec7c48c9ee8cea56fccfd2569
COPY local.hcl /vault/config/local.hcl
COPY --chmod=0755 start.sh /usr/local/bin/start.sh
USER vault
EXPOSE 8200
ENTRYPOINT ["/usr/local/bin/start.sh"]
