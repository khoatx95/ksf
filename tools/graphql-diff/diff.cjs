// Prints how a GraphQL schema differs from its base version, as JSON: {"breaking": [...], "compatible": [...]}.
// "Dangerous" changes of graphql-js, such as a new value of an enum, are listed as compatible.
// Usage: node diff.cjs <base file> <current file>
const fs = require('node:fs');
const { buildSchema, findSchemaChanges, BreakingChangeType, printSchema, lexicographicSortSchema } = require('graphql');

const [before, after] = process.argv.slice(2).map((file) => buildSchema(fs.readFileSync(file, 'utf8')));
const breaking = [];
const compatible = [];
for (const change of findSchemaChanges(before, after)) {
  (change.type in BreakingChangeType ? breaking : compatible).push(change.description);
}
if (breaking.length + compatible.length === 0
    && printSchema(lexicographicSortSchema(before)) !== printSchema(lexicographicSortSchema(after))) {
  compatible.push('Descriptions changed.');
}
console.log(JSON.stringify({ breaking, compatible }, null, 2));
