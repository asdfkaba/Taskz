package de.morfic.taskz;

import de.morfic.taskz.auth.jwt.TokenService;
import de.morfic.taskz.board.ApiScope;
import de.morfic.taskz.board.ApiTokenAuthentication;
import de.morfic.taskz.board.ApiTokenService;
import de.morfic.taskz.board.BoardService;
import de.morfic.taskz.board.LabelService;
import de.morfic.taskz.config.ApiTokenFilter;
import de.morfic.taskz.config.WebSecurityConfig;
import de.morfic.taskz.task.RuleEngine;
import de.morfic.taskz.task.TaskController;
import de.morfic.taskz.task.TaskHistoryService;
import de.morfic.taskz.task.TaskRepository;
import de.morfic.taskz.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import org.springframework.web.server.ResponseStatusException;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which requests an API token gets through the security chain. */
@WebMvcTest(TaskController.class)
@Import({WebSecurityConfig.class, TestRsaKeys.class})
class ApiTokenFilterTests {

    static final String READ = "taskz_read";
    static final String WRITE = "taskz_write";
    static final String FILES = "taskz_files";
    static final String NOTES = "taskz_notes";
    static final String REMOVE = "taskz_remove";

    @Autowired MockMvc mockMvc;

    @MockitoBean ApiTokenService apiTokenService;
    @MockitoBean RuleEngine ruleEngine;
    @MockitoBean TaskRepository taskRepository;
    @MockitoBean UserRepository userRepository;
    @MockitoBean TokenService tokenService;
    @MockitoBean BoardService boardService;
    @MockitoBean LabelService labelService;
    @MockitoBean TaskHistoryService historyService;

    @BeforeEach
    void setUp() {
        when(apiTokenService.authenticate(anyString())).thenReturn(Optional.empty());
        when(apiTokenService.authenticate(READ)).thenReturn(token(ApiScope.TASKS_READ));
        when(apiTokenService.authenticate(WRITE)).thenReturn(
                token(ApiScope.TASKS_CREATE, ApiScope.TASKS_UPDATE, ApiScope.TASKS_MOVE, ApiScope.CHECKLIST_CHECK));
        when(apiTokenService.authenticate(FILES)).thenReturn(token(ApiScope.ATTACHMENTS_READ, ApiScope.ATTACHMENTS_WRITE));
        when(apiTokenService.authenticate(REMOVE)).thenReturn(token(ApiScope.ATTACHMENTS_REMOVE));
        when(apiTokenService.authenticate(NOTES)).thenReturn(token(ApiScope.NOTES_READ, ApiScope.NOTES_WRITE));
        // Requests that pass the chain arrive as the token's user, and the mocked lookups say 404.
        when(boardService.findTask(anyInt(), eq("alice@example.com"))).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        when(boardService.findColumn(anyInt(), eq("alice@example.com"))).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static Optional<ApiTokenAuthentication> token(ApiScope... scopes) {
        return Optional.of(new ApiTokenAuthentication("alice@example.com", 1, Set.of(scopes), null));
    }

    private int statusOf(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType("application/json").content("{}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void unknownTokensGet401() throws Exception {
        mockMvc.perform(get("/tasks/1").header(HttpHeaders.AUTHORIZATION, "Bearer taskz_wrong"))
                .andExpect(status().isUnauthorized());
    }

    // Allowed requests pass the chain and reach the controller (404 from the mocks or 400 for the body).
    @Test
    void readTokensOnlyRead() throws Exception {
        assertThat(statusOf(get("/tasks/1"), READ)).isEqualTo(404);
        assertThat(statusOf(post("/tasks"), READ)).isEqualTo(403);
        assertThat(statusOf(put("/tasks/1"), READ)).isEqualTo(403);
    }

    @Test
    void writeTokensOnlyCreateAndChangeTasks() throws Exception {
        assertThat(statusOf(post("/tasks"), WRITE)).isEqualTo(400); // no columnId in the body
        assertThat(statusOf(put("/tasks/1"), WRITE)).isEqualTo(404);
        assertThat(statusOf(patch("/tasks/1/move"), WRITE)).isNotIn(401, 403);
        assertThat(statusOf(get("/tasks/1"), WRITE)).isEqualTo(403);
        assertThat(statusOf(delete("/tasks/1/delete"), WRITE)).isEqualTo(403);
    }

    // Only the scopes' endpoints pass; their controllers aren't in this slice, so passing ends in 404.
    @Test
    void attachmentAndNoteScopesOpenTheirEndpoints() throws Exception {
        assertThat(statusOf(get("/tasks/1/attachments"), FILES)).isEqualTo(404);
        assertThat(statusOf(get("/attachments/0b7a0f1e-6c3d-4f5a-9e2b-7d1c8a4e5f60"), FILES)).isEqualTo(404);
        assertThat(statusOf(get("/attachments/1"), FILES)).isEqualTo(403); // old numeric ids are gone
        assertThat(statusOf(post("/tasks/1/attachments"), FILES)).isEqualTo(404);
        assertThat(statusOf(delete("/attachments/0b7a0f1e-6c3d-4f5a-9e2b-7d1c8a4e5f60"), FILES)).isEqualTo(404);
        assertThat(statusOf(get("/tasks/1"), FILES)).isEqualTo(403);
        assertThat(statusOf(delete("/attachments/0b7a0f1e-6c3d-4f5a-9e2b-7d1c8a4e5f60"), REMOVE)).isEqualTo(404);
        assertThat(statusOf(get("/tasks/1/attachments"), REMOVE)).isEqualTo(403);

        assertThat(statusOf(get("/tasks/1/notes"), NOTES)).isEqualTo(404);
        assertThat(statusOf(post("/tasks/1/notes"), NOTES)).isEqualTo(404);
        assertThat(statusOf(patch("/notes/1"), NOTES)).isEqualTo(404);
        assertThat(statusOf(delete("/notes/1"), NOTES)).isEqualTo(403);

        for (String token : new String[]{READ, WRITE}) {
            assertThat(statusOf(get("/tasks/1/attachments"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(post("/tasks/1/notes"), token)).as(token).isEqualTo(403);
        }
        assertThat(statusOf(get("/attachments/settings"), READ)).isEqualTo(404);
    }

    // The list GET /token shows: each scope has endpoints, and each listed one passes the filter
    // with its scope alone and is refused without it.
    @Test
    void theListedEndpointsAreTheOnesTheFilterLetsThrough() throws Exception {
        when(apiTokenService.authenticate("taskz_none")).thenReturn(token());
        List<ApiTokenFilter.EndpointInfo> all = ApiTokenFilter.endpointsFor(EnumSet.allOf(ApiScope.class));
        for (ApiScope scope : ApiScope.values()) {
            List<ApiTokenFilter.EndpointInfo> listed = all.stream().filter(e -> scope.value().equals(e.scope())).toList();
            assertThat(listed).as(scope.value()).isNotEmpty();
            when(apiTokenService.authenticate("taskz_" + scope)).thenReturn(token(scope));
            for (ApiTokenFilter.EndpointInfo e : listed) {
                assertThat(e.path()).startsWith("/api/");
                assertThat(e.purpose()).isNotBlank();
                String path = e.path().substring("/api".length())
                        .replace("{key}", "0b7a0f1e-6c3d-4f5a-9e2b-7d1c8a4e5f60").replaceAll("\\{\\w+}", "1");
                MockHttpServletRequestBuilder request = request(HttpMethod.valueOf(e.method()), path);
                assertThat(statusOf(request, "taskz_" + scope)).as(e.method() + " " + path).isNotIn(401, 403);
                assertThat(statusOf(request(HttpMethod.valueOf(e.method()), path), "taskz_none")).as(e.method() + " " + path).isEqualTo(403);
            }
            assertThat(ApiTokenFilter.endpointsFor(Set.of(scope)))
                    .allMatch(e -> e.scope() == null || e.scope().equals(scope.value()));
        }
        assertThat(ApiTokenFilter.endpointsFor(Set.of())).extracting(ApiTokenFilter.EndpointInfo::path)
                .containsExactly("/api/token", "/api/attachments/settings");
    }

    // ApiTokenController isn't part of this slice, so a request that passes ends in 404.
    @Test
    void everyTokenMayAskWhatItCanDo() throws Exception {
        assertThat(statusOf(get("/token"), READ)).isEqualTo(404);
        assertThat(statusOf(get("/token"), WRITE)).isEqualTo(404);
        assertThat(statusOf(get("/token"), "taskz_wrong")).isEqualTo(401);
    }

    @Test
    void tokensNeverReachTheRest() throws Exception {
        for (String token : new String[]{READ, WRITE, FILES, NOTES}) {
            assertThat(statusOf(get("/boards"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(delete("/boards/1"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(post("/account/tokens"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(get("/account/tokens"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(delete("/account"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(get("/account/export"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(delete("/account/sessions"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(post("/boards/1/invites"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(get("/tasks/1/history"), token)).as(token).isEqualTo(403);
            assertThat(statusOf(post("/boards/1/labels"), token)).as(token).isEqualTo(403);
        }
    }
}
