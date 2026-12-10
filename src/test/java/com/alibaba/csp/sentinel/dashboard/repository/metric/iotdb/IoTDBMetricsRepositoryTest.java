package com.alibaba.csp.sentinel.dashboard.repository.metric.iotdb;

import com.alibaba.csp.sentinel.dashboard.datasource.entity.MetricEntity;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class IoTDBMetricsRepositoryTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private IoTDBMetricsRepository repository;

    @Before
    public void setUp() {
        repository = new IoTDBMetricsRepository(jdbcTemplate, "sentinel_metric", "sentinel_metric");
    }

    @Test
    public void createsTableModelSchema() {
        repository.initializeSchema();

        verify(jdbcTemplate).execute("CREATE DATABASE IF NOT EXISTS sentinel_metric");
        verify(jdbcTemplate).execute(
                "CREATE TABLE IF NOT EXISTS sentinel_metric.sentinel_metric ("
                        + "app STRING TAG, resource STRING TAG, gmt_create TIMESTAMP FIELD, "
                        + "gmt_modified TIMESTAMP FIELD, pass_qps INT64 FIELD, success_qps INT64 FIELD, "
                        + "block_qps INT64 FIELD, exception_qps INT64 FIELD, rt DOUBLE FIELD, "
                        + "statistics_count INT32 FIELD, resource_code INT32 FIELD)");
    }

    @Test
    public void createsTreeDatabaseAndAlignedDeviceOnFirstWrite() {
        repository = new IoTDBMetricsRepository(jdbcTemplate, "sentinel_metric", "sentinel_metric", "tree");
        repository.initializeSchema();
        MetricEntity metric = metric("orders", 1000L, 4L, 2L, 1L, 0L, 5.5D);
        metric.setGmtCreate(new Date(900L));
        metric.setGmtModified(new Date(950L));

        repository.save(metric);

        String device = "root.sentinel_metric.sentinel_metric.c2VudGluZWwtYXBw.b3JkZXJz";
        verify(jdbcTemplate).execute("CREATE DATABASE IF NOT EXISTS root.sentinel_metric");
        verify(jdbcTemplate).execute(
                "CREATE ALIGNED TIMESERIES IF NOT EXISTS " + device + " ("
                        + "gmt_create TIMESTAMP, gmt_modified TIMESTAMP, pass_qps INT64, success_qps INT64, "
                        + "block_qps INT64, exception_qps INT64, rt DOUBLE, statistics_count INT32, resource_code INT32)");
        verify(jdbcTemplate).update(
                eq("INSERT INTO " + device + " (time, gmt_create, gmt_modified, pass_qps, success_qps, block_qps, "
                        + "exception_qps, rt, statistics_count, resource_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"),
                eq(new Timestamp(1000L)), eq(new Timestamp(900L)), eq(new Timestamp(950L)), eq(4L), eq(2L),
                eq(1L), eq(0L), eq(5.5D), eq(1), eq(metric.getResourceCode()));
    }

    @Test
    public void rejectsUnsafeIdentifiers() {
        try {
            new IoTDBMetricsRepository(jdbcTemplate, "sentinel_metric; DROP DATABASE root", "sentinel_metric");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("database"));
            return;
        }
        throw new AssertionError("unsafe database identifier was accepted");
    }

    @Test
    public void savesUsingIoTDBTimeColumnAndQualifiedTable() {
        MetricEntity metric = metric("orders", 1000L, 4L, 2L, 1L, 0L, 5.5D);
        metric.setGmtCreate(new Date(900L));
        metric.setGmtModified(new Date(950L));

        repository.save(metric);

        verify(jdbcTemplate).update(
                eq("INSERT INTO sentinel_metric.sentinel_metric "
                        + "(time, app, resource, gmt_create, gmt_modified, pass_qps, success_qps, block_qps, "
                        + "exception_qps, rt, statistics_count, resource_code) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"),
                eq(new Timestamp(1000L)), eq("sentinel-app"), eq("orders"),
                eq(new Timestamp(900L)), eq(new Timestamp(950L)), eq(4L), eq(2L), eq(1L),
                eq(0L), eq(5.5D), eq(1), eq(metric.getResourceCode()));
    }

    @Test
    public void returnsMetricsForAppAndResourceTimeRange() {
        List<MetricEntity> expected = Arrays.asList(metric("orders", 1000L, 4L, 2L, 1L, 0L, 5.5D));
        when(jdbcTemplate.query(anyString(), any(Object[].class), any(RowMapper.class))).thenReturn(expected);

        List<MetricEntity> result = repository.queryByAppAndResourceBetween("sentinel-app", "resource", 500L, 1500L);

        assertEquals(expected, result);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).query(sql.capture(), args.capture(), any(RowMapper.class));
        assertTrue(sql.getValue().contains("FROM sentinel_metric.sentinel_metric"));
        assertTrue(sql.getValue().contains("time >= ? AND time <= ?"));
        assertEquals("sentinel-app", args.getValue()[0]);
        assertEquals("resource", args.getValue()[1]);
        assertEquals(new Timestamp(500L), args.getValue()[2]);
        assertEquals(new Timestamp(1500L), args.getValue()[3]);
    }

    @Test
    public void queriesTreeDeviceAndFiltersTimeRange() {
        repository = new IoTDBMetricsRepository(jdbcTemplate, "sentinel_metric", "sentinel_metric", "tree");
        List<MetricEntity> expected = Arrays.asList(metric("orders", 1000L, 4L, 2L, 1L, 0L, 5.5D));
        when(jdbcTemplate.query(anyString(), any(Object[].class), any(RowMapper.class))).thenReturn(expected);

        List<MetricEntity> result = repository.queryByAppAndResourceBetween("sentinel-app", "orders", 500L, 1500L);

        assertEquals(expected, result);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).query(sql.capture(), args.capture(), any(RowMapper.class));
        assertTrue(sql.getValue().contains(
                "FROM root.sentinel_metric.sentinel_metric.c2VudGluZWwtYXBw.b3JkZXJz WHERE time >= ? AND time <= ?"));
        assertEquals(new Timestamp(500L), args.getValue()[0]);
        assertEquals(new Timestamp(1500L), args.getValue()[1]);
    }

    @Test
    public void listsResourcesByLastMinuteBlockThenPassQps() {
        List<MetricEntity> rows = Arrays.asList(
                metric("alpha", 1000L, 5L, 2L, 3L, 0L, 10D),
                metric("alpha", 2000L, 4L, 3L, 1L, 0L, 10D),
                metric("beta", 1500L, 2L, 1L, 3L, 0L, 2D));
        when(jdbcTemplate.query(anyString(), any(Object[].class), any(RowMapper.class))).thenReturn(rows);

        List<String> result = repository.listResourcesOfApp("sentinel-app");

        assertEquals(Arrays.asList("alpha", "beta"), result);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sql.capture(), any(Object[].class), any(RowMapper.class));
        assertTrue(sql.getValue().contains("WHERE app = ? AND time >= ?"));
    }

    private MetricEntity metric(String resource, long timestamp, long pass, long success,
                                long block, long exception, double rt) {
        MetricEntity metric = new MetricEntity();
        metric.setApp("sentinel-app");
        metric.setResource(resource);
        metric.setTimestamp(new Date(timestamp));
        metric.setPassQps(pass);
        metric.setSuccessQps(success);
        metric.setBlockQps(block);
        metric.setExceptionQps(exception);
        metric.setRt(rt);
        metric.setCount(1);
        return metric;
    }
}
