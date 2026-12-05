package com.example.text2sql.api;

import java.util.LinkedHashMap;
import java.util.Map;

import com.example.text2sql.correction.PipelineResult;
import com.example.text2sql.correction.Text2SqlException;
import com.example.text2sql.correction.Text2SqlPipeline;
import com.example.text2sql.generator.SqlGenerationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 对外问答接口。 */
@RestController
@RequestMapping("/api")
public class AskController {

    private final Text2SqlPipeline pipeline;

    public AskController(Text2SqlPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @PostMapping("/ask")
    public AskResponse ask(@RequestBody AskRequest request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new IllegalArgumentException("question 不能为空");
        }
        PipelineResult result = pipeline.ask(request.question().trim());
        return new AskResponse(result.sql(), result.result().columns(),
                result.result().rows(), result.repaired());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage(), null);
    }

    @ExceptionHandler(SqlGenerationException.class)
    public ResponseEntity<Map<String, Object>> handleGeneration(SqlGenerationException e) {
        return error(HttpStatus.BAD_GATEWAY, e.getMessage(), null);
    }

    @ExceptionHandler(Text2SqlException.class)
    public ResponseEntity<Map<String, Object>> handlePipeline(Text2SqlException e) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage(), e.sql());
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String message, String sql) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message);
        body.put("sql", sql);
        return ResponseEntity.status(status).body(body);
    }
}
