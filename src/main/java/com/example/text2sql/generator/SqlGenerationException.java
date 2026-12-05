package com.example.text2sql.generator;

/** SQL 生成或模型输出解析失败。 */
public class SqlGenerationException extends RuntimeException {

    public SqlGenerationException(String message) {
        super(message);
    }

    public SqlGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
