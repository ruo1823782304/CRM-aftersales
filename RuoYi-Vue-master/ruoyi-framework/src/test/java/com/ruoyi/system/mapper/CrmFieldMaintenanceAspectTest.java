package com.ruoyi.system.mapper;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.List;
import javax.sql.DataSource;
import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.framework.aspectj.CrmFieldMaintenanceAspect;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.system.service.CrmFieldDeployment;

/** 独立验证真实 Spring AOP 对 MyBatis 同类 JDK Mapper 代理的接入顺序，无服务或数据库。 */
public class CrmFieldMaintenanceAspectTest
{
    public static void main(String[] args) throws Throwable
    {
        ProbeService service = new ProbeService();
        Configuration configuration = new Configuration();
        String id = CrmFieldMaintenanceProbeMapper.class.getName() + ".insertProbe";
        var sql = new StaticSqlSource(configuration, "insert into crm_issue(title) values (?)",
            List.of(new ParameterMapping.Builder(configuration, "title", String.class).build()));
        configuration.addMappedStatement(new MappedStatement.Builder(configuration, id, sql, SqlCommandType.INSERT).build());
        var beans = new StaticListableBeanFactory();
        beans.addBean("factory", new DefaultSqlSessionFactory(configuration));
        IllegalStateException original = new IllegalStateException("original error");
        CrmFieldMaintenanceProbeMapper nativeMapper = (CrmFieldMaintenanceProbeMapper) Proxy.newProxyInstance(
            CrmFieldMaintenanceAspectTest.class.getClassLoader(), new Class<?>[]{CrmFieldMaintenanceProbeMapper.class},
            (proxy, method, values) -> {
                if (method.getName().equals("insertProbe"))
                {
                    if (service.enabled && !service.beforeMapper) throw new AssertionError("guard must run before native mapper");
                    if (values[0].equals("error")) throw original;
                    return 7;
                }
                if (method.getName().equals("toString")) return "native mapper";
                throw new UnsupportedOperationException(method.getName());
            });
        var factory = new AspectJProxyFactory(nativeMapper);
        factory.addAspect(new CrmFieldMaintenanceAspect(service, beans.getBeanProvider(org.apache.ibatis.session.SqlSessionFactory.class)));
        CrmFieldMaintenanceProbeMapper wrapped = factory.getProxy();
        check(wrapped.insertProbe("unchanged") == 7 && service.installedReads > 0 && !service.beforeMapper,
            "disabled feature must invoke native mapper unchanged, and pointcut must actually match");
        try { wrapped.insertProbe("error"); throw new AssertionError("expected original error"); }
        catch (IllegalStateException expected) { check(expected == original, "disabled error identity must remain unchanged"); }
        service.enabled = true;
        check(wrapped.insertProbe("configured") == 7 && service.beforeMapper, "guard must wrap mapper invocation");
        System.out.println("Mapper AOP checks passed: real JDK proxy pointcut, disabled bypass, original errors and guard-before-mapper order.");
    }

    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    private static class ProbeService extends CrmFieldMaintenanceService
    {
        boolean enabled;
        boolean beforeMapper;
        int installedReads;
        ProbeService() throws Exception
        {
            super(emptyDatabase(), transactions(), new CrmFieldDeployment(".") {
                @Override public boolean needsRecovery() { return false; }
            });
        }
        @Override public boolean installed() { installedReads++; return enabled; }
        @Override public Object guardedWrite(String physical, String sql, List<Object> parameters, Write write) throws Throwable
        {
            check(physical.equals("crm_issue") && parameters.equals(List.of("configured")), "native parameter binding");
            beforeMapper = true;
            return write.execute();
        }
    }

    private static PlatformTransactionManager transactions()
    {
        return new PlatformTransactionManager()
        {
            public TransactionStatus getTransaction(TransactionDefinition definition) { return new SimpleTransactionStatus(); }
            public void commit(TransactionStatus status) {}
            public void rollback(TransactionStatus status) {}
        };
    }

    private static DataSource emptyDatabase()
    {
        return new AbstractDataSource()
        {
            @Override public Connection getConnection()
            {
                return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("createStatement") || method.getName().equals("prepareStatement"))
                    {
                        String preparedSql = method.getName().equals("prepareStatement") ? (String) args[0] : null;
                        return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (statement, operation, parameters) -> {
                            if (operation.getName().equals("executeQuery"))
                            {
                                String sql = preparedSql != null ? preparedSql : (String) parameters[0];
                                Integer count = sql.startsWith("select rule_key") ? null
                                    : sql.contains("information_schema.TABLES") ? (sql.contains("TABLE_NAME in") ? 3 : 1)
                                    : sql.contains("rule_key in") ? (int) sql.chars().filter(c -> c == '?').count() : 0;
                                return countResult(count);
                            }
                            if (operation.getName().startsWith("set") || operation.getName().equals("close") || operation.getName().equals("getWarnings")) return null;
                            throw new UnsupportedOperationException(operation.getName());
                        });
                    }
                    if (method.getName().equals("close")) return null;
                    if (method.getName().equals("equals")) return proxy == args[0];
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    throw new UnsupportedOperationException(method.getName());
                });
            }
            @Override public Connection getConnection(String user, String password) { return getConnection(); }
        };
    }

    private static ResultSet countResult(Integer count)
    {
        int[] cursor = {0};
        return (ResultSet) Proxy.newProxyInstance(CrmFieldMaintenanceAspectTest.class.getClassLoader(), new Class<?>[]{ResultSet.class}, (proxy, method, args) -> switch (method.getName())
        {
            case "next" -> count != null && cursor[0]++ == 0;
            case "getInt" -> count;
            case "wasNull" -> false;
            case "close" -> null;
            case "getMetaData" -> Proxy.newProxyInstance(CrmFieldMaintenanceAspectTest.class.getClassLoader(), new Class<?>[]{ResultSetMetaData.class},
                (metadata, operation, values) -> { if (operation.getName().equals("getColumnCount")) return 1; throw new UnsupportedOperationException(operation.getName()); });
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }
}

interface CrmFieldMaintenanceProbeMapper { int insertProbe(String title); }

