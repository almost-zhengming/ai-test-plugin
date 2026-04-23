package com.aitest.plugin.core;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.parser.DatasourceConfigDetector;
import com.aitest.plugin.core.parser.FieldCompletionPlanner;
import com.aitest.plugin.core.parser.JdbcSchemaReader;
import com.aitest.plugin.core.parser.ProjectApiAnalyzer;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws IOException {
        Path projectRoot = args.length > 0 ? Paths.get(args[0]) : Paths.get("samples/springboot-demo");
        boolean readSchema = args.length > 1 && "--schema".equals(args[1]);
        ApiAnalysisResult result = new ProjectApiAnalyzer(projectRoot).analyze();
        DatasourceDetectionResult datasourceResult = new DatasourceConfigDetector(projectRoot).detect();
        System.out.println(ResultPrinter.format(result));
        System.out.println();
        System.out.println(ResultPrinter.format(datasourceResult));
        if (readSchema && !datasourceResult.getDatasources().isEmpty()) {
            SchemaReadResult schemaReadResult = new JdbcSchemaReader().read(datasourceResult.getDatasources().get(0));
            System.out.println();
            System.out.println(ResultPrinter.format(schemaReadResult));
            if (schemaReadResult.getSnapshot() != null) {
                FieldCompletionPlan completionPlan = new FieldCompletionPlanner().plan(result, schemaReadResult.getSnapshot());
                System.out.println();
                System.out.println(ResultPrinter.format(completionPlan));
            }
        }
    }
}
