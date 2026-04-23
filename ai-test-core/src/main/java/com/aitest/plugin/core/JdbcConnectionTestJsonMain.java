package com.aitest.plugin.core;

import com.aitest.plugin.core.jdbc.JdbcJsonCodec;
import com.aitest.plugin.core.jdbc.JdbcReadonlyExecutor;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.JdbcConnectionTestResult;
import com.aitest.plugin.core.util.Jsons;

public final class JdbcConnectionTestJsonMain {

    private JdbcConnectionTestJsonMain() {
    }

    public static void main(String[] args) {
        if (args.length < 4) {
            System.err.println("Usage: JdbcConnectionTestJsonMain <jdbcUrl> <username> <password> <driverClassName>");
            System.exit(1);
        }

        DatasourceConfig datasourceConfig = new DatasourceConfig(
            "cli",
            "command-line",
            args[0],
            args[1],
            args[2],
            args[3],
            true,
            false
        );

        JdbcConnectionTestResult result = new JdbcReadonlyExecutor().testConnection(datasourceConfig);
        System.out.println(Jsons.stringify(JdbcJsonCodec.toJsonMap(result)));
    }
}
