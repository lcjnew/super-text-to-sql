package com.example.text2sql.guard;

/** SQL 未通过安全校验。message 会作为报错回喂给模型用于自修复。 */
public class SqlGuardException extends RuntimeException {

    public SqlGuardException(String message) {
        super(message);
    }

    public SqlGuardException(String message, Throwable cause) {
        super(message, cause);
    }
}
