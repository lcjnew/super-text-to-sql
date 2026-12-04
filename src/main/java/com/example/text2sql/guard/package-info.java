/**
 * SQL 安全校验：在真正执行前拦截危险 SQL。
 * <p>只允许单条 SELECT（或 WITH...SELECT）、禁 DML/DDL、强制 LIMIT、语句超时、敏感表黑名单。
 * 基于字符串匹配的首版后续可升级为 JSqlParser AST 校验。</p>
 */
package com.example.text2sql.guard;
