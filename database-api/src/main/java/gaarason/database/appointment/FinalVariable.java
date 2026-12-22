package gaarason.database.appointment;

import gaarason.database.annotation.BelongsTo;
import gaarason.database.annotation.BelongsToMany;
import gaarason.database.annotation.HasOneOrMany;

import java.lang.annotation.Annotation;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Time;
import java.time.*;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

/**
 * 全局可用的常量
 * @author xt
 */
public final class FinalVariable {

    /**
     * 实体中普通属性支持的包装类型
     */
    public static final Set<Class<?>> ALLOW_FIELD_TYPES = new HashSet<>(
        Arrays.asList(Boolean.class, boolean.class, Byte.class, byte.class, Character.class, char.class, Short.class,
            short.class, Integer.class, int.class, Long.class, long.class, Float.class, float.class, Double.class,
            double.class, BigInteger.class, BigDecimal.class, Number.class, java.sql.Date.class, Time.class, Year.class,
            YearMonth.class, Month.class, MonthDay.class, java.sql.Timestamp.class, Date.class, LocalDate.class,
            LocalTime.class, LocalDateTime.class, String.class, Blob.class, Clob.class));

    /**
     * 不可以接受null的类型
     */
    public static final Set<Class<?>> NOT_ACCEPT_NULL_TYPES = new HashSet<>(
        Arrays.asList(boolean.class, byte.class, char.class, short.class, int.class, long.class, float.class,
            double.class, void.class));

    /**
     * 关联关系声明注解
     */
    public static final Set<Class<? extends Annotation>> RELATION_ANNOTATIONS = new HashSet<>(
        Arrays.asList(HasOneOrMany.class, BelongsTo.class, BelongsToMany.class));

    /**
     * 在使用闭包事务时, 发生死锁异常后的默认重试次数
     */
    public static final int DEFAULT_CAUSED_BY_DEADLOCK_RETRY_COUNT = 2;

    /**
     * 链接中的元数据字段
     */
    public static final Set<String> metaDataLabel = new HashSet<>(
        Arrays.asList("TABLE_CAT", "TABLE_SCHEM", "TABLE_NAME",
        "COLUMN_NAME", "DATA_TYPE", "COLUMN_SIZE", "BUFFER_LENGTH", "DECIMAL_DIGITS", "NUM_PREC_RADIX", "NULLABLE",
        "REMARKS", "COLUMN_DEF", "SQL_DATA_TYPE", "SQL_DATETIME_SUB", "CHAR_OCTET_LENGTH", "ORDINAL_POSITION",
        "IS_NULLABLE", "SCOPE_CATALOG", "SCOPE_SCHEMA", "SCOPE_TABLE", "SOURCE_DATA_TYPE", "IS_AUTOINCREMENT",
        "IS_GENERATEDCOLUMN"));

    /**
     * 数据库中的 null
     */
    public static final String SQL_NULL = "null";

    /**
     * 软删除标记的列名
     */
    public static final String DEFAULT_SOFT_DELETED_COLUMN_NAME = "is_deleted";

    /**
     * 软删除标记的已删除值
     */
    public static final String DEFAULT_SOFT_DELETED_VALUE_YSE = "1";

    /**
     * 软删除标记的未删除值
     */
    public static final String DEFAULT_SOFT_DELETED_VALUE_NO = "0";

    /**
     * 日期时间相关
     */
    public static final class Timestamp {
        /**
         * 默认日期时间格式
         */
        public static final String DEFAULT_DATE_TIME_FORMAT = "yyyy-MM-dd HH:mm:ss.SSS";
        /**
         * 默认日期格式
         */
        public static final String DEFAULT_DATE_FORMAT = "yyyy-MM-dd";
        /**
         * 默认时间格式
         */
        public static final String DEFAULT_TIME_FORMAT = "HH:mm:ss.SSS";

        private Timestamp() {
        }
    }

    /**
     * 分割符号
     */
    public static final class Symbol {
        /**
         * 点 .
         */
        public static final String SEPARATOR = "\\.";
        /**
         * class
         */
        public static final String CLASS = ".class";

    }


    private FinalVariable() {

    }
}
