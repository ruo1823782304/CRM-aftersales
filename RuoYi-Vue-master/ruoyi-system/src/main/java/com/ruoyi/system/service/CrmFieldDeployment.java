package com.ruoyi.system.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.ruoyi.common.exception.ServiceException;

/** 表头及下拉设置仅更新迁移文件中的专属片段，不导出业务记录、凭据或审计数据。 */
@Component
public class CrmFieldDeployment
{
    public static final String BEGIN = "-- === FIELD_MAINTENANCE_RULES_BEGIN ===";
    public static final String END = "-- === FIELD_MAINTENANCE_RULES_END ===";
    private final Path directory;

    public CrmFieldDeployment(@Value("${crm.migration-directory:}") String directory)
    {
        if (!directory.isBlank())
        {
            this.directory = Path.of(directory).toAbsolutePath().normalize();
            return;
        }
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path serverSql = root.resolve("sql");
        this.directory = Files.isRegularFile(serverSql.resolve("02_crm_schema.sql"))
                && Files.isRegularFile(serverSql.resolve("03_crm_init_data.sql")) ? serverSql : root;
    }

    private Path schema() { return directory.resolve("02_crm_schema.sql"); }
    private Path seed() { return directory.resolve("03_crm_init_data.sql"); }
    private Path pending() { return directory.resolve(".crm-field-migration.pending"); }
    public boolean needsRecovery() { return Files.exists(pending()); }

    public void checkFiles()
    {
        try (var lock = lock())
        {
            Files.readString(schema());
            replaceSection(Files.readString(seed()), ""); // 在修改数据库之前检查标记完整性。
            Path probe = Files.createTempFile(directory, ".crm-field-probe-", ".tmp");
            Files.delete(probe);
        }
        catch (IOException | java.nio.channels.OverlappingFileLockException e) { throw unavailable(); }
    }

    /** 与规则保存共用事务。文件写入失败则回滚数据库；数据库回滚则恢复文件。 */
    public void synchronize(JdbcTemplate jdbc)
    {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) throw new IllegalStateException("必须在字段规则事务中同步");
        Locked lock;
        String before;
        try
        {
            lock = lock();
            try
            {
                before = Files.readString(seed());
                String database = jdbc.queryForObject("select database()", String.class);
                if (needsRecovery() && !Files.readString(pending()).equals(database))
                    throw new ServiceException("迁移目录属于另一数据库，请检查部署配置");
                atomicWrite(pending(), database);
            }
            catch (RuntimeException | IOException e) { lock.close(); throw e; }
        }
        catch (IOException | java.nio.channels.OverlappingFileLockException e) { throw unavailable(); }
        boolean[] written = {false};
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override public void afterCompletion(int status)
            {
                try
                {
                    if (status != STATUS_COMMITTED && written[0]) atomicWrite(seed(), before);
                    Files.deleteIfExists(pending());
                }
                catch (IOException e) { LoggerFactory.getLogger(CrmFieldDeployment.class).error("字段迁移文件待恢复，保留 pending 标记，下次启动或管理页读取时重试", e); }
                finally { try { lock.close(); } catch (IOException e) { LoggerFactory.getLogger(CrmFieldDeployment.class).error("释放字段迁移文件锁失败", e); } }
            }
        });
        try
        {
            atomicWrite(seed(), replaceSection(before, snapshot(jdbc)));
            written[0] = true;
        }
        catch (IOException e) { throw unavailable(); }
    }

    public String snapshot(JdbcTemplate jdbc)
    {
        StringBuilder sql = new StringBuilder(BEGIN + "\n-- 表头及下拉设置有效配置快照：不包含业务数据；首次部署生效，不覆盖目标库已有启用规则。\n");
        Long revision = jdbc.queryForObject("select version from crm_field_rule where rule_key='__revision__'", Long.class);
        sql.append("-- configuration_revision: ").append(revision).append('\n');
        jdbc.query("select rule_key,rule_json,version,update_by from crm_field_rule where enabled=1 order by rule_key", rs -> {
            sql.append("-- ").append(rs.getString("rule_key")).append(": ").append(rs.getString("rule_json")).append('\n');
            sql.append("INSERT INTO crm_field_rule(rule_key,rule_json,version,enabled,update_by) VALUES(")
                .append(literal(rs.getString("rule_key"))).append(',').append(literal(rs.getString("rule_json"))).append(',')
                .append(rs.getLong("version")).append(",1,").append(literal(rs.getString("update_by"))).append(")\n")
                .append("ON DUPLICATE KEY UPDATE rule_json=IF(enabled=0,VALUES(rule_json),rule_json),version=IF(enabled=0,VALUES(version),version),")
                .append("update_by=IF(enabled=0,VALUES(update_by),update_by),enabled=1;\n");
        });
        sql.append("UPDATE crm_field_rule SET version=GREATEST(version,").append(revision).append(") WHERE rule_key='__revision__';\n");
        if (jdbc.queryForObject("select count(*) from information_schema.TABLES where TABLE_SCHEMA=database() and TABLE_NAME='crm_sign_forecast_settings'", Long.class) > 0)
            jdbc.query("select fields_json,version from crm_sign_forecast_settings where id=1", rs -> {
                sql.append("INSERT INTO crm_sign_forecast_settings(id,fields_json,version) VALUES(1,")
                    .append(literal(rs.getString("fields_json"))).append(',').append(rs.getLong("version"))
                    .append(") ON DUPLICATE KEY UPDATE fields_json=IF(version<VALUES(version),VALUES(fields_json),fields_json),version=GREATEST(version,VALUES(version));\n");
            });
        return sql.append(END).toString();
    }

    public boolean synchronizedWith(JdbcTemplate jdbc)
    {
        try { return !needsRecovery() && Files.readString(seed()).replace("\r\n", "\n").contains(snapshot(jdbc)); }
        catch (IOException e) { return false; }
    }

    private static String literal(String value)
    {
        return value == null ? "NULL" : value.isEmpty() ? "''" : "CONVERT(0x" + HexFormat.of().formatHex(value.getBytes(StandardCharsets.UTF_8)) + " USING utf8mb4)";
    }

    private static String replaceSection(String original, String replacement)
    {
        String sql = original;
        String newline = sql.contains("\r\n") ? "\r\n" : "\n";
        replacement = replacement.replace("\r\n", "\n").replace("\n", newline);
        int start = sql.indexOf(BEGIN), end = sql.indexOf(END);
        if ((start < 0) != (end < 0) || start >= 0 && (end < start || sql.indexOf(BEGIN, start + 1) >= 0 || sql.indexOf(END, end + 1) >= 0))
            throw new ServiceException("部署配置片段不完整，本次未保存，请检查迁移文件");
        if (start >= 0) return sql.substring(0, start) + replacement + sql.substring(end + END.length());
        return sql + (sql.endsWith("\n") ? newline : newline + newline) + replacement + newline;
    }

    private Locked lock() throws IOException
    {
        if (!Files.isRegularFile(schema()) || !Files.isRegularFile(seed())) throw unavailable();
        var channel = FileChannel.open(directory.resolve(".crm-field-migration.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try
        {
            FileLock lock = channel.tryLock();
            if (lock == null) throw unavailable();
            return new Locked(channel, lock);
        }
        catch (RuntimeException | IOException e) { channel.close(); throw e; }
    }

    private static void atomicWrite(Path target, String content) throws IOException
    {
        Path temp = Files.createTempFile(target.getParent(), ".crm-field-", ".tmp");
        try
        {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE))
            {
                ByteBuffer bytes = StandardCharsets.UTF_8.encode(content);
                while (bytes.hasRemaining()) channel.write(bytes);
                channel.force(true);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally { Files.deleteIfExists(temp); }
    }

    private static ServiceException unavailable()
    {
        return new ServiceException("部署配置文件无法同步，请检查迁移目录和写入权限，或稍后重试；本次未保存");
    }

    private record Locked(FileChannel channel, FileLock lock) implements AutoCloseable
    {
        @Override public void close() throws IOException { try { lock.close(); } finally { channel.close(); } }
    }
}
