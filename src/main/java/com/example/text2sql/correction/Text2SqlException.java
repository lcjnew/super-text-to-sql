package com.example.text2sql.correction;

/** 主链路在最大重试轮数内仍未得到可执行 SQL。 */
public class Text2SqlException extends RuntimeException {

    private final String sql;

    public Text2SqlException(String message, String sql) {
        super(message);
        this.sql = sql;
    }

    /** 最后一次尝试的 SQL，便于排查。 */
    public String sql() {
        return sql;
    }
}
