package com.aitest.plugin.core;

import com.aitest.plugin.core.jdbc.JdbcJsonCodec;
import com.aitest.plugin.core.jdbc.JdbcReadonlyExecutor;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.ReadonlySqlRequest;
import com.aitest.plugin.core.model.ReadonlySqlResult;
import com.aitest.plugin.core.util.Jsons;

public final class JdbcReadonlyQueryJsonMain {

    private JdbcReadonlyQueryJsonMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 6) {
            throw new IllegalArgumentException("Usage: JdbcReadonlyQueryJsonMain <url> <username> <password> <driver> <sql> <maxRows>");
        }

        DatasourceConfig datasourceConfig = new DatasourceConfig(
            "external",
            "stdin",
            args[0],
            args[1],
            args[2],
            args[3],
            true,
            false
        );
        ReadonlySqlResult result = new JdbcReadonlyExecutor().execute(
            datasourceConfig,
            new ReadonlySqlRequest(args[4], Integer.parseInt(args[5]))
        );
        System.out.println(Jsons.stringify(JdbcJsonCodec.toJsonMap(result)));
    }
}
