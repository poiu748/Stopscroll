package com.stopscroll.api.family;

import com.stopscroll.api.account.AccountResponse;
import com.stopscroll.api.account.AccountRole;
import com.stopscroll.api.account.AccountService;
import com.stopscroll.api.account.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FamilyControllerTest {
    private AccountService accountService;
    private FamilyService familyService;
    private MockMvc mockMvc;
    private AccountResponse parent;
    private AccountResponse child;

    @BeforeEach
    void setUp() {
        parent = new AccountResponse(7, "Parent", "parent@example.com", AccountRole.PARENT, null, null);
        child = new AccountResponse(12, "Alex", "alex@example.com", AccountRole.CHILD, null, "Parent");
        accountService = new AccountService(new JdbcTemplate()) {
            @Override
            public AccountResponse authenticate(String authorization) {
                return "Bearer child-token".equals(authorization) ? child : parent;
            }
        };
        familyService = new FamilyService(new JdbcTemplate()) {
            @Override
            public ChildResponse createChild(AccountResponse account, CreateChildRequest request) {
                return new ChildResponse(12, request.name(), request.email());
            }

            @Override
            public List<ChildScoreResponse> getChildScores(
                    AccountResponse account,
                    long childId,
                    int days
            ) {
                return List.of(new ChildScoreResponse("2026-11-15", 1));
            }

            @Override
            public void saveMyScores(AccountResponse account, List<DailyScoreRequest> scores) {
            }

            @Override
            public List<AppUsageResponse> getChildUsage(AccountResponse account, long childId, String date) {
                return List.of(new AppUsageResponse("com.example.app", "Example", 120_000L));
            }

            @Override
            public void syncMyUsage(AccountResponse account, AppUsageSyncRequest request) {
            }
        };
        mockMvc = MockMvcBuilders.standaloneSetup(
                new FamilyController(accountService, familyService)
        ).build();
    }

    @Test
    void createsChildAccountForAuthenticatedParent() throws Exception {
        mockMvc.perform(post("/api/v1/family/children")
                        .header("Authorization", "Bearer parent-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Alex","email":"alex@example.com","password":"secret1"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.name").value("Alex"))
                .andExpect(jsonPath("$.email").value("alex@example.com"));
    }

    @Test
    void onlyParentsCanCreateChildAccounts() {
        FamilyService service = new FamilyService(new JdbcTemplate());
        AccountResponse child = new AccountResponse(
                12, "Alex", "alex@example.com", AccountRole.CHILD, null, "Parent"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service.createChild(
                        child,
                        new CreateChildRequest("Sam", "sam@example.com", "secret1")
                )
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void parentCanLoadChildDailyScores() throws Exception {
        mockMvc.perform(get("/api/v1/family/children/12/scores")
                        .header("Authorization", "Bearer parent-token")
                        .param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date").value("2026-11-15"))
                .andExpect(jsonPath("$[0].points").value(1));
    }

    @Test
    void childCanSubmitDailyScores() throws Exception {
        mockMvc.perform(post("/api/v1/me/scores")
                        .header("Authorization", "Bearer child-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"date":"2026-11-15","points":1}]
                                """))
                .andExpect(status().isNoContent());
    }

    @Test
    void parentCanLoadChildAppUsage() throws Exception {
        mockMvc.perform(get("/api/v1/family/children/12/usage")
                        .header("Authorization", "Bearer parent-token")
                        .param("date", "2026-11-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].packageName").value("com.example.app"))
                .andExpect(jsonPath("$[0].appName").value("Example"))
                .andExpect(jsonPath("$[0].usageMillis").value(120_000));
    }

    @Test
    void childCanSynchronizeAppUsage() throws Exception {
        mockMvc.perform(post("/api/v1/me/usage")
                        .header("Authorization", "Bearer child-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "date":"2026-11-16",
                                  "apps":[
                                    {
                                      "packageName":"com.example.app",
                                      "appName":"Example",
                                      "usageMillis":120000
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isNoContent());
    }

    @Test
    void onlyChildrenCanSubmitDailyScores() {
        FamilyService service = new FamilyService(new JdbcTemplate());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service.saveMyScores(
                        parent,
                        List.of(new DailyScoreRequest("2026-11-15", 1))
                )
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }
}
