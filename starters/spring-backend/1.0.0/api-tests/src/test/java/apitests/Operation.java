package apitests;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One operation of the contract with a request that is valid for it, as the factory derived it.
 *
 * @param name the method and the path of the contract
 * @param uri the path and query of the request
 * @param scopes what the operation's security asks the token to carry
 * @param secured whether a request without a token has to be refused
 * @param succeeds whether the request has to succeed: a read that names no resource
 */
record Operation(
    String name,
    String method,
    String uri,
    Map<String, String> headers,
    @Nullable String body,
    List<String> scopes,
    boolean secured,
    boolean succeeds) {}
