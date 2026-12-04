package com.example.text2sql.connector;

/**
 * SQL 方言。首版只实现 MySQL，其余为预留扩展。
 */
public enum Dialect {
    MYSQL,
    POSTGRESQL
}
