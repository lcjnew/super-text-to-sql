package com.example.text2sql.api;

import java.util.List;

/**
 * 评测请求：ids / tags 均可选，为空表示不过滤。
 */
public record EvaluationRequest(List<String> ids, List<String> tags) {
}
