package com.aitest.plugin.core.agent;

import java.util.Map;

interface AgentTool {

    String getName();

    String getDescription();

    Map<String, Object> getParametersSchema();

    Object execute(Map<String, Object> arguments) throws Exception;
}
