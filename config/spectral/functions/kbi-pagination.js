// Collection GET operations are paginated (DEC-013 K11 Q11, STC-003): `limit` (maximum at most 100)
// and `cursor`, or `offset` when the operation declares `x-pagination: offset` with an
// `x-pagination-reason`. Given a path item; collection = 200 JSON schema that is an array or has
// an `items` array property.
"use strict";

const MAX_LIMIT = 100;

function jsonSchema(response) {
  const content = (response && response.content) || {};
  const media = content["application/json"] || Object.values(content)[0];
  return media && media.schema;
}

function isCollection(schema) {
  if (!schema) return false;
  if (schema.type === "array") return true;
  const items = schema.properties && schema.properties.items;
  return Boolean(items && items.type === "array");
}

module.exports = function kbiPagination(pathItem, _options, context) {
  const operation = pathItem && pathItem.get;
  if (!operation || !isCollection(jsonSchema((operation.responses || {})["200"]))) return [];
  const parameters = [...(pathItem.parameters || []), ...(operation.parameters || [])]
    .filter((p) => p && p.in === "query");
  const named = (name) => parameters.find((p) => p.name === name);
  const path = [...context.path, "get"];
  const results = [];
  const limit = named("limit");
  if (!limit) {
    results.push({ message: "Collection GET must declare a `limit` query parameter.", path });
  } else if (!(limit.schema && typeof limit.schema.maximum === "number" && limit.schema.maximum <= MAX_LIMIT)) {
    results.push({ message: `\`limit\` must declare a maximum of at most ${MAX_LIMIT}.`, path });
  }
  if (operation["x-pagination"] === "offset") {
    if (!String(operation["x-pagination-reason"] || "").trim()) {
      results.push({ message: "Offset pagination needs an `x-pagination-reason`.", path });
    }
    if (!named("offset")) {
      results.push({ message: "Offset pagination must declare an `offset` query parameter.", path });
    }
  } else if (!named("cursor")) {
    results.push({ message: "Collection GET must declare a `cursor` query parameter, or `x-pagination: offset` with a reason.", path });
  }
  return results;
};
