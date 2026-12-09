package com.lottery.infrastructure.sharding;

import java.sql.Connection;
import java.util.Map;
import java.util.Optional;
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

    private final Map<String, Optional<Pattern>> shardedTables = new ConcurrentHashMap<>();

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        MetaObject handler = SystemMetaObject.forObject(invocation.getTarget());
        MappedStatement statement = (MappedStatement) handler.getValue("delegate.mappedStatement");
        String mapper = statement.getId().substring(0, statement.getId().lastIndexOf('.'));
        Optional<Pattern> table = shardedTables.computeIfAbsent(mapper, ShardTableInterceptor::tableReference);
        if (table.isEmpty()) {
            return invocation.proceed();
        }
        ShardLocation location = ShardContext.current();
        if (location == null) {
            throw new IllegalStateException("No shard route set for " + statement.getId());
        }
        String sql = (String) handler.getValue("delegate.boundSql.sql");
        Matcher matcher = table.get().matcher(sql);
        handler.setValue("delegate.boundSql.sql", matcher.replaceAll("$1_" + location.tableSuffix()));
        return invocation.proceed();
    }

    private static Optional<Pattern> tableReference(String mapperClass) {
        try {
            ShardedTable table = Class.forName(mapperClass).getAnnotation(ShardedTable.class);
            if (table == null) {
                return Optional.empty();
            }
            return Optional.of(Pattern.compile(
                    "(\\b(?:from|into|update)\\s+" + Pattern.quote(table.value()) + ")\\b", Pattern.CASE_INSENSITIVE));
        } catch (ClassNotFoundException e) {
            return Optional.empty();
        }
    }
}
