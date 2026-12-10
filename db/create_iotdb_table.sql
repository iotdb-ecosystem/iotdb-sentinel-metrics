CREATE DATABASE IF NOT EXISTS sentinel_metric;

CREATE TABLE IF NOT EXISTS sentinel_metric.sentinel_metric (
    app STRING TAG,
    resource STRING TAG,
    gmt_create TIMESTAMP FIELD,
    gmt_modified TIMESTAMP FIELD,
    pass_qps INT64 FIELD,
    success_qps INT64 FIELD,
    block_qps INT64 FIELD,
    exception_qps INT64 FIELD,
    rt DOUBLE FIELD,
    statistics_count INT32 FIELD,
    resource_code INT32 FIELD
);
