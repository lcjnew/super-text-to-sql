package com.example.text2sql.correction;

/** 主链路在最大重试轮数内仍未得到可执行 SQL。 */
public class Text2SqlException extends RuntimeException {

    private final String sql;
    private final PipelineTrace trace;

    public Text2SqlException(String message, String sql) {
        this(message, sql, null);
    }

    public Text2SqlException(String message, String sql, PipelineTrace trace) {
        super(message);
        this.sql = sql;
        this.trace = trace;
    }

    /** 最后一次尝试的 SQL，便于排查。 */
    public String sql() {
        return sql;
    }

    /** 失败前的执行轨迹，便于评测器提取语法通过率与修复轮数。 */
    public PipelineTrace trace() {
        return trace;
    }
}
