package com.aitest.plugin.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.StartupActivity;

public final class ServiceStatusStartupActivity implements StartupActivity.DumbAware {

    @Override
    public void runActivity(Project project) {
        if (project == null || project.isDisposed()) {
            return;
        }
        ServiceStatusTracker.getInstance(project);
    }
}
