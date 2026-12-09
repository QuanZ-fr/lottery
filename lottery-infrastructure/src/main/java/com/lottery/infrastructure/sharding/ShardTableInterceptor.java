package com.lottery.infrastructure.sharding;

import java.sql.Connection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;

/**
 * Rewrites the table name of {@link ShardedTable} mappers to the table chosen by the current route.
 */
@Intercepts(
        @Signature(
                type = StatementHandler.class,
                method = "prepare",
                args = {Connection.class, Integer.class}))
public class ShardTableInterceptor implements Interceptor {

    private static final Pattern TABLE = Pattern.compile("(from|into|update)\\s+(\\w+)", Pattern.CASE_INSENSITIVE);

    private final Map<String, Boolean> shardedMappers = new ConcurrentHashMap<>();

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        MetaObject handler = SystemMetaObject.forObject(invocation.getTarget());
        MappedStatement statement = (MappedStatement) handler.getValue("delegate.mappedStatement");
        String mapper = statement.getId().substring(0, statement.getId().lastIndexOf('.'));
        if (!shardedMappers.computeIfAbsent(mapper, ShardTableInterceptor::isSharded)) {
            return invocation.proceed();
        }
        ShardLocation location = ShardContext.current();
        if (location == null) {
            throw new IllegalStateException("No shard route set for " + statement.getId());
        }
        String sql = (String) handler.getValue("delegate.boundSql.sql");
        Matcher matcher = TABLE.matcher(sql);
        handler.setValue("delegate.boundSql.sql", matcher.replaceAll("$1 $2_" + location.tableSuffix()));
        return invocation.proceed();
    }

    private static boolean isSharded(String mapperClass) {
        try {
            return Class.forName(mapperClass).isAnnotationPresent(ShardedTable.class);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
