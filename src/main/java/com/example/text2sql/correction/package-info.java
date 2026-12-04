/**
 * 执行反馈自修复：执行失败/结果异常时，把"原问题 + 原 SQL + 报错"回喂模型重写，再执行，最多 N 轮（默认 2）。
 */
package com.example.text2sql.correction;
