package com.ruoyi.framework.aspectj;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMode;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.SqlSessionFactory;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import com.ruoyi.system.service.CrmFieldMaintenanceService;

/** 在 Mapper 代理调用前开启事务，让 SqlSession 和 JDBC 连接由 Spring 正常绑定与关闭。 */
@Aspect
@Component
@Order(20)
public class CrmFieldMaintenanceAspect
{
    private static final Pattern WRITE_TABLE = Pattern.compile(
        "(?is)^\\s*(?:insert(?:\\s+ignore)?\\s+into|update|delete\\s+(?:`?[a-z][a-z0-9_]*`?\\s+)?from)\\s+`?(crm_[a-z0-9_]+)`?\\b");
    private final CrmFieldMaintenanceService service;
    private final ObjectProvider<SqlSessionFactory> factories;

    public CrmFieldMaintenanceAspect(CrmFieldMaintenanceService service, ObjectProvider<SqlSessionFactory> factories)
    {
        this.service = service;
        this.factories = factories;
    }

    @Around("execution(* com.ruoyi.system.mapper.Crm*Mapper.*(..))")
    public Object write(ProceedingJoinPoint invocation) throws Throwable
    {
        if (!service.installed()) return invocation.proceed();
        Method method = ((MethodSignature) invocation.getSignature()).getMethod();
        var configuration = factories.getObject().getConfiguration();
        String id = method.getDeclaringClass().getName() + "." + method.getName();
        if (!configuration.hasStatement(id)) return invocation.proceed();
        var statement = configuration.getMappedStatement(id);
        if (statement.getSqlCommandType() == SqlCommandType.SELECT) return invocation.proceed();
        Object parameter = new ParamNameResolver(configuration, method).getNamedParams(invocation.getArgs());
        BoundSql bound = statement.getBoundSql(parameter);
        String sql = bound.getSql();
        var match = WRITE_TABLE.matcher(sql);
        if (!match.find()) return invocation.proceed();
        String physical = match.group(1).toLowerCase(Locale.ROOT);
        if (!service.guards(physical)) return invocation.proceed();
        List<Object> values = new ArrayList<>();
        var meta = parameter == null ? null : configuration.newMetaObject(parameter);
        for (var mapping : bound.getParameterMappings())
        {
            if (mapping.getMode() == ParameterMode.OUT) continue;
            String property = mapping.getProperty();
            values.add(bound.hasAdditionalParameter(property) ? bound.getAdditionalParameter(property)
                : parameter == null ? null
                : configuration.getTypeHandlerRegistry().hasTypeHandler(parameter.getClass()) ? parameter : meta.getValue(property));
        }
        return service.guardedWrite(physical, sql, values, invocation::proceed);
    }
}
