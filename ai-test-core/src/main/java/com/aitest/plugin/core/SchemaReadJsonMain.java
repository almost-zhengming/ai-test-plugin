package com.aitest.plugin.core;

import com.aitest.plugin.core.jdbc.JdbcJsonCodec;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.parser.JdbcSchemaReader;
import com.aitest.plugin.core.util.Jsons;

public final class SchemaReadJsonMain {

    private SchemaReadJsonMain() {
    }

    public static void main(String[] args) {
        if (args.length < 4) {
            System.err.println("Usage: SchemaReadJsonMain <jdbcUrl> <username> <password> <driverClassName>");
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

        SchemaReadResult result = new JdbcSchemaReader().read(datasourceConfig);
        System.out.println(Jsons.stringify(JdbcJsonCodec.toJsonMap(result)));
    }
}
