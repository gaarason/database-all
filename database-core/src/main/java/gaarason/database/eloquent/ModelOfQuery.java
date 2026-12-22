package gaarason.database.eloquent;

import gaarason.database.appointment.JDBCValueWrapper;
import gaarason.database.config.ConversionConfig;
import gaarason.database.connection.GaarasonDataSourceContext;
import gaarason.database.config.QueryBuilderConfig;
import gaarason.database.contract.connection.GaarasonDataSource;
import gaarason.database.contract.eloquent.Builder;
import gaarason.database.contract.eloquent.Record;
import gaarason.database.contract.eloquent.RecordList;
import gaarason.database.contract.function.ExecSqlWithinConnectionFunctionalInterface;
import gaarason.database.core.Container;
import gaarason.database.exception.EntityNotFoundException;
import gaarason.database.exception.PrimaryKeyNotFoundException;
import gaarason.database.exception.PrimaryKeyTypeNotSupportException;
import gaarason.database.exception.SQLRuntimeException;
import gaarason.database.exception.TypeNotSupportedException;
import gaarason.database.lang.Nullable;
import gaarason.database.support.FieldMember;
import gaarason.database.support.PrimaryKeyMember;
import gaarason.database.support.RecordFactory;
import gaarason.database.util.ObjectUtils;
import gaarason.database.util.StringUtils;

import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * 数据模型对象；表名解析与线程级 {@link GaarasonDataSourceContext} 表路由一致.
 *
 * @author xt
 */
abstract class ModelOfQuery<B extends Builder<B, T, K>, T, K> extends ModelOfSoftDelete<B, T, K> {

    /**
     * 全局查询作用域
     * @param builder 查询构造器
     * @return 查询构造器
     */
    protected B apply(B builder) {
        return builder;
    }

    /**
     * 原始查询构造器
     * @return 原始查询构造器
     */
    protected B theBuilder() {
        return apply(theBuilderWithoutApply());
    }

    /**
     * 原始查询构造器
     * @return 原始查询构造器
     */
    protected B theBuilderWithoutApply() {
        GaarasonDataSource gaarasonDataSource = getGaarasonDataSource();
        QueryBuilderConfig config = gaarasonDataSource.getQueryBuilder();
        return createBuilderInstance(gaarasonDataSource, config);
    }

    /**
     * 创建并初始化Builder实例
     * <p>
     * 默认通过QueryBuilderConfig创建, 如需使用自定义Builder类型, 覆盖此方法:
     * <pre>{@code
     * protected MyBuilder<T, K> createBuilderInstance(GaarasonDataSource ds, QueryBuilderConfig config) {
     *     Grammar grammar = config.newGrammar(getTableName());
     *     return new MyBuilder<T, K>().initBuilder(ds, ObjectUtils.typeCast(this), grammar);
     * }
     * }</pre>
     * @param gaarasonDataSource 数据源
     * @param config 查询构造器配置(含方言Grammar工厂)
     * @return 初始化完成的Builder实例
     */
    @SuppressWarnings("unchecked")
    protected B createBuilderInstance(GaarasonDataSource gaarasonDataSource, QueryBuilderConfig config) {
        Builder<?, T, K> builder = config.newBuilder(gaarasonDataSource, this);
        return (B) builder;
    }

    @Override
    public B newQuery() {
        B builder = theBuilder();
        if (softDeleting()) {
            scopeSoftDelete(builder);
        }
        return builder;
    }

    @Override
    public B newQueryWithoutApply() {
        B builder = theBuilderWithoutApply();
        if (softDeleting()) {
            scopeSoftDelete(builder);
        }
        return builder;
    }

    @Override
    public B withTrashed() {
        B builder = theBuilder();
        scopeSoftDeleteWithTrashed(builder);
        return builder;
    }

    @Override
    public B onlyTrashed() {
        B builder = theBuilder();
        scopeSoftDeleteOnlyTrashed(builder);
        return builder;
    }

    @Override
    public Record<T, K> newRecord() {
        return new RecordBean<>(this);
    }

    @Override
    public RecordList<T, K> findAll(String... column) throws SQLRuntimeException {
        return newQuery().select(column).get();
    }

    @Override
    public RecordList<T, K> findMany(Collection<Object> ids) throws SQLRuntimeException {
        return newQuery().select(getEntityClass()).whereIn(getPrimaryKeyColumnName(), ids).get();
    }

    @Override
    public RecordList<T, K> findMany(Object... ids) throws SQLRuntimeException {
        return newQuery().select(getEntityClass())
            .whereIn(getPrimaryKeyColumnName(), new HashSet<>(Arrays.asList(ids)))
            .get();
    }

    @Override
    public Record<T, K> findOrFail(@Nullable Object id) throws EntityNotFoundException, SQLRuntimeException {
        return newQuery().select(getEntityClass()).where(getPrimaryKeyColumnName(), id).firstOrFail();
    }

    @Override
    @Nullable
    public Record<T, K> find(@Nullable Object id) {
        return newQuery().select(getEntityClass()).where(getPrimaryKeyColumnName(), id).first();
    }

    @Override
    public Record<T, K> findOrNew(T entity) {
        return newQuery().findOrNew(entity);
    }

    @Override
    public Record<T, K> findByPrimaryKeyOrNew(T entity) {
        return newQuery().findByPrimaryKeyOrNew(entity);
    }

    @Override
    public Record<T, K> findOrCreate(T entity) {
        return newQuery().findOrCreate(entity);
    }

    @Override
    public Record<T, K> findByPrimaryKeyOrCreate(T entity) {
        return newQuery().findByPrimaryKeyOrCreate(entity);
    }

    @Override
    public Record<T, K> findOrNew(T conditionEntity, T complementEntity) {
        return newQuery().findOrNew(conditionEntity, complementEntity);
    }

    @Override
    public Record<T, K> findOrCreate(T conditionEntity, T complementEntity) {
        return newQuery().findOrCreate(conditionEntity, complementEntity);
    }

    @Override
    public Record<T, K> create(T entity) {
        final Record<T, K> theRecord = newRecord();
        theRecord.getEntity(entity);
        theRecord.save();
        return theRecord;
    }

    @Override
    public Record<T, K> update(T entity) {
        final Record<T, K> theRecord = newRecord();
        theRecord.fillEntity(entity).saveByPrimaryKey();
        return theRecord;
    }

    @Override
    public Record<T, K> updateByPrimaryKeyOrCreate(T entity) {
        return newQuery().updateByPrimaryKeyOrCreate(entity);
    }

    @Override
    public Record<T, K> updateOrCreate(T conditionEntity, T complementEntity) {
        return newQuery().updateOrCreate(conditionEntity, complementEntity);
    }

    @Override
    public Record<T, K> updateByPrimaryKeyOrCreateAutoRestore(T entity) {
        return withTrashed().updateByPrimaryKeyOrCreateAutoRestore(entity);
    }

    @Override
    public Record<T, K> updateOrCreateAutoRestore(T conditionEntity, T complementEntity) {
        return withTrashed().updateOrCreateAutoRestore(conditionEntity, complementEntity);
    }

    @Override
    public String getPrimaryKeyColumnName() throws PrimaryKeyNotFoundException {
        PrimaryKeyMember<K> primaryKeyMember = getModelMember().getEntityMember().getPrimaryKeyMember();
        if (null == primaryKeyMember) {
            throw new PrimaryKeyNotFoundException();
        }
        return primaryKeyMember.getFieldMember().getColumnName();
    }

    @Override
    public Class<K> getPrimaryKeyClass() {
        return getModelMember().getPrimaryKeyClass();
    }

    /**
     * 返回经 {@link GaarasonDataSourceContext#resolvePhysicalTableName(String)} 解析后的物理表名(含当前表路由表达式).
     */
    @Override
    public String getTableName() {
        return GaarasonDataSourceContext.resolvePhysicalTableName(getLogicalTableName());
    }

    /**
     * 实体元数据中的逻辑表名(未做路由解析).
     */
    protected String getLogicalTableName() {
        return getModelMember().getEntityMember().getTableName();
    }

    @Override
    public Class<T> getEntityClass() {
        return getModelMember().getEntityClass();
    }

    @Override
    public Container getContainer() {
        return getGaarasonDataSource().getContainer();
    }

    @Override
    public Record<T, K> nativeQueryOrFail(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException, EntityNotFoundException {
        Record<T, K> record = nativeQuery(sql, parameters);
        if (ObjectUtils.isEmpty(record)) {
            throw new EntityNotFoundException(sql);
        }
        return record;
    }

    @Override
    @Nullable
    public Record<T, K> nativeQuery(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException, EntityNotFoundException {
        RecordList<T, K> records = nativeQueryList(sql, parameters);
        return ObjectUtils.isEmpty(records) ? null : records.get(0);
    }

    @Override
    public RecordList<T, K> nativeQueryList(String sql, @Nullable Collection<?> parameters) throws SQLRuntimeException {
        return doSomethingInConnection(preparedStatement -> {
            ResultSet resultSet = preparedStatement.executeQuery();
            return RecordFactory.newRecordList(getSelf(), resultSet, sql);
        }, sql, parameters, false);
    }

    @Override
    public int nativeExecute(String sql, @Nullable Collection<?> parameters) throws SQLRuntimeException {
        return doSomethingInConnection(PreparedStatement::executeUpdate, sql, parameters, true);
    }

    @Override
    public List<K> nativeExecuteGetIds(String sql, @Nullable Collection<?> parameters) throws SQLRuntimeException {
        assertSupportGeneratedKeys();
        return doSomethingInConnection(preparedStatement -> {
            List<K> ids = new ArrayList<>();
            // 执行
            preparedStatement.executeUpdate();
            // 执行成功
            ResultSet generatedKeys = preparedStatement.getGeneratedKeys();
            while (generatedKeys.next()) {
                ids.add(getGeneratedKeys(generatedKeys));
            }
            generatedKeys.close();
            return ids;
        }, sql, parameters, true, true);
    }

    @Override
    @Nullable
    public K nativeExecuteGetId(String sql, @Nullable Collection<?> parameters) throws SQLRuntimeException {
        List<K> list = nativeExecuteGetIds(sql, parameters);
        return ObjectUtils.isEmpty(list) ? null : list.get(0);
    }

    @Override
    public CompletableFuture<Record<T, K>> nativeQueryOrFailAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException, EntityNotFoundException {
        CompletableFuture<Record<T, K>> recordCompletableFuture = nativeQueryAsync(sql, parameters);
        return recordCompletableFuture.thenApply(record -> {
            if (ObjectUtils.isEmpty(record)) {
                throw new EntityNotFoundException(sql);
            }
            return record;
        });
    }

    @Override
    public CompletableFuture<Record<T, K>> nativeQueryAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException, EntityNotFoundException {
        CompletableFuture<RecordList<T, K>> recordListCompletableFuture = nativeQueryListAsync(sql, parameters);
        return recordListCompletableFuture.thenApply(records -> ObjectUtils.isEmpty(records) ? null : records.get(0));
    }

    @Override
    public CompletableFuture<RecordList<T, K>> nativeQueryListAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException {
        return doSomethingInConnectionAsync(preparedStatement -> {
            ResultSet resultSet = preparedStatement.executeQuery();
            return RecordFactory.newRecordList(getSelf(), resultSet, sql);
        }, sql, parameters, false);
    }

    @Override
    public CompletableFuture<Integer> nativeExecuteAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException {
        return doSomethingInConnectionAsync(PreparedStatement::executeUpdate, sql, parameters, true);
    }

    @Override
    public CompletableFuture<List<K>> nativeExecuteGetIdsAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException {
        assertSupportGeneratedKeys();
        return doSomethingInConnectionAsync(preparedStatement -> {
            List<K> ids = new ArrayList<>();
            // 执行
            preparedStatement.executeUpdate();
            // 执行成功
            ResultSet generatedKeys = preparedStatement.getGeneratedKeys();
            while (generatedKeys.next()) {
                ids.add(getGeneratedKeys(generatedKeys));
            }
            generatedKeys.close();
            return ids;
        }, sql, parameters, true, true);
    }

    @Override
    public CompletableFuture<K> nativeExecuteGetIdAsync(String sql, @Nullable Collection<?> parameters)
        throws SQLRuntimeException {
        CompletableFuture<List<K>> listCompletableFuture = nativeExecuteGetIdsAsync(sql, parameters);
        return listCompletableFuture.thenApply(res -> ObjectUtils.isEmpty(res) ? null : res.get(0));
    }

    /**
     * 校验当前数据库是否支持通过 JDBC 获取生成主键
     */
    protected void assertSupportGeneratedKeys() {
        if (!getGaarasonDataSource().getQueryBuilder().supportGeneratedKeys()) {
            throw new TypeNotSupportedException(
                "The current database does not support JDBC generated keys; use insert() with an application-assigned primary key");
        }
    }

    /**
     * 在连接中执行
     * @param closure 闭包
     * @param sql 带占位符的sql
     * @param parameters sql的参数
     * @param isWrite 是否写(主)链接
     * @param <U> 响应类型
     * @return 响应
     * @throws SQLRuntimeException 数据库异常
     */
    protected <U> U doSomethingInConnection(ExecSqlWithinConnectionFunctionalInterface<U> closure, String sql,
        @Nullable Collection<?> parameters, boolean isWrite) throws SQLRuntimeException {
        return doSomethingInConnection(closure, sql, parameters, isWrite, false);
    }

    /**
     * 在连接中执行
     * @param closure 闭包
     * @param sql 带占位符的sql
     * @param parameters sql的参数
     * @param isWrite 是否写(主)链接
     * @param returnGeneratedKeys 是否要求数据库返回生成主键
     * @param <U> 响应类型
     * @return 响应
     * @throws SQLRuntimeException 数据库异常
     */
    protected <U> U doSomethingInConnection(ExecSqlWithinConnectionFunctionalInterface<U> closure, String sql,
        @Nullable Collection<?> parameters, boolean isWrite, boolean returnGeneratedKeys) throws SQLRuntimeException {

        Collection<?> localParameters = parameters == null ? Collections.EMPTY_LIST : parameters;
        GaarasonDataSource gaarasonDataSource = getGaarasonDataSource();
        // 获取连接
        Connection connection = gaarasonDataSource.getLocalConnection(isWrite);

        PreparedStatement preparedStatement = null;
        try {
            // 参数准备
            preparedStatement = executeSql(connection, sql, localParameters, returnGeneratedKeys);
            // 执行
            return closure.execute(preparedStatement);
        } catch (EntityNotFoundException e) {
            throw new EntityNotFoundException(
                String.format(StringUtils.replace(sql, " ? ", "\"%s\""), localParameters.toArray()));
        } catch (Throwable e) {
            throw new SQLRuntimeException(sql, localParameters, e.getMessage(),
                gaarasonDataSource.getQueryBuilder().getValueSymbol(), e);
        } finally {
            // 关闭语句, 不能依赖连接关闭(连接归还连接池后并不会立刻销毁, 服务端语句会随之累积)
            closeQuietly(preparedStatement);
            // 关闭连接
            gaarasonDataSource.localConnectionClose(connection);
        }
    }

    /**
     * 静默关闭预执行语句
     * @param preparedStatement 预执行语句, 可能为空
     */
    private static void closeQuietly(@Nullable PreparedStatement preparedStatement) {
        if (preparedStatement == null) {
            return;
        }
        try {
            preparedStatement.close();
        } catch (SQLException ignored) {
            // 关闭失败不影响主流程
        }
    }

    /**
     * 在连接中异步执行
     * @param closure 闭包
     * @param sql 带占位符的sql
     * @param parameters sql的参数
     * @param isWrite 是否写(主)链接
     * @param <U> 响应类型
     * @return 响应
     * @throws SQLRuntimeException 数据库异常
     */
    protected <U> CompletableFuture<U> doSomethingInConnectionAsync(
        ExecSqlWithinConnectionFunctionalInterface<U> closure, String sql, @Nullable Collection<?> parameters,
        boolean isWrite) throws SQLRuntimeException {
        return doSomethingInConnectionAsync(closure, sql, parameters, isWrite, false);
    }

    /**
     * 在连接中异步执行
     * @param closure 闭包
     * @param sql 带占位符的sql
     * @param parameters sql的参数
     * @param isWrite 是否写(主)链接
     * @param returnGeneratedKeys 是否要求数据库返回生成主键
     * @param <U> 响应类型
     * @return 响应
     * @throws SQLRuntimeException 数据库异常
     */
    protected <U> CompletableFuture<U> doSomethingInConnectionAsync(
        ExecSqlWithinConnectionFunctionalInterface<U> closure, String sql, @Nullable Collection<?> parameters,
        boolean isWrite, boolean returnGeneratedKeys) throws SQLRuntimeException {

        GaarasonDataSource gaarasonDataSource = getGaarasonDataSource();

        // 当前是否在事务中
        boolean inTransaction = gaarasonDataSource.isLocalThreadInTransaction();

        if (inTransaction) {
            // 事务中使用同步执行
            U value = doSomethingInConnection(closure, sql, parameters, isWrite, returnGeneratedKeys);
            return CompletableFuture.completedFuture(value);
        } else {
            // 非事务中使用异步执行; 取连接发生在线程池线程, 需把调用线程的路由上下文带过去
            GaarasonDataSourceContext.ContextSnapshot snapshot = GaarasonDataSourceContext.captureContextSnapshot();
            return CompletableFuture.supplyAsync(
                () -> GaarasonDataSourceContext.executeWithSnapshot(snapshot,
                    () -> doSomethingInConnection(closure, sql, parameters, isWrite, returnGeneratedKeys)),
                getExecutorService());
        }
    }

    /**
     * 获取主键
     * @param generatedKeys 数据集
     * @return 主键
     * @throws SQLException 数据库异常
     * @throws PrimaryKeyTypeNotSupportException 不支持的主键类型
     */
    @Nullable
    private K getGeneratedKeys(ResultSet generatedKeys) throws SQLException, PrimaryKeyTypeNotSupportException {
        PrimaryKeyMember<K> primaryKeyMember = getModelMember().getEntityMember().getPrimaryKeyMember();
        // *尽量* 使用同类型赋值
        Class<K> primaryKeyClass = getSelf().getPrimaryKeyClass();
        // 数据库获取
        Object value = generatedKeys.getObject(1);
        // 值获取
        if (!ObjectUtils.isNull(primaryKeyMember)) {
            FieldMember<K> fieldMember = primaryKeyMember.getFieldMember();
            // 按照字段类型进行转化
            return fieldMember.deserialize(value);
        } else {
            // 按照字段类型进行转化
            return getContainer().getBean(ConversionConfig.class).castNullable(value, primaryKeyClass);
        }
    }

    /**
     * 执行sql
     * @param connection 数据库连接
     * @param sql 查询语句
     * @param parameterList 参数绑定
     * @return 预执行对象
     * @throws SQLException sql错误
     */
    protected PreparedStatement executeSql(Connection connection, String sql, Collection<?> parameterList)
        throws SQLException {
        return executeSql(connection, sql, parameterList, false);
    }

    /**
     * 执行sql
     * @param connection 数据库连接
     * @param sql 查询语句
     * @param parameterList 参数绑定
     * @param returnGeneratedKeys 是否要求数据库返回生成主键
     * @return 预执行对象
     * @throws SQLException sql错误
     */
    protected PreparedStatement executeSql(Connection connection, String sql, Collection<?> parameterList,
        boolean returnGeneratedKeys) throws SQLException {
        // 日志记录
        getSelf().log(sql, parameterList);
        // 预执行 ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY
        PreparedStatement preparedStatement = returnGeneratedKeys
            ? connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
            : connection.prepareStatement(sql);
        // 参数绑定
        int i = 1;
        for (Object parameter : parameterList) {
            setParameter(preparedStatement, i++, parameter);
        }
        // 返回预执行对象
        return preparedStatement;
    }

    /**
     * 单个参数绑定
     * @param preparedStatement 预执行对象
     * @param index 参数索引
     * @param parameter 参数对象
     */
    protected static void setParameter(PreparedStatement preparedStatement, int index, Object parameter)
        throws SQLException {
        if (parameter instanceof JDBCValueWrapper) {
            // 精确类型
            preparedStatement.setObject(index, ((JDBCValueWrapper) parameter).getValue(),
                ((JDBCValueWrapper) parameter).getType());
        } else {
            // 全凭运气
            preparedStatement.setObject(index, parameter);
        }
    }

}
