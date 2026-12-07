package com.example.text2sql.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.text2sql.evaluator.EvaluationException;
import com.example.text2sql.evaluator.EvaluationReport;
import com.example.text2sql.evaluator.EvaluationRunner;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 评测入口：跑黄金集并返回 JSON / Markdown 报告。
 */
@RestController
@RequestMapping("/api")
public class EvaluationController {

    private final EvaluationRunner runner;

    public EvaluationController(EvaluationRunner runner) {
        this.runner = runner;
    }

    @PostMapping("/evaluate")
    public ResponseEntity<?> evaluate(@RequestBody(required = false) EvaluationRequest request,
                                      @RequestParam(defaultValue = "json") String format) {
        List<String> ids = request == null || request.ids() == null ? List.of() : request.ids();
        List<String> tags = request == null || request.tags() == null ? List.of() : request.tags();
        EvaluationReport report = runner.run(ids, tags);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("text/markdown;charset=UTF-8"))
                    .body(report.toMarkdown());
        }
        return ResponseEntity.ok(report);
    }

    @ExceptionHandler(EvaluationException.class)
    public ResponseEntity<Map<String, Object>> handleEvaluation(EvaluationException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
