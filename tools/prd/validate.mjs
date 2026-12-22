#!/usr/bin/env node
/**
 * Deterministic Markdown PRD parser & embedded-spec validator.
 *
 * For each Markdown PRD file passed on the command line:
 *   1. Extracts and parses YAML frontmatter (js-yaml, JSON_SCHEMA so ISO dates stay strings).
 *   2. Parses every fenced ```gherkin block with @cucumber/gherkin.
 *   3. Parses every fenced ```mermaid block with mermaid.parse() (under jsdom + DOMPurify, no browser).
 *   4. Extracts every fenced ```openapi / ```asyncapi block for Spectral linting and summarizes
 *      OpenAPI facts (statusCodes, password field minLength/maxLength) from embedded and linked contracts.
 *
 * Prints one JSON object to stdout: { files: { [path]: { frontmatter, errors, embeddedContracts, openapi } } }.
 * Always exits 0 when parsing completes (caller checks per-file errors), or 2 on usage error.
 */
import fs from "node:fs";
import path from "node:path";
import * as yaml from "js-yaml";
import * as Gherkin from "@cucumber/gherkin";
import * as Messages from "@cucumber/messages";
import { JSDOM } from "jsdom";

// Set up minimal DOM globals BEFORE dynamically importing DOMPurify/mermaid so DOMPurify binds to jsdom's window.
const dom = new JSDOM("<!DOCTYPE html><html><body></body></html>");
globalThis.window = dom.window;
globalThis.document = dom.window.document;
globalThis.DOMParser = dom.window.DOMParser;
globalThis.Node = dom.window.Node;
globalThis.Element = dom.window.Element;
globalThis.SVGElement = dom.window.SVGElement || dom.window.Element;
globalThis.HTMLElement = dom.window.HTMLElement;

const { default: createDOMPurify } = await import("dompurify");
globalThis.DOMPurify = typeof createDOMPurify === "function" ? createDOMPurify(dom.window) : createDOMPurify;

const { default: mermaid } = await import("mermaid");
mermaid.initialize({ startOnLoad: false, suppressErrorRendering: true });

function loadYamlPreservingDates(source) {
  return yaml.load(source, { schema: yaml.JSON_SCHEMA });
}

function extractFrontmatter(content) {
  const match = content.match(/^---\r?\n([\s\S]*?)\r?\n---(?:\r?\n|$)/);
  if (!match) {
    return { frontmatter: null, body: content, error: "missing YAML frontmatter delimited by ---" };
  }
  try {
    const parsed = loadYamlPreservingDates(match[1]);
    if (parsed === null || typeof parsed !== "object" || Array.isArray(parsed)) {
      return { frontmatter: null, body: content.slice(match[0].length), error: "YAML frontmatter must be a mapping" };
    }
    return { frontmatter: parsed, body: content.slice(match[0].length), error: null };
  } catch (err) {
    return {
      frontmatter: null,
      body: content.slice(match[0].length),
      error: `invalid YAML frontmatter: ${err.message.split("\n")[0]}`,
    };
  }
}

function extractFencedBlocks(body) {
  const blocks = [];
  const lines = body.split(/\r?\n/);
  let inFence = false;
  let fenceChar = "";
  let fenceLen = 0;
  let lang = "";
  let startLine = 0;
  let buf = [];

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (!inFence) {
      const open = line.match(/^ {0,3}(`{3,}|~{3,})([^\n]*)$/);
      if (open) {
        inFence = true;
        fenceChar = open[1][0];
        fenceLen = open[1].length;
        lang = open[2].trim().split(/\s+/)[0].toLowerCase();
        startLine = i + 1;
        buf = [];
      }
    } else {
      const closeRe = new RegExp(`^ {0,3}${fenceChar}{${fenceLen},}\\s*$`);
      if (closeRe.test(line)) {
        blocks.push({ lang, line: startLine, content: buf.join("\n") });
        inFence = false;
      } else {
        buf.push(line);
      }
    }
  }
  return blocks;
}

function validateGherkin(source) {
  const uuidFn = Messages.IdGenerator.uuid();
  const builder = new Gherkin.AstBuilder(uuidFn);
  const matcher = new Gherkin.GherkinClassicTokenMatcher();
  const parser = new Gherkin.Parser(builder, matcher);
  const doc = parser.parse(source);
  if (!doc || !doc.feature) {
    throw new Error("Gherkin block must declare a Feature");
  }
  const hasScenario = (doc.feature.children || []).some(
    (c) => c.scenario || (c.rule && (c.rule.children || []).some((rc) => rc.scenario))
  );
  if (!hasScenario) {
    throw new Error("Gherkin Feature must contain at least one Scenario or Scenario Outline");
  }
}

async function validateMermaid(source) {
  const trimmed = source.trim();
  if (!trimmed) {
    throw new Error("Mermaid block is empty");
  }
  await mermaid.parse(trimmed, { suppressErrors: false });
}

function collectOpenApiFacts(doc, summary) {
  if (!doc || typeof doc !== "object") return;
  if (doc.paths && typeof doc.paths === "object") {
    for (const pathItem of Object.values(doc.paths)) {
      if (!pathItem || typeof pathItem !== "object") continue;
      for (const method of ["get", "post", "put", "patch", "delete", "head", "options"]) {
        const op = pathItem[method];
        if (!op || typeof op !== "object") continue;
        if (op.responses && typeof op.responses === "object") {
          for (const code of Object.keys(op.responses)) {
            summary.statusCodes.add(String(code));
          }
        }
      }
    }
  }
  const walk = (node, keyName = "") => {
    if (!node || typeof node !== "object") return;
    if (Array.isArray(node)) {
      for (const item of node) walk(item, keyName);
      return;
    }
    if (keyName === "password" || node.format === "password") {
      summary.hasPasswordField = true;
      if (typeof node.minLength === "number" && summary.passwordMinLength === null) {
        summary.passwordMinLength = node.minLength;
      }
      if (typeof node.maxLength === "number" && summary.passwordMaxLength === null) {
        summary.passwordMaxLength = node.maxLength;
      }
    }
    for (const [k, v] of Object.entries(node)) {
      walk(v, k);
    }
  };
  walk(doc);
}

const args = process.argv.slice(2);
let rootDir = null;
const files = [];
for (let i = 0; i < args.length; i++) {
  if (args[i] === "--root" && i + 1 < args.length) {
    rootDir = path.resolve(args[i + 1]);
    i += 1;
  } else {
    files.push(args[i]);
  }
}
if (files.length === 0) {
  console.error("Usage: node tools/prd/validate.mjs [--root DIR] <prd-file> [...]");
  process.exit(2);
}

const results = {};
for (const filePath of files) {
  const raw = fs.readFileSync(filePath, "utf8");
  const errors = [];
  const embeddedContracts = [];
  const openapiSummary = {
    statusCodes: new Set(),
    hasPasswordField: false,
    passwordMinLength: null,
    passwordMaxLength: null,
  };
  const { frontmatter, body, error } = extractFrontmatter(raw);
  if (error) {
    errors.push(error);
  }
  const blocks = extractFencedBlocks(body);
  let gherkinCount = 0;
  let mermaidCount = 0;

  for (const block of blocks) {
    if (block.lang === "gherkin") {
      gherkinCount += 1;
      try {
        validateGherkin(block.content);
      } catch (err) {
        const msg = String(err.message || err).replace(/\s+/g, " ").trim();
        errors.push(`gherkin block #${gherkinCount} (body line ${block.line}): ${msg}`);
      }
    } else if (block.lang === "mermaid") {
      mermaidCount += 1;
      try {
        await validateMermaid(block.content);
      } catch (err) {
        const msg = String(err.message || err).replace(/\s+/g, " ").trim();
        errors.push(`mermaid block #${mermaidCount} (body line ${block.line}): ${msg}`);
      }
    } else if (block.lang === "openapi" || block.lang === "asyncapi") {
      embeddedContracts.push({ kind: block.lang, line: block.line, content: block.content });
      if (block.lang === "openapi") {
        try {
          collectOpenApiFacts(loadYamlPreservingDates(block.content), openapiSummary);
        } catch {
          // Spectral reports invalid OpenAPI syntax.
        }
      }
    }
  }

  // Also inspect linked contracts from frontmatter when --root is provided.
  if (rootDir && frontmatter && Array.isArray(frontmatter.contracts)) {
    for (const rel of frontmatter.contracts) {
      if (typeof rel !== "string") continue;
      const target = path.resolve(rootDir, rel);
      if (target.startsWith(rootDir + path.sep) && fs.existsSync(target) && fs.statSync(target).isFile()) {
        try {
          const parsed = loadYamlPreservingDates(fs.readFileSync(target, "utf8"));
          if (parsed && typeof parsed === "object" && parsed.openapi) {
            collectOpenApiFacts(parsed, openapiSummary);
          }
        } catch {
          // Spectral reports invalid contract syntax.
        }
      }
    }
  }

  results[filePath] = {
    frontmatter,
    errors,
    embeddedContracts,
    openapi: {
      statusCodes: Array.from(openapiSummary.statusCodes).sort(),
      hasPasswordField: openapiSummary.hasPasswordField,
      passwordMinLength: openapiSummary.passwordMinLength,
      passwordMaxLength: openapiSummary.passwordMaxLength,
    },
    gherkinCount,
    mermaidCount,
  };
}

process.stdout.write(JSON.stringify({ files: results }) + "\n");
