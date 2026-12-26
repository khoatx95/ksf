#!/bin/sh
# Starts Vault, opens it, and gives the etl service an AppRole that may only read below "etl/".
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
echo 'path "secret/data/etl/*" { capabilities = ["read"] }' | vault policy write etl - >/dev/null
vault write auth/approle/role/etl token_policies=etl token_ttl=1h token_max_ttl=1h >/dev/null
vault write auth/approle/role/etl/role-id role_id=etl >/dev/null
# The secret ID comes from the deployment; a changed one is added, and the service uses the new one.
if ! printf '%s' "$VAULT_ETL_SECRET_ID" \
  | vault write auth/approle/role/etl/secret-id/lookup secret_id=- 2>/dev/null | grep -q '^creation_time'; then
  printf '%s' "$VAULT_ETL_SECRET_ID" \
    | vault write auth/approle/role/etl/custom-secret-id secret_id=- >/dev/null
fi
touch /tmp/ready
wait "$server"
