package com.aitest.plugin.idea;

enum PluginStatus {
    PROJECT_PATH_MISSING(Category.GENERAL, Level.ERROR, true, "当前项目没有可用路径"),
    PARSING(Category.GENERAL, Level.INFO, false, "解析中..."),
    PARSE_COMPLETED(Category.GENERAL, Level.INFO, false, "解析完成"),
    PARSE_FAILED(Category.GENERAL, Level.ERROR, true, "解析失败"),
    LOCATING_ENDPOINT_PARSING(Category.GENERAL, Level.INFO, false, "正在解析并定位接口..."),
    LOCATING_ENDPOINT_REFRESHING(Category.GENERAL, Level.INFO, false, "正在刷新接口并定位..."),
    ENDPOINT_PENDING(Category.GENERAL, Level.WARN, false, "未匹配到接口，等待当前解析完成"),
    ENDPOINT_LOCATED(Category.GENERAL, Level.INFO, false, "已定位到接口"),
    ENDPOINT_NOT_FOUND(Category.GENERAL, Level.ERROR, true, "未匹配到接口"),
    ENDPOINT_OPERATION_RUNNING(Category.GENERAL, Level.WARN, true, "当前已有接口任务执行中，请等待完成"),
    ENDPOINT_REQUIRED(Category.REQUEST, Level.ERROR, true, "请先选择接口"),
    ANALYSIS_REQUIRED(Category.GENERAL, Level.ERROR, true, "请先解析项目"),

    SERVICE_UNAVAILABLE_FOR_AI(Category.SERVICE, Level.ERROR, true, "服务未启动，无法执行 AI 测试"),
    SERVICE_UNAVAILABLE_FOR_REQUEST(Category.SERVICE, Level.ERROR, true, "服务未启动，无法手工发送"),
    SERVICE_STATUS_UNKNOWN(Category.SERVICE, Level.WARN, false, "服务未检测"),
    SERVICE_STATUS_STARTING(Category.SERVICE, Level.WARN, false, "服务启动中"),
    SERVICE_STATUS_RUNNING(Category.SERVICE, Level.INFO, false, "服务运行中"),
    SERVICE_STATUS_STOPPED(Category.SERVICE, Level.ERROR, true, "服务未启动"),
    SERVICE_STATUS_UNCONFIGURED(Category.SERVICE, Level.WARN, true, "服务未配置"),
    SERVICE_HEALTHCHECK_PASSED(Category.SERVICE, Level.INFO, false, "服务健康检查通过"),
    SERVICE_ACTUATOR_AUTH(Category.SERVICE, Level.INFO, false, "服务可达，Actuator 需要鉴权"),
    SERVICE_ROOT_REACHABLE(Category.SERVICE, Level.INFO, false, "服务根路径可达"),
    SERVICE_BASE_URL_INVALID(Category.SERVICE, Level.ERROR, true, "Base URL 无法解析，请检查后重试"),
    SERVICE_TCP_FAILED(Category.SERVICE, Level.ERROR, true, "服务 TCP 检测失败"),
    SERVICE_PRECHECK_NOT_PASSED(Category.SERVICE, Level.ERROR, true, "服务预检未通过"),
    SERVICE_PRECHECKING(Category.SERVICE, Level.INFO, false, "服务预检中..."),
    SERVICE_PRECHECK_FAILED(Category.SERVICE, Level.ERROR, true, "服务预检失败"),
    SERVICE_PRECHECK_NO_RESULT(Category.SERVICE, Level.ERROR, true, "服务预检未返回结果"),
    SERVICE_RECHECKING(Category.SERVICE, Level.INFO, false, "服务重检中..."),
    ENDPOINT_OPERATION_STOPPING(Category.GENERAL, Level.WARN, false, "正在停止当前接口任务..."),

    BASE_URL_REQUIRED(Category.REQUEST, Level.ERROR, true, "请填写 Base URL"),
    REQUEST_DRAFT_INVALID(Category.REQUEST, Level.ERROR, true, "请求草稿有误"),
    REQUEST_RUNNING(Category.REQUEST, Level.INFO, false, "发送请求中..."),
    REQUEST_COMPLETED(Category.REQUEST, Level.INFO, false, "请求完成"),
    REQUEST_FAILED(Category.REQUEST, Level.ERROR, false, "请求失败"),
    JSON_INVALID(Category.REQUEST, Level.ERROR, true, "请求体不是合法 JSON"),

    CANCELLED(Category.GENERAL, Level.WARN, false, "已取消"),

    TEST_RUNNING(Category.AI, Level.INFO, false, "测试中..."),
    TEST_COMPLETED(Category.AI, Level.INFO, false, "测试完成"),
    TEST_FAILED(Category.AI, Level.ERROR, false, "测试失败"),
    AI_BASE_URL_REQUIRED(Category.AI, Level.ERROR, true, "请填写 AI Base URL"),
    AI_API_KEY_REQUIRED(Category.AI, Level.ERROR, true, "请填写 AI API Key"),
    AI_MODEL_REQUIRED(Category.AI, Level.ERROR, true, "请填写 AI Model"),
    AI_CONNECTION_TESTING(Category.AI, Level.INFO, false, "测试 AI 中..."),
    AI_CONNECTION_AVAILABLE(Category.AI, Level.INFO, false, "AI 可用"),
    AI_CONNECTION_FAILED(Category.AI, Level.ERROR, false, "AI 连接失败"),

    JDBC_URL_REQUIRED(Category.JDBC, Level.ERROR, true, "请填写 JDBC URL"),
    JDBC_DRIVER_REQUIRED(Category.JDBC, Level.ERROR, true, "请填写驱动类"),
    JDBC_CONNECTION_TESTING(Category.JDBC, Level.INFO, false, "测试 JDBC 中..."),
    JDBC_CONNECTION_AVAILABLE(Category.JDBC, Level.INFO, false, "JDBC 可用"),
    JDBC_CONNECTION_FAILED(Category.JDBC, Level.ERROR, false, "JDBC 连接失败"),

    SOURCE_NAVIGATION_FAILED(Category.NAVIGATION, Level.ERROR, false, "未定位到接口源码"),
    COPY_CONCLUSION_EMPTY(Category.COPY, Level.WARN, false, "暂无可复制结论"),
    COPY_EVIDENCE_EMPTY(Category.COPY, Level.WARN, false, "暂无可复制证据"),
    COPY_SQL_SELECTION_REQUIRED(Category.COPY, Level.WARN, false, "请先选中要复制的 SQL");

    enum Category {
        GENERAL,
        SERVICE,
        REQUEST,
        AI,
        JDBC,
        NAVIGATION,
        COPY
    }

    enum Level {
        INFO,
        WARN,
        ERROR
    }

    private final Category category;
    private final Level level;
    private final boolean blocking;
    private final String displayMessage;

    PluginStatus(Category category, Level level, boolean blocking, String displayMessage) {
        this.category = category == null ? Category.GENERAL : category;
        this.level = level == null ? Level.INFO : level;
        this.blocking = blocking;
        this.displayMessage = displayMessage == null ? "" : displayMessage;
    }

    Category category() {
        return category;
    }

    Level level() {
        return level;
    }

    boolean isBlocking() {
        return blocking;
    }

    boolean isNormal() {
        return level != Level.ERROR;
    }

    String displayMessage() {
        return displayMessage;
    }

    String formatMessage(String detail) {
        String normalized = detail == null ? "" : detail.trim();
        if (normalized.isEmpty()) {
            return displayMessage;
        }
        if (normalized.equals(displayMessage) || normalized.startsWith(displayMessage + ":")) {
            return normalized;
        }
        return displayMessage + ": " + normalized;
    }
}
