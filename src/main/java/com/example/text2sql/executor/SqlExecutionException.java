package com.example.text2sql.executor;

/** SQL 执行失败（语法、字段不存在、超时等）。message 会作为报错回喂给模型。 */
public class SqlExecutionException extends RuntimeException {

    public SqlExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
