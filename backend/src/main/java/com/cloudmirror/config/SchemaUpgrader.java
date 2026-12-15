package com.cloudmirror.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * 轻量 Schema 升级器（不引入 Flyway，保持零新依赖）。
 *
 * <p>场景：老库已经存在 asm_edge 表时，{@code CREATE TABLE IF NOT EXISTS} 不会补列，
 * 这里在启动时检查缺失的列并 ALTER 补上，保证「旧数据 + 新代码」也能直接跑。
 *
 * <p>只做加列（可空或带默认值），不做删列/改类型——破坏性变更必须人工评审。
 */
@Component
public class SchemaUpgrader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpgrader.class);

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;

    public SchemaUpgrader(JdbcTemplate jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean mysql = isMysql();
        int added = 0;
        added += addColumnIfMissing("asm_edge", "retry_count", mysql ? "INT NOT NULL DEFAULT 0" : "INT DEFAULT 0");
        added += addColumnIfMissing("asm_edge", "timeout_ms", mysql ? "INT NOT NULL DEFAULT 0" : "INT DEFAULT 0");
        added += addColumnIfMissing("asm_edge", "circuit_open",
                mysql ? "TINYINT(1) NOT NULL DEFAULT 0" : "BOOLEAN DEFAULT FALSE");
        added += addColumnIfMissing("asm_edge", "degradable",
                mysql ? "TINYINT(1) NOT NULL DEFAULT 0" : "BOOLEAN DEFAULT FALSE");
        if (added > 0) {
            log.info("Schema 升级完成：补充 {} 个缺失列", added);
        }
        ensureRuleConfigTable(mysql);
    }

    /**
     * 规则配置表：老库不会重新执行 init.sql，这里补建一次。
     * 表结构在 init.sql / schema-h2.sql 里各有一份，三处必须保持一致。
     */
    private void ensureRuleConfigTable(boolean mysql) {
        if (tableExists("asm_rule_config")) {
            return;
        }
        String ddl = mysql
                ? "CREATE TABLE IF NOT EXISTS asm_rule_config ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + "rule_code VARCHAR(10) NOT NULL,"
                + "enabled TINYINT(1) NOT NULL DEFAULT 1,"
                + "weight DECIMAL(4,2) NOT NULL DEFAULT 1.00,"
                + "severity_override VARCHAR(10),"
                + "params VARCHAR(500),"
                + "note VARCHAR(200),"
                + "updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,"
                + "UNIQUE KEY uk_rule_code (rule_code)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
                : "CREATE TABLE IF NOT EXISTS asm_rule_config ("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                + "rule_code VARCHAR(10) NOT NULL,"
                + "enabled BOOLEAN DEFAULT TRUE,"
                + "weight DECIMAL(4,2) DEFAULT 1.00,"
                + "severity_override VARCHAR(10),"
                + "params VARCHAR(500),"
                + "note VARCHAR(200),"
                + "updated_at DATETIME DEFAULT CURRENT_TIMESTAMP)";
        try {
            jdbc.execute(ddl);
            if (!mysql) {
                jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_rule_code ON asm_rule_config (rule_code)");
            }
            log.info("已创建表 asm_rule_config（规则运行时配置）");
        } catch (RuntimeException e) {
            log.warn("创建 asm_rule_config 失败：{}", e.getMessage());
        }
    }

    private boolean tableExists(String table) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) = ?",
                    Integer.class, table.toLowerCase());
            return count != null && count > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private int addColumnIfMissing(String table, String column, String type) {
        if (columnExists(table, column)) {
            return 0;
        }
        String ddl = "ALTER TABLE " + table + " ADD COLUMN " + column + " " + type;
        try {
            jdbc.execute(ddl);
            log.info("已补充列 {}.{}", table, column);
            return 1;
        } catch (RuntimeException e) {
            // 并发启动 / 权限不足时会走到这里：记清楚，但不阻断启动（缺列时业务查询会明确报错）
            log.warn("补充列失败 {}.{}：{}", table, column, e.getMessage());
            return 0;
        }
    }

    private boolean columnExists(String table, String column) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.columns "
                            + "WHERE LOWER(table_name) = ? AND LOWER(column_name) = ?",
                    Integer.class, table.toLowerCase(), column.toLowerCase());
            return count != null && count > 0;
        } catch (RuntimeException e) {
            log.debug("无法查询 information_schema，按「列不存在」处理：{}", e.getMessage());
            return false;
        }
    }

    private boolean isMysql() {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase().contains("mysql");
        } catch (SQLException e) {
            log.warn("读取数据库类型失败，按 MySQL 处理：{}", e.getMessage());
            return true;
        }
    }
}