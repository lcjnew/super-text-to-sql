package com.example.text2sql.api;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import com.example.text2sql.evaluator.EvaluationException;
import com.example.text2sql.evaluator.EvaluationReport;
import com.example.text2sql.evaluator.EvaluationRunner;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EvaluationController.class)
class EvaluationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EvaluationRunner runner;

    @Test
    void shouldReturnJsonReport() throws Exception {
        when(runner.run(anyList(), anyList())).thenReturn(report());

        mockMvc.perform(post("/api/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"q001\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.passed").value(1))
                .andExpect(jsonPath("$.executionAccuracy").value(1.0));
    }

    @Test
    void shouldReturnMarkdownReport() throws Exception {
        when(runner.run(anyList(), anyList())).thenReturn(report());

        mockMvc.perform(post("/api/evaluate").param("format", "markdown"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType("text/markdown")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("# Text-to-SQL 评测报告")));
    }

    @Test
    void shouldReturnErrorWhenGoldenSetFails() throws Exception {
        when(runner.run(anyList(), anyList()))
                .thenThrow(new EvaluationException("黄金集文件不存在: x"));

        mockMvc.perform(post("/api/evaluate"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("黄金集文件不存在: x"));
    }

    private static EvaluationReport report() {
        return new EvaluationReport(
                Instant.parse("2026-12-06T14:00:00Z"),
                100, 1, 1, 1.0, 1, 1.0, 1, 1.0, 0, 0, 0.0,
                List.of(new EvaluationReport.TagStat("easy", 1, 1, 1.0)),
                List.of());
    }
}
