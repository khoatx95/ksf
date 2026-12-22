#!/usr/bin/env node
// Compare two AsyncAPI documents with @asyncapi/diff (DEC-003) and their message payloads with
// payload.cjs (DEC-011 Q2), and print the classified changes as JSON:
// {"breaking": [paths], "nonBreaking": [paths], "unclassified": [paths],
//  "payload": {"breaking": [changes], "compatible": [changes]}}.
// Payload paths stay in @asyncapi/diff's unclassified list; payload.cjs classifies them.
// Usage: node diff.cjs <base> <current>. Exit 0 after a comparison, 2 for unreadable input.
//
// @asyncapi/diff needs dereferenced documents. Local references (#/...) are resolved here; an
// external reference is rejected rather than compared incompletely. A recursive reference is kept
// as-is at its second occurrence. Dereferencing repeats a referenced object at every place that
// uses it, so one change can be listed under several paths.
//
// The document's own version is not part of the contract: @asyncapi/diff's standard calls any
// change of info.version breaking, which would fail every release of a contract. A changed version
// is non-breaking here; what changed in the contract is still classified.
'use strict';
const fs = require('node:fs');
const yaml = require('js-yaml');
const { diff } = require('@asyncapi/diff');
const { comparePayloads } = require('./payload.cjs');

const OVERRIDE = {
  '/info/version': { add: 'non-breaking', remove: 'breaking', edit: 'non-breaking' },
};

function pointer(root, ref) {
  return ref.slice(2).split('/').map(s => s.replace(/~1/g, '/').replace(/~0/g, '~'))
    .reduce((node, key) => (node === null || node === undefined ? undefined : node[key]), root);
}

function dereference(node, root, seen) {
  if (Array.isArray(node)) return node.map(item => dereference(item, root, seen));
  if (node === null || typeof node !== 'object') return node;
  if (typeof node.$ref === 'string') {
    if (!node.$ref.startsWith('#/')) throw new Error(`external $ref is not supported: ${node.$ref}`);
    if (seen.includes(node.$ref)) return { $ref: node.$ref };
    const target = pointer(root, node.$ref);
    if (target === undefined) throw new Error(`unresolved $ref: ${node.$ref}`);
    return dereference(target, root, [...seen, node.$ref]);
  }
  return Object.fromEntries(Object.entries(node).map(([key, value]) => [key, dereference(value, root, seen)]));
}

function load(file) {
  const document = yaml.load(fs.readFileSync(file, 'utf8'));
  if (!document || typeof document !== 'object' || typeof document.asyncapi !== 'string') {
    throw new Error(`${file} is not an AsyncAPI document`);
  }
  return { raw: document, resolved: dereference(document, document, []) };
}

if (process.argv.length !== 4) {
  console.error('Usage: node diff.cjs <base> <current>');
  process.exit(2);
}
try {
  const [base, current] = [load(process.argv[2]), load(process.argv[3])];
  const output = diff(base.resolved, current.resolved, { override: OVERRIDE });
  const paths = changes => [...new Set(changes.map(change => change.path))].sort();
  console.log(JSON.stringify({
    breaking: paths(output.breaking()),
    nonBreaking: paths(output.nonBreaking()),
    unclassified: paths(output.unclassified()),
    payload: comparePayloads(base.raw, base.resolved, current.raw, current.resolved),
  }));
} catch (error) {
  console.error(`asyncapi-diff: ${error.message}`);
  process.exit(2);
}
