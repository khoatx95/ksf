// Payload compatibility of AsyncAPI 3.0 messages (DEC-011 Q2).
//
// Compares the payload schema of every message that a channel carries in both documents, in the
// direction the document's operations give the channel:
// - a message the service receives breaks its publishers when its schema accepts less (narrowed);
// - a message the service sends breaks its consumers when its schema produces more (widened);
// - a channel with both actions, or without an operation, accepts neither.
// Rules cover type, required, properties, additionalProperties, enum, const, format, items, and
// the length, size and range bounds. A change to pattern or to any other keyword cannot be proven
// compatible and is breaking in both directions. Annotations (descriptions, titles, examples) are
// ignored. Added or removed messages and channels are left to @asyncapi/diff.
'use strict';

const ANNOTATIONS = new Set(['description', 'title', 'examples', 'example', '$comment', 'summary',
  'deprecated', 'readOnly', 'writeOnly', 'default', 'externalDocs', 'x-parser-schema-id']);
const LOWER = ['minLength', 'minimum', 'minItems', 'minProperties', 'exclusiveMinimum'];
const UPPER = ['maxLength', 'maximum', 'maxItems', 'maxProperties', 'exclusiveMaximum'];
const KNOWN = new Set(['type', 'required', 'properties', 'additionalProperties', 'enum', 'const',
  'format', 'items', 'pattern', ...LOWER, ...UPPER]);

const NARROWED = 'narrowed';
const NOTHING = Object.freeze({ not: {} });
const WIDENED = 'widened';
const UNKNOWN = 'unknown';

function same(a, b) {
  return JSON.stringify(canonical(a)) === JSON.stringify(canonical(b));
}

function canonical(value) {
  if (Array.isArray(value)) return value.map(canonical);
  if (value === null || typeof value !== 'object') return value;
  return Object.fromEntries(Object.keys(value).filter(key => !ANNOTATIONS.has(key)).sort()
    .map(key => [key, canonical(value[key])]));
}

/** A schema as an object; true and a missing schema accept anything, false accepts nothing. */
function schema(value) {
  if (value === undefined || value === true) return {};
  if (value === false) return NOTHING;
  return value;
}

function types(value) {
  if (value.type === undefined) return null;
  const listed = Array.isArray(value.type) ? value.type : [value.type];
  return new Set(listed.flatMap(type => (type === 'number' ? ['number', 'integer'] : [type])));
}

/** How the set `after` relates to the set `before`: null when equal. */
function relation(before, after, path, what, changes) {
  const lost = [...before].some(item => !after.has(item));
  const gained = [...after].some(item => !before.has(item));
  if (lost && gained) changes.push({ path, kind: UNKNOWN, what: `${what} changed` });
  else if (lost) changes.push({ path, kind: NARROWED, what: `${what} narrowed` });
  else if (gained) changes.push({ path, kind: WIDENED, what: `${what} widened` });
}

function bound(before, after, key, lower, path, changes) {
  const missing = lower ? -Infinity : Infinity;
  const was = before[key] === undefined ? missing : before[key];
  const is = after[key] === undefined ? missing : after[key];
  if (typeof was !== 'number' || typeof is !== 'number') {
    if (!same(before[key], after[key])) changes.push({ path, kind: UNKNOWN, what: `${key} changed` });
    return;
  }
  if (was === is) return;
  const tighter = lower ? is > was : is < was;
  const shown = value => (Number.isFinite(value) ? value : 'none');
  changes.push({ path, kind: tighter ? NARROWED : WIDENED, what: `${key} ${shown(was)} -> ${shown(is)}` });
}

function property(value, name) {
  if (value.properties && Object.hasOwn(value.properties, name)) return schema(value.properties[name]);
  return schema(value.additionalProperties);
}

/** Appends the changes from `before` to `after` under `path`. */
function compare(beforeValue, afterValue, path, changes) {
  const before = schema(beforeValue);
  const after = schema(afterValue);
  if (same(before, after)) return;
  const [nothingBefore, nothingAfter] = [same(before, NOTHING), same(after, NOTHING)];
  if (nothingBefore || nothingAfter) {
    changes.push(nothingBefore
      ? { path, kind: WIDENED, what: 'now accepted' }
      : { path, kind: NARROWED, what: 'no longer accepted' });
    return;
  }
  const unknown = new Set([...Object.keys(before), ...Object.keys(after)]
    .filter(key => !KNOWN.has(key) && !ANNOTATIONS.has(key) && !same(before[key], after[key])));
  for (const key of [...unknown].sort()) {
    changes.push({ path, kind: UNKNOWN, what: `${key} changed; not provably compatible` });
  }
  const [typesBefore, typesAfter] = [types(before), types(after)];
  if (!(typesBefore === null && typesAfter === null)) {
    if (typesBefore === null) changes.push({ path, kind: NARROWED, what: 'type added' });
    else if (typesAfter === null) changes.push({ path, kind: WIDENED, what: 'type removed' });
    else relation(typesBefore, typesAfter, path, 'type', changes);
  }
  const requiredBefore = new Set(before.required || []);
  const requiredAfter = new Set(after.required || []);
  for (const name of [...requiredAfter].filter(n => !requiredBefore.has(n)).sort()) {
    changes.push({ path: `${path}/properties/${name}`, kind: NARROWED, what: 'now required' });
  }
  for (const name of [...requiredBefore].filter(n => !requiredAfter.has(n)).sort()) {
    changes.push({ path: `${path}/properties/${name}`, kind: WIDENED, what: 'no longer required' });
  }
  const names = new Set([...Object.keys(before.properties || {}), ...Object.keys(after.properties || {})]);
  for (const name of [...names].sort()) {
    compare(property(before, name), property(after, name), `${path}/properties/${name}`, changes);
  }
  compare(before.additionalProperties, after.additionalProperties, `${path}/additionalProperties`, changes);
  if (before.enum !== undefined || after.enum !== undefined) {
    if (before.enum === undefined) changes.push({ path, kind: NARROWED, what: 'enum added' });
    else if (after.enum === undefined) changes.push({ path, kind: WIDENED, what: 'enum removed' });
    else relation(new Set(before.enum.map(v => JSON.stringify(v))),
      new Set(after.enum.map(v => JSON.stringify(v))), path, 'enum', changes);
  }
  for (const key of ['const', 'format']) {
    if (same(before[key], after[key])) continue;
    if (before[key] === undefined) changes.push({ path, kind: NARROWED, what: `${key} added` });
    else if (after[key] === undefined) changes.push({ path, kind: WIDENED, what: `${key} removed` });
    else changes.push({ path, kind: UNKNOWN, what: `${key} changed` });
  }
  if (!same(before.pattern, after.pattern)) {
    changes.push({ path, kind: UNKNOWN, what: 'pattern changed; not provably compatible' });
  }
  LOWER.forEach(key => bound(before, after, key, true, path, changes));
  UPPER.forEach(key => bound(before, after, key, false, path, changes));
  if (before.items !== undefined || after.items !== undefined) {
    if (Array.isArray(before.items) || Array.isArray(after.items)) {
      if (!same(before.items, after.items)) changes.push({ path, kind: UNKNOWN, what: 'tuple items changed' });
    } else {
      compare(before.items, after.items, `${path}/items`, changes);
    }
  }
}

/** Channel name -> the actions of the operations that use it, from the raw (not dereferenced) document. */
function directions(raw) {
  const actions = {};
  for (const operation of Object.values(raw.operations || {})) {
    const ref = operation && operation.channel && operation.channel.$ref;
    if (typeof ref === 'string' && ref.startsWith('#/channels/')) {
      const name = ref.slice('#/channels/'.length).replace(/~1/g, '/').replace(/~0/g, '~');
      (actions[name] = actions[name] || new Set()).add(operation.action);
    }
  }
  return actions;
}

/** Whether a change of this kind breaks the other side of a channel with these actions. */
function breaks(kind, actions) {
  if (kind === UNKNOWN) return true;
  const receive = !actions || actions.has('receive');
  const send = !actions || actions.has('send');
  return (kind === NARROWED && receive) || (kind === WIDENED && send);
}

/**
 * Compares the payloads of the messages both documents carry on the same channel.
 * `raw` documents give the operations; `resolved` documents have their local references resolved.
 * Returns { breaking: [description], compatible: [description] }.
 */
function comparePayloads(rawBefore, resolvedBefore, rawAfter, resolvedAfter) {
  const result = { breaking: [], compatible: [] };
  const actions = directions(rawAfter);
  const channelsBefore = resolvedBefore.channels || {};
  const channelsAfter = resolvedAfter.channels || {};
  for (const channel of Object.keys(channelsAfter).sort()) {
    if (!channelsBefore[channel]) continue;
    const messagesBefore = channelsBefore[channel].messages || {};
    const messagesAfter = channelsAfter[channel].messages || {};
    for (const message of Object.keys(messagesAfter).sort()) {
      if (!messagesBefore[message]) continue;
      const changes = [];
      compare(messagesBefore[message].payload, messagesAfter[message].payload, '', changes);
      const direction = actions[channel] ? [...actions[channel]].sort().join(' and ') : 'no operation';
      for (const change of changes) {
        const text = `/channels/${channel}/messages/${message}/payload${change.path} ${change.what} (${direction})`;
        (breaks(change.kind, actions[channel]) ? result.breaking : result.compatible).push(text);
      }
    }
  }
  return result;
}

module.exports = { comparePayloads };
