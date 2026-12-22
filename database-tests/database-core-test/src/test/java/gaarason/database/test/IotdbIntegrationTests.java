package gaarason.database.test;

import com.alibaba.druid.pool.DruidDataSource;
import gaarason.database.annotation.Column;
import gaarason.database.annotation.Primary;
import gaarason.database.annotation.Table;
import gaarason.database.appointment.OrderBy;
import gaarason.database.connection.GaarasonDataSourceBuilder;
import gaarason.database.contract.connection.GaarasonDataSource;
import gaarason.database.contract.eloquent.Record;
import gaarason.database.contract.eloquent.RecordList;
import gaarason.database.eloquent.Model;
import gaarason.database.exception.TypeNotSupportedException;
import gaarason.database.query.QueryBuilder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Apache IoTDB 表模型集成测试(可选).
 * <p>
 * 默认跳过, 需要指定可访问的 IoTDB 表模型 JDBC 地址, 例如:
 * {@code -Diotdb.jdbc.url=jdbc:iotdb://127.0.0.1:6667/database_all_it?sql_dialect=table}
 * 测试会在 URL 指向的已有数据库中创建并删除一张临时表.
 */
@Slf4j
public class IotdbIntegrationTests {

    private static final String JDBC_URL = System.getProperty("iotdb.jdbc.url");

    private static final String JDBC_USERNAME = System.getProperty("iotdb.jdbc.username", "root");

    private static final String JDBC_PASSWORD = System.getProperty("iotdb.jdbc.password", "root");

    private static final String DRIVER_CLASS_NAME = "org.apache.iotdb.jdbc.IoTDBDriver";

    private static boolean enabled;

    private static String skipReason = "";

    private static String tableName;

    private static DruidDataSource druidDataSource;

    private static GaarasonDataSource gaarasonDataSource;

    @BeforeClass
    public static void beforeClass() throws Exception {
        if (JDBC_URL == null || JDBC_URL.trim().isEmpty()) {
            skipReason = "未配置 -Diotdb.jdbc.url, 跳过 IoTDB 集成测试";
            return;
        }
        if (!JDBC_URL.contains("sql_dialect=table")) {
            skipReason = "IoTDB 集成测试要求 JDBC URL 使用 sql_dialect=table";
            return;
        }

        System.setProperty("gaarason.database.scan.packages", "gaarason.database");
        Class.forName(DRIVER_CLASS_NAME);

        tableName = "database_all_iotdb_it_" + Long.toHexString(System.currentTimeMillis());
        try (Connection connection = DriverManager.getConnection(JDBC_URL, JDBC_USERNAME, JDBC_PASSWORD);
            Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE " + tableName
                + " (time TIMESTAMP TIME, device_id STRING TAG, temp DOUBLE FIELD, hum DOUBLE FIELD)");
        }
        enabled = true;

        druidDataSource = new DruidDataSource();
        druidDataSource.setUrl(JDBC_URL);
        druidDataSource.setUsername(JDBC_USERNAME);
        druidDataSource.setPassword(JDBC_PASSWORD);
        druidDataSource.setDriverClassName(DRIVER_CLASS_NAME);
        druidDataSource.setInitialSize(1);
        druidDataSource.setMaxActive(2);
        gaarasonDataSource = GaarasonDataSourceBuilder.build(druidDataSource);
    }

    @AfterClass
    public static void afterClass() {
        if (!enabled) {
            return;
        }
        try (Connection connection = DriverManager.getConnection(JDBC_URL, JDBC_USERNAME, JDBC_PASSWORD);
            Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE " + tableName);
        } catch (Exception e) {
            log.warn("清理 IoTDB 集成测试表失败: {}", e.getMessage());
        } finally {
            if (druidDataSource != null) {
                druidDataSource.close();
            }
            enabled = false;
        }
    }

    @Test
    public void 表模型查询构造器插入查询覆盖与删除() {
        Assume.assumeTrue(skipReason, enabled);

        Timestamp ts1 = new Timestamp(1704067200000L);
        Timestamp ts2 = new Timestamp(1704067201000L);
        MeterModel model = new MeterModel();

        // 多行插入
        model.newQuery()
            .column("time", "device_id", "temp", "hum")
            .value(Arrays.asList(ts1, "d1", 1.5, 10.0))
            .value(Arrays.asList(ts2, "d1", 2.5, 20.0))
            .insert();

        List<Map<String, Object>> rows = queryRows(model);
        Assert.assertEquals(2, rows.size());
        Assert.assertEquals(1.5, ((Number) rows.get(0).get("temp")).doubleValue(), 0.0001);
        Assert.assertEquals(10.0, ((Number) rows.get(0).get("hum")).doubleValue(), 0.0001);

        // 原生 SQL
        RecordList<Meter, Timestamp> rawRows = model.nativeQueryList(
            "select time, device_id, temp, hum from " + tableName + " where device_id = ? order by time",
            Collections.singletonList("d1"));
        Assert.assertEquals(2, rawRows.size());

        // 相同 time+TAG 再次写入部分字段, 未写入的字段保持原值
        model.newQuery()
            .column("time", "device_id", "temp")
            .value(Arrays.asList(ts1, "d1", 9.5))
            .insert();

        rows = queryRows(model);
        Assert.assertEquals(2, rows.size());
        Assert.assertEquals(9.5, ((Number) rows.get(0).get("temp")).doubleValue(), 0.0001);
        Assert.assertEquals(10.0, ((Number) rows.get(0).get("hum")).doubleValue(), 0.0001);

        // 按 time+TAG 条件删除
        model.newQuery()
            .where("device_id", "d1")
            .where("time", ts1)
            .delete();

        rows = queryRows(model);
        Assert.assertEquals(1, rows.size());
        Assert.assertEquals(2.5, ((Number) rows.get(0).get("temp")).doubleValue(), 0.0001);
    }

    @Test
    public void 实体保存时保留显式主键() {
        Assume.assumeTrue(skipReason, enabled);

        Timestamp ts = new Timestamp(1704153600000L);
        MeterModel model = new MeterModel();
        Record<Meter, Timestamp> record = model.newRecord();
        Meter entity = record.getEntity();
        entity.setTime(ts);
        entity.setDeviceId("d2");
        entity.setTemp(3.5);
        entity.setHum(30.0);

        Assert.assertTrue(record.save());
        List<Map<String, Object>> rows = model.newQuery()
            .select("device_id", "temp")
            .where("device_id", "d2")
            .get()
            .toMapList();
        Assert.assertEquals(1, rows.size());
        Assert.assertEquals(3.5, ((Number) rows.get(0).get("temp")).doubleValue(), 0.0001);
    }

    @Test
    public void 事务入口明确失败且不写入() {
        Assume.assumeTrue(skipReason, enabled);

        MeterModel model = new MeterModel();
        boolean[] executed = {false};
        try {
            model.newQuery().transaction(() -> {
                executed[0] = true;
                model.newQuery()
                    .column("time", "device_id", "temp")
                    .value(Arrays.asList(new Timestamp(1704240000000L), "d3", 4.5))
                    .insert();
            });
            Assert.fail("应抛出 TypeNotSupportedException");
        } catch (TypeNotSupportedException expected) {
            log.info("iotdb transaction rejected: {}", expected.getMessage());
        }
        Assert.assertFalse(executed[0]);
        List<Map<String, Object>> rows = model.newQuery()
            .select("device_id", "temp")
            .where("device_id", "d3")
            .get()
            .toMapList();
        Assert.assertTrue(rows.isEmpty());
    }

    private static List<Map<String, Object>> queryRows(MeterModel model) {
        return model.newQuery()
            .select("time", "device_id", "temp", "hum")
            .where("device_id", "d1")
            .orderBy("time", OrderBy.ASC)
            .limit(10)
            .get()
            .toMapList();
    }

    @Data
    @Table(name = "meters")
    public static class Meter implements Serializable {

        @Primary(increment = false)
        @Column(name = "time")
        private Timestamp time;

        @Column(name = "device_id")
        private String deviceId;

        private Double temp;

        private Double hum;
    }

    public static class MeterModel extends Model<QueryBuilder<Meter, Timestamp>, Meter, Timestamp> {

        @Override
        public GaarasonDataSource getGaarasonDataSource() {
            return gaarasonDataSource;
        }

        @Override
        public String getTableName() {
            return tableName;
        }
    }
}
