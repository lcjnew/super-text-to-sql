-- 示例库 DDL：直播电商场景（与 eval/golden-set.yml 配套）
-- 用于独立测试库，5 分钟可跑通全链路，避免污染生产数据

CREATE DATABASE IF NOT EXISTS text2sql_sample DEFAULT CHARACTER SET utf8mb4;
USE text2sql_sample;

CREATE TABLE anchor (
    id         BIGINT PRIMARY KEY COMMENT '主播ID',
    nickname   VARCHAR(64) NOT NULL COMMENT '主播昵称',
    signed_date DATE COMMENT '签约日期'
) COMMENT '主播表';

CREATE TABLE live_sales (
    id        BIGINT PRIMARY KEY COMMENT '流水ID',
    anchor_id BIGINT       NOT NULL COMMENT '主播ID，关联 anchor.id',
    gmv       DECIMAL(12,2) NOT NULL COMMENT '成交金额（元）',
    pay_date  DATE         NOT NULL COMMENT '支付日期'
) COMMENT '直播成交流水';
