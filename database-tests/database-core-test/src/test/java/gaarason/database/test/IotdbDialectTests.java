package gaarason.database.test;

import com.alibaba.druid.pool.DruidDataSource;
import gaarason.database.annotation.Column;
import gaarason.database.annotation.Primary;
import gaarason.database.annotation.Table;
import gaarason.database.appointment.DbType;
import gaarason.database.appointment.FinalVariable;
import gaarason.database.appointment.SqlType;
import gaarason.database.config.DefaultQueryBuilderConfig;
import gaarason.database.config.QueryBuilderConfig;
import gaarason.database.connection.GaarasonDataSourceBuilder;
import gaarason.database.connection.GaarasonDataSourceWrapper;
import gaarason.database.contract.connection.GaarasonDataSource;
import gaarason.database.contract.eloquent.Builder;
import gaarason.database.contract.eloquent.Record;
import gaarason.database.contract.query.Grammar;
import gaarason.database.eloquent.Model;
import gaarason.database.exception.TypeNotSupportedException;
import gaarason.database.query.QueryBuilder;
import gaarason.database.query.grammars.IotdbGrammar;
import gaarason.database.test.stub.JdbcStub;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import javax.sql.DataSource;
import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Apache IoTDB 表模型方言与 JDBC 预执行语句行为测试(纯单测, 不依赖数据库).
 */
@Slf4j
public class IotdbDialectTests {

    private static final JdbcStub IOTDB_STUB;

    private static final JdbcStub POSTGRESQL_STUB;

    private static final GaarasonDataSource IOTDB_DATA_SOURCE;

    private static final GaarasonDataSource POSTGRESQL_DATA_SOURCE;

    static {
        System.setProperty("gaarason.database.scan.packages", "gaarason.database");

        IOTDB_STUB = new JdbcStub();
        IOTDB_STUB.databaseProductName = "IoTDB";
        IOTDB_STUB.rejectGeneratedKeyPrepare = true;
        IOTDB_DATA_SOURCE = GaarasonDataSourceBuilder.build(IOTDB_STUB);

        POSTGRESQL_STUB = new JdbcStub();
        POSTGRESQL_STUB.databaseProductName = "PostgreSQL";
        POSTGRESQL_DATA_SOURCE = GaarasonDataSourceBuilder.build(POSTGRESQL_STUB);
    }

    @Before
    public void resetStub() {
        IOTDB_STUB.reset();
        POSTGRESQL_STUB.reset();
        IOTDB_STUB.rejectGeneratedKeyPrepare = true;
    }

    // ----------------------------- 方言与语法 ----------------------------- //

    /**
     * 通过 JDBC 产品名识别 IoTDB, 并选择表模型分页语法
     */
    @Test
    public void iotdb方言识别与分页语法() {
        Assert.assertEquals(DbType.IOTDB, DbType.fromProductName("IoTDB"));
        Assert.assertEquals("\"", DbType.IOTDB.getIdentifierQuote());

        QueryBuilderConfig config = new DefaultQueryBuilderConfig().forProductName("IoTDB");
        Assert.assertFalse(config.supportGeneratedKeys());
        Assert.assertFalse(config.supportTransaction());
        Assert.assertTrue(config.newGrammar("meters") instanceof IotdbGrammar);

        ArrayList<Object> parameters = new ArrayList<>();
        IotdbGrammar grammar = new IotdbGrammar("meters");
        grammar.set(Grammar.SQLPartType.SELECT, "\"time\"", null);
        grammar.set(Grammar.SQLPartType.FROM, "\"meters\"", null);
        grammar.formatLimit(2, 5, parameters);

        Grammar.SQLPartInfo sqlPartInfo = grammar.generateSql(SqlType.SELECT);
        String sql = sqlPartInfo.getSqlString().replaceAll("\\s+", " ").trim();
        Assert.assertEquals("select \"time\" from \"meters\" limit ? offset ?", sql);
        Assert.assertNotNull(sqlPartInfo.getParameters());
        Assert.assertEquals(2, sqlPartInfo.getParameters().size());
    }

    /**
     * IoTDB URL 中的数据库在建立连接时已生效, 不应再次触发 setCatalog
     */
    @Test
    public void iotdb的druid地址不触发默认catalog切换() throws Exception {
        Method extractDefaultCatalog = GaarasonDataSourceWrapper.class.getDeclaredMethod("extractDefaultCatalog",
            DataSource.class);
        extractDefaultCatalog.setAccessible(true);

        DruidDataSource druidDataSource = new DruidDataSource();
        druidDataSource.setUrl("jdbc:iotdb://127.0.0.1:6667/database_all_it?sql_dialect=table");
        Assert.assertNull(extractDefaultCatalog.invoke(IOTDB_DATA_SOURCE, druidDataSource));

        druidDataSource.setUrl("jdbc:mysql://127.0.0.1:3306/test");
        Assert.assertEquals("test", extractDefaultCatalog.invoke(IOTDB_DATA_SOURCE, druidDataSource));
    }

    /**
     * java.sql.Timestamp 作为实体字段时应使用简单值转换, 而不是 JSON 转换
     */
    @Test
    public void Timestamp字段使用简单值转换() {
        Assert.assertTrue(FinalVariable.ALLOW_FIELD_TYPES.contains(java.sql.Timestamp.class));
    }

    @Test(expected = TypeNotSupportedException.class)
    public void iotdb不支持字段更新语句() {
        new IotdbGrammar("meters").generateSql(SqlType.UPDATE);
    }

    @Test(expected = TypeNotSupportedException.class)
    public void iotdb不支持replace语句() {
        new IotdbGrammar("meters").generateSql(SqlType.REPLACE);
    }

    @Test(expected = TypeNotSupportedException.class)
    public void iotdb不支持upsert语句() {
        new IotdbGrammar("meters").formatUpsertSuffix(Collections.singletonList("\"time\""),
            column -> "(" + column + ")");
    }

    // ----------------------------- JDBC 预执行语句 ----------------------------- //

    /**
     * IoTDB 只支持单参数 prepareStatement, 普通查询不能请求生成主键
     */
    @Test
    public void iotdb普通查询不请求生成主键() {
        MeterIotdbModel model = new MeterIotdbModel();
        model.newQuery()
            .select("time", "device_id", "temp")
            .where("device_id", "d1")
            .get();

        Assert.assertEquals(1, IOTDB_STUB.statements.size());
        JdbcStub.StubStatement statement = IOTDB_STUB.statements.get(0);
        Assert.assertTrue(statement.executed);
        Assert.assertFalse("普通查询不应请求数据库返回生成主键", statement.returnGeneratedKeys);
        Assert.assertTrue(statement.sql.contains("\"meters\""));
        Assert.assertFalse("IoTDB 标识符应使用双引号", statement.sql.contains("`"));
    }

    /**
     * IoTDB 普通插入同样不请求生成主键
     */
    @Test
    public void iotdb普通插入不请求生成主键() {
        MeterIotdbModel model = new MeterIotdbModel();
        model.newQuery()
            .column("time", "device_id", "temp")
            .value(Arrays.asList(1000L, "d1", 1.5))
            .insert();

        Assert.assertEquals(1, IOTDB_STUB.statements.size());
        JdbcStub.StubStatement statement = IOTDB_STUB.statements.get(0);
        Assert.assertTrue(statement.sql.startsWith("insert into "));
        Assert.assertFalse(statement.returnGeneratedKeys);
    }

    /**
     * IoTDB 不支持数据库生成主键, insertGetId 应在调用驱动前明确失败
     */
    @Test
    public void iotdb插入主键接口明确失败() {
        MeterIotdbModel model = new MeterIotdbModel();
        try {
            model.newQuery()
                .column("time", "device_id", "temp")
                .value(Arrays.asList(1000L, "d1", 1.5))
                .insertGetId();
            Assert.fail("应抛出 TypeNotSupportedException");
        } catch (TypeNotSupportedException expected) {
            log.info("iotdb insertGetId rejected: {}", expected.getMessage());
        }
        Assert.assertTrue("应在创建预执行语句前失败", IOTDB_STUB.statements.isEmpty());
    }

    /**
     * IoTDB 不支持事务, 事务入口应明确失败, 事务回调不应执行
     */
    @Test
    public void iotdb事务入口明确失败() {
        MeterIotdbModel model = new MeterIotdbModel();
        boolean[] executed = {false};
        try {
            model.newQuery().transaction(() -> {
                executed[0] = true;
                model.newQuery()
                    .column("time", "device_id", "temp")
                    .value(Arrays.asList(1000L, "d1", 1.5))
                    .insert();
            });
            Assert.fail("应抛出 TypeNotSupportedException");
        } catch (TypeNotSupportedException expected) {
            log.info("iotdb transaction rejected: {}", expected.getMessage());
        }
        Assert.assertFalse("事务回调不应执行", executed[0]);
        Assert.assertTrue("事务入口应在执行 SQL 前失败", IOTDB_STUB.statements.isEmpty());
        Assert.assertFalse(IOTDB_DATA_SOURCE.isLocalThreadInTransaction());
    }

    /**
     * 实体已有主键时, save() 使用普通 insert() 并保留该主键
     */
    @Test
    public void iotdb实体保存支持已有主键() {
        MeterIotdbModel model = new MeterIotdbModel();
        Record<MeterEntity, Long> record = model.newRecord();
        MeterEntity entity = record.getEntity();
        entity.setTime(1000L);
        entity.setDeviceId("d1");
        entity.setTemp(1.5);

        Assert.assertTrue(record.save());
        Assert.assertEquals(1, IOTDB_STUB.statements.size());
        JdbcStub.StubStatement statement = IOTDB_STUB.statements.get(0);
        Assert.assertTrue(statement.sql.startsWith("insert into "));
        Assert.assertFalse(statement.returnGeneratedKeys);
    }

    /**
     * 显式主键保存应继续触发 eventQueryCreated(builder, primaryKeyValue), 而不是行数重载
     */
    @Test
    public void 显式主键保存保持主键回调事件() {
        MeterEventIotdbModel.reset();
        MeterEventIotdbModel model = new MeterEventIotdbModel();
        Record<MeterEntity, Long> record = model.newRecord();
        MeterEntity entity = record.getEntity();
        entity.setTime(1234L);
        entity.setDeviceId("d1");
        entity.setTemp(2.5);

        Assert.assertTrue(record.save());
        Assert.assertTrue("应触发主键值重载", MeterEventIotdbModel.keyEvent);
        Assert.assertFalse("不应触发行数重载", MeterEventIotdbModel.rowsEvent);
        Assert.assertEquals(Long.valueOf(1234L), MeterEventIotdbModel.keyValue);
        Assert.assertEquals(1, MeterEventIotdbModel.creatingCount);
    }

    /**
     * 其他数据库的生成主键路径保持原有行为
     */
    @Test
    public void 其他数据库插入主键仍请求生成主键() {
        POSTGRESQL_STUB.enqueueRows(JdbcStub.row("time", 42L));

        MeterPostgresModel model = new MeterPostgresModel();
        Long id = model.newQuery()
            .column("time", "device_id", "temp")
            .value(Arrays.asList(1000L, "d1", 1.5))
            .insertGetId();

        Assert.assertEquals(Long.valueOf(42L), id);
        Assert.assertEquals(1, POSTGRESQL_STUB.statements.size());
        List<JdbcStub.StubStatement> statements = POSTGRESQL_STUB.statements;
        Assert.assertTrue("生成主键接口应使用带 RETURN_GENERATED_KEYS 的预执行语句",
            statements.get(0).returnGeneratedKeys);
    }

    // ----------------------------- 实体与模型 ----------------------------- //

    @Data
    @Table(name = "meters")
    public static class MeterEntity implements Serializable {

        @Primary(increment = false)
        @Column(name = "time")
        private Long time;

        @Column(name = "device_id")
        private String deviceId;

        private Double temp;
    }

    public static class MeterIotdbModel extends Model<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> {

        @Override
        public GaarasonDataSource getGaarasonDataSource() {
            return IOTDB_DATA_SOURCE;
        }
    }

    public static class MeterPostgresModel extends Model<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> {

        @Override
        public GaarasonDataSource getGaarasonDataSource() {
            return POSTGRESQL_DATA_SOURCE;
        }
    }

    public static class MeterEventIotdbModel
        extends Model<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> {

        static boolean rowsEvent;

        static boolean keyEvent;

        static Long keyValue;

        static int creatingCount;

        static void reset() {
            rowsEvent = false;
            keyEvent = false;
            keyValue = null;
            creatingCount = 0;
        }

        @Override
        public GaarasonDataSource getGaarasonDataSource() {
            return IOTDB_DATA_SOURCE;
        }

        @Override
        public void eventQueryCreating(Builder<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> builder) {
            creatingCount++;
        }

        @Override
        public void eventQueryCreated(Builder<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> builder, int rows) {
            rowsEvent = true;
        }

        @Override
        public void eventQueryCreated(Builder<QueryBuilder<MeterEntity, Long>, MeterEntity, Long> builder,
            Long primaryKeyValue) {
            keyEvent = true;
            keyValue = primaryKeyValue;
        }
    }
}
