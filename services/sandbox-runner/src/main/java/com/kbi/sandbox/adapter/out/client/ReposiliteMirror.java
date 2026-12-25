package com.kbi.sandbox.adapter.out.client;

import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.Library;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks the Reposilite mirror what it has. It serves only the approved groups, so a library of
 * another group is one it does not have (PRD-009 FR-002).
 */
public final class ReposiliteMirror implements LibraryMirror {

  private final RestClient http;
  private final String url;

  /** Reads the mirror at {@code url}. */
  public ReposiliteMirror(RestClient http, String url) {
    this.http = http;
    this.url = url;
  }

  @Override
  public List<String> missing(List<Library> libraries) {
    return libraries.stream().filter(library -> !has(library)).map(Library::coordinate).toList();
  }

  @Override
  public boolean reachable() {
    try {
      status(URI.create(url + "/"));
      return true;
    } catch (RestClientException e) {
      return false;
    }
  }

  private boolean has(Library library) {
    HttpStatusCode status;
    try {
      status = status(URI.create(url + "/central/" + library.repositoryPath()));
    } catch (RestClientException e) {
      throw new SandboxUnavailableException("The library mirror does not answer", e);
    }
    if (status.is2xxSuccessful()) {
      return true;
    }
    if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
      return false;
    }
    throw new SandboxUnavailableException("The library mirror answered " + status.value());
  }

  private HttpStatusCode status(URI uri) {
    return http.get().uri(uri).exchange((request, response) -> response.getStatusCode());
  }
}
