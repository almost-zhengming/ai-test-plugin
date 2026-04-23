package com.aitest.plugin.core;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.SchemaReadResult;

public final class AnalysisFormatter {

    private AnalysisFormatter() {
    }

    public static String format(ApiAnalysisResult result) {
        return ResultPrinter.format(result);
    }

    public static String format(DatasourceDetectionResult result) {
        return ResultPrinter.format(result);
    }

    public static String format(SchemaReadResult result) {
        return ResultPrinter.format(result);
    }

    public static String format(FieldCompletionPlan result) {
        return ResultPrinter.format(result);
    }
}
