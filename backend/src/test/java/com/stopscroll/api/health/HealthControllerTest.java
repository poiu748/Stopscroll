package com.stopscroll.api.health;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTest {
    private StubJdbcTemplate jdbcTemplate;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        jdbcTemplate = new StubJdbcTemplate();
        mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(jdbcTemplate)).build();
    }

    @Test
    void returnsUpWhenMysqlResponds() throws Exception {
        jdbcTemplate.result = 1;

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(contentTypeJson())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void returnsServiceUnavailableWhenMysqlIsUnavailable() throws Exception {
        jdbcTemplate.failure = new DataAccessResourceFailureException("database unavailable");

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.database").value("DOWN"));
    }

    private static final class StubJdbcTemplate extends JdbcTemplate {
        private Integer result;
        private DataAccessException failure;

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) throws DataAccessException {
            if (failure != null) {
                throw failure;
            }
            return requiredType.cast(result);
        }
    }

    private static org.springframework.test.web.servlet.ResultMatcher contentTypeJson() {
        return org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .contentTypeCompatibleWith(MediaType.APPLICATION_JSON);
    }
}
