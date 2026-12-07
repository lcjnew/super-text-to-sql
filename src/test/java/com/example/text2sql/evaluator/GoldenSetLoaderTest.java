package com.example.text2sql.evaluator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.example.text2sql.config.Text2SqlEvaluationProperties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

class GoldenSetLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadClasspathGoldenSet() {
        List<GoldenCase> cases = loader(Text2SqlEvaluationProperties.DEFAULT_LOCATION).load();

        assertThat(cases).hasSize(20);
        assertThat(cases).extracting(GoldenCase::id).doesNotHaveDuplicates();
        GoldenCase first = cases.get(0);
        assertThat(first.id()).isEqualTo("q001");
        assertThat(first.question()).contains("上个月");
        assertThat(first.goldenSql()).contains("SUM(gmv)");
        assertThat(first.expectedResultRows()).isEqualTo(10);
        assertThat(first.tags()).contains("aggregation", "time_filter");
        assertThat(first.difficulty()).isEqualTo("hard");
    }

    @Test
    void shouldRejectDuplicateId() throws IOException {
        Path file = write("""
                - id: q1
                  question: "问题1"
                  golden_sql: "SELECT 1"
                - id: q1
                  question: "问题2"
                  golden_sql: "SELECT 2"
                """);

        assertThatThrownBy(() -> loader("file:" + file).load())
                .isInstanceOf(EvaluationException.class)
                .hasMessageContaining("重复 id");
    }

    @Test
    void shouldRejectMissingField() throws IOException {
        Path file = write("""
                - id: q1
                  question: "问题1"
                """);

        assertThatThrownBy(() -> loader("file:" + file).load())
                .isInstanceOf(EvaluationException.class)
                .hasMessageContaining("golden_sql");
    }

    @Test
    void shouldRejectNonListRoot() throws IOException {
        Path file = write("""
                id: q1
                question: "问题1"
                """);

        assertThatThrownBy(() -> loader("file:" + file).load())
                .isInstanceOf(EvaluationException.class)
                .hasMessageContaining("列表");
    }

    private Path write(String content) throws IOException {
        Path file = tempDir.resolve("golden.yml");
        Files.writeString(file, content);
        return file;
    }

    private GoldenSetLoader loader(String location) {
        return new GoldenSetLoader(new DefaultResourceLoader(),
                new Text2SqlEvaluationProperties(location));
    }
}
