package com.aitest.plugin.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.ui.content.ContentManager;

import javax.swing.Icon;
import javax.swing.JComponent;

public final class AiTestToolWindowFactory implements ToolWindowFactory {

    static final String TOOL_WINDOW_ID = "AI 测试";

    @Override
    public void createToolWindowContent(Project project, ToolWindow toolWindow) {
        AiTestToolWindowPanel panel = new AiTestToolWindowPanel(project);
        Content content = ContentFactory.getInstance().createContent(panel, "", false);
        toolWindow.getContentManager().addContent(content);
        toolWindow.setTitle(TOOL_WINDOW_ID);
        toolWindow.setStripeTitle(TOOL_WINDOW_ID);
    }

    static AiTestToolWindowPanel findPanel(ToolWindow toolWindow) {
        if (toolWindow == null) {
            return null;
        }
        ContentManager contentManager = toolWindow.getContentManager();
        if (contentManager == null) {
            return null;
        }
        for (Content content : contentManager.getContents()) {
            if (content == null) {
                continue;
            }
            JComponent component = content.getComponent();
            if (component instanceof AiTestToolWindowPanel) {
                return (AiTestToolWindowPanel) component;
            }
        }
        return null;
    }

    @Override
    public Icon getIcon() {
        return IconLoader.getIcon("/icons/ai-test-toolwindow.svg", AiTestToolWindowFactory.class);
    }

    @Override
    public boolean shouldBeAvailable(Project project) {
        return project.getBasePath() != null;
    }
}
