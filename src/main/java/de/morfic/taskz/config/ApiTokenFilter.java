package de.morfic.taskz.config;

import de.morfic.taskz.board.ApiScope;
import de.morfic.taskz.board.ApiTokenAuthentication;
import de.morfic.taskz.board.ApiTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Logs a request in with an API token ("Authorization: Bearer taskz_..."). Tokens only reach the
 * endpoints listed here, each needing one of the scopes listed with it. Any token may ask what it may do and
 * read the upload limits. Everything else (deleting tasks or notes, columns, managing labels, members, sharing,
 * tokens) needs a real login. Which board a token may touch is checked in BoardService.canAccess.
 */
public class ApiTokenFilter extends OncePerRequestFilter {

    /** One endpoint a token may call, as GET /token lists it. scope null: any token. */
    public record EndpointInfo(String method, String path, String scope, String purpose) {
    }

    // path: as callers see it, behind nginx's /api. {id} stands for a number, {key} for an attachment's UUID.
    // scope null: any token. purpose: what a call does and what it sends, for GET /token.
    private record Endpoint(String method, String path, ApiScope scope, String purpose, Pattern pattern) {
        Endpoint(String method, String path, ApiScope scope, String purpose) {
            this(method, path, scope, purpose, Pattern.compile(path.substring(PREFIX.length())
                    .replace("{id}", "\\d+").replace("{itemId}", "\\d+").replace("{key}", "[0-9a-f-]{36}")));
        }

        boolean matches(String method, String path) {
            return this.method.equals(method) && pattern.matcher(path).matches();
        }

        EndpointInfo info() {
            return new EndpointInfo(method, path, scope == null ? null : scope.value(), purpose);
        }
    }

    private static final String PREFIX = "/api";

    private static final List<Endpoint> ENDPOINTS = List.of(
            new Endpoint("GET", "/api/token", null,
                    "Tells the token's board, scopes, expiry, columns, labels and these endpoints."),
            new Endpoint("GET", "/api/attachments/settings", null,
                    "Tells the upload size limit and the accepted file types."),
            new Endpoint("GET", "/api/boards/{id}", ApiScope.TASKS_READ,
                    "Returns the board with its columns and their tasks, without archived tasks."),
            new Endpoint("GET", "/api/tasks/{id}", ApiScope.TASKS_READ,
                    "Returns one task with its description, labels, due date and checklist."),
            new Endpoint("POST", "/api/tasks", ApiScope.TASKS_CREATE,
                    "Creates a task from a JSON body {columnId, title, description, due_date, labelIds, checklist: [{text}]}, of which columnId is required."),
            new Endpoint("PUT", "/api/tasks/{id}", ApiScope.TASKS_UPDATE,
                    "Changes a task from a JSON body {title, description, due_date, labelIds, checklist: [{id, text}], revision}, where null labelIds or checklist leave them as they are."),
            new Endpoint("PATCH", "/api/tasks/{id}/move", ApiScope.TASKS_MOVE,
                    "Moves a task to a column and position given as JSON {columnId, position}, both required."),
            new Endpoint("PATCH", "/api/tasks/{id}/checklist/{itemId}", ApiScope.CHECKLIST_CHECK,
                    "Ticks or unticks a checklist item, sent as JSON {checked: true|false}."),
            new Endpoint("GET", "/api/tasks/{id}/attachments", ApiScope.ATTACHMENTS_READ,
                    "Lists a task's attachments, newest first."),
            new Endpoint("GET", "/api/attachments/{key}", ApiScope.ATTACHMENTS_READ,
                    "Downloads an attachment's file."),
            new Endpoint("POST", "/api/tasks/{id}/attachments", ApiScope.ATTACHMENTS_WRITE,
                    "Uploads a file to a task, sent as multipart/form-data in the field \"file\"."),
            new Endpoint("DELETE", "/api/attachments/{key}", ApiScope.ATTACHMENTS_WRITE,
                    "Deletes an attachment and its file; no body."),
            new Endpoint("DELETE", "/api/attachments/{key}", ApiScope.ATTACHMENTS_REMOVE,
                    "Deletes an attachment and its file; no body."),
            new Endpoint("GET", "/api/tasks/{id}/notes", ApiScope.NOTES_READ,
                    "Lists a task's notes, newest first."),
            new Endpoint("POST", "/api/tasks/{id}/notes", ApiScope.NOTES_WRITE,
                    "Adds a note to a task from a JSON body {text, remindAt}, where remindAt is optional."),
            new Endpoint("PATCH", "/api/notes/{id}", ApiScope.NOTES_WRITE,
                    "Replaces the text and reminder of a note you wrote, sent as JSON {text, remindAt}; a missing remindAt removes the reminder."));

    /** The endpoints a token with these scopes may call. Built from the same list the filter checks. */
    public static List<EndpointInfo> endpointsFor(Set<ApiScope> scopes) {
        return ENDPOINTS.stream().filter(e -> e.scope() == null || scopes.contains(e.scope())).map(Endpoint::info).toList();
    }

    // A provider, so test slices without the token service still start; there, tokens are refused.
    private final ObjectProvider<ApiTokenService> tokenService;

    public ApiTokenFilter(ObjectProvider<ApiTokenService> tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }
        ApiTokenService service = tokenService.getIfAvailable();
        Optional<ApiTokenAuthentication> token = service == null
                ? Optional.empty()
                : service.authenticate(header.substring("Bearer ".length()).trim());
        if (token.isEmpty()) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unknown or revoked API token");
            return;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!allows(token.get(), request.getMethod(), path)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "This API token can't do that");
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(token.get());
        filterChain.doFilter(request, response);
    }

    static boolean allows(ApiTokenAuthentication token, String method, String path) {
        return ENDPOINTS.stream().anyMatch(e -> e.matches(method, path) && (e.scope() == null || token.scopes().contains(e.scope())));
    }
}
