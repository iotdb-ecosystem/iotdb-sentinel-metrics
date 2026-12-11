# Metrics Storage Adapter

This extension adds a JDBC-backed metrics repository for a dashboard service.
It supports both the Tree and Table SQL dialects through a configurable model.

## Configure

Set the backend and JDBC connection with environment variables:

```sh
SENTINEL_METRICS_BACKEND=iotdb
SENTINEL_METRICS_DRIVER=org.apache.iotdb.jdbc.IoTDBDriver
SENTINEL_METRICS_JDBC_URL='jdbc:iotdb://127.0.0.1:6667/?sql_dialect=table'
SENTINEL_METRICS_USERNAME=root
SENTINEL_METRICS_PASSWORD=root
SENTINEL_METRICS_DATABASE=sentinel_metric
SENTINEL_METRICS_TABLE=sentinel_metric
SENTINEL_METRICS_VALIDATION_QUERY='SHOW DATABASES'
```

Use the `table` model for relational SQL or set
`sentinel.dashboard.metrics.iotdb.model=tree` for hierarchical paths. Table
mode creates the configured database and table on startup; the table maps
application and resource names to tags, values to fields, and timestamps to
the built-in time column. Tree mode accepts the configured database path and
issues path-oriented metric statements. Identifiers are restricted to simple
SQL names.

## Build and test

```sh
mvn -Dtest=IoTDBMetricsRepositoryTest test
mvn package
```

An optional remote round-trip test runs when `IOTDB_TEST_JDBC_URL` is set:

```sh
mvn -Dtest=IoTDBMetricsRepositoryRemoteSmokeTest test
```

## Provenance

This project is the Apache IoTDB counterpart of [`wenhao/sentinel-dashboard-tdengine`](https://github.com/wenhao/sentinel-dashboard-tdengine), a TDengine platform component integration. The upstream repository publishes no reusable license, so this is an independent implementation written for Apache IoTDB and referenced for scope and behaviour only; no upstream code is included.
