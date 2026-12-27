#!/usr/bin/env python3
"""The people of the local deployment and what they may open (PRD-026): the directory, its connection to
Keycloak, and the dashboards.

provision() is called by scripts/deliver-local.py after each deployment of a service with "access", and by
scripts/test-deployed.py for its throwaway stack. It can run again at any time: it adds what is missing and
renews the passwords of the machines; people, their passwords and dashboards of others stay as they are.

1. Directory (LLDAP): the group "people", whose members can sign in, and "service-reader", with which
   Keycloak, Metabase and the warehouse look people up.
2. Keycloak: the directory as a read-only source of people, the client of the service that changes the
   scopes of recipients, the client of the live boards, and the clients of pretend partners.
3. Metabase: its first administrator, the warehouse as the role etl_dashboards, and the dashboard
   "Business metrics", whose figures dbt defines.

Passwords reach the containers on stdin or in the body of requests to 127.0.0.1, never on a command line of
this machine.
"""
import json
import urllib.error
import urllib.request

BASE = "dc=kbi,dc=example"
GROUP = "people"
READER = "service-reader"
READERS = "lldap_strict_readonly"
ADMINISTRATOR = "admin@kbi.example"
DATABASE = "Warehouse"
DASHBOARD = "Business metrics"
# The charts of the dashboard, by the name of their metric in the dbt project.
CHARTS = {"gross_revenue": ("Gross revenue", "line"), "order_count": ("Orders", "bar"),
          "average_order_value": ("Average order value", "line")}


class AccessError(Exception):
    pass


def call(method, url, body=None, headers=None):
    """The JSON answer of a request; anything but success is an error that names no body."""
    request = urllib.request.Request(url, method=method, data=None if body is None else json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json", **(headers or {})})
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            answer = response.read()
    except urllib.error.HTTPError as error:
        raise AccessError(f"{method} {url} answered {error.code}") from None
    except OSError as error:
        raise AccessError(f"{method} {url}: {error}") from None
    return json.loads(answer) if answer else None


class Directory:
    """The people of the deployment."""

    def __init__(self, url, password, execute, http=call):
        self.url, self.execute, self.http = url, execute, http
        self.token = http("POST", f"{url}/auth/simple/login", {"username": "admin", "password": password})["token"]

    def ask(self, query, **variables):
        answer = self.http("POST", f"{self.url}/api/graphql", {"query": query, "variables": variables},
                           {"Authorization": f"Bearer {self.token}"})
        if answer.get("errors"):
            raise AccessError(f"the directory refused: {answer['errors'][0]['message']}")
        return answer["data"]

    def group(self, name):
        """The ID of the group, which is created when it is missing."""
        known = {group["displayName"]: group["id"] for group in self.ask("{groups{id displayName}}")["groups"]}
        return known[name] if name in known else self.ask(
            "mutation($name:String!){createGroup(name:$name){id}}", name=name)["createGroup"]["id"]

    def person(self, name, password, *groups, first="Machine", last="Account"):
        """Makes the account a member of the groups, with the password."""
        known = {user["id"]: [group["displayName"] for group in user["groups"]]
                 for user in self.ask("{users{id groups{displayName}}}")["users"]}
        if name not in known:
            self.ask("mutation($user:CreateUserInput!){createUser(user:$user){id}}", user={
                "id": name, "email": f"{name}@kbi.example", "displayName": f"{first} {last}",
                "firstName": first, "lastName": last})
        for group in groups:
            if group not in known.get(name, []):
                self.ask("mutation($user:String!,$group:Int!){addUserToGroup(userId:$user,groupId:$group){ok}}",
                         user=name, group=self.group(group))
        # The tool hashes the password so that the server never sees it; both values come on stdin.
        self.execute("directory", 'IFS= read -r token && IFS= read -r LLDAP_USER_PASSWORD && export LLDAP_USER_PASSWORD'
                     f' && /app/lldap_set_password -b http://127.0.0.1:17170 -t "$token" -u {name} > /dev/null',
                     f"{self.token}\n{password}\n")


def realm_source(password):
    """The directory as Keycloak sees it: whoever leaves the group cannot sign in any more."""
    config = {"vendor": "other", "connectionUrl": "ldap://directory:3890", "authType": "simple",
              "bindDn": f"uid={READER},ou=people,{BASE}", "bindCredential": password, "usersDn": f"ou=people,{BASE}",
              "usernameLDAPAttribute": "uid", "rdnLDAPAttribute": "uid", "uuidLDAPAttribute": "entryuuid",
              "userObjectClasses": "person", "customUserSearchFilter": f"(memberof=cn={GROUP},ou=groups,{BASE})",
              "editMode": "READ_ONLY", "importEnabled": "true", "syncRegistrations": "false", "searchScope": "1",
              "pagination": "false", "cachePolicy": "NO_CACHE", "priority": "0", "enabled": "true",
              "trustEmail": "true"}
    return {"name": "directory", "providerId": "ldap",
            "providerType": "org.keycloak.storage.UserStorageProvider",
            "config": {key: [value] for key, value in config.items()}}


def audience(name):
    return {"name": f"{name} audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
            "config": {"included.custom.audience": name, "access.token.claim": "true", "id.token.claim": "false"}}


def realm_clients(secret, boards, partners):
    """The clients of the service and its recipients."""
    machine = {"enabled": True, "publicClient": False, "serviceAccountsEnabled": True, "standardFlowEnabled": False,
               "implicitFlowEnabled": False, "directAccessGrantsEnabled": False}
    return [
        {"clientId": "etl-provisioner", "name": "etl service", **machine, "secret": secret, "fullScopeAllowed": True,
         "description": "The service gives recipients the scopes of their shares (PRD-026).",
         "defaultClientScopes": ["basic", "roles", "kc-admin-api"]},
        {"clientId": "etl-boards", "name": "Live boards", "enabled": True, "publicClient": True,
         "description": "People sign in with the authorization code flow and PKCE (PRD-026).",
         "standardFlowEnabled": True, "implicitFlowEnabled": False, "directAccessGrantsEnabled": False,
         "redirectUris": [f"{boards}/boards/"], "webOrigins": [boards],
         "attributes": {"pkce.code.challenge.method": "S256"}, "protocolMappers": [audience("etl-api")]},
        # Keycloak makes up their secrets; whoever gives one to a recipient reads it there.
        *({"clientId": name, "name": name, **machine, "description": "Recipient of a share (PRD-026).",
           "fullScopeAllowed": False, "protocolMappers": [audience("etl-api")]} for name in partners)]


def provision_realm(kcadm, realm, reader, secret, boards, partners):
    """Connects the directory and creates the clients; `kcadm` runs a command with an input."""
    def ids(kind, query, name):
        found = json.loads(kcadm(f"get {kind} -r {realm} -q {query}={name} --fields id,{query}") or "[]")
        return [entry["id"] for entry in found if entry.get(query) == name]

    def save(kind, query, wanted, is_kept=False):
        found = ids(kind, query, wanted[query])
        if found and not is_kept:
            kcadm(f"update {kind}/{found[0]} -r {realm} -f -", json.dumps(wanted))
        elif not found:
            kcadm(f"create {kind} -r {realm} -f -", json.dumps(wanted))

    kcadm("config credentials --server http://127.0.0.1:8080 --realm master --user admin")
    save("components", "name", realm_source(reader))
    clients = realm_clients(secret, boards, partners)
    for client in clients:
        save("clients", "clientId", client, is_kept=client["clientId"] in partners)
    kcadm(f"add-roles -r {realm} --uusername service-account-etl-provisioner --cclientid realm-management"
          " --rolename manage-clients")


def chart(metric):
    """The SQL reads the mart and calculates nothing: dashboards and notebooks show the same figure."""
    return ("select measured_on, metric_value from marts.business_metrics"
            f" where metric_name = '{metric}' and currency_code = {{{{currency}}}} order by measured_on")


def provision_dashboards(url, administrator, warehouse, http=call):
    """Sets Metabase up on the first run, and gives it the warehouse and the dashboard."""
    start = http("GET", f"{url}/api/session/properties")
    if not start.get("has-user-setup"):
        http("POST", f"{url}/api/setup", {
            "token": start["setup-token"], "prefs": {"site_name": "KBI", "allow_tracking": False},
            "user": {"email": ADMINISTRATOR, "password": administrator, "first_name": "Local", "last_name": "Administrator"}})
    session = {"X-Metabase-Session": http("POST", f"{url}/api/session",
                                          {"username": ADMINISTRATOR, "password": administrator})["id"]}

    def ask(method, path, body=None):
        return http(method, url + path, body, session)

    source = {"engine": "postgres", "name": DATABASE, "is_full_sync": False, "is_on_demand": False,
              "details": {"host": "etl-warehouse", "port": 5432, "dbname": "warehouse", "user": "etl_dashboards",
                          "password": warehouse, "ssl": False, "schema-filters-type": "inclusion",
                          "schema-filters-patterns": "marts"}}
    known = {database["name"]: database["id"] for database in ask("GET", "/api/database")["data"]}
    if DATABASE in known:
        database = known[DATABASE]
        ask("PUT", f"/api/database/{database}", source)
    else:
        database = ask("POST", "/api/database", source)["id"]
    boards = [board["id"] for board in ask("GET", "/api/dashboard") if board["name"] == DASHBOARD]
    # One without charts is left over from a run that broke off.
    if boards and ask("GET", f"/api/dashboard/{boards[0]}")["dashcards"]:
        return
    tag = {"id": "currency", "name": "currency", "display-name": "Currency", "type": "text", "required": True,
           "default": "EUR"}
    target = ["variable", ["template-tag", "currency"]]
    dashboard = boards[0] if boards else ask("POST", "/api/dashboard", {
        "name": DASHBOARD, "description": "The dbt project of the service etl defines these figures; changing one"
        " here would make it differ from the notebooks.",
        "parameters": [{"id": "currency", "slug": "currency", "name": "Currency", "type": "string/=",
                        "sectionId": "string", "default": ["EUR"]}]})["id"]
    cards = []
    for row, (metric, (title, display)) in enumerate(CHARTS.items()):
        card = ask("POST", "/api/card", {
            "name": title, "display": display,
            "dataset_query": {"type": "native", "database": database,
                              "native": {"query": chart(metric), "template-tags": {"currency": tag}}},
            "visualization_settings": {"graph.dimensions": ["measured_on"], "graph.metrics": ["metric_value"],
                                       "graph.x_axis.title_text": "Day", "graph.y_axis.title_text": title}})["id"]
        cards.append({"id": -1 - row, "card_id": card, "row": 6 * row, "col": 0, "size_x": 24, "size_y": 6,
                      "parameter_mappings": [{"parameter_id": "currency", "card_id": card, "target": target}]})
    ask("PUT", f"/api/dashboard/{dashboard}", {"dashcards": cards})


def provision(env, compose, ports, config, people=None):
    """Prepares everything; `compose` runs docker compose with arguments and an input, and `people` are
    accounts of tests with their passwords."""
    def execute(container, script, input=None):
        return compose("exec", "-T", container, "bash" if container == "keycloak" else "sh", "-c", script, input=input)

    def kcadm(arguments, input=None):
        return execute("keycloak", 'KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh '
                       f"{arguments} --config /tmp/kcadm.config", input)

    directory = Directory(f"http://127.0.0.1:{ports['DIRECTORY_PORT']}", env["DIRECTORY_ADMIN_PASSWORD"], execute)
    directory.group(GROUP)
    directory.person(READER, env["DIRECTORY_READER_PASSWORD"], READERS)
    for name, password in (people or {}).items():
        directory.person(name, password, GROUP, first="Test", last="Person")
    provision_realm(kcadm, config["realm"], env["DIRECTORY_READER_PASSWORD"], env["ETL_KEYCLOAK_CLIENT_SECRET"],
                    f"http://127.0.0.1:{ports['ETL_TRANSFORM_PORT']}", config.get("recipients", []))
    provision_dashboards(f"http://127.0.0.1:{ports['METABASE_PORT']}", env["METABASE_ADMIN_PASSWORD"],
                         env["ETL_WAREHOUSE_DASHBOARDS_PASSWORD"])
