package ru.kafpin.eventplanner;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import ru.kafpin.eventplanner.config.RequestLoggingFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class EventPlannerApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RequestLoggingFilter requestLoggingFilter;

    @Test
    void logsServedAndRejectedRequestsWithoutQueryOrAuthorization(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users")
                        .queryParam("token", "test-query-value")
                        .header("Authorization", "Bearer test-header-value"))
                .andExpect(status().isForbidden());

        assertThat(output.getOut())
                .containsPattern("Request: GET /swagger-ui/index\\.html \\| Status: 200 \\| Duration: \\d+ms")
                .containsPattern("Request: GET /api/admin/users \\| Status: 403 \\| Duration: \\d+ms")
                .doesNotContain("test-query-value", "test-header-value");
    }

    @Test
    void logsUnhandledFailureAndPropagatesIt(CapturedOutput output) {
        var request = new MockHttpServletRequest("GET", "/api/test-failure");
        var response = new MockHttpServletResponse();
        var failure = new ServletException("test failure");

        assertThatThrownBy(() -> requestLoggingFilter.doFilter(request, response, (req, res) -> {
            throw failure;
        })).isSameAs(failure);
        assertThat(output.getOut())
                .containsPattern("Request: GET /api/test-failure \\| Status: 500 \\| Duration: \\d+ms");
    }
}
