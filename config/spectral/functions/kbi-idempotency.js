// Every POST states how repeats are safe (DEC-013 K11 Q13a): `x-idempotency` is `natural-key`,
// `idempotency-key` (with an `Idempotency-Key` header parameter) or `repeatable`, with an
// `x-idempotency-reason`. Given a POST operation.
"use strict";

const KINDS = ["natural-key", "idempotency-key", "repeatable"];

module.exports = function kbiIdempotency(operation, _options, context) {
  if (!operation || typeof operation !== "object") return [];
  const kind = operation["x-idempotency"];
  const results = [];
  if (!KINDS.includes(kind)) {
    results.push({ message: `POST must declare x-idempotency: ${KINDS.join(", ")}.`, path: context.path });
    return results;
  }
  if (!String(operation["x-idempotency-reason"] || "").trim()) {
    results.push({ message: "x-idempotency needs an x-idempotency-reason.", path: context.path });
  }
  if (kind === "idempotency-key") {
    const header = (operation.parameters || []).find(
      (p) => p && p.in === "header" && String(p.name).toLowerCase() === "idempotency-key");
    if (!header) {
      results.push({ message: "x-idempotency: idempotency-key needs an Idempotency-Key header parameter.", path: context.path });
    }
  }
  return results;
};
