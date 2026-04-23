package com.aitest.plugin.core;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.parser.FieldCompletionPlanner;
import com.aitest.plugin.core.parser.JdbcSchemaReader;
import com.aitest.plugin.core.parser.ProjectApiAnalyzer;

import java.nio.file.Path;
import java.nio.file.Paths;

public final class CompletionProbeMain {

    private CompletionProbeMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 5) {
            System.err.println("Usage: CompletionProbeMain <projectRoot> <jdbcUrl> <username> <password> <driverClassName>");
            System.exit(1);
        }

        Path projectRoot = Paths.get(args[0]);
        ApiAnalysisResult analysisResult = new ProjectApiAnalyzer(projectRoot).analyze();
        SchemaReadResult schemaReadResult = new JdbcSchemaReader().read(new DatasourceConfig(
            "cli",
            "command-line",
            args[1],
            args[2],
            args[3],
            args[4],
            true,
            false
        ));

        System.out.println(ResultPrinter.format(schemaReadResult));
        System.out.println();
        FieldCompletionPlan completionPlan = new FieldCompletionPlanner().plan(analysisResult, schemaReadResult.getSnapshot());
        System.out.println(ResultPrinter.format(completionPlan));
        if (schemaReadResult.getSnapshot() == null) {
            System.exit(2);
        }
    }
}
