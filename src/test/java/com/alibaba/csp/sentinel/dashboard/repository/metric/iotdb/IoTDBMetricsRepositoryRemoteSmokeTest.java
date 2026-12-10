package com.alibaba.csp.sentinel.dashboard.repository.metric.iotdb;

import com.alibaba.csp.sentinel.dashboard.datasource.entity.MetricEntity;
import org.junit.After;
import org.junit.Assume;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class IoTDBMetricsRepositoryRemoteSmokeTest {

    private JdbcTemplate jdbcTemplate;
    private String database;
    private boolean treeModel;

    @Test
    public void createsSchemaWritesReadsAndListsResource() {
        String url = System.getenv("IOTDB_TEST_JDBC_URL");
        Assume.assumeTrue("Set IOTDB_TEST_JDBC_URL to run the IoTDB remote smoke test", url != null && !url.trim().isEmpty());

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.apache.iotdb.jdbc.IoTDBDriver");
        dataSource.setUrl(url);
        dataSource.setUsername(System.getenv().getOrDefault("IOTDB_TEST_USERNAME", "root"));
        dataSource.setPassword(System.getenv().getOrDefault("IOTDB_TEST_PASSWORD", "root"));
        jdbcTemplate = new JdbcTemplate(dataSource);

        database = "iotdb_smoke_" + UUID.randomUUID().toString().replace("-", "");
        IoTDBMetricsRepository repository = new IoTDBMetricsRepository(jdbcTemplate, database, "sentinel_metric");
        repository.initializeSchema();

        long now = System.currentTimeMillis();
        MetricEntity metric = new MetricEntity();
        metric.setApp("iotdb-smoke");
        metric.setResource("repository-round-trip");
        metric.setTimestamp(new Date(now));
        metric.setGmtCreate(new Date(now - 10L));
        metric.setGmtModified(new Date(now));
        metric.setPassQps(7L);
        metric.setSuccessQps(6L);
        metric.setBlockQps(1L);
        metric.setExceptionQps(0L);
        metric.setRt(2.5D);
        metric.setCount(1);

        repository.save(metric);

        List<MetricEntity> results = repository.queryByAppAndResourceBetween(
                metric.getApp(), metric.getResource(), now - 5_000L, now + 5_000L);
        assertEquals(1, results.size());
        MetricEntity result = results.get(0);
        assertEquals(metric.getApp(), result.getApp());
        assertEquals(metric.getResource(), result.getResource());
        assertEquals(now, result.getTimestamp().getTime());
        assertEquals(Long.valueOf(7L), result.getPassQps());
        assertEquals(Long.valueOf(6L), result.getSuccessQps());
        assertEquals(Long.valueOf(1L), result.getBlockQps());
        assertEquals(2.5D, result.getRt(), 0.0001D);
        assertTrue(repository.listResourcesOfApp(metric.getApp()).contains(metric.getResource()));
    }

    @Test
    public void createsTreeDeviceWritesReadsAndListsResource() {
        String url = System.getenv("IOTDB_TEST_TREE_JDBC_URL");
        Assume.assumeTrue("Set IOTDB_TEST_TREE_JDBC_URL to run the tree-model smoke test",
                url != null && !url.trim().isEmpty());

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.apache.iotdb.jdbc.IoTDBDriver");
        dataSource.setUrl(url);
        dataSource.setUsername(System.getenv().getOrDefault("IOTDB_TEST_USERNAME", "root"));
        dataSource.setPassword(System.getenv().getOrDefault("IOTDB_TEST_PASSWORD", "root"));
        jdbcTemplate = new JdbcTemplate(dataSource);

        database = "tree_smoke_" + UUID.randomUUID().toString().replace("-", "");
        treeModel = true;
        IoTDBMetricsRepository repository = new IoTDBMetricsRepository(
                jdbcTemplate, database, "sentinel_metric", "tree");
        repository.initializeSchema();

        long now = System.currentTimeMillis();
        MetricEntity metric = new MetricEntity();
        metric.setApp("tree-smoke");
        metric.setResource("repository-round-trip");
        metric.setTimestamp(new Date(now));
        metric.setGmtCreate(new Date(now - 10L));
        metric.setGmtModified(new Date(now));
        metric.setPassQps(7L);
        metric.setSuccessQps(6L);
        metric.setBlockQps(1L);
        metric.setExceptionQps(0L);
        metric.setRt(2.5D);
        metric.setCount(1);

        repository.save(metric);

        List<MetricEntity> results = repository.queryByAppAndResourceBetween(
                metric.getApp(), metric.getResource(), now - 5_000L, now + 5_000L);
        assertEquals(1, results.size());
        MetricEntity result = results.get(0);
        assertEquals(metric.getApp(), result.getApp());
        assertEquals(metric.getResource(), result.getResource());
        assertEquals(now, result.getTimestamp().getTime());
        assertEquals(Long.valueOf(7L), result.getPassQps());
        assertEquals(Long.valueOf(6L), result.getSuccessQps());
        assertEquals(Long.valueOf(1L), result.getBlockQps());
        assertEquals(2.5D, result.getRt(), 0.0001D);
        assertTrue(repository.listResourcesOfApp(metric.getApp()).contains(metric.getResource()));
    }

    @After
    public void dropIsolatedDatabase() {
        if (jdbcTemplate != null && database != null) {
            jdbcTemplate.execute("DROP DATABASE IF EXISTS " + (treeModel ? "root." : "") + database);
        }
    }
}
