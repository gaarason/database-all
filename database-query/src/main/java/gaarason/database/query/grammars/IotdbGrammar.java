package gaarason.database.query.grammars;

import gaarason.database.appointment.SqlType;
import gaarason.database.exception.TypeNotSupportedException;

import java.util.Collection;
import java.util.function.Function;

/**
 * Apache IoTDB 表模型方言语法分析
 * <p>
 * 使用双引号标识符与 {@code LIMIT count OFFSET offset} 分页
 */
public class IotdbGrammar extends PostgreSqlGrammar {

    private static final long serialVersionUID = 1L;

    public IotdbGrammar(String tableName) {
        super(tableName);
    }

    public IotdbGrammar(String tableName, String symbol) {
        super(tableName, symbol);
    }

    @Override
    public SQLPartInfo generateSql(SqlType sqlType) {
        if (sqlType == SqlType.UPDATE) {
            throw new TypeNotSupportedException(
                "Apache IoTDB table model does not support field updates through the query builder; use raw SQL instead");
        }
        if (sqlType == SqlType.REPLACE) {
            throw new TypeNotSupportedException("Apache IoTDB table model does not support REPLACE");
        }
        return super.generateSql(sqlType);
    }

    @Override
    public String formatUpsertSuffix(Collection<String> quotedColumns, Function<String, String> bracketFn) {
        throw new TypeNotSupportedException(
            "Apache IoTDB table model does not support UPSERT; use INSERT with the target columns instead");
    }
}
