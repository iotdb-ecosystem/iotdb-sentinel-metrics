package com.alibaba.csp.sentinel.dashboard.repository.metric.iotdb;

import com.alibaba.csp.sentinel.dashboard.datasource.entity.MetricEntity;
import com.alibaba.csp.sentinel.dashboard.repository.metric.MetricsRepository;
import com.alibaba.csp.sentinel.util.StringUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Primary
@Repository
@ConditionalOnProperty(prefix = "sentinel.dashboard.metrics", name = "backend", havingValue = "iotdb")
public class IoTDBMetricsRepository implements MetricsRepository<MetricEntity> {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private static final String COLUMNS =
            "time, app, resource, gmt_create, gmt_modified, pass_qps, success_qps, block_qps, "
                    + "exception_qps, rt, statistics_count, resource_code";
    private static final String TREE_COLUMNS =
            "time, gmt_create, gmt_modified, pass_qps, success_qps, block_qps, exception_qps, rt, "
                    + "statistics_count, resource_code";
    private static final RowMapper<MetricEntity> METRIC_ROW_MAPPER = IoTDBMetricsRepository::mapMetric;

    private final JdbcTemplate jdbcTemplate;
    private final String database;
    private final String table;
    private final String model;
    private final String qualifiedTable;
    private final Set<String> initializedDevices = ConcurrentHashMap.newKeySet();

    @Autowired
    public IoTDBMetricsRepository(
            JdbcTemplate jdbcTemplate,
            @Value("${sentinel.dashboard.metrics.iotdb.database:sentinel_metric}") String database,
            @Value("${sentinel.dashboard.metrics.iotdb.table:sentinel_metric}") String table,
            @Value("${sentinel.dashboard.metrics.iotdb.model:table}") String model) {
        this.jdbcTemplate = jdbcTemplate;
        this.database = validateIdentifier(database, "database");
        this.table = validateIdentifier(table, "table");
        this.model = validateModel(model);
        this.qualifiedTable = this.database + "." + this.table;
    }

    public IoTDBMetricsRepository(JdbcTemplate jdbcTemplate, String database, String table) {
        this(jdbcTemplate, database, table, "table");
    }

    @PostConstruct
    public void initializeSchema() {
        if (isTreeModel()) {
            jdbcTemplate.execute("CREATE DATABASE IF NOT EXISTS " + rootPath());
            return;
        }
        jdbcTemplate.execute("CREATE DATABASE IF NOT EXISTS " + database);
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS " + qualifiedTable + " ("
                        + "app STRING TAG, "
                        + "resource STRING TAG, "
                        + "gmt_create TIMESTAMP FIELD, "
                        + "gmt_modified TIMESTAMP FIELD, "
                        + "pass_qps INT64 FIELD, "
                        + "success_qps INT64 FIELD, "
                        + "block_qps INT64 FIELD, "
                        + "exception_qps INT64 FIELD, "
                        + "rt DOUBLE FIELD, "
                        + "statistics_count INT32 FIELD, "
                        + "resource_code INT32 FIELD"
                        + ")");
    }

    @Override
    public void save(MetricEntity metric) {
        if (metric == null || StringUtil.isBlank(metric.getApp()) || StringUtil.isBlank(metric.getResource())
                || metric.getTimestamp() == null) {
            return;
        }
        if (isTreeModel()) {
            saveTreeMetric(metric);
            return;
        }
        jdbcTemplate.update(
                "INSERT INTO " + qualifiedTable + " (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                timestamp(metric.getTimestamp()),
                metric.getApp(),
                metric.getResource(),
                timestamp(metric.getGmtCreate()),
                timestamp(metric.getGmtModified()),
                valueOrZero(metric.getPassQps()),
                valueOrZero(metric.getSuccessQps()),
                valueOrZero(metric.getBlockQps()),
                valueOrZero(metric.getExceptionQps()),
                metric.getRt(),
                metric.getCount(),
                metric.getResourceCode());
    }

    @Override
    public void saveAll(Iterable<MetricEntity> metrics) {
        if (metrics == null) {
            return;
        }
        metrics.forEach(this::save);
    }

    @Override
    public List<MetricEntity> queryByAppAndResourceBetween(
            String app, String resource, long startTime, long endTime) {
        if (StringUtil.isBlank(app) || StringUtil.isBlank(resource) || startTime > endTime) {
            return new ArrayList<>();
        }
        if (isTreeModel()) {
            return queryTreeMetrics(app, resource, startTime, endTime);
        }
        return jdbcTemplate.query(
                selectSql() + " WHERE app = ? AND resource = ? AND time >= ? AND time <= ?",
                new Object[] {app, resource, new Timestamp(startTime), new Timestamp(endTime)},
                METRIC_ROW_MAPPER);
    }

    @Override
    public List<String> listResourcesOfApp(String app) {
        if (StringUtil.isBlank(app)) {
            return new ArrayList<>();
        }
        if (isTreeModel()) {
            return listTreeResources(app);
        }
        List<MetricEntity> recentMetrics = jdbcTemplate.query(
                selectSql() + " WHERE app = ? AND time >= ?",
                new Object[] {app, new Timestamp(System.currentTimeMillis() - 60_000L)},
                METRIC_ROW_MAPPER);
        Map<String, MetricEntity> resourceTotals = new HashMap<>(32);
        for (MetricEntity metric : recentMetrics) {
            MetricEntity total = resourceTotals.get(metric.getResource());
            if (total == null) {
                resourceTotals.put(metric.getResource(), MetricEntity.copyOf(metric));
            } else {
                total.addPassQps(metric.getPassQps());
                total.addRtAndSuccessQps(metric.getRt(), metric.getSuccessQps());
                total.addBlockQps(metric.getBlockQps());
                total.addExceptionQps(metric.getExceptionQps());
                total.addCount(1);
            }
        }
        return resourceTotals.entrySet().stream()
                .sorted((left, right) -> {
                    int blockOrder = Long.compare(
                            valueOrZero(right.getValue().getBlockQps()),
                            valueOrZero(left.getValue().getBlockQps()));
                    if (blockOrder != 0) {
                        return blockOrder;
                    }
                    return Long.compare(
                            valueOrZero(right.getValue().getPassQps()),
                            valueOrZero(left.getValue().getPassQps()));
                })
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }

    private String selectSql() {
        return "SELECT " + COLUMNS + " FROM " + qualifiedTable;
    }

    private void saveTreeMetric(MetricEntity metric) {
        String device = treeDevice(metric.getApp(), metric.getResource());
        ensureTreeDevice(device);
        jdbcTemplate.update(
                "INSERT INTO " + device + " (time, gmt_create, gmt_modified, pass_qps, success_qps, block_qps, "
                        + "exception_qps, rt, statistics_count, resource_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                timestamp(metric.getTimestamp()), timestamp(metric.getGmtCreate()), timestamp(metric.getGmtModified()),
                valueOrZero(metric.getPassQps()), valueOrZero(metric.getSuccessQps()), valueOrZero(metric.getBlockQps()),
                valueOrZero(metric.getExceptionQps()), metric.getRt(), metric.getCount(), metric.getResourceCode());
    }

    private void ensureTreeDevice(String device) {
        if (!initializedDevices.add(device)) {
            return;
        }
        try {
            jdbcTemplate.execute(
                    "CREATE ALIGNED TIMESERIES IF NOT EXISTS " + device + " ("
                            + "gmt_create TIMESTAMP, gmt_modified TIMESTAMP, pass_qps INT64, success_qps INT64, "
                            + "block_qps INT64, exception_qps INT64, rt DOUBLE, statistics_count INT32, "
                            + "resource_code INT32)");
        } catch (RuntimeException failure) {
            initializedDevices.remove(device);
            throw failure;
        }
    }

    private List<MetricEntity> queryTreeMetrics(String app, String resource, long startTime, long endTime) {
        return jdbcTemplate.query(
                treeSelectSql(treeDevice(app, resource)) + " WHERE time >= ? AND time <= ?",
                new Object[] {new Timestamp(startTime), new Timestamp(endTime)},
                (resultSet, rowNumber) -> mapTreeMetric(resultSet, rowNumber, app, resource));
    }

    private List<String> listTreeResources(String app) {
        String appPath = rootPath() + "." + table + "." + encodePathNode(app);
        List<String> childPaths = jdbcTemplate.query(
                "SHOW CHILD PATHS " + appPath,
                (resultSet, rowNumber) -> resultSet.getString(1));
        Map<String, MetricEntity> resourceTotals = new HashMap<>(32);
        long startTime = System.currentTimeMillis() - 60_000L;
        for (String childPath : childPaths) {
            String resource = decodePathNode(childPath.substring(childPath.lastIndexOf('.') + 1));
            List<MetricEntity> recentMetrics = jdbcTemplate.query(
                    treeSelectSql(childPath) + " WHERE time >= ?",
                    new Object[] {new Timestamp(startTime)},
                    (resultSet, rowNumber) -> mapTreeMetric(resultSet, rowNumber, app, resource));
            for (MetricEntity metric : recentMetrics) {
                MetricEntity total = resourceTotals.get(resource);
                if (total == null) {
                    resourceTotals.put(resource, MetricEntity.copyOf(metric));
                } else {
                    total.addPassQps(metric.getPassQps());
                    total.addRtAndSuccessQps(metric.getRt(), metric.getSuccessQps());
                    total.addBlockQps(metric.getBlockQps());
                    total.addExceptionQps(metric.getExceptionQps());
                    total.addCount(1);
                }
            }
        }
        return resourceTotals.entrySet().stream()
                .sorted((left, right) -> {
                    int blockOrder = Long.compare(
                            valueOrZero(right.getValue().getBlockQps()),
                            valueOrZero(left.getValue().getBlockQps()));
                    if (blockOrder != 0) {
                        return blockOrder;
                    }
                    return Long.compare(
                            valueOrZero(right.getValue().getPassQps()),
                            valueOrZero(left.getValue().getPassQps()));
                })
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }

    private String treeSelectSql(String device) {
        return "SELECT " + TREE_COLUMNS + " FROM " + device;
    }

    private String treeDevice(String app, String resource) {
        return rootPath() + "." + table + "." + encodePathNode(app) + "." + encodePathNode(resource);
    }

    private String rootPath() {
        return "root." + database;
    }

    private boolean isTreeModel() {
        return "tree".equals(model);
    }

    private static String encodePathNode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodePathNode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static MetricEntity mapMetric(ResultSet resultSet, int rowNumber) throws SQLException {
        MetricEntity metric = new MetricEntity();
        Timestamp timestamp = resultSet.getTimestamp("time");
        metric.setTimestamp(timestamp == null ? null : new Date(timestamp.getTime()));
        metric.setApp(resultSet.getString("app"));
        metric.setResource(resultSet.getString("resource"));
        Timestamp gmtCreate = resultSet.getTimestamp("gmt_create");
        metric.setGmtCreate(gmtCreate == null ? null : new Date(gmtCreate.getTime()));
        Timestamp gmtModified = resultSet.getTimestamp("gmt_modified");
        metric.setGmtModified(gmtModified == null ? null : new Date(gmtModified.getTime()));
        metric.setPassQps(resultSet.getLong("pass_qps"));
        metric.setSuccessQps(resultSet.getLong("success_qps"));
        metric.setBlockQps(resultSet.getLong("block_qps"));
        metric.setExceptionQps(resultSet.getLong("exception_qps"));
        metric.setRt(resultSet.getDouble("rt"));
        metric.setCount(resultSet.getInt("statistics_count"));
        return metric;
    }

    private static MetricEntity mapTreeMetric(ResultSet resultSet, int rowNumber) throws SQLException {
        return mapTreeMetric(resultSet, rowNumber, null, null);
    }

    private static MetricEntity mapTreeMetric(ResultSet resultSet, int rowNumber, String app, String resource)
            throws SQLException {
        MetricEntity metric = new MetricEntity();
        Timestamp timestamp = resultSet.getTimestamp("time");
        metric.setTimestamp(timestamp == null ? null : new Date(timestamp.getTime()));
        metric.setApp(app);
        metric.setResource(resource);
        Timestamp gmtCreate = resultSet.getTimestamp("gmt_create");
        metric.setGmtCreate(gmtCreate == null ? null : new Date(gmtCreate.getTime()));
        Timestamp gmtModified = resultSet.getTimestamp("gmt_modified");
        metric.setGmtModified(gmtModified == null ? null : new Date(gmtModified.getTime()));
        metric.setPassQps(resultSet.getLong("pass_qps"));
        metric.setSuccessQps(resultSet.getLong("success_qps"));
        metric.setBlockQps(resultSet.getLong("block_qps"));
        metric.setExceptionQps(resultSet.getLong("exception_qps"));
        metric.setRt(resultSet.getDouble("rt"));
        metric.setCount(resultSet.getInt("statistics_count"));
        return metric;
    }

    private static Timestamp timestamp(Date date) {
        return date == null ? null : new Timestamp(date.getTime());
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private static String validateIdentifier(String value, String description) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException("IoTDB " + description + " must be a simple SQL identifier");
        }
        return value;
    }

    private static String validateModel(String model) {
        if (!"table".equals(model) && !"tree".equals(model)) {
            throw new IllegalArgumentException("IoTDB model must be table or tree");
        }
        return model;
    }
}
