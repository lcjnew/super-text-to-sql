package com.example.text2sql.evaluator;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.text2sql.config.Text2SqlEvaluationProperties;

import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * 从 YAML 加载黄金集。
 *
 * <p>加载时做最小校验：根节点必须是列表；每条用例必须有 id / question / golden_sql；
 * id 不允许重复。校验失败直接抛 {@link EvaluationException}，避免静默少跑用例。</p>
 */
@Component
public class GoldenSetLoader {

    private final ResourceLoader resourceLoader;
    private final Text2SqlEvaluationProperties properties;

    public GoldenSetLoader(ResourceLoader resourceLoader, Text2SqlEvaluationProperties properties) {
        this.resourceLoader = resourceLoader;
        this.properties = properties;
    }

    /** 从配置位置加载全量黄金集。 */
    public List<GoldenCase> load() {
        return load(properties.goldenSetLocation());
    }

    /** 从指定位置加载黄金集，支持 classpath: / file: 前缀。 */
    public List<GoldenCase> load(String location) {
        Resource resource = resourceLoader.getResource(location);
        if (!resource.exists()) {
            throw new EvaluationException("黄金集文件不存在: " + location);
        }
        try (InputStream input = resource.getInputStream()) {
            Object root = yaml().load(input);
            return parse(root, location);
        } catch (IOException e) {
            throw new EvaluationException("读取黄金集失败: " + location, e);
        }
    }

    private List<GoldenCase> parse(Object root, String location) {
        if (root == null) {
            throw new EvaluationException("黄金集为空: " + location);
        }
        if (!(root instanceof List<?> items)) {
            throw new EvaluationException("黄金集根节点必须是列表: " + location);
        }

        List<GoldenCase> cases = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            if (!(items.get(i) instanceof Map<?, ?> item)) {
                throw new EvaluationException("黄金集第 " + (i + 1) + " 条不是对象: " + location);
            }
            String id = requiredString(item, "id", i);
            if (!ids.add(id)) {
                throw new EvaluationException("黄金集存在重复 id: " + id);
            }
            cases.add(new GoldenCase(
                    id,
                    requiredString(item, "question", i),
                    requiredString(item, "golden_sql", i),
                    optionalInt(item, "expected_result_rows"),
                    optionalStringList(item, "tags"),
                    optionalString(item, "difficulty", "unknown")));
        }
        return List.copyOf(cases);
    }

    private String requiredString(Map<?, ?> item, String key, int index) {
        Object value = item.get(key);
        if (value == null || value.toString().isBlank()) {
            throw new EvaluationException("黄金集第 " + (index + 1) + " 条缺少字段: " + key);
        }
        return value.toString().strip();
    }

    private String optionalString(Map<?, ?> item, String key, String defaultValue) {
        Object value = item.get(key);
        return value == null || value.toString().isBlank() ? defaultValue : value.toString().strip();
    }

    private Integer optionalInt(Map<?, ?> item, String key) {
        Object value = item.get(key);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.toString().strip());
        } catch (NumberFormatException e) {
            throw new EvaluationException("字段 " + key + " 必须是整数: " + value);
        }
    }

    private List<String> optionalStringList(Map<?, ?> item, String key) {
        Object value = item.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new EvaluationException("字段 " + key + " 必须是列表");
        }
        List<String> values = new ArrayList<>();
        for (Object element : list) {
            if (element != null && !element.toString().isBlank()) {
                values.add(element.toString().strip());
            }
        }
        return values;
    }

    private static Yaml yaml() {
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }
}
