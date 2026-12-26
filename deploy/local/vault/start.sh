#!/bin/sh
# Starts Vault, opens it, and gives the etl service an AppRole that may only read below "etl/", and
# Kafka Connect one that may only read the credentials of captured sources (PRD-020).
#
# For this machine only: the unseal key and the root token lie in the same volume as the data, so
# the volume protects nothing by itself. A hosted Vault is opened by an operator or a key service.
set -eu
umask 077
export VAULT_ADDR=http://127.0.0.1:8200
keys=/vault/file/keys

vault server -config=/vault/config/local.hcl &
server=$!
trap 'kill -TERM "$server"; wait "$server"; exit 0' TERM INT

# "vault status" answers 2 while Vault is sealed and 1 while it does not listen.
until code=0; vault status >/dev/null 2>&1 || code=$?; [ "$code" != 1 ]; do
  kill -0 "$server"
  sleep 1
done
if [ ! -s "$keys" ]; then
  vault operator init -key-shares=1 -key-threshold=1 >"$keys.new"
  mv "$keys.new" "$keys"
fi
sed -n 's/^Unseal Key 1: //p' "$keys" | vault write sys/unseal key=- >/dev/null
VAULT_TOKEN=$(sed -n 's/^Initial Root Token: //p' "$keys")
export VAULT_TOKEN

vault secrets list | grep -q '^secret/' || vault secrets enable -path=secret kv-v2
vault auth list | grep -q '^approle/' || vault auth enable approle

# approle <name> <path> <time to live> <secret ID>: a role that reads below the path and nothing else.
approle() {
  echo "path \"secret/data/$2/*\" { capabilities = [\"read\"] }" | vault policy write "$1" - >/dev/null
  vault write "auth/approle/role/$1" token_policies="$1" token_ttl="$3" token_max_ttl="$3" >/dev/null
  vault write "auth/approle/role/$1/role-id" role_id="$1" >/dev/null
  # The secret ID comes from the deployment; a changed one is added, and the service uses the new one.
  if ! printf '%s' "$4" \
    | vault write "auth/approle/role/$1/secret-id/lookup" secret_id=- 2>/dev/null | grep -q '^creation_time'; then
    printf '%s' "$4" | vault write "auth/approle/role/$1/custom-secret-id" secret_id=- >/dev/null
  fi
}
approle etl etl 1h "$VAULT_ETL_SECRET_ID"
approle etl-connect etl/captures 5m "$VAULT_ETL_CONNECT_SECRET_ID"
touch /tmp/ready
wait "$server"
