# Vault on this machine only: plain HTTP inside the Compose network, files in a named volume.
storage "file" {
  path = "/vault/file/data"
}
listener "tcp" {
  address     = "0.0.0.0:8200"
  tls_disable = true
}
api_addr      = "http://127.0.0.1:8200"
disable_mlock = true
ui            = false
