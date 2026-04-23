package com.aitest.plugin.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;

final class AiTestToolWindowNavigator {

    private AiTestToolWindowNavigator() {
    }

    static void openAndSelectEndpoint(Project project, String sourceFile, String controllerClass, String methodName) {
        if (project == null) {
            return;
        }
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(AiTestToolWindowFactory.TOOL_WINDOW_ID);
        if (toolWindow == null) {
            return;
        }
        toolWindow.show();
        toolWindow.activate(new Runnable() {
            @Override
            public void run() {
                AiTestToolWindowPanel panel = AiTestToolWindowFactory.findPanel(toolWindow);
                if (panel != null) {
                    panel.revealEndpointBySource(sourceFile, controllerClass, methodName);
                }
            }
        }, true, true);
    }
}
