package com.kbi.factory.adapter.out.validation;

import tools.jackson.databind.JsonNode;

/** Follows the references inside one document; a submitted contract has no other kind. */
final class References {

  /** A chain of references longer than this is a loop. */
  private static final int MAX_HOPS = 32;

  private References() {}

  /** The node, or what its {@code $ref} points to. */
  static JsonNode resolve(JsonNode document, JsonNode node) {
    JsonNode current = node;
    for (int hop = 0; hop < MAX_HOPS && current.has("$ref"); hop++) {
      String reference = current.path("$ref").asString("");
      if (!reference.startsWith("#/")) {
        break;
      }
      current = document.at(reference.substring(1));
    }
    return current;
  }
}
