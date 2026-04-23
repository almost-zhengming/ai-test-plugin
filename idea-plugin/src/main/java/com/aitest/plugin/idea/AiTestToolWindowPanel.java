package com.aitest.plugin.idea;

import com.aitest.plugin.core.agent.AgentLogger;
import com.aitest.plugin.core.agent.EndpointTestAgent;
import com.aitest.plugin.core.agent.OpenAiCompatibleClient;
import com.aitest.plugin.core.http.HttpRequestExecutor;
import com.aitest.plugin.core.model.AgentFinding;
import com.aitest.plugin.core.model.AiAgentConfig;
import com.aitest.plugin.core.model.AiConnectionTestResult;
import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.ApiPackageNode;
import com.aitest.plugin.core.model.EndpointTestConfig;
import com.aitest.plugin.core.model.EndpointTestReport;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.EndpointTree;
import com.aitest.plugin.core.model.HttpTestRequest;
import com.aitest.plugin.core.model.HttpTestResponse;
import com.aitest.plugin.core.model.JdbcConnectionTestResult;
import com.aitest.plugin.core.model.ReadonlySqlResult;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.ReadonlySqlRequest;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.TableSchema;
import com.aitest.plugin.core.jdbc.JdbcReadonlyExecutor;
import com.intellij.icons.AllIcons;
import com.intellij.ui.SimpleColoredComponent;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.TableUtil;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.table.JBTable;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.progress.impl.BackgroundableProcessIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.DefaultCellEditor;
import javax.swing.AbstractCellEditor;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JPopupMenu;
import javax.swing.JToggleButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.JTree;
import javax.swing.JCheckBox;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TableModelEvent;
import javax.swing.event.TableModelListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import javax.swing.event.TreeSelectionEvent;
import javax.swing.event.TreeSelectionListener;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AiTestToolWindowPanel extends JPanel {

    private static final Logger IDEA_LOG = Logger.getInstance(AiTestToolWindowPanel.class);
    private static final String DEFAULT_BASE_URL = "http://127.0.0.1:8080";
    private static final String DEFAULT_GLOBAL_HEADERS = "Authorization: Bearer <token>";
    private static final String LEGACY_DEFAULT_GLOBAL_HEADERS = "Authorization: Bearer <token>\nX-Tenant-Id: demo";
    private static final Pattern PATH_VARIABLE_PATTERN = Pattern.compile("\\{([^}/]+)}");
    private static final Pattern TAG_NAME_PATTERN = Pattern.compile("@Tag\\((?s).*?name\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern TAG_DESCRIPTION_PATTERN = Pattern.compile("@Tag\\((?s).*?description\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern API_TAGS_PATTERN = Pattern.compile("@Api\\((?s).*?(?:tags|value)\\s*=\\s*\"([^\"]+)\"");
    private static final Color STATUS_WARN_COLOR = new Color(0xB26A00);
    private static final Color STATUS_ERROR_COLOR = new Color(0xC62828);
    private static final Color SERVICE_RUNNING_COLOR = new Color(0x2E7D32);
    private static final Color SERVICE_WARNING_COLOR = new Color(0xEF6C00);
    private static final Color SERVICE_STOPPED_COLOR = new Color(0xC62828);
    private static final String EMPTY_RESPONSE_TEXT = "";
    private static final String EMPTY_RESPONSE_HINT_TEXT = "等待手工请求或 AI 测试产生响应。";
    private static final String EMPTY_AI_TEXT = "等待 AI 测试。";
    private static final String EMPTY_SQL_HISTORY_TEXT = "等待 AI 测试产生 SQL。";
    private static final String EMPTY_ENDPOINT_LOG_TEXT = "等待 AI 测试。";
    private static final String EMPTY_GENERAL_LOG_TEXT = "等待解析项目。";

    private final Project project;
    private final JComboBox<IdeaAnalysisMode> modeComboBox;
    private final JTextField jdbcUrlField;
    private final JTextField usernameField;
    private final JPasswordField passwordField;
    private final JTextField driverClassField;
    private final JTextField baseUrlField;
    private final JLabel inferredBaseUrlLabel;
    private final JTextArea globalHeadersArea;
    private final JTextField aiBaseUrlField;
    private final JPasswordField aiApiKeyField;
    private final JTextField aiModelField;
    private final JButton parseButton;
    private final JButton startTestButton;
    private final JButton stopTestButton;
    private final JButton sendRequestButton;
    private final JButton testAiButton;
    private final JButton testJdbcButton;
    private final JButton refreshDatasourceButton;
    private final JButton settingsButton;
    private final JButton clearLogButton;
    private final JButton recheckServiceButton;
    private final JButton copyResponseButton;
    private final JButton downloadResponseButton;
    private final JButton copyAiConclusionButton;
    private final JButton copyAiEvidenceButton;
    private final JButton copySqlHistoryButton;
    private final JButton copySelectedSqlButton;
    private final JLabel statusLabel;
    private final JLabel serviceStateLabel;
    private final JTree apiTree;
    private final JTextField endpointSearchField;
    private final JComboBox<ModuleFilterMode> moduleFilterComboBox;
    private final JButton refreshTreeButton;
    private final JButton collapseTreeButton;
    private final JButton expandTreeButton;
    private final JButton treeOptionsButton;
    private EndpointResultFilterMode endpointResultFilterMode = EndpointResultFilterMode.ALL;
    private final JTextField requestMethodField;
    private final JTextField requestPathField;
    private final JLabel endpointTitleLabel;
    private final JLabel endpointSubtitleLabel;
    private final JLabel endpointSourceLabel;
    private final JLabel resultStatusSummaryLabel;
    private final JLabel resultHttpSummaryLabel;
    private final JLabel resultAiSummaryLabel;
    private final JLabel responseStatusBadgeLabel;
    private final JLabel responseTypeBadgeLabel;
    private final JLabel responseSizeBadgeLabel;
    private final JPanel resultStatusBadgePanel;
    private final JPanel resultHttpBadgePanel;
    private final JPanel resultAiBadgePanel;
    private final JPanel responseStatusBadgePanel;
    private final JPanel responseTypeBadgePanel;
    private final JPanel responseSizeBadgePanel;
    private final RequestKeyValueTableEditor requestHeadersEditor;
    private final RequestKeyValueTableEditor requestQueryParamsEditor;
    private final RequestKeyValueTableEditor requestPathParamsEditor;
    private final RequestKeyValueTableEditor requestFormDataEditor;
    private final RequestKeyValueTableEditor requestFormUrlEncodedEditor;
    private final JTextArea requestBodyArea;
    private final JTextArea requestXmlBodyArea;
    private final JTextArea requestRawBodyArea;
    private final JPanel requestBodyCardPanel;
    private final CardLayout requestBodyCardLayout;
    private final JToggleButton requestBodyNoneButton;
    private final JToggleButton requestBodyFormDataButton;
    private final JToggleButton requestBodyFormUrlEncodedButton;
    private final JToggleButton requestBodyJsonButton;
    private final JToggleButton requestBodyXmlButton;
    private final JToggleButton requestBodyRawButton;
    private final JButton syncPathParamsButton;
    private final JButton aiQueryDraftButton;
    private final JButton aiBodyDraftButton;
    private final JButton fullBodyDraftButton;
    private final JButton formatBodyButton;
    private final JTextArea endpointDetailArea;
    private final JTextArea responseArea;
    private final JTextArea aiConclusionArea;
    private final JTextArea aiEvidenceArea;
    private final JTextArea sqlHistoryArea;
    private final JTextArea logArea;
    private final JTextArea moduleTestLogArea;
    private final JTextArea moduleTestStepDetailArea;
    private final JTextArea moduleTestBindingArea;
    private final JTextArea moduleTestAvailableValuesArea;
    private final JTabbedPane requestEditorTabs;
    private final JTabbedPane resultTabs;
    private final JTabbedPane workbenchTabs;
    private final SimpleColoredComponent[] requestEditorTabLabels;
    private final JComboBox<ModuleTestScopeMode> moduleTestScopeComboBox;
    private final JLabel moduleTestSelectionLabel;
    private final JLabel moduleTestPlanSummaryLabel;
    private final JButton moduleTestPlanButton;
    private final JButton moduleTestAiPlanButton;
    private final JButton moduleTestRunButton;
    private final JButton moduleTestRetryButton;
    private final JButton moduleTestResumeButton;
    private final JButton moduleTestMoveUpButton;
    private final JButton moduleTestMoveDownButton;
    private final JButton moduleTestResetButton;
    private final JBTable moduleTestPlanTable;
    private final ModuleTestPlanTableModel moduleTestPlanTableModel;
    private final PluginSettingsService settingsService;
    private final PluginFileLogger fileLogger;
    private final ServiceStatusTracker serviceStatusTracker;

    private IdeaProjectAnalysis latestAnalysis;
    private ApiEndpoint selectedEndpoint;
    private boolean loadingSettings;
    private boolean loadingRequestDraft;
    private boolean autoParseTriggered;
    private boolean uiLogEmpty = true;
    private boolean requestEditorTabTitleRefreshQueued;
    private boolean requestEditorTabTitleRefreshRunning;
    private boolean loadingModuleTestBinding;
    private boolean showPackageNodes;
    private String lastSuggestedBaseUrl = "";
    private EndpointTestReport latestAiReport;
    private boolean serviceAvailable;
    private boolean endpointActionsAvailable = true;
    private boolean aiDraftGenerationRunning;
    private final Map<String, RequestEditorState> requestDraftsByEndpoint = new LinkedHashMap<String, RequestEditorState>();
    private final Map<String, EndpointResultState> resultStateByEndpoint = new LinkedHashMap<String, EndpointResultState>();
    private final Map<String, EndpointContextMemory> contextMemoryByEndpoint = new LinkedHashMap<String, EndpointContextMemory>();
    private final Map<String, String> endpointReuseSignatureByEndpoint = new LinkedHashMap<String, String>();
    private final Map<String, Long> endpointRunWatermarks = new LinkedHashMap<String, Long>();
    private final EnumSet<RequestEditorField> pendingRequestDraftFields = EnumSet.noneOf(RequestEditorField.class);
    private final Map<String, String> controllerSwaggerNameCache = new LinkedHashMap<String, String>();
    private Map<String, String> lastKnownGlobalHeaders = new LinkedHashMap<String, String>();
    private final Timer requestDraftSaveTimer;
    private PendingEndpointSelection pendingEndpointSelection;
    private String generalLogText = EMPTY_GENERAL_LOG_TEXT;
    private ModuleTestSelectionContext moduleTestSelectionContext = ModuleTestSelectionContext.empty();
    private ModuleTestPlan moduleTestPlan;
    private volatile String activeOperationEndpointId;
    private volatile long activeOperationRunId;
    private volatile ProgressIndicator activeOperationIndicator;
    private volatile boolean activeOperationStopRequested;
    private volatile Thread activeOperationThread;
    private long operationSequence;

    AiTestToolWindowPanel(Project project) {
        super(new BorderLayout(0, 12));
        this.project = project;
        this.settingsService = PluginSettingsService.getInstance(project);
        this.fileLogger = PluginFileLogger.create(project);
        this.serviceStatusTracker = ServiceStatusTracker.getInstance(project);

        modeComboBox = new JComboBox<IdeaAnalysisMode>(IdeaAnalysisMode.values());
        jdbcUrlField = new JTextField("jdbc:postgresql://host:5432/db?currentSchema=public");
        usernameField = new JTextField("postgres");
        passwordField = new JPasswordField();
        driverClassField = new JTextField("org.postgresql.Driver");
        baseUrlField = new JTextField(DEFAULT_BASE_URL);
        inferredBaseUrlLabel = new JLabel("推断值: 等待解析项目");
        globalHeadersArea = new JTextArea(4, 24);
        aiBaseUrlField = new JTextField("https://api.openai.com/v1");
        aiApiKeyField = new JPasswordField();
        aiModelField = new JTextField("gpt-4.1");
        parseButton = new JButton("解析项目");
        startTestButton = new JButton("AI 测试");
        stopTestButton = new JButton("停止");
        sendRequestButton = new JButton("发送请求");
        testAiButton = new JButton("测试 AI");
        testJdbcButton = new JButton("测试 JDBC");
        refreshDatasourceButton = new JButton("重读库结构");
        refreshDatasourceButton.setToolTipText("重读库结构（清除当前数据源缓存并重新解析）");
        settingsButton = new JButton("设置");
        clearLogButton = new JButton("清空日志");
        recheckServiceButton = new JButton("重检服务");
        copyResponseButton = new JButton("复制响应");
        downloadResponseButton = new JButton("下载响应");
        copyAiConclusionButton = new JButton("复制结论");
        copyAiEvidenceButton = new JButton("复制证据");
        copySqlHistoryButton = new JButton("复制 SQL");
        copySelectedSqlButton = new JButton("复制选中 SQL");
        statusLabel = new JLabel("就绪");
        serviceStateLabel = new JLabel();
        apiTree = new JTree(new DefaultMutableTreeNode("请先解析项目"));
        endpointSearchField = new JTextField();
        moduleFilterComboBox = new JComboBox<ModuleFilterMode>(ModuleFilterMode.values());
        refreshTreeButton = createTreeToolbarButton(AllIcons.Actions.Refresh, "刷新接口树");
        collapseTreeButton = createTreeToolbarButton(AllIcons.Actions.Collapseall, "折叠所有节点");
        expandTreeButton = createTreeToolbarButton(AllIcons.Actions.Expandall, "展开所有节点");
        treeOptionsButton = createTreeToolbarButton(AllIcons.Actions.More, "更多选项");
        requestMethodField = createReadonlyMetaTextField(false);
        requestPathField = createReadonlyMetaTextField(true);
        endpointTitleLabel = new JLabel("未选择接口");
        endpointSubtitleLabel = new JLabel("请从左侧接口树选择一个端点");
        endpointSourceLabel = new JLabel("源码: -");
        resultStatusSummaryLabel = new JLabel("未执行");
        resultHttpSummaryLabel = new JLabel("尚无响应");
        resultAiSummaryLabel = new JLabel("AI 未执行");
        responseStatusBadgeLabel = new JLabel("—");
        responseTypeBadgeLabel = new JLabel("—");
        responseSizeBadgeLabel = new JLabel("—");
        resultStatusBadgePanel = createSummaryBadgePanel("执行", resultStatusSummaryLabel);
        resultHttpBadgePanel = createSummaryBadgePanel("HTTP", resultHttpSummaryLabel);
        resultAiBadgePanel = createSummaryBadgePanel("AI", resultAiSummaryLabel);
        responseStatusBadgePanel = createSummaryBadgePanel("状态", responseStatusBadgeLabel);
        responseTypeBadgePanel = createSummaryBadgePanel("类型", responseTypeBadgeLabel);
        responseSizeBadgePanel = createSummaryBadgePanel("大小", responseSizeBadgeLabel);
        requestHeadersEditor = new RequestKeyValueTableEditor(false);
        requestQueryParamsEditor = new RequestKeyValueTableEditor(false);
        requestPathParamsEditor = new RequestKeyValueTableEditor(false);
        requestFormDataEditor = new RequestKeyValueTableEditor(true);
        requestFormUrlEncodedEditor = new RequestKeyValueTableEditor(false);
        requestBodyArea = new JTextArea();
        requestXmlBodyArea = new JTextArea();
        requestRawBodyArea = new JTextArea();
        requestBodyCardLayout = new CardLayout();
        requestBodyCardPanel = new JPanel(requestBodyCardLayout);
        requestBodyNoneButton = new JToggleButton("None");
        requestBodyFormDataButton = new JToggleButton("form-data");
        requestBodyFormUrlEncodedButton = new JToggleButton("form-url");
        requestBodyJsonButton = new JToggleButton("JSON");
        requestBodyXmlButton = new JToggleButton("XML");
        requestBodyRawButton = new JToggleButton("Raw");
        syncPathParamsButton = createEditorIconButton(AllIcons.Actions.Refresh, "根据路径模板同步路径参数", event -> syncPathParamsFromTemplate());
        aiQueryDraftButton = createEditorIconButton(AllIcons.Actions.IntentionBulb, "AI 生成参数", event -> generateAiQueryDraft());
        aiBodyDraftButton = createEditorIconButton(AllIcons.Actions.IntentionBulb, "AI 生成请求体", event -> generateAiBodyDraft());
        fullBodyDraftButton = createEditorIconButton(AllIcons.Actions.Refresh, "生成完整请求体草稿", event -> applyBodyDraft(true));
        formatBodyButton = createEditorIconButton(AllIcons.Actions.ReformatCode, "格式化当前请求体", event -> formatCurrentBodyEditor());
        requestDraftSaveTimer = new Timer(500, event -> flushPendingRequestDraft());
        endpointDetailArea = new JTextArea();
        responseArea = new JTextArea();
        aiConclusionArea = new JTextArea();
        aiEvidenceArea = new JTextArea();
        sqlHistoryArea = new JTextArea();
        logArea = new JTextArea();
        moduleTestLogArea = new JTextArea();
        moduleTestStepDetailArea = new JTextArea();
        moduleTestBindingArea = new JTextArea();
        moduleTestAvailableValuesArea = new JTextArea();
        requestEditorTabs = new JTabbedPane();
        resultTabs = new JTabbedPane();
        workbenchTabs = new JTabbedPane();
        requestEditorTabLabels = new SimpleColoredComponent[4];
        moduleTestScopeComboBox = new JComboBox<ModuleTestScopeMode>(ModuleTestScopeMode.values());
        moduleTestSelectionLabel = new JLabel("未选择模块或控制器");
        moduleTestPlanSummaryLabel = new JLabel("先从左侧选择控制器或模块，再生成计划");
        moduleTestPlanButton = new JButton("生成计划");
        moduleTestAiPlanButton = new JButton("AI 调整顺序");
        moduleTestRunButton = new JButton("开始模块测试");
        moduleTestRetryButton = new JButton("仅重试当前步");
        moduleTestResumeButton = new JButton("从当前步继续");
        moduleTestMoveUpButton = new JButton("上移");
        moduleTestMoveDownButton = new JButton("下移");
        moduleTestResetButton = new JButton("清空计划");
        moduleTestPlanTableModel = new ModuleTestPlanTableModel();
        moduleTestPlanTable = new JBTable(moduleTestPlanTableModel);
        resultTabs.addChangeListener(event -> rememberSelectedResultTab());

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenterPanel(), BorderLayout.CENTER);

        applyButtonPresentation(parseButton, AllIcons.Actions.Refresh, false);
        applyButtonPresentation(startTestButton, AllIcons.Actions.Execute, false);
        applyButtonPresentation(stopTestButton, AllIcons.Actions.Suspend, false);
        applyButtonPresentation(sendRequestButton, AllIcons.Actions.Execute, false);
        applyButtonPresentation(refreshDatasourceButton, AllIcons.Nodes.DataTables, false);
        applyButtonPresentation(settingsButton, AllIcons.General.GearPlain, true);
        applyButtonPresentation(recheckServiceButton, AllIcons.Actions.ForceRefresh, true);
        applyButtonPresentation(copyResponseButton, AllIcons.Actions.Copy, true);
        applyButtonPresentation(downloadResponseButton, AllIcons.Actions.MenuSaveall, true);
        applyButtonPresentation(copyAiConclusionButton, AllIcons.Actions.Copy, true);
        applyButtonPresentation(copyAiEvidenceButton, AllIcons.Actions.Copy, true);
        applyButtonPresentation(copySqlHistoryButton, AllIcons.Actions.Copy, true);
        applyButtonPresentation(copySelectedSqlButton, AllIcons.Actions.Copy, true);
        applyButtonPresentation(testAiButton, AllIcons.Actions.Execute, true);
        applyButtonPresentation(testJdbcButton, AllIcons.Actions.Execute, true);
        applyButtonPresentation(clearLogButton, AllIcons.Actions.GC, true);
        configureSearchField(endpointSearchField, "搜索路径、控制器、Swagger");
        configureTopToolbarButton(parseButton);
        configureTopToolbarButton(startTestButton);
        configureTopToolbarButton(stopTestButton);
        configureTopToolbarButton(refreshDatasourceButton);
        configureTopToolbarButton(settingsButton);
        configureTopToolbarButton(recheckServiceButton);

        configureActionButton(parseButton, false);
        configureActionButton(startTestButton, false);
        configureActionButton(stopTestButton, false);
        configureActionButton(sendRequestButton, false);
        configureActionButton(refreshDatasourceButton, false);
        configureActionButton(settingsButton, true);
        configureActionButton(recheckServiceButton, true);
        configureActionButton(copyResponseButton, true);
        configureActionButton(downloadResponseButton, true);
        configureActionButton(copyAiConclusionButton, true);
        configureActionButton(copyAiEvidenceButton, true);
        configureActionButton(copySqlHistoryButton, true);
        configureActionButton(copySelectedSqlButton, true);
        configureActionButton(testAiButton, true);
        configureActionButton(testJdbcButton, true);
        configureActionButton(clearLogButton, true);

        modeComboBox.addActionListener(event -> updateFieldState());
        modeComboBox.addActionListener(event -> persistSettings());
        parseButton.addActionListener(event -> parseProject());
        startTestButton.addActionListener(event -> startTest());
        stopTestButton.addActionListener(event -> stopActiveOperation());
        sendRequestButton.addActionListener(event -> sendManualRequest());
        testAiButton.addActionListener(event -> testAiConnection());
        testJdbcButton.addActionListener(event -> testJdbcConnection());
        refreshDatasourceButton.addActionListener(event -> refreshCurrentDatasourceCache());
        settingsButton.addActionListener(event -> openSettingsDialog());
        clearLogButton.addActionListener(event -> clearUiLog());
        recheckServiceButton.addActionListener(event -> recheckServiceStatus());
        copyResponseButton.addActionListener(event -> copyResponseText());
        downloadResponseButton.addActionListener(event -> downloadResponseBody());
        copyAiConclusionButton.addActionListener(event -> copyAiConclusion());
        copyAiEvidenceButton.addActionListener(event -> copyAiEvidence());
        copySqlHistoryButton.addActionListener(event -> copySqlHistory());
        copySelectedSqlButton.addActionListener(event -> copySelectedSql());
        apiTree.addTreeSelectionListener(new TreeSelectionListener() {
            @Override
            public void valueChanged(TreeSelectionEvent event) {
                onTreeSelectionChanged(event);
            }
        });
        apiTree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event) || event.getClickCount() != 2) {
                    return;
                }
                TreePath path = apiTree.getPathForLocation(event.getX(), event.getY());
                if (path != null) {
                    navigateFromTreePath(path);
                }
            }
        });
        refreshTreeButton.addActionListener(event -> parseProject());
        collapseTreeButton.addActionListener(event -> collapseAllTreeRows());
        expandTreeButton.addActionListener(event -> expandAllTreeRows());
        treeOptionsButton.addActionListener(event -> showTreeOptionsMenu());

        apiTree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        apiTree.setRootVisible(false);
        apiTree.setShowsRootHandles(true);
        apiTree.setRowHeight(0);
        apiTree.setCellRenderer(new ApiTreeCellRenderer());
        endpointSearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                applyEndpointSearch();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                applyEndpointSearch();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                applyEndpointSearch();
            }
        });
        moduleFilterComboBox.addActionListener(event -> applyEndpointSearch());

        moduleFilterComboBox.setSelectedItem(ModuleFilterMode.ALL_MODULES);
        moduleFilterComboBox.setEnabled(false);
        requestDraftSaveTimer.setRepeats(false);
        requestMethodField.setFont(requestMethodField.getFont().deriveFont(Font.BOLD));
        requestPathField.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        refreshRequestMetaFieldStyles();
        requestPathParamsEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
        requestQueryParamsEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
        requestHeadersEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
        requestFormDataEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
        requestFormUrlEncodedEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
        configureEditorArea(requestBodyArea, "{}");
        configureEditorArea(requestXmlBodyArea, "");
        configureEditorArea(requestRawBodyArea, "");
        installRequestBodyModeControls();
        requestBodyCardPanel.add(new JPanel(), RequestBodyMode.NONE.name());
        requestBodyCardPanel.add(requestFormDataEditor.getComponent(), RequestBodyMode.FORM_DATA.name());
        requestBodyCardPanel.add(requestFormUrlEncodedEditor.getComponent(), RequestBodyMode.X_WWW_FORM_URLENCODED.name());
        requestBodyCardPanel.add(buildEditorTab(requestBodyArea), RequestBodyMode.JSON.name());
        requestBodyCardPanel.add(buildEditorTab(requestXmlBodyArea), RequestBodyMode.XML.name());
        requestBodyCardPanel.add(buildEditorTab(requestRawBodyArea), RequestBodyMode.RAW.name());
        setRequestBodyMode(RequestBodyMode.JSON, false);

        endpointDetailArea.setEditable(false);
        endpointDetailArea.setLineWrap(true);
        endpointDetailArea.setWrapStyleWord(true);
        endpointDetailArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        endpointDetailArea.setText("请选择左侧接口。");
        endpointTitleLabel.setFont(endpointTitleLabel.getFont().deriveFont(Font.BOLD, endpointTitleLabel.getFont().getSize2D() + 1.0f));
        endpointSubtitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        endpointSourceLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        endpointSourceLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        resultStatusSummaryLabel.setFont(resultStatusSummaryLabel.getFont().deriveFont(Font.BOLD));
        resultHttpSummaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        resultAiSummaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        responseArea.setEditable(false);
        responseArea.setLineWrap(true);
        responseArea.setWrapStyleWord(true);
        responseArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        responseArea.setText(EMPTY_RESPONSE_TEXT);

        aiConclusionArea.setEditable(false);
        aiConclusionArea.setLineWrap(true);
        aiConclusionArea.setWrapStyleWord(true);
        aiConclusionArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        aiConclusionArea.setText(EMPTY_AI_TEXT);

        aiEvidenceArea.setEditable(false);
        aiEvidenceArea.setLineWrap(true);
        aiEvidenceArea.setWrapStyleWord(true);
        aiEvidenceArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        aiEvidenceArea.setText(EMPTY_AI_TEXT);

        sqlHistoryArea.setEditable(false);
        sqlHistoryArea.setLineWrap(true);
        sqlHistoryArea.setWrapStyleWord(true);
        sqlHistoryArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        sqlHistoryArea.setText(EMPTY_SQL_HISTORY_TEXT);

        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setText(EMPTY_GENERAL_LOG_TEXT);
        moduleTestLogArea.setEditable(false);
        moduleTestLogArea.setLineWrap(true);
        moduleTestLogArea.setWrapStyleWord(true);
        moduleTestLogArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        moduleTestLogArea.setText("等待生成模块测试计划。");
        moduleTestStepDetailArea.setEditable(false);
        moduleTestStepDetailArea.setLineWrap(true);
        moduleTestStepDetailArea.setWrapStyleWord(true);
        moduleTestStepDetailArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        moduleTestStepDetailArea.setText("选择计划步骤后，这里会显示排序原因与执行摘要。");
        moduleTestBindingArea.setEditable(true);
        moduleTestBindingArea.setLineWrap(false);
        moduleTestBindingArea.setWrapStyleWord(false);
        moduleTestBindingArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        moduleTestBindingArea.setText(defaultModuleTestBindingEditorText());
        moduleTestAvailableValuesArea.setEditable(false);
        moduleTestAvailableValuesArea.setLineWrap(false);
        moduleTestAvailableValuesArea.setWrapStyleWord(false);
        moduleTestAvailableValuesArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        moduleTestAvailableValuesArea.setText("选择计划步骤后，这里会展示前序步骤产出的可引用变量。");
        moduleTestAvailableValuesArea.setToolTipText("双击“推荐映射”中的一行，可直接插入到变量映射");
        moduleTestSelectionLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        moduleTestPlanSummaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        configureActionButton(moduleTestPlanButton, false);
        configureActionButton(moduleTestAiPlanButton, false);
        configureActionButton(moduleTestRunButton, false);
        configureActionButton(moduleTestRetryButton, false);
        configureActionButton(moduleTestResumeButton, false);
        configureActionButton(moduleTestMoveUpButton, true);
        configureActionButton(moduleTestMoveDownButton, true);
        configureActionButton(moduleTestResetButton, true);
        applyButtonPresentation(moduleTestPlanButton, AllIcons.Actions.Refresh, false);
        applyButtonPresentation(moduleTestAiPlanButton, AllIcons.Actions.IntentionBulb, false);
        applyButtonPresentation(moduleTestRunButton, AllIcons.Actions.Execute, false);
        applyButtonPresentation(moduleTestRetryButton, AllIcons.Actions.ForceRefresh, false);
        applyButtonPresentation(moduleTestResumeButton, AllIcons.Actions.Execute, false);
        applyButtonPresentation(moduleTestMoveUpButton, AllIcons.Actions.MoveUp, true);
        applyButtonPresentation(moduleTestMoveDownButton, AllIcons.Actions.MoveDown, true);
        applyButtonPresentation(moduleTestResetButton, AllIcons.Actions.GC, true);
        moduleTestScopeComboBox.addActionListener(event -> refreshModuleTestSelectionUi());
        moduleTestPlanButton.addActionListener(event -> generateModuleTestPlan());
        moduleTestAiPlanButton.addActionListener(event -> refineModuleTestPlanWithAi());
        moduleTestRunButton.addActionListener(event -> startModuleTestPlan());
        moduleTestRetryButton.addActionListener(event -> retrySelectedModuleTestStepOnly());
        moduleTestResumeButton.addActionListener(event -> resumeModuleTestPlanFromSelection());
        moduleTestMoveUpButton.addActionListener(event -> moveSelectedModuleTestStep(-1));
        moduleTestMoveDownButton.addActionListener(event -> moveSelectedModuleTestStep(1));
        moduleTestResetButton.addActionListener(event -> clearModuleTestPlan());
        moduleTestPlanTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        moduleTestPlanTable.setRowHeight(28);
        moduleTestPlanTable.setShowGrid(false);
        moduleTestPlanTable.setIntercellSpacing(new Dimension(0, 0));
        moduleTestPlanTable.setFillsViewportHeight(true);
        moduleTestPlanTable.getTableHeader().setReorderingAllowed(false);
        moduleTestPlanTable.setDragEnabled(true);
        moduleTestPlanTable.setDropMode(javax.swing.DropMode.INSERT_ROWS);
        moduleTestPlanTable.setTransferHandler(new ModulePlanTableTransferHandler());
        moduleTestPlanTable.getEmptyText().setText("从左侧选择控制器或模块后，点击“生成计划”");
        moduleTestPlanTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateModuleTestStepDetail();
                refreshModuleTestBindingEditor();
                refreshModuleTestAvailableValuesArea();
                updateModuleTestActionButtons();
            }
        });
        moduleTestBindingArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                persistSelectedModuleTestBinding();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                persistSelectedModuleTestBinding();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                persistSelectedModuleTestBinding();
            }
        });
        moduleTestAvailableValuesArea.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() >= 2) {
                    insertSuggestedModuleBindingFromAvailableValues(event);
                }
            }
        });
        uiLogEmpty = false;
        copyResponseButton.setEnabled(false);
        downloadResponseButton.setEnabled(false);
        copyAiConclusionButton.setEnabled(false);
        copyAiEvidenceButton.setEnabled(false);
        copySqlHistoryButton.setEnabled(false);
        copySelectedSqlButton.setEnabled(false);

        globalHeadersArea.setLineWrap(true);
        globalHeadersArea.setWrapStyleWord(true);
        globalHeadersArea.setText(DEFAULT_GLOBAL_HEADERS);
        requestPathParamsEditor.setChangeListener(new Runnable() {
            @Override
            public void run() {
                schedulePersistRequestDraft(RequestEditorField.PATH_PARAMS);
            }
        });
        requestQueryParamsEditor.setChangeListener(new Runnable() {
            @Override
            public void run() {
                schedulePersistRequestDraft(RequestEditorField.QUERY_PARAMS);
            }
        });
        requestHeadersEditor.setChangeListener(new Runnable() {
            @Override
            public void run() {
                schedulePersistRequestDraft(RequestEditorField.HEADERS);
            }
        });
        requestFormDataEditor.setChangeListener(new Runnable() {
            @Override
            public void run() {
                schedulePersistRequestDraft(RequestEditorField.BODY);
            }
        });
        requestFormUrlEncodedEditor.setChangeListener(new Runnable() {
            @Override
            public void run() {
                schedulePersistRequestDraft(RequestEditorField.BODY);
            }
        });
        installRequestDraftListener(requestBodyArea, RequestEditorField.BODY);
        installRequestDraftListener(requestXmlBodyArea, RequestEditorField.BODY);
        installRequestDraftListener(requestRawBodyArea, RequestEditorField.BODY);

        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        startTestButton.setEnabled(false);
        stopTestButton.setEnabled(false);
        sendRequestButton.setEnabled(false);
        moduleTestRunButton.setEnabled(false);
        updateServiceState(PluginStatus.SERVICE_STATUS_UNKNOWN, "");
        installPersistenceListeners();
        applySavedSettings();
        lastKnownGlobalHeaders = new LinkedHashMap<String, String>(currentGlobalHeaders());
        project.getMessageBus().connect().subscribe(ServiceStatusTracker.TOPIC, new ServiceStatusTracker.Listener() {
            @Override
            public void statusChanged(ServiceStatusTracker.Snapshot snapshot) {
                applyTrackedServiceSnapshot(snapshot);
            }
        });
        applyTrackedServiceSnapshot(serviceStatusTracker.getSnapshot());
        updateFieldState();
        fileLogger.appendPlugin("插件初始化完成");
        fileLogger.appendAi("========== AI 交互日志会话开始 ==========");
        if (fileLogger.getPluginLogPath() != null) {
            appendLog("提示: 独立日志已写入 " + fileLogger.getPluginLogPath()
                + "，AI 交互日志: " + fileLogger.getAiInteractionLogPath());
        }
        triggerAutoParse();
    }

    private void rememberSelectedResultTab() {
        if (selectedEndpoint == null) {
            return;
        }
        EndpointResultState state = getOrCreateResultState(selectedEndpoint.getEndpointId());
        state.selectedTabIndex = resultTabs.getSelectedIndex();
    }

    private JComponent buildTopPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(0, 0, 8, 0)
        ));

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        actionPanel.add(parseButton);
        actionPanel.add(startTestButton);
        actionPanel.add(stopTestButton);
        actionPanel.add(createToolbarSpacer());
        actionPanel.add(refreshDatasourceButton);
        actionPanel.add(settingsButton);

        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        statusPanel.add(recheckServiceButton);
        statusPanel.add(buildHeaderBadge("状态", statusLabel));
        statusPanel.add(buildHeaderBadge("服务", serviceStateLabel));

        panel.add(actionPanel, BorderLayout.WEST);
        panel.add(statusPanel, BorderLayout.EAST);
        return panel;
    }

    private JComponent buildCenterPanel() {
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildTreePanel(), buildRightPanel());
        splitPane.setResizeWeight(0.33d);
        splitPane.setDividerLocation(320);
        splitPane.setPreferredSize(new Dimension(980, 640));
        configureSplitPane(splitPane);
        return splitPane;
    }

    private JComponent buildTreePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel searchPanel = new JPanel(new BorderLayout(4, 0));
        JPanel treeActionsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        treeActionsPanel.add(refreshTreeButton);
        treeActionsPanel.add(collapseTreeButton);
        treeActionsPanel.add(expandTreeButton);
        treeActionsPanel.add(treeOptionsButton);
        searchPanel.add(endpointSearchField, BorderLayout.CENTER);
        searchPanel.add(treeActionsPanel, BorderLayout.EAST);
        panel.add(searchPanel, BorderLayout.NORTH);

        JScrollPane scrollPane = new JScrollPane(apiTree);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        panel.add(scrollPane, BorderLayout.CENTER);
        return buildSectionPanel("接口目录", "搜索、筛选并定位项目中的端点", null, panel);
    }

    private JButton createTreeToolbarButton(javax.swing.Icon icon, String tooltip) {
        JButton button = new JButton(icon);
        button.setFocusable(false);
        button.setPreferredSize(new Dimension(28, 28));
        button.setToolTipText(tooltip);
        return button;
    }

    private void configureSearchField(JTextField field, String placeholder) {
        if (field == null) {
            return;
        }
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.putClientProperty("JTextField.showClearButton", Boolean.TRUE);
        field.setToolTipText(placeholder);
        field.setColumns(18);
        field.setMargin(new Insets(3, 6, 3, 6));
    }

    private void showTreeOptionsMenu() {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem appModulesItem = new JMenuItem("应用模块");
        appModulesItem.setEnabled(moduleFilterComboBox.isEnabled());
        if (moduleFilterComboBox.isEnabled() && moduleFilterComboBox.getSelectedItem() == ModuleFilterMode.APPLICATION_MODULES) {
            appModulesItem.setText("应用模块  ✓");
        }
        appModulesItem.addActionListener(event -> moduleFilterComboBox.setSelectedItem(ModuleFilterMode.APPLICATION_MODULES));
        menu.add(appModulesItem);

        JMenuItem allModulesItem = new JMenuItem("全部模块");
        if (moduleFilterComboBox.getSelectedItem() == ModuleFilterMode.ALL_MODULES) {
            allModulesItem.setText("全部模块  ✓");
        }
        allModulesItem.addActionListener(event -> moduleFilterComboBox.setSelectedItem(ModuleFilterMode.ALL_MODULES));
        menu.add(allModulesItem);

        menu.addSeparator();

        JMenuItem packageLayerItem = new JMenuItem(showPackageNodes ? "显示包层级  ✓" : "显示包层级");
        packageLayerItem.addActionListener(event -> {
            showPackageNodes = !showPackageNodes;
            rebuildTree(latestAnalysis == null ? null : latestAnalysis.getApiAnalysisResult());
        });
        menu.add(packageLayerItem);

        menu.addSeparator();

        for (final EndpointResultFilterMode mode : EndpointResultFilterMode.values()) {
            JMenuItem item = new JMenuItem(mode == endpointResultFilterMode ? mode.label + "  ✓" : mode.label);
            item.addActionListener(event -> {
                endpointResultFilterMode = mode;
                rebuildTree(latestAnalysis == null ? null : latestAnalysis.getApiAnalysisResult());
            });
            menu.add(item);
        }

        menu.show(treeOptionsButton, 0, treeOptionsButton.getHeight());
    }

    private JComponent buildRightPanel() {
        workbenchTabs.removeAll();
        workbenchTabs.addTab("单接口测试", buildSingleEndpointWorkbenchPanel());
        workbenchTabs.addTab("自动模块测试", buildModuleTestWorkbenchPanel());
        workbenchTabs.setIconAt(0, AllIcons.Actions.Execute);
        workbenchTabs.setIconAt(1, AllIcons.Nodes.Module);
        return workbenchTabs;
    }

    private JComponent buildSingleEndpointWorkbenchPanel() {
        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, buildRequestDraftPanel(), buildResultPanel());
        splitPane.setResizeWeight(0.42d);
        splitPane.setDividerLocation(300);
        configureSplitPane(splitPane);
        return splitPane;
    }

    private void configureSplitPane(JSplitPane splitPane) {
        if (splitPane == null) {
            return;
        }
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setContinuousLayout(true);
        splitPane.setDividerSize(6);
        splitPane.setOpaque(false);
        if (splitPane.getUI() instanceof BasicSplitPaneUI) {
            BasicSplitPaneDivider divider = ((BasicSplitPaneUI) splitPane.getUI()).getDivider();
            if (divider != null) {
                divider.setBorder(BorderFactory.createEmptyBorder());
                divider.setBackground(UIManager.getColor("Panel.background"));
            }
        }
    }

    private JComponent buildRequestDraftPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.add(buildRequestMetaBar(), BorderLayout.NORTH);
        panel.add(buildRequestEditorTabs(), BorderLayout.CENTER);
        return buildSectionPanel("请求编辑器", null, sendRequestButton, panel);
    }

    private JComponent buildModuleTestWorkbenchPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.add(buildModuleTestHeaderPanel(), BorderLayout.NORTH);
        panel.add(buildModuleTestCenterPanel(), BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildModuleTestHeaderPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(4, 0, 4, 8);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;

        addRow(form, constraints, 0, "测试范围", moduleTestScopeComboBox);
        addRow(form, constraints, 1, "当前选择", moduleTestSelectionLabel);
        addRow(form, constraints, 2, "计划摘要", moduleTestPlanSummaryLabel);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionRow.setOpaque(false);
        actionRow.add(moduleTestPlanButton);
        actionRow.add(moduleTestAiPlanButton);
        actionRow.add(moduleTestRunButton);
        actionRow.add(moduleTestRetryButton);
        actionRow.add(moduleTestResumeButton);
        actionRow.add(moduleTestMoveUpButton);
        actionRow.add(moduleTestMoveDownButton);
        actionRow.add(moduleTestResetButton);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        panel.add(form, BorderLayout.CENTER);
        panel.add(actionRow, BorderLayout.SOUTH);
        return buildSectionPanel("自动模块测试", "基于当前控制器或模块生成可调整的测试顺序，并按计划顺序执行", null, panel);
    }

    private JComponent buildModuleTestCenterPanel() {
        JSplitPane splitPane = new JSplitPane(
            JSplitPane.VERTICAL_SPLIT,
            buildModuleTestPlanPanel(),
            buildModuleTestDetailPanel()
        );
        splitPane.setResizeWeight(0.58d);
        splitPane.setDividerLocation(280);
        configureSplitPane(splitPane);
        return splitPane;
    }

    private JComponent buildModuleTestPlanPanel() {
        JBScrollPane scrollPane = new JBScrollPane(moduleTestPlanTable);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return buildSectionPanel("测试计划", "可拖拽调整顺序、禁用步骤，再执行模块测试", null, scrollPane);
    }

    private JComponent buildModuleTestDetailPanel() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("步骤说明", buildEditorTab(moduleTestStepDetailArea));
        tabs.addTab("变量映射", buildEditorTab(moduleTestBindingArea));
        tabs.addTab("可用变量", buildEditorTab(moduleTestAvailableValuesArea));
        tabs.addTab("模块日志", buildEditorTab(moduleTestLogArea));
        tabs.setIconAt(0, AllIcons.General.Information);
        tabs.setIconAt(1, AllIcons.Actions.Edit);
        tabs.setIconAt(2, AllIcons.Nodes.Variable);
        tabs.setIconAt(3, AllIcons.Toolwindows.ToolWindowRun);
        return buildSectionPanel("计划详情", null, null, tabs);
    }

    private JComponent buildRequestMetaBar() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.add(buildRequestMetaBlock("方法", requestMethodField, 96), BorderLayout.WEST);
        panel.add(buildRequestMetaBlock("路径", requestPathField, 0), BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildRequestMetaBlock(String title, JTextField field, int preferredWidth) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(true);
        panel.setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.PLAIN, Math.max(11.0f, titleLabel.getFont().getSize2D() - 1.0f)));
        panel.add(titleLabel, BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        if (preferredWidth > 0) {
            panel.setPreferredSize(new Dimension(preferredWidth, panel.getPreferredSize().height));
        }
        return panel;
    }

    private JTextField createReadonlyMetaTextField(boolean monospace) {
        JTextField field = new JTextField("-");
        field.setEditable(false);
        field.setOpaque(true);
        field.setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
        field.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        field.setCaretPosition(0);
        field.setColumns(monospace ? 24 : 8);
        field.setHorizontalAlignment(monospace ? JTextField.LEFT : JTextField.CENTER);
        return field;
    }

    private void configureActionButton(JButton button, boolean compact) {
        if (button == null) {
            return;
        }
        button.setFocusable(false);
        button.setMargin(compact ? new Insets(2, 8, 2, 8) : new Insets(4, 10, 4, 10));
        button.setIconTextGap(6);
    }

    private void applyButtonPresentation(JButton button, javax.swing.Icon icon, boolean compact) {
        if (button == null) {
            return;
        }
        button.setIcon(icon);
        configureActionButton(button, compact);
    }

    private void configureTopToolbarButton(JButton button) {
        if (button == null) {
            return;
        }
        String tooltip = isEmpty(button.getToolTipText()) ? button.getText() : button.getToolTipText();
        button.setToolTipText(tooltip);
        button.setText("");
        button.setMargin(new Insets(0, 0, 0, 0));
        button.setPreferredSize(new Dimension(30, 28));
    }

    private JComponent createToolbarSpacer() {
        JPanel spacer = new JPanel();
        spacer.setPreferredSize(new Dimension(8, 20));
        spacer.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, resolveSectionBorderColor()));
        return spacer;
    }

    private JComponent buildEndpointOverviewPanel() {
        JPanel metaPanel = new JPanel(new GridBagLayout());
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(0, 0, 6, 0);
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.weightx = 1.0d;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.anchor = GridBagConstraints.WEST;
        metaPanel.add(endpointTitleLabel, constraints);

        constraints.gridy = 1;
        metaPanel.add(endpointSubtitleLabel, constraints);

        constraints.gridy = 2;
        constraints.insets = new Insets(0, 0, 0, 0);
        metaPanel.add(endpointSourceLabel, constraints);

        JScrollPane detailScrollPane = new JScrollPane(endpointDetailArea);
        detailScrollPane.setBorder(BorderFactory.createEmptyBorder());
        detailScrollPane.setPreferredSize(new Dimension(0, 128));

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.add(metaPanel, BorderLayout.NORTH);
        content.add(detailScrollPane, BorderLayout.CENTER);
        return buildSectionPanel("接口概览", "展示当前选中端点的控制器、模块和源码信息", null, content);
    }

    private JComponent buildHeaderBadge(String title, JLabel valueLabel) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        panel.setOpaque(false);
        JLabel titleLabel = new JLabel(title);
        titleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.PLAIN, Math.max(11.0f, titleLabel.getFont().getSize2D() - 1.0f)));
        valueLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        panel.add(titleLabel);
        panel.add(valueLabel);
        return panel;
    }

    private JComponent buildResultSummaryPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        panel.add(resultStatusBadgePanel);
        panel.add(resultHttpBadgePanel);
        panel.add(resultAiBadgePanel);
        return panel;
    }

    private JPanel createSummaryBadgePanel(String title, JLabel valueLabel) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        panel.setOpaque(true);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        panel.add(titleLabel);
        panel.add(valueLabel);
        return panel;
    }

    private JComponent buildSectionPanel(String title, String description, JComponent trailing, JComponent content) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(10, 12, 12, 12)
        ));
        panel.add(buildSectionHeader(title, description, trailing), BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildSectionHeader(String title, String description, JComponent trailing) {
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        JPanel textPanel = new JPanel(new GridBagLayout());
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1.0d;

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, titleLabel.getFont().getSize2D() + 1.0f));
        textPanel.add(titleLabel, constraints);

        if (!isEmpty(description)) {
            constraints.gridy = 1;
            JLabel descriptionLabel = new JLabel(description);
            descriptionLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            textPanel.add(descriptionLabel, constraints);
        }

        headerPanel.add(textPanel, BorderLayout.CENTER);
        if (trailing != null) {
            headerPanel.add(trailing, BorderLayout.EAST);
        }
        return headerPanel;
    }

    private Color resolveSectionBorderColor() {
        Color color = UIManager.getColor("Component.borderColor");
        if (color != null) {
            return color;
        }
        color = UIManager.getColor("Separator.foreground");
        if (color != null) {
            return color;
        }
        Color background = UIManager.getColor("Panel.background");
        return background == null ? new Color(0xD0D4DA) : background.darker();
    }

    private JComponent buildRequestEditorTabs() {
        requestEditorTabs.removeAll();
        requestEditorTabs.addTab("请求头", requestHeadersEditor.getComponent());
        requestQueryParamsEditor.setToolbarVisible(false);
        requestEditorTabs.addTab("参数", wrapEditorWithActions(
            requestQueryParamsEditor.getComponent(),
            aiQueryDraftButton,
            requestQueryParamsEditor.getAddButton()
        ));
        requestEditorTabs.addTab("路径", buildPathParamsTab());
        requestEditorTabs.addTab("请求体", buildRequestBodyTab());
        installRequestEditorTabComponents();
        updateRequestEditorTabTitles();
        return requestEditorTabs;
    }

    private JComponent buildPathParamsTab() {
        requestPathParamsEditor.setToolbarVisible(false);
        return wrapEditorWithActions(
            requestPathParamsEditor.getComponent(),
            syncPathParamsButton,
            requestPathParamsEditor.getAddButton()
        );
    }

    private JComponent buildRequestBodyTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel modePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        modePanel.setOpaque(false);
        modePanel.add(requestBodyNoneButton);
        modePanel.add(requestBodyFormDataButton);
        modePanel.add(requestBodyFormUrlEncodedButton);
        modePanel.add(requestBodyJsonButton);
        modePanel.add(requestBodyXmlButton);
        modePanel.add(requestBodyRawButton);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actionPanel.setOpaque(false);
        actionPanel.add(aiBodyDraftButton);
        actionPanel.add(fullBodyDraftButton);
        actionPanel.add(formatBodyButton);

        JPanel topPanel = new JPanel(new BorderLayout(0, 6));
        topPanel.setOpaque(true);
        topPanel.setBackground(tintColor(resolveSectionBorderColor(), 0.97f));
        topPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));
        topPanel.add(modePanel, BorderLayout.CENTER);
        topPanel.add(actionPanel, BorderLayout.EAST);

        panel.add(topPanel, BorderLayout.NORTH);
        panel.add(requestBodyCardPanel, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildLogPanel() {
        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return scrollPane;
    }

    private JComponent buildAiAnalysisPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JTabbedPane aiTabs = new JTabbedPane();
        aiTabs.addTab("结论", wrapEditor("结论", aiConclusionArea));
        aiTabs.addTab("证据", wrapEditor("证据", aiEvidenceArea));
        aiTabs.setIconAt(0, AllIcons.General.BalloonInformation);
        aiTabs.setIconAt(1, AllIcons.Actions.ShowAsTree);
        panel.add(aiTabs, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildSqlHistoryPanel() {
        return buildResultTabWithActions("SQL 历史", new JButton[] {copySelectedSqlButton, copySqlHistoryButton}, sqlHistoryArea);
    }

    private JComponent buildResponsePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel topPanel = new JPanel(new BorderLayout(8, 0));
        topPanel.add(buildResponseHeaderPanel(), BorderLayout.WEST);
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actionPanel.add(downloadResponseButton);
        actionPanel.add(copyResponseButton);
        topPanel.add(actionPanel, BorderLayout.EAST);
        decorateResultToolbar(topPanel);
        panel.add(topPanel, BorderLayout.NORTH);
        JScrollPane scrollPane = new JScrollPane(responseArea);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildResultPanel() {
        resultTabs.removeAll();
        resultTabs.addTab("响应", buildResponsePanel());
        resultTabs.addTab("AI 分析", buildAiAnalysisPanel());
        resultTabs.addTab("SQL 历史", buildSqlHistoryPanel());
        resultTabs.addTab("运行日志", buildLogPanel());
        resultTabs.setIconAt(0, AllIcons.Toolwindows.ToolWindowMessages);
        resultTabs.setIconAt(1, AllIcons.Actions.IntentionBulb);
        resultTabs.setIconAt(2, AllIcons.Nodes.DataTables);
        resultTabs.setIconAt(3, AllIcons.Toolwindows.ToolWindowRun);
        return buildSectionPanel("执行结果", null, null, resultTabs);
    }

    private JComponent buildResponseHeaderPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        panel.add(responseStatusBadgePanel);
        panel.add(responseTypeBadgePanel);
        panel.add(responseSizeBadgePanel);
        return panel;
    }

    private JComponent buildResultTabWithActions(String title, JButton[] buttons, JTextArea area) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel actionsPanel = new JPanel(new BorderLayout(8, 0));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD));
        titleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        actionsPanel.add(titleLabel, BorderLayout.WEST);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        for (JButton button : buttons) {
            buttonPanel.add(button);
        }
        actionsPanel.add(buttonPanel, BorderLayout.EAST);
        decorateResultToolbar(actionsPanel);
        panel.add(actionsPanel, BorderLayout.NORTH);
        JScrollPane scrollPane = new JScrollPane(area);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
    }

    private void decorateResultToolbar(JComponent component) {
        if (component == null) {
            return;
        }
        component.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, resolveSectionBorderColor()),
            BorderFactory.createEmptyBorder(0, 0, 6, 0)
        ));
    }

    private void addRow(JPanel panel,
                        GridBagConstraints constraints,
                        int row,
                        String labelText,
                        JComponent field) {
        styleSettingsFormComponent(field);
        constraints.gridy = row;
        constraints.gridx = 0;
        constraints.gridwidth = 1;
        constraints.weightx = 0;
        constraints.weighty = 0;
        constraints.anchor = GridBagConstraints.NORTHWEST;
        panel.add(createSettingsFormLabel(labelText), constraints);

        constraints.gridx = 1;
        constraints.weightx = 1.0d;
        constraints.anchor = GridBagConstraints.WEST;
        panel.add(field, constraints);
    }

    private void addAreaRow(JPanel panel,
                            GridBagConstraints constraints,
                            int row,
                            String labelText,
                            JComponent field) {
        styleSettingsFormComponent(field);
        constraints.gridy = row;
        constraints.gridx = 0;
        constraints.gridwidth = 1;
        constraints.weightx = 0;
        constraints.weighty = 0;
        constraints.anchor = GridBagConstraints.NORTHWEST;
        panel.add(createSettingsFormLabel(labelText), constraints);

        constraints.gridx = 1;
        constraints.weightx = 1.0d;
        constraints.weighty = 0.2d;
        constraints.anchor = GridBagConstraints.WEST;
        panel.add(field, constraints);
        constraints.weighty = 0;
    }

    private JLabel createSettingsFormLabel(String labelText) {
        JLabel label = new JLabel(labelText);
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        label.setFont(label.getFont().deriveFont(Font.PLAIN, Math.max(11.0f, label.getFont().getSize2D() - 1.0f)));
        label.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 10));
        label.setPreferredSize(new Dimension(136, Math.max(24, label.getPreferredSize().height)));
        return label;
    }

    private void styleSettingsFormComponent(JComponent component) {
        if (component == null) {
            return;
        }
        Color border = resolveSectionBorderColor();
        Color background = tintColor(border, 0.965f);
        if (component instanceof JTextField) {
            JTextField textField = (JTextField) component;
            textField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
            ));
            textField.setOpaque(true);
            textField.setBackground(background);
            textField.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            Dimension preferred = textField.getPreferredSize();
            textField.setPreferredSize(new Dimension(preferred.width, 30));
            return;
        }
        if (component instanceof JComboBox) {
            JComboBox<?> comboBox = (JComboBox<?>) component;
            comboBox.setFocusable(false);
            comboBox.setBackground(background);
            comboBox.setFont(comboBox.getFont().deriveFont(Font.PLAIN, 12f));
            Dimension preferred = comboBox.getPreferredSize();
            comboBox.setPreferredSize(new Dimension(preferred.width, 30));
            return;
        }
        if (component instanceof JLabel) {
            JLabel label = (JLabel) component;
            label.setOpaque(true);
            label.setBackground(background);
            label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
            ));
            label.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            return;
        }
        if (component instanceof JCheckBox) {
            JCheckBox checkBox = (JCheckBox) component;
            checkBox.setOpaque(false);
            checkBox.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        }
    }

    private void openSettingsDialog() {
        SettingsDialog dialog = new SettingsDialog();
        if (!dialog.showAndGet()) {
            return;
        }
        PluginSettingsService.PluginSettingsSnapshot snapshot = dialog.toSnapshot();
        applySettingsSnapshot(snapshot);
        if (settingsService != null) {
            settingsService.update(snapshot);
        }
        updateFieldState();
        refreshServiceAvailability(false);
    }

    private void applyTrackedServiceSnapshot(ServiceStatusTracker.Snapshot snapshot) {
        ServiceStatusTracker.Snapshot current = snapshot == null
            ? ServiceStatusTracker.Snapshot.unavailable(PluginStatus.SERVICE_STATUS_UNKNOWN, "")
            : snapshot;
        String currentBaseUrl = baseUrlField.getText().trim();
        boolean baseUrlConfigured = !isEmpty(currentBaseUrl);
        boolean matchesBaseUrl = current.matchesBaseUrl(currentBaseUrl);
        serviceAvailable = baseUrlConfigured && matchesBaseUrl;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                serviceStateLabel.setText(buildServiceIndicatorText(current, baseUrlConfigured, matchesBaseUrl));
                serviceStateLabel.setForeground(resolveServiceIndicatorColor(current, baseUrlConfigured, matchesBaseUrl));
            }
        });
        updateEndpointActionButtons(true);
    }

    private void refreshCurrentDatasourceCache() {
        DatasourceTarget datasourceTarget = resolveCurrentDatasourceTarget();
        if (datasourceTarget == null || datasourceTarget.datasourceConfig == null || !datasourceTarget.datasourceConfig.isComplete()) {
            appendLog("提示: 当前没有可刷新的完整数据源，将重新解析项目");
            parseProject();
            return;
        }

        SchemaCacheService cacheService = SchemaCacheService.getInstance(project);
        if (cacheService != null) {
            cacheService.removeInvalidEntry(datasourceTarget.datasourceConfig);
        }
        deleteSchemaMarkdownFile();
        appendLog("提示: 已清除当前数据源缓存，开始重新解析数据库结构");
        parseProject();
    }

    private void clearAllSchemaCaches() {
        SchemaCacheService cacheService = SchemaCacheService.getInstance(project);
        if (cacheService != null) {
            cacheService.clearAll();
        }
        deleteSchemaMarkdownFile();
        appendLog("提示: 已清除全部数据库结构缓存");
    }

    private void deleteSchemaMarkdownFile() {
        if (project.getBasePath() == null) {
            return;
        }
        try {
            Path markdownPath = Paths.get(project.getBasePath(), ".idea", "aitest", "schema-snapshot.md");
            Files.deleteIfExists(markdownPath);
        } catch (Exception exception) {
            IDEA_LOG.warn("删除数据库结构 Markdown 失败", exception);
        }
    }

    private DatasourceTarget resolveCurrentDatasourceTarget() {
        IdeaAnalysisMode mode = (IdeaAnalysisMode) modeComboBox.getSelectedItem();
        if (mode == IdeaAnalysisMode.CUSTOM_JDBC) {
            IdeaJdbcConfig jdbcConfig = buildJdbcConfig(mode);
            if (jdbcConfig == null) {
                return null;
            }
            return new DatasourceTarget(new com.aitest.plugin.core.model.DatasourceConfig(
                "custom",
                "idea-tool-window",
                jdbcConfig.getJdbcUrl(),
                jdbcConfig.getUsername(),
                jdbcConfig.getPassword(),
                jdbcConfig.getDriverClassName(),
                true,
                false
            ));
        }
        if (latestAnalysis != null && latestAnalysis.getResolvedDatasourceConfig() != null) {
            return new DatasourceTarget(latestAnalysis.getResolvedDatasourceConfig());
        }
        return null;
    }

    private void updateFieldState() {
        boolean customJdbc = modeComboBox.getSelectedItem() == IdeaAnalysisMode.CUSTOM_JDBC;
        jdbcUrlField.setEnabled(customJdbc);
        usernameField.setEnabled(customJdbc);
        passwordField.setEnabled(customJdbc);
        driverClassField.setEnabled(customJdbc);
        updateEndpointActionButtons(true);
    }

    private void triggerAutoParse() {
        if (autoParseTriggered || project.getBasePath() == null) {
            return;
        }
        autoParseTriggered = true;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                appendLog("自动开始解析项目。");
                parseProject();
            }
        });
    }

    private void parseProject() {
        if (project.getBasePath() == null) {
            setStatus(PluginStatus.PROJECT_PATH_MISSING);
            return;
        }
        persistSettings();

        final IdeaAnalysisMode mode = (IdeaAnalysisMode) modeComboBox.getSelectedItem();
        final IdeaJdbcConfig jdbcConfig = buildJdbcConfig(mode);
        if (mode == IdeaAnalysisMode.CUSTOM_JDBC && jdbcConfig == null) {
            return;
        }

        parseButton.setEnabled(false);
        updateEndpointActionButtons(false);
        setStatus(PluginStatus.PARSING);
        appendLog("开始解析项目接口和数据源信息。");

        new Task.Backgroundable(project, "AI 测试项目解析", true) {
            private IdeaProjectAnalysis analysis;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                try {
                    indicator.setIndeterminate(false);
                    indicator.setText("正在解析项目");
                    indicator.setFraction(0.2d);
                    analysis = IdeaAnalysisRunner.analyze(project, Paths.get(project.getBasePath()), mode, jdbcConfig);
                    indicator.setFraction(1.0d);
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                parseButton.setEnabled(true);
                if (failure != null) {
                    IDEA_LOG.warn("项目解析失败", failure);
                    appendLog("解析失败: " + safeMessage(failure));
                    updateServiceState(PluginStatus.SERVICE_STATUS_UNKNOWN, "");
                    updateEndpointActionButtons(true);
                    setStatus(PluginStatus.PARSE_FAILED);
                    return;
                }
                latestAnalysis = analysis;
                String reuseCleanupSummary = reconcileEndpointReuseState(analysis.getApiAnalysisResult());
                if (!isEmpty(reuseCleanupSummary)) {
                    appendLog(reuseCleanupSummary);
                }
                String requestDraftResetSummary = reconcileRequestDrafts(analysis.getApiAnalysisResult());
                if (!isEmpty(requestDraftResetSummary)) {
                    appendLog(requestDraftResetSummary);
                }
                applyModuleFilterMode(analysis);
                rebuildTree(analysis.getApiAnalysisResult());
                if (selectedEndpoint == null) {
                    resetRequestEditors();
                    updateEndpointOverview(null);
                    resetResultPanels();
                } else {
                    loadRequestDraft(selectedEndpoint);
                    updateEndpointOverview(selectedEndpoint);
                    restoreSelectedEndpointResultState();
                }
                applyResolvedDatasource(analysis);
                applyInferredBaseUrl(analysis);
                IDEA_LOG.info("项目解析详情\n" + IdeaAnalysisRunner.formatSummary(analysis));
                appendLog(buildParseSummary(analysis));
                appendParseStatus(analysis);
                appendLog("提示: 详细解析信息已写入 IDEA 日志");
                setStatus(PluginStatus.PARSE_COMPLETED);
                applyPendingEndpointSelection();
                refreshServiceAvailability(false);
            }

            @Override
            public void onThrowable(Throwable error) {
                parseButton.setEnabled(true);
                IDEA_LOG.warn("项目解析异常", error);
                appendLog("解析失败: " + safeMessage(error));
                updateServiceState(PluginStatus.SERVICE_STATUS_UNKNOWN, "");
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.PARSE_FAILED);
            }
        }.queue();
    }

    void revealEndpointBySource(String sourceFile, String controllerClass, String methodName) {
        PendingEndpointSelection selection = new PendingEndpointSelection(sourceFile, controllerClass, methodName);
        if (latestAnalysis == null || latestAnalysis.getApiAnalysisResult() == null) {
            pendingEndpointSelection = selection;
            if (parseButton.isEnabled()) {
                setStatus(PluginStatus.LOCATING_ENDPOINT_PARSING);
                parseProject();
            }
            return;
        }
        if (selectEndpointInTree(selection)) {
            pendingEndpointSelection = null;
            return;
        }
        pendingEndpointSelection = selection;
        if (parseButton.isEnabled()) {
            setStatus(PluginStatus.LOCATING_ENDPOINT_REFRESHING);
            parseProject();
            return;
        }
        setStatus(PluginStatus.ENDPOINT_PENDING);
    }

    private void applyPendingEndpointSelection() {
        if (pendingEndpointSelection == null) {
            return;
        }
        PendingEndpointSelection selection = pendingEndpointSelection;
        pendingEndpointSelection = null;
        if (selectEndpointInTree(selection)) {
            setStatus(PluginStatus.ENDPOINT_LOCATED);
            return;
        }
        setStatus(PluginStatus.ENDPOINT_NOT_FOUND);
    }

    private boolean selectEndpointInTree(PendingEndpointSelection selection) {
        if (selection == null || latestAnalysis == null || latestAnalysis.getApiAnalysisResult() == null) {
            return false;
        }
        ApiEndpoint endpoint = findEndpoint(selection, latestAnalysis.getApiAnalysisResult());
        if (endpoint == null) {
            return false;
        }
        if (!isEmpty(endpointSearchField.getText())) {
            endpointSearchField.setText("");
        }
        restoreSelectedEndpoint(endpoint.getEndpointId());
        TreePath selectedPath = apiTree.getSelectionPath();
        if (selectedPath != null) {
            apiTree.scrollPathToVisible(selectedPath);
        }
        return selectedEndpoint != null && endpoint.getEndpointId().equals(selectedEndpoint.getEndpointId());
    }

    private ApiEndpoint findEndpoint(PendingEndpointSelection selection, ApiAnalysisResult apiAnalysisResult) {
        if (selection == null || apiAnalysisResult == null) {
            return null;
        }
        for (ApiEndpoint endpoint : apiAnalysisResult.getEndpoints()) {
            if (selection.matches(endpoint)) {
                return endpoint;
            }
        }
        return null;
    }

    private void startTest() {
        if (selectedEndpoint == null) {
            setStatus(PluginStatus.ENDPOINT_REQUIRED);
            return;
        }
        if (latestAnalysis == null) {
            setStatus(PluginStatus.ANALYSIS_REQUIRED);
            return;
        }
        if (!serviceAvailable) {
            setStatus(PluginStatus.SERVICE_UNAVAILABLE_FOR_AI);
            return;
        }
        if (activeOperationEndpointId != null) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        persistSettings();

        final ApiEndpoint endpoint = selectedEndpoint;
        final AiAgentConfig aiConfig = buildAiAgentConfig();
        if (aiConfig == null) {
            return;
        }
        final String baseUrl = baseUrlField.getText().trim();
        if (isEmpty(baseUrl)) {
            setStatus(PluginStatus.BASE_URL_REQUIRED);
            baseUrlField.requestFocusInWindow();
            return;
        }
        final RequestDraftParseResult requestDraft;
        try {
            requestDraft = parseRequestDraft(selectedEndpoint);
        } catch (IllegalArgumentException exception) {
            setStatus(PluginStatus.REQUEST_DRAFT_INVALID);
            aiConclusionArea.setText("请求草稿解析失败");
            aiEvidenceArea.setText(safeMessage(exception));
            resultTabs.setSelectedIndex(1);
            return;
        }
        if (!confirmLocalValidationWarnings(validateLocalRequest(selectedEndpoint, requestDraft))) {
            setStatus(PluginStatus.CANCELLED);
            return;
        }
        final long runId = beginOperation(endpoint);
        if (runId < 0L) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        clearEndpointResultState(endpoint.getEndpointId(), runId);
        final EndpointTestConfig endpointConfig = new EndpointTestConfig(
            baseUrlField.getText().trim(),
            Collections.<String, String>emptyMap(),
            buildCurrentRequestDraftText(),
            buildAiTestContextSummary(endpoint)
        );
        runServicePrecheckAndMaybeStart(aiConfig, endpointConfig, endpoint, runId);
    }

    private void runServicePrecheckAndMaybeStart(final AiAgentConfig aiConfig,
                                                 final EndpointTestConfig endpointConfig,
                                                 final ApiEndpoint endpoint,
                                                 final long runId) {
        updateEndpointActionButtons(false);
        setStatus(PluginStatus.SERVICE_PRECHECKING);
        appendEndpointLog(endpoint.getEndpointId(), runId, "开始服务预检");

        Task.Backgroundable task = new Task.Backgroundable(project, "AI 测试服务预检", true) {
            private ServicePrecheckResult precheckResult;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                attachOperationIndicator(endpoint.getEndpointId(), runId, indicator);
                if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                    return;
                }
                try {
                    indicator.setIndeterminate(false);
                    indicator.setText("正在检测服务连通性");
                    indicator.setFraction(0.3d);
                    PluginSettingsService.PluginSettingsSnapshot settings = currentSettingsSnapshot();
                    precheckResult = new ServicePrecheckRunner(
                        settings.getPrecheckTcpTimeoutMillis(),
                        settings.getPrecheckHttpTimeoutMillis()
                    ).run(
                        endpointConfig.getBaseUrl(),
                        latestAnalysis == null ? null : latestAnalysis.getServiceConfig()
                    );
                    if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                        return;
                    }
                    indicator.setFraction(1.0d);
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "服务预检已停止")) {
                    return;
                }
                if (failure != null) {
                    updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                    IDEA_LOG.warn("服务预检失败", failure);
                    appendEndpointLog(endpoint.getEndpointId(), runId, "服务预检失败: " + safeMessage(failure));
                    finishOperation(endpoint.getEndpointId(), runId);
                    updateEndpointActionButtons(true);
                    setStatus(PluginStatus.SERVICE_PRECHECK_FAILED);
                    return;
                }
                if (precheckResult != null) {
                    for (String log : precheckResult.getLogs()) {
                        appendEndpointLog(endpoint.getEndpointId(), runId, log);
                    }
                }
                if (precheckResult == null || precheckResult.getDecision() == ServicePrecheckResult.Decision.CONTINUE) {
                    boolean serviceOk = precheckResult != null && precheckResult.isSuccess();
                    updateServiceState(
                        serviceOk,
                        precheckResult == null ? PluginStatus.SERVICE_STATUS_UNKNOWN : precheckResult.getStatus(),
                        precheckResult == null ? "" : precheckResult.getSummary()
                    );
                    if (precheckResult != null && precheckResult.isSuccess()) {
                        appendEndpointLog(endpoint.getEndpointId(), runId, "服务预检通过，开始执行 AI 测试");
                    }
                    runAiTest(aiConfig, endpointConfig, endpoint, runId);
                    return;
                }

                updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                updateEndpointActionButtons(true);
                int option = Messages.showDialog(
                    project,
                    precheckResult.getSummary(),
                    "服务预检未通过",
                    new String[] {"继续测试", "重新检测", "取消"},
                    0,
                    Messages.getWarningIcon()
                );
                if (option == 0) {
                    appendEndpointLog(endpoint.getEndpointId(), runId, "用户选择忽略预检结果，继续执行 AI 测试");
                    runAiTest(aiConfig, endpointConfig, endpoint, runId);
                } else if (option == 1) {
                    appendEndpointLog(endpoint.getEndpointId(), runId, "用户选择重新执行服务预检");
                    runServicePrecheckAndMaybeStart(aiConfig, endpointConfig, endpoint, runId);
                } else {
                    appendEndpointLog(endpoint.getEndpointId(), runId, "用户取消本次测试");
                    finishOperation(endpoint.getEndpointId(), runId);
                    updateEndpointActionButtons(true);
                    setStatus(PluginStatus.CANCELLED);
                }
            }

            @Override
            public void onThrowable(Throwable error) {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "服务预检已停止")) {
                    return;
                }
                updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                IDEA_LOG.warn("服务预检异常", error);
                appendEndpointLog(endpoint.getEndpointId(), runId, "服务预检失败: " + safeMessage(error));
                finishOperation(endpoint.getEndpointId(), runId);
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.SERVICE_PRECHECK_FAILED);
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private void runAiTest(final AiAgentConfig aiConfig,
                           final EndpointTestConfig endpointConfig,
                           final ApiEndpoint endpoint,
                           final long runId) {
        updateEndpointActionButtons(false);
        setStatus(PluginStatus.TEST_RUNNING);
        appendEndpointLog(endpoint.getEndpointId(), runId, "准备测试接口: " + endpoint.getHttpMethod() + " " + endpoint.getPath());
        IDEA_LOG.info("开始 AI 接口测试: " + endpoint.getControllerClass()
            + "#" + endpoint.getMethodName()
            + " [" + endpoint.getHttpMethod() + " " + endpoint.getPath() + "]");

        Task.Backgroundable task = new Task.Backgroundable(project, "AI 单接口测试", true) {
            private EndpointTestReport report;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                attachOperationIndicator(endpoint.getEndpointId(), runId, indicator);
                if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                    return;
                }
                try {
                    indicator.setIndeterminate(false);
                    indicator.setText("AI 正在分析代码并执行测试");
                    indicator.setFraction(0.2d);
                    report = new EndpointTestAgent(
                        Paths.get(project.getBasePath()),
                        latestAnalysis.getApiAnalysisResult(),
                        latestAnalysis.getSchemaReadResult() == null ? null : latestAnalysis.getSchemaReadResult().getSnapshot(),
                        endpoint,
                        latestAnalysis.getResolvedDatasourceConfig(),
                        endpointConfig,
                        aiConfig,
                        new AgentLogger() {
                            @Override
                            public void log(String category, String message) {
                                IDEA_LOG.info("AI[" + category + "] " + message);
                                fileLogger.appendPlugin("AI[" + category + "] " + message);
                                String uiMessage = toUiAgentMessage(category, message);
                                if (uiMessage != null && !uiMessage.isEmpty()) {
                                    appendEndpointLog(endpoint.getEndpointId(), runId, uiMessage);
                                }
                            }

                            @Override
                            public void logAiRequest(int round, String requestJson) {
                                fileLogger.appendAi("ROUND " + round + " REQUEST\n" + requestJson);
                            }

                            @Override
                            public void logAiResponse(int round, String responseJson) {
                                fileLogger.appendAi("ROUND " + round + " RESPONSE\n" + responseJson);
                            }

                            @Override
                            public void logToolCall(String toolName, String argumentsJson, String resultJson) {
                                fileLogger.appendAi("TOOL " + toolName + " ARGS\n" + argumentsJson + "\nRESULT\n" + resultJson);
                            }

                            @Override
                            public void logToolError(String toolName, String argumentsJson, String errorMessage) {
                                fileLogger.appendAi("TOOL " + toolName + " ARGS\n" + argumentsJson + "\nERROR\n" + errorMessage);
                            }
                        },
                        new LinkedHashMap<String, String>(),
                        createReadonlyQueryExecutor(),
                        new IdeaPsiSourceProvider(project, Paths.get(project.getBasePath())),
                        AiRateLimiterService.getInstance(project).getLimiter(aiConfig),
                        () -> isOperationStopRequested(endpoint.getEndpointId(), runId) || indicator.isCanceled()
                    ).run();
                    if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                        return;
                    }
                    indicator.setFraction(1.0d);
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "AI 测试已停止")) {
                    return;
                }
                if (failure != null) {
                    IDEA_LOG.warn("AI 接口测试失败", failure);
                    updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                        @Override
                    public void update(EndpointResultState state) {
                        state.latestAiReport = null;
                        state.aiTestStatus = EndpointAiTestStatus.FAILED;
                        state.aiSummaryText = "AI 测试失败";
                        state.responseStatusCode = 0;
                        state.responseContentType = "";
                        state.responseSizeBytes = 0;
                        state.aiConclusionText = "AI 测试失败";
                        state.aiEvidenceText = safeMessage(failure);
                        state.sqlHistoryText = "AI 测试未完成，暂无 SQL 历史。";
                        state.selectedTabIndex = 1;
                    }
                    });
                    appendEndpointLog(endpoint.getEndpointId(), runId, "测试失败: " + safeMessage(failure));
                    finishOperation(endpoint.getEndpointId(), runId);
                    updateEndpointActionButtons(true);
                    setStatus(PluginStatus.TEST_FAILED);
                    return;
                }
                IDEA_LOG.info("AI 测试详细报告\n" + formatDetailedReport(report));
                fileLogger.appendPlugin("AI 测试详细报告\n" + formatDetailedReport(report));
                updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                    @Override
                    public void update(EndpointResultState state) {
                        state.latestAiReport = report;
                        state.aiTestStatus = resolveAiTestStatus(report);
                        state.aiSummaryText = buildAiSummaryText(report);
                        state.aiConclusionText = formatAiConclusion(report);
                        state.aiEvidenceText = buildAiEvidenceText(report);
                        state.sqlHistoryText = formatSqlHistory(report);
                        state.responseText = formatHttpResponseHistory(report.getHttpResponses());
                        state.responseSummaryText = buildAiHttpSummaryText(report);
                        state.responseStatusCode = resolveLatestHttpStatusCode(report);
                        state.responseContentType = resolveLatestHttpContentType(report);
                        state.responseSizeBytes = resolveLatestHttpSize(report);
                        state.selectedTabIndex = 1;
                    }
                });
                updateContextMemory(endpoint, new ContextMemoryUpdater() {
                    @Override
                    public void update(EndpointContextMemory memory) {
                        memory.aiConclusion = formatAiConclusion(report);
                        memory.aiEvidence = buildAiEvidenceText(report);
                        memory.sqlSummary = formatSqlHistory(report);
                        memory.httpSummary = formatHttpResponseHistory(report.getHttpResponses());
                        memory.lastAiReport = report;
                        mergeSampleValues(memory.sampleValues, extractSampleValuesFromReport(endpoint, report));
                        mergeSampleValues(memory.sampleValues, extractModuleOutputValues(report));
                        mergeRelationHints(memory.relationHints, inferRelationHints(endpoint));
                    }
                });
                mergeAiRequestDraft(endpoint, report);
                appendEndpointLog(endpoint.getEndpointId(), runId, buildAiInteractionSummary(report));
                appendEndpointLog(endpoint.getEndpointId(), runId, "提示: SQL、HTTP 与完整测试细节已写入 IDEA 日志");
                finishOperation(endpoint.getEndpointId(), runId);
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.TEST_COMPLETED);
            }

            @Override
            public void onThrowable(Throwable error) {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "AI 测试已停止")) {
                    return;
                }
                IDEA_LOG.warn("AI 接口测试异常", error);
                updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                    @Override
                    public void update(EndpointResultState state) {
                        state.latestAiReport = null;
                        state.aiTestStatus = EndpointAiTestStatus.FAILED;
                        state.aiSummaryText = "AI 测试失败";
                        state.responseStatusCode = 0;
                        state.responseContentType = "";
                        state.responseSizeBytes = 0;
                        state.aiConclusionText = "AI 测试失败";
                        state.aiEvidenceText = safeMessage(error);
                        state.sqlHistoryText = "AI 测试未完成，暂无 SQL 历史。";
                        state.selectedTabIndex = 1;
                    }
                });
                appendEndpointLog(endpoint.getEndpointId(), runId, "测试失败: " + safeMessage(error));
                finishOperation(endpoint.getEndpointId(), runId);
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.TEST_FAILED);
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private void rebuildTree(ApiAnalysisResult apiAnalysisResult) {
        String selectedEndpointId = selectedEndpoint == null ? "" : selectedEndpoint.getEndpointId();
        String query = endpointSearchField.getText().trim();
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("接口");
        if (apiAnalysisResult != null) {
            List<ApiEndpoint> filteredEndpoints = filterEndpoints(apiAnalysisResult, query);
            for (Map.Entry<String, Map<String, Map<String, List<ApiEndpoint>>>> moduleEntry : groupEndpointsByModule(filteredEndpoints).entrySet()) {
                DefaultMutableTreeNode moduleTreeNode = new DefaultMutableTreeNode(new ModuleTreeItem(moduleEntry.getKey()));
                for (Map.Entry<String, Map<String, List<ApiEndpoint>>> packageEntry : moduleEntry.getValue().entrySet()) {
                    if (showPackageNodes) {
                        DefaultMutableTreeNode packageTreeNode = new DefaultMutableTreeNode(new PackageTreeItem(packageEntry.getKey()));
                        for (Map.Entry<String, List<ApiEndpoint>> controllerEntry : packageEntry.getValue().entrySet()) {
                            DefaultMutableTreeNode controllerTreeNode = new DefaultMutableTreeNode(
                                createControllerTreeItem(controllerEntry.getKey(), controllerEntry.getValue())
                            );
                            for (ApiEndpoint endpoint : controllerEntry.getValue()) {
                                controllerTreeNode.add(new DefaultMutableTreeNode(endpoint));
                            }
                            packageTreeNode.add(controllerTreeNode);
                        }
                        moduleTreeNode.add(packageTreeNode);
                        continue;
                    }
                    for (Map.Entry<String, List<ApiEndpoint>> controllerEntry : packageEntry.getValue().entrySet()) {
                        DefaultMutableTreeNode controllerTreeNode = new DefaultMutableTreeNode(
                            createControllerTreeItem(controllerEntry.getKey(), controllerEntry.getValue())
                        );
                        for (ApiEndpoint endpoint : controllerEntry.getValue()) {
                            controllerTreeNode.add(new DefaultMutableTreeNode(endpoint));
                        }
                        moduleTreeNode.add(controllerTreeNode);
                    }
                }
                root.add(moduleTreeNode);
            }
            if (root.getChildCount() == 0) {
                root.add(new DefaultMutableTreeNode(isEmpty(query) ? "暂无接口" : "无匹配接口"));
            }
        }
        apiTree.setModel(new DefaultTreeModel(root));
        if (!isEmpty(query)) {
            expandAllTreeRows();
        }
        restoreSelectedEndpoint(selectedEndpointId);
    }

    private void expandAllTreeRows() {
        for (int i = 0; i < apiTree.getRowCount(); i++) {
            apiTree.expandRow(i);
        }
    }

    private void collapseAllTreeRows() {
        for (int i = apiTree.getRowCount() - 1; i >= 0; i--) {
            apiTree.collapseRow(i);
        }
    }

    private void applyEndpointSearch() {
        rebuildTree(latestAnalysis == null ? null : latestAnalysis.getApiAnalysisResult());
    }

    private void applyModuleFilterMode(IdeaProjectAnalysis analysis) {
        if (analysis == null || analysis.getApplicationModuleNames().isEmpty()) {
            moduleFilterComboBox.setSelectedItem(ModuleFilterMode.ALL_MODULES);
            moduleFilterComboBox.setEnabled(false);
            return;
        }
        moduleFilterComboBox.setEnabled(true);
        moduleFilterComboBox.setSelectedItem(ModuleFilterMode.APPLICATION_MODULES);
    }

    private void onTreeSelectionChanged(TreeSelectionEvent event) {
        flushPendingRequestDraft();
        TreePath path = apiTree.getSelectionPath();
        refreshModuleTestSelectionContext(path);
        if (path == null) {
            selectedEndpoint = null;
            updateEndpointActionButtons(true);
            resetRequestEditors();
            updateEndpointOverview(null);
            restoreSelectedEndpointResultState();
            return;
        }
        Object last = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (last instanceof ApiEndpoint) {
            selectedEndpoint = (ApiEndpoint) last;
            loadRequestDraft(selectedEndpoint);
            updateEndpointOverview(selectedEndpoint);
            updateEndpointActionButtons(true);
            restoreSelectedEndpointResultState();
            setStatus(PluginStatus.ENDPOINT_LOCATED);
        } else {
            selectedEndpoint = null;
            updateEndpointActionButtons(true);
            resetRequestEditors();
            updateEndpointOverview(null);
            restoreSelectedEndpointResultState();
        }
    }

    private void refreshModuleTestSelectionContext(TreePath path) {
        moduleTestSelectionContext = resolveModuleTestSelectionContext(path);
        ModuleTestTarget target = resolveCurrentModuleTestTarget();
        if (moduleTestPlan != null && (target == null || !moduleTestPlan.targetKey.equals(target.targetKey))) {
            clearModuleTestPlanState();
        }
        refreshModuleTestSelectionUi();
    }

    private ModuleTestSelectionContext resolveModuleTestSelectionContext(TreePath path) {
        if (path == null) {
            return ModuleTestSelectionContext.empty();
        }
        DefaultMutableTreeNode moduleNode = findAncestorNode(path, ModuleTreeItem.class);
        DefaultMutableTreeNode controllerNode = findAncestorNode(path, ControllerTreeItem.class);
        ModuleTreeItem moduleItem = moduleNode == null ? null : (ModuleTreeItem) moduleNode.getUserObject();
        ControllerTreeItem controllerItem = controllerNode == null ? null : (ControllerTreeItem) controllerNode.getUserObject();
        List<ApiEndpoint> moduleEndpoints = collectEndpointsFromTreeNode(moduleNode);
        List<ApiEndpoint> controllerEndpoints = collectEndpointsFromTreeNode(controllerNode);
        return new ModuleTestSelectionContext(
            moduleItem == null ? "" : nonEmpty(moduleItem.name, ""),
            controllerItem == null ? "" : nonEmpty(controllerItem.name, ""),
            controllerItem == null ? "" : nonEmpty(controllerItem.sourceFile, ""),
            moduleEndpoints,
            controllerEndpoints
        );
    }

    private DefaultMutableTreeNode findAncestorNode(TreePath path, Class<?> userObjectType) {
        if (path == null || userObjectType == null) {
            return null;
        }
        Object[] nodes = path.getPath();
        for (int i = nodes.length - 1; i >= 0; i--) {
            Object node = nodes[i];
            if (!(node instanceof DefaultMutableTreeNode)) {
                continue;
            }
            Object userObject = ((DefaultMutableTreeNode) node).getUserObject();
            if (userObjectType.isInstance(userObject)) {
                return (DefaultMutableTreeNode) node;
            }
        }
        return null;
    }

    private List<ApiEndpoint> collectEndpointsFromTreeNode(DefaultMutableTreeNode node) {
        LinkedHashMap<String, ApiEndpoint> endpoints = new LinkedHashMap<String, ApiEndpoint>();
        collectEndpointsFromTreeNode(node, endpoints);
        return new ArrayList<ApiEndpoint>(endpoints.values());
    }

    private void collectEndpointsFromTreeNode(DefaultMutableTreeNode node, Map<String, ApiEndpoint> endpoints) {
        if (node == null || endpoints == null) {
            return;
        }
        Object userObject = node.getUserObject();
        if (userObject instanceof ApiEndpoint) {
            ApiEndpoint endpoint = (ApiEndpoint) userObject;
            endpoints.put(endpoint.getEndpointId(), endpoint);
            return;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectEndpointsFromTreeNode((DefaultMutableTreeNode) node.getChildAt(i), endpoints);
        }
    }

    private void refreshModuleTestSelectionUi() {
        ModuleTestTarget target = resolveCurrentModuleTestTarget();
        if (target == null) {
            moduleTestSelectionLabel.setText("当前树选择下没有可用的" + (((ModuleTestScopeMode) moduleTestScopeComboBox.getSelectedItem()) == ModuleTestScopeMode.CURRENT_MODULE ? "模块" : "控制器"));
            if (moduleTestPlan == null) {
                moduleTestPlanSummaryLabel.setText("先从左侧选择控制器或模块，再生成计划");
            }
        } else {
            moduleTestSelectionLabel.setText(target.displayName + "  ·  " + target.endpoints.size() + " 个接口");
            if (moduleTestPlan == null) {
                moduleTestPlanSummaryLabel.setText("已就绪，点击“生成计划”构建模块测试顺序");
            }
        }
        updateModuleTestActionButtons();
    }

    private void refreshModuleTestPlanSummaryLabel() {
        if (moduleTestPlan == null) {
            moduleTestPlanSummaryLabel.setText("先从左侧选择控制器或模块，再生成计划");
            return;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("共 ").append(moduleTestPlan.steps.size()).append(" 步，已启用 ")
            .append(moduleTestPlan.enabledStepCount()).append(" 步");
        if (moduleTestPlan.hasAiAdjustedStep()) {
            builder.append(" · AI 已细化顺序");
        }
        moduleTestPlanSummaryLabel.setText(builder.toString());
    }

    private ModuleTestTarget resolveCurrentModuleTestTarget() {
        ModuleTestScopeMode mode = (ModuleTestScopeMode) moduleTestScopeComboBox.getSelectedItem();
        if (mode == null) {
            mode = ModuleTestScopeMode.CURRENT_CONTROLLER;
        }
        if (mode == ModuleTestScopeMode.CURRENT_MODULE) {
            if (isEmpty(moduleTestSelectionContext.moduleName) || moduleTestSelectionContext.moduleEndpoints.isEmpty()) {
                return null;
            }
            return new ModuleTestTarget(
                ModuleTestScopeMode.CURRENT_MODULE,
                "module:" + moduleTestSelectionContext.moduleName,
                "模块 " + moduleTestSelectionContext.moduleName,
                moduleTestSelectionContext.moduleEndpoints
            );
        }
        if (isEmpty(moduleTestSelectionContext.controllerName) || moduleTestSelectionContext.controllerEndpoints.isEmpty()) {
            return null;
        }
        return new ModuleTestTarget(
            ModuleTestScopeMode.CURRENT_CONTROLLER,
            "controller:" + moduleTestSelectionContext.controllerSourceFile,
            "控制器 " + moduleTestSelectionContext.controllerName,
            moduleTestSelectionContext.controllerEndpoints
        );
    }

    private void updateModuleTestActionButtons() {
        boolean hasAnalysis = latestAnalysis != null;
        boolean hasTarget = resolveCurrentModuleTestTarget() != null;
        boolean hasPlan = moduleTestPlan != null && moduleTestPlan.hasEnabledSteps();
        boolean hasSelection = moduleTestPlanTable.getSelectedRow() >= 0;
        boolean idle = activeOperationEndpointId == null;
        boolean hasRetryTarget = resolveModuleRetryStepIndex() >= 0;
        boolean hasResumeTarget = resolveModuleResumeStartIndex() >= 0;
        moduleTestPlanButton.setEnabled(hasAnalysis && hasTarget && idle);
        moduleTestAiPlanButton.setEnabled(moduleTestPlan != null && !moduleTestPlan.steps.isEmpty() && serviceAvailable && idle);
        moduleTestRunButton.setEnabled(hasPlan && serviceAvailable && idle);
        moduleTestRetryButton.setEnabled(hasPlan && serviceAvailable && idle && hasRetryTarget);
        moduleTestResumeButton.setEnabled(hasPlan && serviceAvailable && idle && hasResumeTarget);
        moduleTestMoveUpButton.setEnabled(hasPlan && hasSelection && moduleTestPlanTable.getSelectedRow() > 0 && idle);
        moduleTestMoveDownButton.setEnabled(hasPlan
            && hasSelection
            && moduleTestPlanTable.getSelectedRow() >= 0
            && moduleTestPlanTable.getSelectedRow() < moduleTestPlanTableModel.getRowCount() - 1
            && idle);
        moduleTestResetButton.setEnabled(moduleTestPlan != null && idle);
    }

    private void clearModuleTestPlan() {
        clearModuleTestPlanState();
        refreshModuleTestSelectionUi();
    }

    private void clearModuleTestPlanState() {
        moduleTestPlan = null;
        moduleTestPlanTableModel.setPlan(null);
        moduleTestLogArea.setText("等待生成模块测试计划。");
        moduleTestStepDetailArea.setText("选择计划步骤后，这里会显示排序原因与执行摘要。");
        refreshModuleTestBindingEditor();
        refreshModuleTestAvailableValuesArea();
        refreshModuleTestPlanSummaryLabel();
    }

    private void generateModuleTestPlan() {
        if (latestAnalysis == null) {
            setStatus(PluginStatus.ANALYSIS_REQUIRED);
            return;
        }
        ModuleTestTarget target = resolveCurrentModuleTestTarget();
        if (target == null) {
            setStatus(PluginStatus.ENDPOINT_REQUIRED, "请选择控制器或模块");
            return;
        }
        moduleTestPlan = buildModuleTestPlan(target);
        moduleTestPlanTableModel.setPlan(moduleTestPlan);
        moduleTestLogArea.setText("已生成模块测试计划。\n"
            + "当前按接口命名、HTTP 方法和常见 CRUD/导入导出语义做默认排序。\n"
            + "你可以继续手工调整顺序，再执行。");
        refreshModuleTestPlanSummaryLabel();
        if (moduleTestPlanTableModel.getRowCount() > 0) {
            moduleTestPlanTable.getSelectionModel().setSelectionInterval(0, 0);
        }
        workbenchTabs.setSelectedIndex(1);
        updateModuleTestStepDetail();
        updateModuleTestActionButtons();
    }

    private void refineModuleTestPlanWithAi() {
        if (moduleTestPlan == null || moduleTestPlan.steps.isEmpty()) {
            return;
        }
        if (latestAnalysis == null) {
            setStatus(PluginStatus.ANALYSIS_REQUIRED);
            return;
        }
        if (!serviceAvailable) {
            setStatus(PluginStatus.SERVICE_UNAVAILABLE_FOR_AI);
            return;
        }
        final AiAgentConfig aiConfig = buildAiAgentConfig();
        if (aiConfig == null) {
            return;
        }
        final String operationId = "@module-plan:" + moduleTestPlan.targetKey;
        final long runId = beginOperation(operationId);
        if (runId < 0L) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        appendModuleTestLog("开始执行 AI 顺序细化: " + moduleTestPlan.displayName);
        updateModuleTestActionButtons();
        setStatus(PluginStatus.TEST_RUNNING, "AI 正在细化模块测试顺序");
        workbenchTabs.setSelectedIndex(1);

        Task.Backgroundable task = new Task.Backgroundable(project, "AI 调整模块测试顺序", true) {
            private Throwable failure;
            private ModuleTestPlanAdjustment adjustment;
            private String failureMessage = "";

            @Override
            public void run(ProgressIndicator indicator) {
                attachOperationIndicator(operationId, runId, indicator);
                if (isOperationStopRequested(operationId, runId)) {
                    return;
                }
                indicator.setIndeterminate(true);
                indicator.setText("AI 正在分析模块测试顺序");
                try {
                    OpenAiCompatibleClient client = new OpenAiCompatibleClient(aiConfig, AiRateLimiterService.getInstance(project).getLimiter(aiConfig));
                    OpenAiCompatibleClient.CompletionResponse response = client.completeWithToolDefinitions(
                        buildModuleTestAiPlanMessages(moduleTestPlan),
                        Collections.<Map<String, Object>>emptyList()
                    );
                    fileLogger.appendAi("MODULE PLAN REFINE REQUEST\n" + response.getRequestJson());
                    fileLogger.appendAi("MODULE PLAN REFINE RESPONSE\n" + response.getRawResponseJson());
                    adjustment = parseModuleTestPlanAdjustment(response.getContent());
                } catch (Throwable throwable) {
                    failure = throwable;
                    failureMessage = safeMessage(throwable);
                }
            }

            @Override
            public void onSuccess() {
                boolean stopped = isOperationStopRequested(operationId, runId);
                finishOperation(operationId, runId);
                updateEndpointActionButtons(true);
                if (stopped) {
                    appendModuleTestLog("AI 顺序细化已停止。");
                    setStatus(PluginStatus.CANCELLED);
                    return;
                }
                if (failure != null) {
                    appendModuleTestLog("AI 顺序细化失败: " + failureMessage);
                    setStatus(PluginStatus.TEST_FAILED, "AI 顺序细化失败");
                    return;
                }
                int changedCount = applyModuleTestPlanAdjustment(adjustment);
                appendModuleTestLog("AI 已完成顺序细化"
                    + (adjustment == null || isEmpty(adjustment.summary) ? "" : "。摘要: " + adjustment.summary)
                    + "。位置变更 " + changedCount + " 处。");
                setStatus(PluginStatus.TEST_COMPLETED, "AI 已细化模块测试顺序");
            }

            @Override
            public void onThrowable(Throwable error) {
                finishOperation(operationId, runId);
                updateEndpointActionButtons(true);
                appendModuleTestLog("AI 顺序细化异常: " + safeMessage(error));
                setStatus(PluginStatus.TEST_FAILED, "AI 顺序细化异常");
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private List<Map<String, Object>> buildModuleTestAiPlanMessages(ModuleTestPlan plan) {
        List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();

        Map<String, Object> systemMessage = new LinkedHashMap<String, Object>();
        systemMessage.put("role", "system");
        systemMessage.put("content",
            "你是一个 Spring Boot 模块级接口测试规划助手。"
                + "你需要根据已有接口顺序，输出更合理的模块测试执行顺序。"
                + "优先保证前后依赖：新增或导入通常在前，修改与提交流转居中，查询用于校验，导出放在数据稳定后，删除或清理放在最后。"
                + "如果接口名称明显表示启停用、审核、提交、撤回、发布，这类步骤通常应放在创建之后、查询之前。"
                + "不要删除接口；如果顺序拿不准，尽量保持原有顺序。"
                + "最终只返回 JSON，不要 markdown，不要解释。");
        messages.add(systemMessage);

        Map<String, Object> userMessage = new LinkedHashMap<String, Object>();
        userMessage.put("role", "user");
        userMessage.put("content", buildModuleTestAiPlanPrompt(plan));
        messages.add(userMessage);
        return messages;
    }

    private String buildModuleTestAiPlanPrompt(ModuleTestPlan plan) {
        StringBuilder builder = new StringBuilder();
        builder.append("目标模块\n");
        builder.append("- 名称: ").append(plan.displayName).append('\n');
        builder.append("- 步骤数: ").append(plan.steps.size()).append('\n');
        builder.append("- 输出格式: {\"summary\":\"...\",\"steps\":[{\"endpointId\":\"...\",\"reason\":\"...\"}]}\n");
        builder.append("- steps 需要覆盖全部接口，顺序就是最终执行顺序。\n");
        builder.append("- reason 用一句中文解释该接口为什么放在这个位置。\n");
        builder.append('\n').append("当前步骤\n");
        for (ModuleTestStep step : plan.steps) {
            builder.append(describeModuleTestStepForAi(step)).append('\n');
        }
        return builder.toString().trim();
    }

    private String describeModuleTestStepForAi(ModuleTestStep step) {
        if (step == null || step.endpoint == null) {
            return "- <invalid>";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("- endpointId=").append(nonEmpty(step.endpoint.getEndpointId(), "<empty>"));
        builder.append(" | order=").append(step.order);
        builder.append(" | kind=").append(step.kind.name());
        builder.append(" | method=").append(nonEmpty(step.endpoint.getHttpMethod(), "GET"));
        builder.append(" | path=").append(nonEmpty(step.endpoint.getPath(), "/"));
        builder.append(" | handler=").append(nonEmpty(step.endpoint.getMethodName(), "<unknown>"));
        if (!isEmpty(step.reason)) {
            builder.append(" | rule=").append(trimForLog(step.reason, 120));
        }
        return builder.toString();
    }

    private ModuleTestPlanAdjustment parseModuleTestPlanAdjustment(String responseText) {
        Object parsed = com.aitest.plugin.core.util.Jsons.parse(extractAiJsonPayload(responseText));
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(parsed);
        List<String> orderedIds = new ArrayList<String>();
        Map<String, String> reasons = new LinkedHashMap<String, String>();
        for (Object stepObject : com.aitest.plugin.core.util.Jsons.asArray(root.get("steps"))) {
            Map<String, Object> step = com.aitest.plugin.core.util.Jsons.asObject(stepObject);
            String endpointId = com.aitest.plugin.core.util.Jsons.asString(step.get("endpointId"));
            if (isEmpty(endpointId) || orderedIds.contains(endpointId)) {
                continue;
            }
            orderedIds.add(endpointId);
            String reason = com.aitest.plugin.core.util.Jsons.asString(step.get("reason"));
            if (!isEmpty(reason)) {
                reasons.put(endpointId, reason.trim());
            }
        }
        if (orderedIds.isEmpty()) {
            for (Object idObject : com.aitest.plugin.core.util.Jsons.asArray(root.get("orderedEndpointIds"))) {
                String endpointId = idObject == null ? "" : String.valueOf(idObject).trim();
                if (!isEmpty(endpointId) && !orderedIds.contains(endpointId)) {
                    orderedIds.add(endpointId);
                }
            }
        }
        if (orderedIds.isEmpty()) {
            throw new IllegalArgumentException("AI 未返回可用的模块步骤顺序");
        }
        return new ModuleTestPlanAdjustment(
            orderedIds,
            reasons,
            com.aitest.plugin.core.util.Jsons.asString(root.get("summary"))
        );
    }

    private int applyModuleTestPlanAdjustment(ModuleTestPlanAdjustment adjustment) {
        if (moduleTestPlan == null || adjustment == null) {
            return 0;
        }
        Map<String, ModuleTestStep> stepByEndpointId = new LinkedHashMap<String, ModuleTestStep>();
        List<String> previousOrder = new ArrayList<String>();
        for (ModuleTestStep step : moduleTestPlan.steps) {
            if (step == null || step.endpoint == null || isEmpty(step.endpoint.getEndpointId())) {
                continue;
            }
            stepByEndpointId.put(step.endpoint.getEndpointId(), step);
            previousOrder.add(step.endpoint.getEndpointId());
        }
        List<ModuleTestStep> reordered = new ArrayList<ModuleTestStep>();
        Set<String> included = new LinkedHashSet<String>();
        for (String endpointId : adjustment.orderedEndpointIds) {
            ModuleTestStep step = stepByEndpointId.get(endpointId);
            if (step != null && included.add(endpointId)) {
                reordered.add(step);
            }
        }
        for (ModuleTestStep step : moduleTestPlan.steps) {
            if (step != null && step.endpoint != null && included.add(step.endpoint.getEndpointId())) {
                reordered.add(step);
            }
        }
        int changedCount = 0;
        for (int i = 0; i < reordered.size(); i++) {
            ModuleTestStep step = reordered.get(i);
            String endpointId = step.endpoint == null ? "" : step.endpoint.getEndpointId();
            if (i >= previousOrder.size() || !Objects.equals(previousOrder.get(i), endpointId)) {
                changedCount++;
            }
            step.order = i + 1;
            String aiReason = adjustment.reasonByEndpointId.get(endpointId);
            if (!isEmpty(aiReason)) {
                step.aiReason = aiReason;
            }
        }
        moduleTestPlan.steps.clear();
        moduleTestPlan.steps.addAll(reordered);
        resetModuleTestPlanStatuses();
        moduleTestPlanTableModel.fireTableDataChanged();
        refreshModuleTestPlanSummaryLabel();
        if (!reordered.isEmpty()) {
            moduleTestPlanTable.getSelectionModel().setSelectionInterval(0, 0);
        }
        updateModuleTestStepDetail();
        updateModuleTestActionButtons();
        return changedCount;
    }

    private ModuleTestPlan buildModuleTestPlan(ModuleTestTarget target) {
        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>(target.endpoints);
        Collections.sort(endpoints, new Comparator<ApiEndpoint>() {
            @Override
            public int compare(ApiEndpoint left, ApiEndpoint right) {
                ModuleTestStepKind leftKind = classifyModuleTestStep(left);
                ModuleTestStepKind rightKind = classifyModuleTestStep(right);
                int priority = Integer.compare(leftKind.priority, rightKind.priority);
                if (priority != 0) {
                    return priority;
                }
                int methodCompare = nonEmpty(left.getHttpMethod(), "").compareToIgnoreCase(nonEmpty(right.getHttpMethod(), ""));
                if (methodCompare != 0) {
                    return methodCompare;
                }
                int pathCompare = nonEmpty(left.getPath(), "").compareToIgnoreCase(nonEmpty(right.getPath(), ""));
                if (pathCompare != 0) {
                    return pathCompare;
                }
                return nonEmpty(left.getMethodName(), "").compareToIgnoreCase(nonEmpty(right.getMethodName(), ""));
            }
        });
        List<ModuleTestStep> steps = new ArrayList<ModuleTestStep>();
        int order = 1;
        for (ApiEndpoint endpoint : endpoints) {
            ModuleTestStepKind kind = classifyModuleTestStep(endpoint);
            steps.add(new ModuleTestStep(order++, endpoint, kind, buildModuleTestStepReason(endpoint, kind)));
        }
        return new ModuleTestPlan(target.targetKey, target.displayName, steps);
    }

    private ModuleTestStepKind classifyModuleTestStep(ApiEndpoint endpoint) {
        String methodName = endpoint == null ? "" : nonEmpty(endpoint.getMethodName(), "").toLowerCase(Locale.ROOT);
        String path = endpoint == null ? "" : nonEmpty(endpoint.getPath(), "").toLowerCase(Locale.ROOT);
        String httpMethod = endpoint == null ? "" : nonEmpty(endpoint.getHttpMethod(), "").toUpperCase(Locale.ROOT);
        String combined = methodName + " " + path;
        if (containsAny(combined, "import", "upload", "batchimport")) {
            return ModuleTestStepKind.IMPORT;
        }
        if (containsAny(combined, "create", "add", "save", "insert")) {
            return ModuleTestStepKind.CREATE;
        }
        if (containsAny(combined, "update", "edit", "modify", "change", "enable", "disable", "submit", "audit")) {
            return ModuleTestStepKind.UPDATE;
        }
        if (containsAny(combined, "list", "page", "query", "detail", "get", "info", "search")) {
            return ModuleTestStepKind.QUERY;
        }
        if (containsAny(combined, "export", "download")) {
            return ModuleTestStepKind.EXPORT;
        }
        if (containsAny(combined, "delete", "remove", "clear", "cancel")) {
            return ModuleTestStepKind.DELETE;
        }
        if ("POST".equals(httpMethod)) {
            return ModuleTestStepKind.CREATE;
        }
        if ("PUT".equals(httpMethod) || "PATCH".equals(httpMethod)) {
            return ModuleTestStepKind.UPDATE;
        }
        if ("DELETE".equals(httpMethod)) {
            return ModuleTestStepKind.DELETE;
        }
        if ("GET".equals(httpMethod)) {
            return ModuleTestStepKind.QUERY;
        }
        return ModuleTestStepKind.OTHER;
    }

    private String buildModuleTestStepReason(ApiEndpoint endpoint, ModuleTestStepKind kind) {
        StringBuilder builder = new StringBuilder();
        builder.append("规划分类: ").append(kind.label).append('\n');
        builder.append("原因: ").append(kind.description).append('\n');
        builder.append("接口: ").append(nonEmpty(endpoint.getHttpMethod(), "GET"))
            .append(" ").append(nonEmpty(endpoint.getPath(), "/")).append('\n');
        builder.append("方法名: ").append(nonEmpty(endpoint.getMethodName(), "<unknown>")).append('\n');
        builder.append("控制器: ").append(nonEmpty(endpoint.getControllerClass(), "<unknown>"));
        return builder.toString();
    }

    private boolean containsAny(String text, String... keywords) {
        if (isEmpty(text) || keywords == null) {
            return false;
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        for (String keyword : keywords) {
            if (!isEmpty(keyword) && normalized.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private void moveSelectedModuleTestStep(int direction) {
        if (moduleTestPlan == null || direction == 0) {
            return;
        }
        int row = moduleTestPlanTable.getSelectedRow();
        if (row < 0) {
            return;
        }
        int targetRow = row + direction;
        if (targetRow < 0 || targetRow >= moduleTestPlan.steps.size()) {
            return;
        }
        Collections.swap(moduleTestPlan.steps, row, targetRow);
        for (int i = 0; i < moduleTestPlan.steps.size(); i++) {
            moduleTestPlan.steps.get(i).order = i + 1;
        }
        moduleTestPlanTableModel.fireTableDataChanged();
        moduleTestPlanTable.getSelectionModel().setSelectionInterval(targetRow, targetRow);
        updateModuleTestActionButtons();
    }

    private boolean moveModuleTestStepTo(int sourceRow, int targetRow) {
        if (moduleTestPlan == null) {
            return false;
        }
        int rowCount = moduleTestPlan.steps.size();
        if (sourceRow < 0 || sourceRow >= rowCount || targetRow < 0 || targetRow > rowCount) {
            return false;
        }
        int normalizedTarget = targetRow;
        if (normalizedTarget > sourceRow) {
            normalizedTarget--;
        }
        if (normalizedTarget < 0) {
            normalizedTarget = 0;
        }
        if (normalizedTarget >= rowCount) {
            normalizedTarget = rowCount - 1;
        }
        if (normalizedTarget == sourceRow) {
            return false;
        }
        ModuleTestStep moved = moduleTestPlan.steps.remove(sourceRow);
        moduleTestPlan.steps.add(normalizedTarget, moved);
        for (int i = 0; i < moduleTestPlan.steps.size(); i++) {
            moduleTestPlan.steps.get(i).order = i + 1;
        }
        moduleTestPlanTableModel.fireTableDataChanged();
        moduleTestPlanTable.getSelectionModel().setSelectionInterval(normalizedTarget, normalizedTarget);
        updateModuleTestStepDetail();
        refreshModuleTestBindingEditor();
        refreshModuleTestAvailableValuesArea();
        updateModuleTestActionButtons();
        return true;
    }

    private void updateModuleTestStepDetail() {
        int row = moduleTestPlanTable.getSelectedRow();
        ModuleTestStep step = moduleTestPlanTableModel.getStepAt(row);
        if (step == null) {
            moduleTestStepDetailArea.setText("选择计划步骤后，这里会显示排序原因与执行摘要。");
            refreshModuleTestAvailableValuesArea();
            return;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("步骤 ").append(step.order).append(" · ").append(step.kind.label).append('\n');
        builder.append(nonEmpty(step.endpoint.getHttpMethod(), "GET"))
            .append(" ")
            .append(nonEmpty(step.endpoint.getPath(), "/")).append('\n');
        if (!isEmpty(step.reason)) {
            builder.append('\n').append("默认排序依据").append('\n').append(step.reason);
        }
        if (!isEmpty(step.aiReason)) {
            builder.append('\n').append('\n').append("AI 细化依据").append('\n').append(step.aiReason);
        }
        String availableValues = buildPriorModuleStepValuesSummary(step);
        if (!isEmpty(availableValues)) {
            builder.append('\n').append('\n').append("前序可用变量").append('\n').append(availableValues);
        }
        if (!isEmpty(step.bindingSummary)) {
            builder.append('\n').append('\n').append("最近一次变量注入").append('\n').append(step.bindingSummary);
        }
        if (!isEmpty(step.manualBindingText)) {
            builder.append('\n').append('\n').append("手工映射规则").append('\n')
                .append(trimForLog(step.manualBindingText, 800));
        }
        if (!isEmpty(step.outputSummary)) {
            builder.append('\n').append('\n').append("最近一次产出变量").append('\n').append(step.outputSummary);
        }
        if (!isEmpty(step.executionSummary)) {
            builder.append('\n').append('\n').append("最近执行摘要").append('\n')
                .append(step.executionSummary);
        }
        moduleTestStepDetailArea.setText(builder.toString().trim());
        moduleTestStepDetailArea.setCaretPosition(0);
        refreshModuleTestAvailableValuesArea();
    }

    private String buildPriorModuleStepValuesSummary(ModuleTestStep targetStep) {
        if (moduleTestPlan == null || targetStep == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        int shown = 0;
        for (ModuleTestStep step : moduleTestPlan.steps) {
            if (step == null || step.order >= targetStep.order || step.producedValues.isEmpty()) {
                continue;
            }
            if (shown >= 4) {
                builder.append("- ...");
                break;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            shown++;
            builder.append("步骤 ").append(step.order).append(": ")
                .append(trimForLog(formatSampleValueLines(step.producedValues, 4), 320).replace('\n', ' '));
        }
        return builder.toString().trim();
    }

    private void refreshModuleTestAvailableValuesArea() {
        ModuleTestStep step = moduleTestPlanTableModel.getStepAt(moduleTestPlanTable.getSelectedRow());
        if (step == null) {
            moduleTestAvailableValuesArea.setText("选择计划步骤后，这里会展示前序步骤产出的可引用变量。");
            moduleTestAvailableValuesArea.setCaretPosition(0);
            return;
        }
        moduleTestAvailableValuesArea.setText(buildModuleAvailableValuesText(step));
        moduleTestAvailableValuesArea.setCaretPosition(0);
    }

    private String buildModuleAvailableValuesText(ModuleTestStep targetStep) {
        if (moduleTestPlan == null || targetStep == null) {
            return "当前没有可用变量。";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("引用规则").append('\n');
        builder.append("- 写法 1: targetField=id").append('\n');
        builder.append("- 写法 2: targetField=2.id").append('\n');
        builder.append("- 写法 3: targetField=step2.orderNo").append('\n');
        builder.append("- 双击“推荐映射”中的一行可直接插入").append('\n');

        String suggestions = buildModuleBindingSuggestions(targetStep);
        if (!isEmpty(suggestions)) {
            builder.append('\n').append("推荐映射").append('\n').append(suggestions);
        }

        boolean hasValues = false;
        for (ModuleTestStep step : moduleTestPlan.steps) {
            if (step == null || step.order >= targetStep.order || step.producedValues.isEmpty()) {
                continue;
            }
            hasValues = true;
            builder.append('\n').append('\n').append("步骤 ").append(step.order)
                .append(" · ")
                .append(nonEmpty(step.endpoint.getHttpMethod(), "GET"))
                .append(" ")
                .append(nonEmpty(step.endpoint.getPath(), "/"))
                .append('\n')
                .append(formatSampleValueLines(step.producedValues, 12));
        }
        if (!hasValues) {
            builder.append('\n').append('\n').append("前序步骤尚未产出可引用变量。");
        }
        return builder.toString().trim();
    }

    private void insertSuggestedModuleBindingFromAvailableValues(MouseEvent event) {
        ModuleTestStep step = moduleTestPlanTableModel.getStepAt(moduleTestPlanTable.getSelectedRow());
        if (step == null || event == null) {
            return;
        }
        String suggestion = extractModuleBindingSuggestionAtPoint(event.getPoint());
        if (isEmpty(suggestion)) {
            return;
        }
        String updated = mergeModuleBindingSuggestion(step.manualBindingText, suggestion);
        step.manualBindingText = updated;
        loadingModuleTestBinding = true;
        try {
            moduleTestBindingArea.setText(isEmpty(updated) ? defaultModuleTestBindingEditorText() : updated);
            moduleTestBindingArea.setCaretPosition(0);
        } finally {
            loadingModuleTestBinding = false;
        }
        updateModuleTestStepDetail();
    }

    private String extractModuleBindingSuggestionAtPoint(java.awt.Point point) {
        if (point == null) {
            return "";
        }
        try {
            int offset = moduleTestAvailableValuesArea.viewToModel2D(point);
            if (offset < 0) {
                return "";
            }
            int line = moduleTestAvailableValuesArea.getLineOfOffset(offset);
            String text = moduleTestAvailableValuesArea.getText();
            String[] lines = text == null ? new String[0] : text.split("\\r?\\n", -1);
            if (line < 0 || line >= lines.length) {
                return "";
            }
            String section = currentModuleAvailableValuesSection(lines, line);
            String rawLine = lines[line] == null ? "" : lines[line].trim();
            if (!"推荐映射".equals(section) || !rawLine.startsWith("- ")) {
                return "";
            }
            String suggestion = rawLine.substring(2).trim();
            int index = suggestion.indexOf('=');
            if (index <= 0 || index >= suggestion.length() - 1) {
                return "";
            }
            return suggestion;
        } catch (Exception ignored) {
            return "";
        }
    }

    private String currentModuleAvailableValuesSection(String[] lines, int targetLine) {
        if (lines == null || targetLine < 0) {
            return "";
        }
        String section = "";
        for (int i = 0; i <= targetLine && i < lines.length; i++) {
            String line = lines[i] == null ? "" : lines[i].trim();
            if (isEmpty(line) || line.startsWith("- ")) {
                continue;
            }
            section = line;
        }
        return section;
    }

    private String mergeModuleBindingSuggestion(String existingText, String suggestion) {
        if (isEmpty(suggestion)) {
            return isEmpty(existingText) ? "" : existingText.trim();
        }
        int separator = suggestion.indexOf('=');
        if (separator <= 0) {
            return isEmpty(existingText) ? suggestion.trim() : existingText.trim();
        }
        String targetField = normalizeSchemaName(suggestion.substring(0, separator).trim());
        List<String> lines = new ArrayList<String>();
        boolean replaced = false;
        if (!isEmpty(existingText)) {
            for (String rawLine : existingText.split("\\r?\\n")) {
                String line = rawLine == null ? "" : rawLine.trim();
                if (isEmpty(line)) {
                    continue;
                }
                if (line.startsWith("#")) {
                    lines.add(rawLine);
                    continue;
                }
                int index = line.indexOf('=');
                if (index > 0 && normalizeSchemaName(line.substring(0, index).trim()).equals(targetField)) {
                    if (!replaced) {
                        lines.add(suggestion);
                        replaced = true;
                    }
                    continue;
                }
                lines.add(rawLine);
            }
        }
        if (!replaced) {
            lines.add(suggestion);
        }
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            if (isEmpty(line)) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line.trim());
        }
        return builder.toString().trim();
    }

    private String buildModuleBindingSuggestions(ModuleTestStep targetStep) {
        if (targetStep == null || targetStep.endpoint == null || moduleTestPlan == null) {
            return "";
        }
        Set<String> candidateFields = collectModuleBindingTargetFields(targetStep.endpoint);
        if (candidateFields.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (String field : candidateFields) {
            if (count >= 8) {
                break;
            }
            String suggestion = findSuggestedBindingForField(field, targetStep.order);
            if (isEmpty(suggestion)) {
                continue;
            }
            count++;
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append("- ").append(field).append("=").append(suggestion);
        }
        return builder.toString().trim();
    }

    private Set<String> collectModuleBindingTargetFields(ApiEndpoint endpoint) {
        LinkedHashSet<String> fields = new LinkedHashSet<String>();
        if (endpoint == null) {
            return fields;
        }
        for (EndpointParameter parameter : endpoint.getParameters()) {
            if (parameter == null || isEmpty(parameter.getName())) {
                continue;
            }
            String normalized = normalizeSchemaName(parameter.getName());
            if (looksLikeModuleBindableField(normalized)) {
                fields.add(parameter.getName());
            }
        }
        DtoDefinition dtoDefinition = findDtoDefinition(endpoint.getRequestBodyType());
        if (dtoDefinition != null) {
            for (DtoField field : dtoDefinition.getFields()) {
                if (field == null || isEmpty(field.getName())) {
                    continue;
                }
                String normalized = normalizeSchemaName(field.getName());
                if (looksLikeModuleBindableField(normalized)) {
                    fields.add(field.getName());
                }
            }
        }
        return fields;
    }

    private String findSuggestedBindingForField(String targetField, int beforeOrder) {
        if (moduleTestPlan == null || isEmpty(targetField)) {
            return "";
        }
        String normalizedTarget = normalizeSchemaName(targetField);
        String fallback = "";
        for (ModuleTestStep step : moduleTestPlan.steps) {
            if (step == null || step.order >= beforeOrder || step.producedValues.isEmpty()) {
                continue;
            }
            for (String candidate : candidateSourceKeys(normalizedTarget, normalizedTarget)) {
                if (step.producedValues.containsKey(normalizeSchemaName(candidate))) {
                    String explicit = step.order + "." + candidate;
                    if (normalizeSchemaName(candidate).equals(normalizedTarget)) {
                        return explicit;
                    }
                    if (isEmpty(fallback)) {
                        fallback = explicit;
                    }
                }
            }
        }
        return fallback;
    }

    private String defaultModuleTestBindingEditorText() {
        return "# 一行一条映射，格式: 目标字段=来源字段\n"
            + "# 示例: id=2.id\n"
            + "# 示例: userId=id\n"
            + "# 左侧写当前步骤的字段名；右侧可写上一步/前序步骤里提取出的字段\n"
            + "# 支持 step2.id 或 2.id 这种按步骤引用";
    }

    private void refreshModuleTestBindingEditor() {
        ModuleTestStep step = moduleTestPlanTableModel.getStepAt(moduleTestPlanTable.getSelectedRow());
        loadingModuleTestBinding = true;
        try {
            moduleTestBindingArea.setText(step == null || isEmpty(step.manualBindingText)
                ? defaultModuleTestBindingEditorText()
                : step.manualBindingText);
            moduleTestBindingArea.setCaretPosition(0);
        } finally {
            loadingModuleTestBinding = false;
        }
    }

    private void persistSelectedModuleTestBinding() {
        if (loadingModuleTestBinding) {
            return;
        }
        ModuleTestStep step = moduleTestPlanTableModel.getStepAt(moduleTestPlanTable.getSelectedRow());
        if (step == null) {
            return;
        }
        String text = moduleTestBindingArea.getText();
        if (text == null) {
            step.manualBindingText = "";
            return;
        }
        String trimmed = text.trim();
        step.manualBindingText = trimmed.equals(defaultModuleTestBindingEditorText().trim()) ? "" : trimmed;
        updateModuleTestStepDetail();
    }

    private void startModuleTestPlan() {
        runModuleTestPlan(0, moduleTestPlan == null ? 0 : moduleTestPlan.steps.size(), false, false);
    }

    private void retrySelectedModuleTestStepOnly() {
        int stepIndex = resolveModuleRetryStepIndex();
        if (stepIndex < 0) {
            return;
        }
        runModuleTestPlan(stepIndex, stepIndex + 1, false, true);
    }

    private void resumeModuleTestPlanFromSelection() {
        int startIndex = resolveModuleResumeStartIndex();
        if (startIndex < 0) {
            return;
        }
        runModuleTestPlan(startIndex, moduleTestPlan == null ? startIndex : moduleTestPlan.steps.size(), true, false);
    }

    private int resolveModuleRetryStepIndex() {
        if (moduleTestPlan == null || moduleTestPlan.steps.isEmpty()) {
            return -1;
        }
        int selectedRow = moduleTestPlanTable.getSelectedRow();
        if (selectedRow < 0 || selectedRow >= moduleTestPlan.steps.size()) {
            return -1;
        }
        ModuleTestStep selectedStep = moduleTestPlan.steps.get(selectedRow);
        return selectedStep != null && selectedStep.enabled ? selectedRow : -1;
    }

    private int resolveModuleResumeStartIndex() {
        if (moduleTestPlan == null || moduleTestPlan.steps.isEmpty()) {
            return -1;
        }
        int selectedRow = moduleTestPlanTable.getSelectedRow();
        if (selectedRow >= 0 && selectedRow < moduleTestPlan.steps.size()) {
            ModuleTestStep selectedStep = moduleTestPlan.steps.get(selectedRow);
            if (selectedStep != null && selectedStep.enabled) {
                return selectedRow;
            }
        }
        for (int i = 0; i < moduleTestPlan.steps.size(); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step != null && step.enabled && step.status == ModuleTestStepStatus.FAILED) {
                return i;
            }
        }
        for (int i = 0; i < moduleTestPlan.steps.size(); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step != null && step.enabled && step.status != ModuleTestStepStatus.PASSED) {
                return i;
            }
        }
        return -1;
    }

    private void runModuleTestPlan(final int startIndex,
                                   final int endIndexExclusive,
                                   final boolean resume,
                                   final boolean singleStepRetry) {
        if (moduleTestPlan == null || !moduleTestPlan.hasEnabledSteps()) {
            return;
        }
        if (latestAnalysis == null) {
            setStatus(PluginStatus.ANALYSIS_REQUIRED);
            return;
        }
        if (!serviceAvailable) {
            setStatus(PluginStatus.SERVICE_UNAVAILABLE_FOR_AI);
            return;
        }
        AiAgentConfig aiConfig = buildAiAgentConfig();
        if (aiConfig == null) {
            return;
        }
        String baseUrl = baseUrlField.getText().trim();
        if (isEmpty(baseUrl)) {
            setStatus(PluginStatus.BASE_URL_REQUIRED);
            baseUrlField.requestFocusInWindow();
            return;
        }
        if (startIndex < 0 || startIndex >= moduleTestPlan.steps.size()) {
            return;
        }
        if (endIndexExclusive <= startIndex) {
            return;
        }
        final int boundedEndIndexExclusive = Math.min(endIndexExclusive, moduleTestPlan.steps.size());
        final String operationId = "@module-test:" + moduleTestPlan.targetKey;
        final long runId = beginOperation(operationId);
        if (runId < 0L) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        if (singleStepRetry) {
            prepareSingleModuleStepRetry(startIndex);
            appendModuleTestLog("仅重试第 " + moduleTestPlan.steps.get(startIndex).order + " 步: " + moduleTestPlan.displayName);
        } else if (resume) {
            prepareModuleTestPlanForResume(startIndex);
            appendModuleTestLog("从第 " + moduleTestPlan.steps.get(startIndex).order + " 步继续执行: " + moduleTestPlan.displayName);
        } else {
            resetModuleTestPlanStatuses();
            moduleTestLogArea.setText("开始执行模块测试计划: " + moduleTestPlan.displayName);
        }
        updateModuleTestActionButtons();
        setStatus(PluginStatus.TEST_RUNNING,
            singleStepRetry ? "自动模块测试正在重试当前步骤" : (resume ? "自动模块测试继续执行中" : "自动模块测试执行中"));
        workbenchTabs.setSelectedIndex(1);

        Task.Backgroundable task = new Task.Backgroundable(project, "AI 自动模块测试", true) {
            private Throwable failure;
            private String failureMessage = "";

            @Override
            public void run(ProgressIndicator indicator) {
                attachOperationIndicator(operationId, runId, indicator);
                if (isOperationStopRequested(operationId, runId)) {
                    return;
                }
                ModuleExecutionMemory executionMemory = buildModuleExecutionMemorySeed(startIndex);
                int enabledCount = countEnabledModuleStepsInRange(startIndex, boundedEndIndexExclusive);
                int completedCount = 0;
                for (int i = startIndex; i < boundedEndIndexExclusive; i++) {
                    ModuleTestStep step = moduleTestPlan.steps.get(i);
                    if (!step.enabled) {
                        if (!resume && !singleStepRetry) {
                            updateModuleTestStepState(step, ModuleTestStepStatus.SKIPPED, "已禁用，未执行");
                        }
                        continue;
                    }
                    if (isOperationStopRequested(operationId, runId)) {
                        return;
                    }
                    completedCount++;
                    indicator.setIndeterminate(false);
                    indicator.setText("自动模块测试: " + nonEmpty(step.endpoint.getHttpMethod(), "GET") + " " + nonEmpty(step.endpoint.getPath(), "/"));
                    indicator.setFraction(enabledCount <= 0 ? 0.0d : Math.min(0.98d, ((double) (completedCount - 1)) / (double) enabledCount));
                    appendModuleTestLog("开始第 " + step.order + " 步: "
                        + nonEmpty(step.endpoint.getHttpMethod(), "GET") + " " + nonEmpty(step.endpoint.getPath(), "/"));
                    updateModuleTestStepState(step, ModuleTestStepStatus.RUNNING, "AI 正在分析并测试");
                    try {
                        RequestEditorState requestState = resolveRequestStateForEndpoint(step.endpoint);
                        BindingApplicationResult bindingResult = applyModuleTestStepBindings(step, requestState, executionMemory);
                        requestState = bindingResult.state;
                        step.bindingSummary = bindingResult.summary;
                        if (!isEmpty(bindingResult.summary)) {
                            appendModuleTestLog("步骤 " + step.order + " 变量注入:\n" + bindingResult.summary);
                            updateModuleTestStepDetail();
                        }
                        RequestDraftParseResult requestDraft = parseRequestDraft(step.endpoint, requestState);
                        LocalRequestValidation validation = validateLocalRequest(step.endpoint, requestDraft);
                        if (validation != null && !validation.warnings.isEmpty()) {
                            for (String warning : validation.warnings) {
                                appendModuleTestLog("本地校验警告 [" + step.endpoint.getMethodName() + "]: " + warning);
                            }
                        }
                        EndpointTestConfig endpointConfig = new EndpointTestConfig(
                            baseUrl,
                            Collections.<String, String>emptyMap(),
                            buildRequestDraftText(requestState),
                            buildModuleExecutionContextSummary(step.endpoint, executionMemory)
                        );
                        EndpointTestReport report = new EndpointTestAgent(
                            Paths.get(project.getBasePath()),
                            latestAnalysis.getApiAnalysisResult(),
                            latestAnalysis.getSchemaReadResult() == null ? null : latestAnalysis.getSchemaReadResult().getSnapshot(),
                            step.endpoint,
                            latestAnalysis.getResolvedDatasourceConfig(),
                            endpointConfig,
                            aiConfig,
                            new AgentLogger() {
                                @Override
                                public void log(String category, String message) {
                                    IDEA_LOG.info("MODULE-AI[" + category + "] " + message);
                                    fileLogger.appendPlugin("MODULE-AI[" + category + "] " + message);
                                    String uiMessage = toUiAgentMessage(category, message);
                                    if (!isEmpty(uiMessage)) {
                                        appendModuleTestLog("步骤 " + step.order + ": " + uiMessage);
                                    }
                                }

                                @Override
                                public void logAiRequest(int round, String requestJson) {
                                    fileLogger.appendAi("MODULE STEP " + step.order + " ROUND " + round + " REQUEST\n" + requestJson);
                                }

                                @Override
                                public void logAiResponse(int round, String responseJson) {
                                    fileLogger.appendAi("MODULE STEP " + step.order + " ROUND " + round + " RESPONSE\n" + responseJson);
                                }

                                @Override
                                public void logToolCall(String toolName, String argumentsJson, String resultJson) {
                                    fileLogger.appendAi("MODULE STEP " + step.order + " TOOL " + toolName + " ARGS\n"
                                        + argumentsJson + "\nRESULT\n" + resultJson);
                                }

                                @Override
                                public void logToolError(String toolName, String argumentsJson, String errorMessage) {
                                    fileLogger.appendAi("MODULE STEP " + step.order + " TOOL " + toolName + " ARGS\n"
                                        + argumentsJson + "\nERROR\n" + errorMessage);
                                }
                            },
                            new LinkedHashMap<String, String>(),
                            createReadonlyQueryExecutor(),
                            new IdeaPsiSourceProvider(project, Paths.get(project.getBasePath())),
                            AiRateLimiterService.getInstance(project).getLimiter(aiConfig),
                            () -> isOperationStopRequested(operationId, runId) || indicator.isCanceled()
                        ).run();
                        applyModuleTestEndpointSuccess(step.endpoint, report);
                        String stepSummary = buildAiSummaryText(report);
                        updateModuleTestStepState(step, ModuleTestStepStatus.PASSED, stepSummary);
                        appendModuleTestLog("步骤 " + step.order + " 完成: " + stepSummary);
                        appendModuleExecutionContext(executionMemory.timeline, step, report);
                        rememberModuleExecutionMemory(executionMemory, step, report, requestState);
                    } catch (Throwable throwable) {
                        failure = throwable;
                        failureMessage = "步骤 " + step.order + " 失败: " + safeMessage(throwable);
                        applyModuleTestEndpointFailure(step.endpoint, throwable);
                        updateModuleTestStepState(step, ModuleTestStepStatus.FAILED, safeMessage(throwable));
                        appendModuleTestLog(failureMessage);
                        return;
                    }
                    indicator.setFraction(enabledCount <= 0 ? 1.0d : Math.min(1.0d, ((double) completedCount) / (double) enabledCount));
                }
            }

            @Override
            public void onSuccess() {
                boolean stopped = isOperationStopRequested(operationId, runId);
                finishOperation(operationId, runId);
                updateEndpointActionButtons(true);
                if (stopped) {
                    appendModuleTestLog("模块测试已停止。");
                    setStatus(PluginStatus.CANCELLED);
                    return;
                }
                if (failure != null) {
                    setStatus(PluginStatus.TEST_FAILED, failureMessage);
                    return;
                }
                if (singleStepRetry) {
                    appendModuleTestLog("当前步骤重试完成。");
                    setStatus(PluginStatus.TEST_COMPLETED, "当前步骤重试完成");
                    return;
                }
                appendModuleTestLog("模块测试计划执行完成。");
                setStatus(PluginStatus.TEST_COMPLETED, "模块测试完成");
            }

            @Override
            public void onThrowable(Throwable error) {
                finishOperation(operationId, runId);
                updateEndpointActionButtons(true);
                appendModuleTestLog("模块测试异常: " + safeMessage(error));
                setStatus(PluginStatus.TEST_FAILED, "模块测试异常");
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private void resetModuleTestPlanStatuses() {
        if (moduleTestPlan == null) {
            return;
        }
        for (ModuleTestStep step : moduleTestPlan.steps) {
            step.executionSummary = "";
            step.bindingSummary = "";
            step.outputSummary = "";
            step.producedValues.clear();
            step.status = step.enabled ? ModuleTestStepStatus.PENDING : ModuleTestStepStatus.SKIPPED;
        }
        moduleTestPlanTableModel.fireTableDataChanged();
        updateModuleTestStepDetail();
    }

    private void prepareModuleTestPlanForResume(int startIndex) {
        if (moduleTestPlan == null || startIndex < 0 || startIndex >= moduleTestPlan.steps.size()) {
            return;
        }
        for (int i = startIndex; i < moduleTestPlan.steps.size(); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step == null) {
                continue;
            }
            step.bindingSummary = "";
            step.executionSummary = "";
            step.outputSummary = "";
            step.producedValues.clear();
            step.status = step.enabled ? ModuleTestStepStatus.PENDING : ModuleTestStepStatus.SKIPPED;
        }
        moduleTestPlanTableModel.fireTableDataChanged();
        moduleTestPlanTable.getSelectionModel().setSelectionInterval(startIndex, startIndex);
        updateModuleTestStepDetail();
        refreshModuleTestBindingEditor();
    }

    private void prepareSingleModuleStepRetry(int stepIndex) {
        if (moduleTestPlan == null || stepIndex < 0 || stepIndex >= moduleTestPlan.steps.size()) {
            return;
        }
        ModuleTestStep step = moduleTestPlan.steps.get(stepIndex);
        if (step == null) {
            return;
        }
        step.bindingSummary = "";
        step.executionSummary = "";
        step.outputSummary = "";
        step.producedValues.clear();
        step.status = step.enabled ? ModuleTestStepStatus.PENDING : ModuleTestStepStatus.SKIPPED;
        moduleTestPlanTableModel.fireTableRowsUpdated(stepIndex, stepIndex);
        moduleTestPlanTable.getSelectionModel().setSelectionInterval(stepIndex, stepIndex);
        updateModuleTestStepDetail();
        refreshModuleTestBindingEditor();
    }

    private int countEnabledModuleStepsFrom(int startIndex) {
        if (moduleTestPlan == null) {
            return 0;
        }
        int count = 0;
        for (int i = Math.max(0, startIndex); i < moduleTestPlan.steps.size(); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step != null && step.enabled) {
                count++;
            }
        }
        return count;
    }

    private int countEnabledModuleStepsInRange(int startIndex, int endIndexExclusive) {
        if (moduleTestPlan == null) {
            return 0;
        }
        int count = 0;
        for (int i = Math.max(0, startIndex); i < Math.min(endIndexExclusive, moduleTestPlan.steps.size()); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step != null && step.enabled) {
                count++;
            }
        }
        return count;
    }

    private ModuleExecutionMemory buildModuleExecutionMemorySeed(int startIndex) {
        ModuleExecutionMemory memory = new ModuleExecutionMemory();
        if (moduleTestPlan == null || startIndex <= 0) {
            return memory;
        }
        for (int i = 0; i < Math.min(startIndex, moduleTestPlan.steps.size()); i++) {
            ModuleTestStep step = moduleTestPlan.steps.get(i);
            if (step == null || step.status != ModuleTestStepStatus.PASSED) {
                continue;
            }
            mergeRelationHints(memory.relationHints, inferRelationHints(step.endpoint));
            mergeSampleValues(memory.sampleValues, step.producedValues);
            mergeSampleValues(memory.latestOutputValues, step.producedValues);
            if (!step.producedValues.isEmpty()) {
                memory.stepOutputValuesByOrder.put(Integer.valueOf(step.order), copySampleValuesMap(step.producedValues));
            }
            if (!isEmpty(step.executionSummary)) {
                if (memory.timeline.length() > 0) {
                    memory.timeline.append("\n\n");
                }
                memory.timeline.append("步骤 ").append(step.order)
                    .append(" - ")
                    .append(nonEmpty(step.endpoint.getHttpMethod(), "GET"))
                    .append(" ")
                    .append(nonEmpty(step.endpoint.getPath(), "/"))
                    .append('\n')
                    .append(trimForLog(step.executionSummary, 240));
            }
        }
        return memory;
    }

    private void appendModuleExecutionContext(StringBuilder builder, ModuleTestStep step, EndpointTestReport report) {
        if (builder == null || step == null || report == null) {
            return;
        }
        if (builder.length() > 0) {
            builder.append("\n\n");
        }
        builder.append("步骤 ").append(step.order)
            .append(" - ")
            .append(nonEmpty(step.endpoint.getHttpMethod(), "GET"))
            .append(" ")
            .append(nonEmpty(step.endpoint.getPath(), "/"))
            .append('\n')
            .append(trimForLog(buildAiSummaryText(report), 240));
    }

    private BindingApplicationResult applyModuleTestStepBindings(ModuleTestStep step,
                                                                 RequestEditorState sourceState,
                                                                 ModuleExecutionMemory executionMemory) {
        RequestEditorState state = sourceState == null ? new RequestEditorState() : copyRequestEditorState(sourceState);
        BindingApplicationResult result = new BindingApplicationResult(state);
        Map<String, String> manualBindings = parseModuleTestBindings(step == null ? "" : step.manualBindingText);
        applyBindingsToRows(state.pathParamRows, executionMemory, manualBindings, result, true, false);
        applyBindingsToRows(state.queryParamRows, executionMemory, manualBindings, result, true, false);
        applyBindingsToRows(state.headerRows, executionMemory, manualBindings, result, false, true);
        applyBindingsToRows(state.formDataRows, executionMemory, manualBindings, result, true, false);
        applyBindingsToRows(state.formUrlEncodedRows, executionMemory, manualBindings, result, true, false);
        if (state.bodyMode == RequestBodyMode.JSON && !isEmpty(state.jsonBodyText)) {
            state.jsonBodyText = applyBindingsToJsonText(state.jsonBodyText, executionMemory, manualBindings, result);
        }
        return result;
    }

    private Map<String, String> parseModuleTestBindings(String text) {
        Map<String, String> bindings = new LinkedHashMap<String, String>();
        if (isEmpty(text)) {
            return bindings;
        }
        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (isEmpty(line) || line.startsWith("#")) {
                continue;
            }
            int index = line.indexOf('=');
            if (index <= 0 || index >= line.length() - 1) {
                continue;
            }
            String target = normalizeSchemaName(line.substring(0, index).trim());
            String source = line.substring(index + 1).trim();
            if (!isEmpty(target) && !isEmpty(source)) {
                bindings.put(target, source);
            }
        }
        return bindings;
    }

    private void applyBindingsToRows(List<RequestKeyValueRow> rows,
                                     ModuleExecutionMemory executionMemory,
                                     Map<String, String> manualBindings,
                                     BindingApplicationResult result,
                                     boolean allowAutoBinding,
                                     boolean manualOnly) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key) || row.valueType == RequestValueType.FILE) {
                continue;
            }
            String targetField = normalizeSchemaName(row.key);
            String manualSource = manualBindings.get(targetField);
            String resolved = resolveManualBindingValue(manualSource, targetField, executionMemory);
            if (!isEmpty(resolved) && !Objects.equals(nonEmpty(row.value, ""), resolved)) {
                row.value = resolved;
                result.record("手工", row.key, manualSource, resolved);
                continue;
            }
            if (manualOnly || !allowAutoBinding) {
                continue;
            }
            String autoValue = resolveAutoBindingValue(row.key, row.value, executionMemory);
            if (!isEmpty(autoValue) && !Objects.equals(nonEmpty(row.value, ""), autoValue)) {
                row.value = autoValue;
                result.record("自动", row.key, "latest", autoValue);
            }
        }
    }

    private String applyBindingsToJsonText(String text,
                                           ModuleExecutionMemory executionMemory,
                                           Map<String, String> manualBindings,
                                           BindingApplicationResult result) {
        try {
            Object parsed = com.aitest.plugin.core.util.Jsons.parse(text);
            Object updated = applyBindingsToJsonNode(parsed, executionMemory, manualBindings, result);
            return prettyJson(updated, 0);
        } catch (Exception ignored) {
            return text;
        }
    }

    private Object applyBindingsToJsonNode(Object node,
                                           ModuleExecutionMemory executionMemory,
                                           Map<String, String> manualBindings,
                                           BindingApplicationResult result) {
        if (node instanceof Map) {
            Map<String, Object> map = com.aitest.plugin.core.util.Jsons.asObject(node);
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                String fieldName = entry.getKey();
                Object value = entry.getValue();
                String targetField = normalizeSchemaName(fieldName);
                String manualSource = manualBindings.get(targetField);
                String resolvedManual = resolveManualBindingValue(manualSource, targetField, executionMemory);
                if (!isEmpty(resolvedManual)) {
                    if (shouldReplaceJsonValue(value, true, fieldName, executionMemory)) {
                        entry.setValue(castBindingValueForJson(value, resolvedManual));
                        result.record("手工", fieldName, manualSource, resolvedManual);
                        continue;
                    }
                }
                if (value instanceof Map || value instanceof List) {
                    entry.setValue(applyBindingsToJsonNode(value, executionMemory, manualBindings, result));
                    continue;
                }
                String autoValue = resolveAutoBindingValue(fieldName, value == null ? "" : String.valueOf(value), executionMemory);
                if (!isEmpty(autoValue) && shouldReplaceJsonValue(value, false, fieldName, executionMemory)) {
                    entry.setValue(castBindingValueForJson(value, autoValue));
                    result.record("自动", fieldName, "latest", autoValue);
                }
            }
            return map;
        }
        if (node instanceof List) {
            List<Object> values = com.aitest.plugin.core.util.Jsons.asArray(node);
            for (int i = 0; i < values.size(); i++) {
                Object value = values.get(i);
                if (value instanceof Map || value instanceof List) {
                    values.set(i, applyBindingsToJsonNode(value, executionMemory, manualBindings, result));
                }
            }
            return values;
        }
        return node;
    }

    private boolean shouldReplaceJsonValue(Object currentValue,
                                           boolean manualBinding,
                                           String fieldName,
                                           ModuleExecutionMemory executionMemory) {
        if (manualBinding) {
            return true;
        }
        return shouldAutoInjectValue(fieldName, currentValue == null ? "" : String.valueOf(currentValue), executionMemory);
    }

    private Object castBindingValueForJson(Object currentValue, String resolvedValue) {
        if (currentValue instanceof Number) {
            try {
                if (currentValue instanceof Integer || currentValue instanceof Long) {
                    return Long.parseLong(resolvedValue);
                }
                if (currentValue instanceof Float || currentValue instanceof Double) {
                    return Double.parseDouble(resolvedValue);
                }
            } catch (NumberFormatException ignored) {
                return resolvedValue;
            }
        }
        if (currentValue instanceof Boolean) {
            return Boolean.parseBoolean(resolvedValue);
        }
        return resolvedValue;
    }

    private String resolveManualBindingValue(String source,
                                             String targetField,
                                             ModuleExecutionMemory executionMemory) {
        if (isEmpty(source) || executionMemory == null) {
            return "";
        }
        String trimmed = source.trim();
        Matcher matcher = Pattern.compile("^(?:step)?(\\d+)\\.([A-Za-z0-9_]+)$", Pattern.CASE_INSENSITIVE).matcher(trimmed);
        if (matcher.matches()) {
            int stepOrder = Integer.parseInt(matcher.group(1));
            return firstMemoryValue(executionMemory.stepOutputValuesByOrder.get(Integer.valueOf(stepOrder)), matcher.group(2), targetField);
        }
        return firstMemoryValue(executionMemory.latestOutputValues, trimmed, targetField);
    }

    private String resolveAutoBindingValue(String fieldName,
                                           String currentValue,
                                           ModuleExecutionMemory executionMemory) {
        if (!shouldAutoInjectValue(fieldName, currentValue, executionMemory)) {
            return "";
        }
        return firstMemoryValue(executionMemory == null ? null : executionMemory.latestOutputValues, fieldName, fieldName);
    }

    private boolean shouldAutoInjectValue(String fieldName,
                                          String currentValue,
                                          ModuleExecutionMemory executionMemory) {
        if (executionMemory == null || executionMemory.latestOutputValues.isEmpty() || isEmpty(fieldName)) {
            return false;
        }
        String normalized = normalizeSchemaName(fieldName);
        if (!hasMemoryValue(executionMemory.latestOutputValues, normalized, normalized)) {
            return false;
        }
        String value = nonEmpty(currentValue, "").trim();
        if (isEmpty(value)) {
            return true;
        }
        if ("null".equalsIgnoreCase(value) || "<空>".equals(value) || "undefined".equalsIgnoreCase(value)) {
            return true;
        }
        if (looksLikeRelationField(fieldName) && ("0".equals(value) || "-1".equals(value))) {
            return true;
        }
        return value.startsWith("${") || value.startsWith("#{") || value.contains("<请填写") || value.contains("<必填");
    }

    private boolean hasMemoryValue(Map<String, List<String>> values, String sourceField, String targetField) {
        return !isEmpty(firstMemoryValue(values, sourceField, targetField));
    }

    private String firstMemoryValue(Map<String, List<String>> values, String sourceField, String targetField) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        for (String candidate : candidateSourceKeys(sourceField, targetField)) {
            List<String> entries = values.get(normalizeSchemaName(candidate));
            if (entries != null && !entries.isEmpty() && !isEmpty(entries.get(0))) {
                return entries.get(0);
            }
        }
        return "";
    }

    private List<String> candidateSourceKeys(String sourceField, String targetField) {
        LinkedHashSet<String> keys = new LinkedHashSet<String>();
        if (!isEmpty(sourceField)) {
            String normalizedSource = normalizeSchemaName(sourceField);
            keys.add(normalizedSource);
            if (normalizedSource.endsWith("ids")) {
                keys.add(normalizedSource.substring(0, normalizedSource.length() - 1));
            } else if (normalizedSource.endsWith("id")) {
                keys.add(normalizedSource + "s");
            }
        }
        if (!isEmpty(targetField)) {
            String normalizedTarget = normalizeSchemaName(targetField);
            keys.add(normalizedTarget);
            if (normalizedTarget.endsWith("ids")) {
                keys.add(normalizedTarget.substring(0, normalizedTarget.length() - 1));
            } else if (normalizedTarget.endsWith("id")) {
                keys.add(normalizedTarget + "s");
            }
        }
        return new ArrayList<String>(keys);
    }

    private String buildModuleExecutionContextSummary(ApiEndpoint endpoint, ModuleExecutionMemory executionMemory) {
        StringBuilder builder = new StringBuilder();
        String endpointHistory = buildAiTestContextSummary(endpoint);
        if (!isEmpty(endpointHistory)) {
            builder.append("当前接口历史上下文\n").append(trimForLog(endpointHistory, 1400));
        }
        if (executionMemory != null && executionMemory.timeline.length() > 0) {
            if (builder.length() > 0) {
                builder.append("\n\n");
            }
            builder.append("模块前序步骤摘要\n")
                .append(trimForLog(executionMemory.timeline.toString(), 1800));
        }
        if (executionMemory != null && !executionMemory.relationHints.isEmpty()) {
            if (builder.length() > 0) {
                builder.append("\n\n");
            }
            builder.append("模块累计关系提示\n")
                .append(formatFieldHintLines(executionMemory.relationHints));
        }
        if (executionMemory != null && !executionMemory.sampleValues.isEmpty()) {
            if (builder.length() > 0) {
                builder.append("\n\n");
            }
            builder.append("模块累计真实样例值\n")
                .append(formatSampleValueLines(executionMemory.sampleValues, 10));
        }
        return trimForLog(builder.toString().trim(), 3600);
    }

    private void rememberModuleExecutionMemory(ModuleExecutionMemory executionMemory,
                                               ModuleTestStep step,
                                               EndpointTestReport report,
                                               RequestEditorState requestState) {
        if (executionMemory == null || step == null || step.endpoint == null) {
            return;
        }
        mergeRelationHints(executionMemory.relationHints, inferRelationHints(step.endpoint));
        Map<String, List<String>> outputValues = new LinkedHashMap<String, List<String>>();
        mergeSampleValues(outputValues, extractSampleValuesFromRequestState(requestState));
        mergeSampleValues(outputValues, extractModuleOutputValues(report));
        step.producedValues.clear();
        step.producedValues.putAll(copySampleValuesMap(outputValues));
        step.outputSummary = formatSampleValueLines(step.producedValues, 8);
        mergeSampleValues(executionMemory.latestOutputValues, outputValues);
        executionMemory.stepOutputValuesByOrder.put(Integer.valueOf(step.order), copySampleValuesMap(outputValues));
        EndpointContextMemory contextMemory = findContextMemory(step.endpoint);
        if (contextMemory == null) {
            mergeSampleValues(executionMemory.sampleValues, outputValues);
            return;
        }
        mergeRelationHints(executionMemory.relationHints, contextMemory.relationHints);
        mergeSampleValues(executionMemory.sampleValues, contextMemory.sampleValues);
        mergeSampleValues(executionMemory.sampleValues, outputValues);
    }

    private void appendModuleTestLog(String text) {
        if (isEmpty(text)) {
            return;
        }
        fileLogger.appendPlugin("[MODULE] " + text);
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                moduleTestLogArea.setText(appendBlock(moduleTestLogArea.getText(), "等待生成模块测试计划。", text));
                moduleTestLogArea.setCaretPosition(moduleTestLogArea.getDocument().getLength());
            }
        });
    }

    private void updateModuleTestStepState(ModuleTestStep step, ModuleTestStepStatus status, String summary) {
        if (step == null) {
            return;
        }
        step.status = status == null ? ModuleTestStepStatus.PENDING : status;
        step.executionSummary = summary == null ? "" : summary.trim();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                int row = moduleTestPlanTableModel.indexOf(step);
                if (row >= 0) {
                    moduleTestPlanTableModel.fireTableRowsUpdated(row, row);
                } else {
                    moduleTestPlanTableModel.fireTableDataChanged();
                }
                updateModuleTestStepDetail();
            }
        });
    }

    private void applyModuleTestEndpointSuccess(ApiEndpoint endpoint, EndpointTestReport report) {
        if (endpoint == null || report == null) {
            return;
        }
        updateEndpointResultState(endpoint.getEndpointId(), 0L, false, new EndpointResultUpdater() {
            @Override
            public void update(EndpointResultState state) {
                state.latestAiReport = report;
                state.aiTestStatus = resolveAiTestStatus(report);
                state.aiSummaryText = buildAiSummaryText(report);
                state.aiConclusionText = formatAiConclusion(report);
                state.aiEvidenceText = buildAiEvidenceText(report);
                state.sqlHistoryText = formatSqlHistory(report);
                state.responseText = formatHttpResponseHistory(report.getHttpResponses());
                state.responseSummaryText = buildAiHttpSummaryText(report);
                state.responseStatusCode = resolveLatestHttpStatusCode(report);
                state.responseContentType = resolveLatestHttpContentType(report);
                state.responseSizeBytes = resolveLatestHttpSize(report);
                state.selectedTabIndex = 1;
            }
        });
        updateContextMemory(endpoint, new ContextMemoryUpdater() {
            @Override
            public void update(EndpointContextMemory memory) {
                memory.aiConclusion = formatAiConclusion(report);
                memory.aiEvidence = buildAiEvidenceText(report);
                memory.sqlSummary = formatSqlHistory(report);
                memory.httpSummary = formatHttpResponseHistory(report.getHttpResponses());
                memory.lastAiReport = report;
                mergeSampleValues(memory.sampleValues, extractSampleValuesFromReport(endpoint, report));
                mergeSampleValues(memory.sampleValues, extractModuleOutputValues(report));
                mergeRelationHints(memory.relationHints, inferRelationHints(endpoint));
            }
        });
        mergeAiRequestDraft(endpoint, report);
    }

    private void applyModuleTestEndpointFailure(ApiEndpoint endpoint, Throwable error) {
        if (endpoint == null || error == null) {
            return;
        }
        updateEndpointResultState(endpoint.getEndpointId(), 0L, false, new EndpointResultUpdater() {
            @Override
            public void update(EndpointResultState state) {
                state.latestAiReport = null;
                state.aiTestStatus = EndpointAiTestStatus.FAILED;
                state.aiSummaryText = "AI 测试失败";
                state.responseStatusCode = 0;
                state.responseContentType = "";
                state.responseSizeBytes = 0;
                state.aiConclusionText = "AI 测试失败";
                state.aiEvidenceText = safeMessage(error);
                state.sqlHistoryText = "AI 测试未完成，暂无 SQL 历史。";
                state.selectedTabIndex = 1;
            }
        });
    }

    private void updateEndpointOverview(ApiEndpoint endpoint) {
        if (endpoint == null) {
            endpointTitleLabel.setText("未选择接口");
            endpointSubtitleLabel.setText("请从左侧接口树选择一个端点");
            endpointSourceLabel.setText("源码: -");
            endpointSourceLabel.setToolTipText(null);
            endpointDetailArea.setText("请选择左侧接口查看详情。");
            return;
        }
        endpointTitleLabel.setText(nonEmpty(endpoint.getDisplayName(), endpoint.getHttpMethod() + " " + endpoint.getPath()));
        endpointSubtitleLabel.setText(nonEmpty(endpoint.getControllerClass(), "<未知控制器>") + "  ·  "
            + nonEmpty(endpoint.getModuleName(), "<default-module>") + "  ·  "
            + nonEmpty(endpoint.getPackageName(), "<default>"));
        endpointSourceLabel.setText("源码: " + nonEmpty(endpoint.getSourceFile(), "<未知>"));
        endpointSourceLabel.setToolTipText(nonEmpty(endpoint.getSourceFile(), ""));
        endpointDetailArea.setText(buildEndpointDetail(endpoint));
        endpointDetailArea.setCaretPosition(0);
    }

    private String buildEndpointDetail(ApiEndpoint endpoint) {
        StringBuilder builder = new StringBuilder();
        builder.append("名称: ").append(nonEmpty(endpoint.getDisplayName(), endpoint.getHttpMethod() + " " + endpoint.getPath())).append('\n');
        builder.append("控制器: ").append(endpoint.getControllerClass()).append('\n');
        builder.append("模块: ").append(nonEmpty(endpoint.getModuleName(), "<default-module>")).append('\n');
        builder.append("包名: ").append(nonEmpty(endpoint.getPackageName(), "<default>")).append('\n');
        builder.append("方法: ").append(endpoint.getMethodName()).append('\n');
        builder.append("HTTP: ").append(endpoint.getHttpMethod()).append('\n');
        builder.append("路径: ").append(endpoint.getPath()).append('\n');
        builder.append("请求体: ").append(nonEmpty(endpoint.getRequestBodyType(), "<无>")).append('\n');
        builder.append("Swagger 摘要: ").append(nonEmpty(endpoint.getSwaggerSummary(), "<无>")).append('\n');
        builder.append("Swagger 描述: ").append(nonEmpty(endpoint.getSwaggerDescription(), "<无>")).append('\n');
        builder.append("源码: ").append(nonEmpty(endpoint.getSourceFile(), "<未知>")).append('\n');
        builder.append('\n').append("参数").append('\n');
        if (endpoint.getParameters().isEmpty()) {
            builder.append("- 无");
        } else {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                builder.append("- ")
                    .append(parameter.getLocation())
                    .append(' ')
                    .append(parameter.getJavaType())
                    .append(' ')
                    .append(parameter.getName())
                    .append(" required=")
                    .append(parameter.isRequired())
                    .append('\n');
            }
        }
        DtoDefinition requestDto = findDtoDefinition(endpoint.getRequestBodyType());
        if (requestDto != null && !requestDto.getFields().isEmpty()) {
            builder.append('\n').append("请求 DTO 字段").append('\n');
            for (DtoField field : requestDto.getFields()) {
                builder.append("- ")
                    .append(field.getJavaType()).append(' ')
                    .append(field.getName())
                    .append(" required=").append(field.isRequired());
                if (!field.getConstraints().isEmpty()) {
                    builder.append(" constraints=").append(field.getConstraints());
                }
                builder.append('\n');
            }
        }
        return builder.toString().trim();
    }

    private void loadRequestDraft(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return;
        }
        String endpointId = endpoint.getEndpointId();
        RequestEditorState draft = requestDraftsByEndpoint.get(endpointId);
        if (draft == null) {
            draft = buildDefaultRequestDraft(endpoint);
            requestDraftsByEndpoint.put(endpointId, draft);
        }
        loadingRequestDraft = true;
        try {
            requestMethodField.setText(nonEmpty(endpoint.getHttpMethod(), draft.method));
            requestMethodField.setCaretPosition(0);
            requestPathField.setText(nonEmpty(endpoint.getPath(), draft.path));
            requestPathField.setToolTipText(nonEmpty(endpoint.getPath(), draft.path));
            requestPathField.setCaretPosition(0);
            refreshRequestMetaFieldStyles();
            requestPathParamsEditor.setRows(draft.pathParamRows);
            requestQueryParamsEditor.setRows(draft.queryParamRows);
            requestHeadersEditor.setRows(mergeHeaderRowsWithGlobalHeaders(draft.headerRows));
            requestFormDataEditor.setRows(draft.formDataRows);
            requestFormUrlEncodedEditor.setRows(draft.formUrlEncodedRows);
            requestBodyArea.setText(nonEmpty(draft.jsonBodyText, "{}"));
            requestXmlBodyArea.setText(nonEmpty(draft.xmlBodyText, ""));
            requestRawBodyArea.setText(nonEmpty(draft.rawBodyText, ""));
            setRequestBodyMode(draft.bodyMode, true);
            requestBodyArea.setCaretPosition(0);
            updateRequestEditorTabTitles();
        } finally {
            loadingRequestDraft = false;
        }
    }

    private void persistRequestDraft() {
        if (loadingRequestDraft || selectedEndpoint == null) {
            return;
        }
        requestDraftsByEndpoint.put(selectedEndpoint.getEndpointId(), toStoredRequestEditorState(captureRequestEditorState(null)));
    }

    private void persistRequestDraft(RequestEditorField changedField) {
        if (loadingRequestDraft || selectedEndpoint == null) {
            return;
        }
        requestDraftsByEndpoint.put(selectedEndpoint.getEndpointId(), toStoredRequestEditorState(captureRequestEditorState(changedField)));
    }

    private void schedulePersistRequestDraft(RequestEditorField changedField) {
        scheduleRequestEditorTabTitleRefresh();
        if (loadingRequestDraft || selectedEndpoint == null) {
            return;
        }
        if (changedField != null) {
            pendingRequestDraftFields.add(changedField);
        }
        requestDraftSaveTimer.restart();
    }

    private void flushPendingRequestDraft() {
        if (requestDraftSaveTimer.isRunning()) {
            requestDraftSaveTimer.stop();
        }
        if (loadingRequestDraft || selectedEndpoint == null) {
            pendingRequestDraftFields.clear();
            return;
        }
        if (pendingRequestDraftFields.isEmpty()) {
            persistRequestDraft();
            return;
        }
        RequestEditorState state = captureRequestEditorState(null);
        for (RequestEditorField field : pendingRequestDraftFields) {
            markDirty(state, field);
        }
        requestDraftsByEndpoint.put(selectedEndpoint.getEndpointId(), toStoredRequestEditorState(state));
        pendingRequestDraftFields.clear();
    }

    private String reconcileRequestDrafts(ApiAnalysisResult apiAnalysisResult) {
        if (apiAnalysisResult == null || apiAnalysisResult.getEndpoints().isEmpty()) {
            int cleared = requestDraftsByEndpoint.size();
            requestDraftsByEndpoint.clear();
            return cleared <= 0 ? "" : "提示: 已重置 " + cleared + " 个接口的请求草稿。";
        }

        Map<String, RequestEditorState> reconciled = new LinkedHashMap<String, RequestEditorState>();
        int resetCount = 0;
        for (ApiEndpoint endpoint : apiAnalysisResult.getEndpoints()) {
            if (endpoint == null || isEmpty(endpoint.getEndpointId())) {
                continue;
            }
            RequestEditorState defaultState = buildDefaultRequestDraft(endpoint);
            RequestEditorState existingState = requestDraftsByEndpoint.get(endpoint.getEndpointId());
            if (existingState == null) {
                reconciled.put(endpoint.getEndpointId(), defaultState);
                continue;
            }
            RequestEditorState mergedState = buildHeaderPreservedRequestDraft(defaultState, existingState);
            if (hasMeaningfulNonHeaderDifference(existingState, mergedState)) {
                resetCount++;
            }
            reconciled.put(endpoint.getEndpointId(), mergedState);
        }
        requestDraftsByEndpoint.clear();
        requestDraftsByEndpoint.putAll(reconciled);
        return resetCount <= 0 ? "" : "提示: 已按最新代码重置 " + resetCount + " 个接口的路径/参数/请求体草稿，Header 仍保留。";
    }

    private RequestEditorState buildHeaderPreservedRequestDraft(RequestEditorState defaultState, RequestEditorState existingState) {
        RequestEditorState merged = copyRequestEditorState(defaultState);
        if (existingState == null) {
            return merged;
        }
        merged.headerRows = mergeStoredHeaderRows(defaultState == null ? null : defaultState.headerRows, existingState.headerRows);
        merged.headersDirty = existingState.headersDirty;
        return merged;
    }

    private List<RequestKeyValueRow> mergeStoredHeaderRows(List<RequestKeyValueRow> defaultRows, List<RequestKeyValueRow> existingRows) {
        LinkedHashMap<String, RequestKeyValueRow> merged = new LinkedHashMap<String, RequestKeyValueRow>();
        if (defaultRows != null) {
            for (RequestKeyValueRow row : defaultRows) {
                if (row == null || isEmpty(row.key)) {
                    continue;
                }
                RequestKeyValueRow copy = row.copy();
                copy.key = row.key.trim();
                merged.put(copy.key, copy);
            }
        }
        if (existingRows != null) {
            for (RequestKeyValueRow row : existingRows) {
                if (row == null || isEmpty(row.key)) {
                    continue;
                }
                RequestKeyValueRow copy = row.copy();
                copy.key = row.key.trim();
                merged.put(copy.key, copy);
            }
        }
        return new ArrayList<RequestKeyValueRow>(merged.values());
    }

    private boolean hasMeaningfulNonHeaderDifference(RequestEditorState left, RequestEditorState right) {
        RequestEditorState normalizedLeft = copyRequestEditorState(left);
        RequestEditorState normalizedRight = copyRequestEditorState(right);
        normalizedLeft.headerRows = new ArrayList<RequestKeyValueRow>();
        normalizedRight.headerRows = new ArrayList<RequestKeyValueRow>();
        normalizedLeft.headersDirty = false;
        normalizedRight.headersDirty = false;
        return !requestEditorStateEquals(normalizedLeft, normalizedRight);
    }

    private boolean requestEditorStateEquals(RequestEditorState left, RequestEditorState right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }
        return Objects.equals(nonEmpty(left.method, ""), nonEmpty(right.method, ""))
            && Objects.equals(nonEmpty(left.path, ""), nonEmpty(right.path, ""))
            && rowsEqual(left.pathParamRows, right.pathParamRows)
            && rowsEqual(left.queryParamRows, right.queryParamRows)
            && rowsEqual(left.headerRows, right.headerRows)
            && rowsEqual(left.formDataRows, right.formDataRows)
            && rowsEqual(left.formUrlEncodedRows, right.formUrlEncodedRows)
            && left.bodyMode == right.bodyMode
            && Objects.equals(nonEmpty(left.jsonBodyText, ""), nonEmpty(right.jsonBodyText, ""))
            && Objects.equals(nonEmpty(left.xmlBodyText, ""), nonEmpty(right.xmlBodyText, ""))
            && Objects.equals(nonEmpty(left.rawBodyText, ""), nonEmpty(right.rawBodyText, ""))
            && left.methodDirty == right.methodDirty
            && left.pathDirty == right.pathDirty
            && left.pathParamsDirty == right.pathParamsDirty
            && left.queryParamsDirty == right.queryParamsDirty
            && left.headersDirty == right.headersDirty
            && left.bodyDirty == right.bodyDirty;
    }

    private boolean rowsEqual(List<RequestKeyValueRow> left, List<RequestKeyValueRow> right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null || left.size() != right.size()) {
            return false;
        }
        for (int i = 0; i < left.size(); i++) {
            if (!rowEquals(left.get(i), right.get(i))) {
                return false;
            }
        }
        return true;
    }

    private boolean rowEquals(RequestKeyValueRow left, RequestKeyValueRow right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }
        return Objects.equals(nonEmpty(left.key, ""), nonEmpty(right.key, ""))
            && Objects.equals(nonEmpty(left.value, ""), nonEmpty(right.value, ""))
            && left.valueType == right.valueType;
    }

    private RequestEditorState buildDefaultRequestDraft(ApiEndpoint endpoint) {
        RequestEditorState state = new RequestEditorState();
        state.method = endpoint.getHttpMethod();
        state.path = endpoint.getPath();
        state.pathParamRows = rowsFromMap(buildPathParameterValues(endpoint), true);
        state.queryParamRows = rowsFromMap(buildDefaultQueryParameterValues(endpoint), true);
        state.headerRows = buildInitialHeaderRows(endpoint);
        String bodyDraft = buildBodyDraft(endpoint.getRequestBodyType(), 0, false);
        state.bodyMode = isEmpty(endpoint.getRequestBodyType()) ? RequestBodyMode.NONE : RequestBodyMode.JSON;
        state.jsonBodyText = isEmpty(bodyDraft) ? "{}" : bodyDraft;
        return state;
    }

    private void sendManualRequest() {
        if (selectedEndpoint == null) {
            setStatus(PluginStatus.ENDPOINT_REQUIRED);
            return;
        }
        if (!serviceAvailable) {
            setStatus(PluginStatus.SERVICE_UNAVAILABLE_FOR_REQUEST);
            return;
        }
        if (activeOperationEndpointId != null) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        String baseUrl = baseUrlField.getText().trim();
        if (isEmpty(baseUrl)) {
            setStatus(PluginStatus.BASE_URL_REQUIRED);
            baseUrlField.requestFocusInWindow();
            return;
        }

        final ApiEndpoint endpoint = selectedEndpoint;
        final RequestDraftParseResult requestDraft;
        try {
            requestDraft = parseRequestDraft(selectedEndpoint);
        } catch (IllegalArgumentException exception) {
            setStatus(PluginStatus.REQUEST_DRAFT_INVALID);
            responseArea.setText("请求草稿解析失败\n\n" + safeMessage(exception));
            copyResponseButton.setEnabled(true);
            downloadResponseButton.setEnabled(false);
            resultTabs.setSelectedIndex(0);
            return;
        }
        if (!confirmLocalValidationWarnings(validateLocalRequest(selectedEndpoint, requestDraft))) {
            setStatus(PluginStatus.CANCELLED);
            return;
        }
        final long runId = beginOperation(endpoint);
        if (runId < 0L) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        clearEndpointResultState(endpoint.getEndpointId(), runId);

        updateEndpointActionButtons(false);
        setStatus(PluginStatus.REQUEST_RUNNING);
        appendEndpointLog(endpoint.getEndpointId(), runId, "开始手工发送请求: " + requestDraft.method + " " + requestDraft.path);

        Task.Backgroundable task = new Task.Backgroundable(project, "手工发送接口请求", true) {
            private HttpTestResponse response;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                attachOperationIndicator(endpoint.getEndpointId(), runId, indicator);
                if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                    return;
                }
                try {
                    indicator.setIndeterminate(false);
                    indicator.setText("正在发送 HTTP 请求");
                    indicator.setFraction(0.3d);
                    PluginSettingsService.PluginSettingsSnapshot settings = currentSettingsSnapshot();
                    HttpRequestExecutor executor = new HttpRequestExecutor(
                        settings.getManualHttpConnectTimeoutMillis(),
                        settings.getManualHttpReadTimeoutMillis()
                    );
                    EndpointTestConfig config =
                        new EndpointTestConfig(baseUrlField.getText().trim(), Collections.<String, String>emptyMap(), buildCurrentRequestDraftText());
                    if (requestDraft.bodyMode == RequestBodyMode.FORM_DATA) {
                        response = executor.executeMultipart(
                            config,
                            requestDraft.method,
                            requestDraft.path,
                            requestDraft.headers,
                            requestDraft.queryParams,
                            requestDraft.formData,
                            requestDraft.multipartFileParts
                        );
                    } else {
                        response = executor.execute(
                            config,
                            requestDraft.method,
                            requestDraft.path,
                            requestDraft.headers,
                            requestDraft.queryParams,
                            requestDraft.body
                        );
                    }
                    if (isOperationStopRequested(endpoint.getEndpointId(), runId)) {
                        return;
                    }
                    indicator.setFraction(1.0d);
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "手工请求已停止")) {
                    return;
                }
                if (failure != null) {
                    IDEA_LOG.warn("手工发送请求失败", failure);
                    updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                        @Override
                    public void update(EndpointResultState state) {
                        state.responseText = "请求失败\n\n" + safeMessage(failure);
                        state.responseSummaryText = "请求失败";
                        state.responseStatusCode = 0;
                        state.responseContentType = "";
                        state.responseSizeBytes = 0;
                        state.responseCopyEnabled = true;
                        state.responseDownloadAvailable = false;
                        state.responseDownloadBytes = new byte[0];
                        state.responseDownloadFileName = "";
                        state.selectedTabIndex = 0;
                    }
                });
                    appendEndpointLog(endpoint.getEndpointId(), runId, "手工发送失败: " + safeMessage(failure));
                    finishOperation(endpoint.getEndpointId(), runId);
                    updateEndpointActionButtons(true);
                    setStatus(PluginStatus.REQUEST_FAILED);
                    return;
                }
                updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                    @Override
                    public void update(EndpointResultState state) {
                        ResponseDisplay display = buildManualResponseDisplay(response);
                        state.responseText = display.text;
                        state.responseSummaryText = display.summaryText;
                        state.responseStatusCode = display.statusCode;
                        state.responseContentType = display.contentType;
                        state.responseSizeBytes = display.sizeBytes;
                        state.responseCopyEnabled = display.copyEnabled;
                        state.responseDownloadAvailable = display.downloadAvailable;
                        state.responseDownloadBytes = display.downloadBytes;
                        state.responseDownloadFileName = display.downloadFileName;
                        state.selectedTabIndex = 0;
                    }
                });
                appendEndpointLog(endpoint.getEndpointId(), runId, "手工发送完成: " + response.getRequest().getMethod() + " " + response.getRequest().getUrl() + " -> " + response.getStatusCode());
                finishOperation(endpoint.getEndpointId(), runId);
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.REQUEST_COMPLETED);
            }

            @Override
            public void onThrowable(Throwable error) {
                if (!isActiveOperation(endpoint.getEndpointId(), runId)) {
                    return;
                }
                if (completeStoppedOperation(endpoint.getEndpointId(), runId, "手工请求已停止")) {
                    return;
                }
                IDEA_LOG.warn("手工发送请求异常", error);
                updateEndpointResultState(endpoint.getEndpointId(), runId, true, new EndpointResultUpdater() {
                    @Override
                    public void update(EndpointResultState state) {
                        state.responseText = "请求失败\n\n" + safeMessage(error);
                        state.responseSummaryText = "请求失败";
                        state.responseStatusCode = 0;
                        state.responseContentType = "";
                        state.responseSizeBytes = 0;
                        state.responseCopyEnabled = true;
                        state.responseDownloadAvailable = false;
                        state.responseDownloadBytes = new byte[0];
                        state.responseDownloadFileName = "";
                        state.selectedTabIndex = 0;
                    }
                });
                appendEndpointLog(endpoint.getEndpointId(), runId, "手工发送失败: " + safeMessage(error));
                finishOperation(endpoint.getEndpointId(), runId);
                updateEndpointActionButtons(true);
                setStatus(PluginStatus.REQUEST_FAILED);
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private void recheckServiceStatus() {
        refreshServiceAvailability(true);
    }

    private void refreshServiceAvailability(boolean manual) {
        final String baseUrl = baseUrlField.getText().trim();
        if (isEmpty(baseUrl)) {
            updateServiceState(PluginStatus.SERVICE_STATUS_UNCONFIGURED, "");
            updateEndpointActionButtons(true);
            if (manual) {
                setStatus(PluginStatus.BASE_URL_REQUIRED);
                baseUrlField.requestFocusInWindow();
            }
            return;
        }
        recheckServiceButton.setEnabled(false);
        updateEndpointActionButtons(false);
        if (manual) {
            setStatus(PluginStatus.SERVICE_RECHECKING);
            appendLog("开始手动执行服务预检");
        }

        new Task.Backgroundable(project, manual ? "服务预检" : "服务状态检测", true) {
            private ServicePrecheckResult result;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                try {
                    PluginSettingsService.PluginSettingsSnapshot settings = currentSettingsSnapshot();
                    result = new ServicePrecheckRunner(
                        settings.getPrecheckTcpTimeoutMillis(),
                        settings.getPrecheckHttpTimeoutMillis()
                    ).run(baseUrl, latestAnalysis == null ? null : latestAnalysis.getServiceConfig());
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                recheckServiceButton.setEnabled(true);
                if (failure != null) {
                    updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                    updateEndpointActionButtons(true);
                    if (manual) {
                        appendLog("服务预检失败: " + safeMessage(failure));
                        setStatus(PluginStatus.SERVICE_PRECHECK_FAILED);
                    }
                    return;
                }
                if (result != null) {
                    updateServiceState(result.isSuccess(), result.getStatus(), result.getSummary());
                    updateEndpointActionButtons(true);
                    if (manual) {
                        for (String log : result.getLogs()) {
                            appendLog(log);
                        }
                        setStatus(result.getStatus(), result.getSummary());
                    }
                } else {
                    updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                    updateEndpointActionButtons(true);
                    if (manual) {
                        setStatus(PluginStatus.SERVICE_PRECHECK_NO_RESULT);
                    }
                }
            }

            @Override
            public void onThrowable(Throwable error) {
                recheckServiceButton.setEnabled(true);
                updateServiceState(PluginStatus.SERVICE_STATUS_STOPPED, "");
                updateEndpointActionButtons(true);
                if (manual) {
                    appendLog("服务预检失败: " + safeMessage(error));
                    setStatus(PluginStatus.SERVICE_PRECHECK_FAILED);
                }
            }
        }.queue();
    }

    private void copyResponseText() {
        if (!copyResponseButton.isEnabled()) {
            setStatus("当前响应不支持复制", PluginStatus.Level.WARN);
            return;
        }
        copyToClipboard(responseArea.getText(), "响应");
    }

    private void downloadResponseBody() {
        EndpointResultState state = selectedEndpoint == null ? null : resultStateByEndpoint.get(selectedEndpoint.getEndpointId());
        if (state == null || !state.responseDownloadAvailable || state.responseDownloadBytes == null || state.responseDownloadBytes.length == 0) {
            setStatus("当前没有可下载的响应文件", PluginStatus.Level.WARN);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("保存响应文件");
        chooser.setSelectedFile(new File(nonEmpty(state.responseDownloadFileName, "response.bin")));
        int result = chooser.showSaveDialog(this);
        if (result != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        if (file == null) {
            return;
        }
        if (file.exists()) {
            int overwrite = Messages.showYesNoDialog(project, "文件已存在，是否覆盖？", "覆盖确认", Messages.getQuestionIcon());
            if (overwrite != Messages.YES) {
                return;
            }
        }
        try {
            Files.write(file.toPath(), state.responseDownloadBytes);
            setStatus("响应文件已保存: " + file.getAbsolutePath(), PluginStatus.Level.INFO);
        } catch (Exception exception) {
            IDEA_LOG.warn("保存响应文件失败", exception);
            setStatus("保存响应文件失败: " + safeMessage(exception), PluginStatus.Level.ERROR);
        }
    }

    private void copyAiConclusion() {
        if (latestAiReport == null) {
            setStatus(PluginStatus.COPY_CONCLUSION_EMPTY);
            return;
        }
        copyToClipboard(latestAiReport.getSummary(), "结论");
    }

    private void copyAiEvidence() {
        if (latestAiReport == null) {
            setStatus(PluginStatus.COPY_EVIDENCE_EMPTY);
            return;
        }
        copyToClipboard(buildAiEvidenceText(latestAiReport), "证据");
    }

    private void copySqlHistory() {
        copyToClipboard(sqlHistoryArea.getText(), "SQL 历史");
    }

    private void copySelectedSql() {
        String selected = sqlHistoryArea.getSelectedText();
        if (isEmpty(selected)) {
            setStatus(PluginStatus.COPY_SQL_SELECTION_REQUIRED);
            return;
        }
        copyToClipboard(selected.trim(), "选中 SQL");
    }

    private void copyToClipboard(String text, String label) {
        if (isEmpty(text)) {
            setStatus("暂无可复制" + label, PluginStatus.Level.WARN);
            return;
        }
        CopyPasteManager.getInstance().setContents(new StringSelection(text));
        setStatus(label + "已复制", PluginStatus.Level.INFO);
    }

    private Map<String, String> buildPathParameterValues(ApiEndpoint endpoint) {
        return buildParameterValues(endpoint, com.aitest.plugin.core.model.ParameterLocation.PATH, true);
    }

    private Map<String, String> buildHeaderParameterValues(ApiEndpoint endpoint) {
        return buildParameterValues(endpoint, com.aitest.plugin.core.model.ParameterLocation.HEADER, false);
    }

    private Map<String, String> buildDefaultQueryParameterValues(ApiEndpoint endpoint) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        appendParameters(values, endpoint, com.aitest.plugin.core.model.ParameterLocation.QUERY, false);
        appendModelAttributeDefaults(values, endpoint);
        return values;
    }

    private Map<String, String> buildParameterValues(ApiEndpoint endpoint,
                                                     com.aitest.plugin.core.model.ParameterLocation location,
                                                     boolean includeOptional) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        appendParameters(values, endpoint, location, includeOptional);
        return values;
    }

    private void appendParameters(Map<String, String> values,
                                  ApiEndpoint endpoint,
                                  com.aitest.plugin.core.model.ParameterLocation location,
                                  boolean includeOptional) {
        if (endpoint == null) {
            return;
        }
        for (EndpointParameter parameter : endpoint.getParameters()) {
            if (parameter.getLocation() != location) {
                continue;
            }
            if (!includeOptional && !parameter.isRequired()) {
                continue;
            }
            values.put(parameter.getName(), exampleValueForType(parameter.getJavaType(), true));
        }
    }

    private void appendModelAttributeDefaults(Map<String, String> values, ApiEndpoint endpoint) {
        if (endpoint == null) {
            return;
        }
        for (EndpointParameter parameter : endpoint.getParameters()) {
            if (parameter.getLocation() != com.aitest.plugin.core.model.ParameterLocation.MODEL_ATTRIBUTE) {
                continue;
            }
            appendModelAttributeDefaults(values, parameter.getJavaType());
        }
    }

    private void appendModelAttributeDefaults(Map<String, String> values, String javaType) {
        if (isEmpty(javaType)) {
            return;
        }
        if (isPageType(javaType)) {
            values.put("current", "1");
            values.put("size", "10");
            return;
        }
        DtoDefinition definition = findDtoDefinition(javaType);
        if (definition == null) {
            return;
        }
        for (DtoField field : definition.getFields()) {
            if (!field.isRequired() && !isPaginationField(field.getName())) {
                continue;
            }
            if (!values.containsKey(field.getName())) {
                values.put(field.getName(), exampleValueForType(field.getJavaType(), true));
            }
        }
    }

    private String buildBodyDraft(String dtoClassName, int depth, boolean includeOptional) {
        if (isEmpty(dtoClassName) || latestAnalysis == null || latestAnalysis.getApiAnalysisResult() == null || depth > 2) {
            return "";
        }
        DtoDefinition definition = findDtoDefinition(dtoClassName);
        if (definition == null) {
            return "";
        }
        List<DtoField> includedFields = new ArrayList<DtoField>();
        for (DtoField field : definition.getFields()) {
            if (includeOptional || field.isRequired()) {
                includedFields.add(field);
            }
        }
        if (includedFields.isEmpty()) {
            return "{}";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("{").append('\n');
        for (int i = 0; i < includedFields.size(); i++) {
            DtoField field = includedFields.get(i);
            String nestedDraft = buildBodyDraft(field.getJavaType(), depth + 1, includeOptional);
            builder.append("  \"").append(field.getName()).append("\": ");
            if (!isEmpty(nestedDraft)) {
                builder.append(indent(nestedDraft, 2));
            } else {
                builder.append(exampleJsonValueForType(field.getJavaType(), field.isRequired()));
            }
            if (i < includedFields.size() - 1) {
                builder.append(',');
            }
            builder.append('\n');
        }
        builder.append("}");
        return builder.toString();
    }

    private DtoDefinition findDtoDefinition(String className) {
        if (isEmpty(className) || latestAnalysis == null || latestAnalysis.getApiAnalysisResult() == null) {
            return null;
        }
        Map<String, DtoDefinition> definitions = latestAnalysis.getApiAnalysisResult().getDtoDefinitions();
        DtoDefinition direct = definitions.get(className);
        if (direct != null) {
            return direct;
        }
        int genericIndex = className.indexOf('<');
        String normalized = genericIndex >= 0 ? className.substring(0, genericIndex) : className;
        int lastDot = normalized.lastIndexOf('.');
        String simpleName = lastDot >= 0 ? normalized.substring(lastDot + 1) : normalized;
        return definitions.get(simpleName);
    }

    private boolean isPageType(String javaType) {
        if (isEmpty(javaType)) {
            return false;
        }
        String normalized = javaType.trim();
        return "Page".equals(normalized) || normalized.startsWith("Page<") || normalized.endsWith(".Page");
    }

    private boolean isPaginationField(String fieldName) {
        return "current".equals(fieldName)
            || "size".equals(fieldName)
            || "pageNum".equals(fieldName)
            || "pageSize".equals(fieldName);
    }

    private String exampleValueForType(String javaType, boolean required) {
        if (javaType == null) {
            return required ? "value" : "";
        }
        String normalized = javaType.trim();
        if ("Long".equalsIgnoreCase(normalized) || "long".equals(normalized) || "Integer".equalsIgnoreCase(normalized)
            || "int".equals(normalized) || "Short".equalsIgnoreCase(normalized) || "short".equals(normalized)) {
            return "1";
        }
        if ("Boolean".equalsIgnoreCase(normalized) || "boolean".equals(normalized)) {
            return "false";
        }
        return required ? "value" : "";
    }

    private String exampleJsonValueForType(String javaType, boolean required) {
        if (javaType == null) {
            return required ? "\"value\"" : "null";
        }
        String normalized = javaType.trim();
        if (normalized.startsWith("List<") || normalized.startsWith("Set<")) {
            return "[]";
        }
        if ("Long".equalsIgnoreCase(normalized) || "long".equals(normalized) || "Integer".equalsIgnoreCase(normalized)
            || "int".equals(normalized) || "Short".equalsIgnoreCase(normalized) || "short".equals(normalized)
            || "Double".equalsIgnoreCase(normalized) || "double".equals(normalized)
            || "Float".equalsIgnoreCase(normalized) || "float".equals(normalized)) {
            return "1";
        }
        if ("Boolean".equalsIgnoreCase(normalized) || "boolean".equals(normalized)) {
            return "false";
        }
        return required ? "\"value\"" : "null";
    }

    private String indent(String value, int spaces) {
        if (isEmpty(value)) {
            return value;
        }
        StringBuilder prefix = new StringBuilder();
        for (int i = 0; i < spaces; i++) {
            prefix.append(' ');
        }
        return value.replace("\n", "\n" + prefix);
    }

    private RequestDraftParseResult parseRequestDraft(ApiEndpoint endpoint) {
        RequestDraftParseResult result = new RequestDraftParseResult();
        result.method = endpoint == null ? requestMethodField.getText().trim() : nonEmpty(endpoint.getHttpMethod(), "GET");
        result.path = endpoint == null ? requestPathField.getText().trim() : nonEmpty(endpoint.getPath(), "/");
        result.pathParams.putAll(rowsToSelectedMap(requestPathParamsEditor.getRows()));
        Map<String, String> queryText = rowsToSelectedMap(requestQueryParamsEditor.getRows());
        for (Map.Entry<String, String> entry : queryText.entrySet()) {
            result.queryParams.put(entry.getKey(), entry.getValue());
        }
        result.headers.putAll(rowsToSelectedMap(requestHeadersEditor.getRows()));
        result.bodyMode = currentRequestBodyMode();
        List<RequestKeyValueRow> formDataRows = requestFormDataEditor.getRows();
        result.formData.putAll(rowsToSelectedTextMap(formDataRows));
        result.multipartFileParts.addAll(rowsToMultipartFileParts(formDataRows));
        result.formUrlEncoded.putAll(rowsToSelectedMap(requestFormUrlEncodedEditor.getRows()));
        switch (result.bodyMode) {
            case NONE:
                result.body = "";
                break;
            case FORM_DATA:
                result.multipartBoundary = "----AiTestPlugin" + System.currentTimeMillis();
                result.body = buildMultipartFormData(result.formData, result.multipartBoundary, result.multipartFileParts);
                ensureContentTypeHeader(result.headers, "multipart/form-data; boundary=" + result.multipartBoundary);
                break;
            case X_WWW_FORM_URLENCODED:
                result.body = buildFormUrlEncoded(result.formUrlEncoded);
                ensureContentTypeHeader(result.headers, "application/x-www-form-urlencoded");
                break;
            case XML:
                formatRequestBodyXml();
                result.body = requestXmlBodyArea.getText().trim();
                ensureContentTypeHeader(result.headers, "application/xml");
                break;
            case RAW:
                result.body = requestRawBodyArea.getText().trim();
                ensureContentTypeHeader(result.headers, "text/plain");
                break;
            case JSON:
            default:
                formatRequestBodyJson();
                result.body = requestBodyArea.getText().trim();
                if (!isEmpty(result.body)) {
                    ensureContentTypeHeader(result.headers, "application/json");
                }
                break;
        }

        for (Map.Entry<String, String> entry : result.pathParams.entrySet()) {
            result.path = result.path.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        if (endpoint != null) {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.PATH
                    && parameter.isRequired()
                    && result.path.contains("{" + parameter.getName() + "}")) {
                    throw new IllegalArgumentException("缺少路径参数: " + parameter.getName());
                }
            }
        }

        if (isEmpty(result.method)) {
            result.method = "GET";
        }
        if (isEmpty(result.path)) {
            result.path = endpoint == null ? "/" : endpoint.getPath();
        }
        return result;
    }

    private RequestDraftParseResult parseRequestDraft(ApiEndpoint endpoint, RequestEditorState state) {
        RequestEditorState resolved = state == null ? buildDefaultRequestDraft(endpoint) : copyRequestEditorState(state);
        RequestDraftParseResult result = new RequestDraftParseResult();
        result.method = endpoint == null ? nonEmpty(resolved.method, "GET") : nonEmpty(endpoint.getHttpMethod(), "GET");
        result.path = endpoint == null ? nonEmpty(resolved.path, "/") : nonEmpty(endpoint.getPath(), "/");
        result.pathParams.putAll(rowsToSelectedMap(resolved.pathParamRows));
        Map<String, String> queryText = rowsToSelectedMap(resolved.queryParamRows);
        for (Map.Entry<String, String> entry : queryText.entrySet()) {
            result.queryParams.put(entry.getKey(), entry.getValue());
        }
        result.headers.putAll(rowsToSelectedMap(resolved.headerRows));
        result.bodyMode = resolved.bodyMode == null ? RequestBodyMode.NONE : resolved.bodyMode;
        List<RequestKeyValueRow> formDataRows = copyRows(resolved.formDataRows);
        result.formData.putAll(rowsToSelectedTextMap(formDataRows));
        result.multipartFileParts.addAll(rowsToMultipartFileParts(formDataRows));
        result.formUrlEncoded.putAll(rowsToSelectedMap(resolved.formUrlEncodedRows));
        switch (result.bodyMode) {
            case NONE:
                result.body = "";
                break;
            case FORM_DATA:
                result.multipartBoundary = "----AiTestPlugin" + System.currentTimeMillis();
                result.body = buildMultipartFormData(result.formData, result.multipartBoundary, result.multipartFileParts);
                ensureContentTypeHeader(result.headers, "multipart/form-data; boundary=" + result.multipartBoundary);
                break;
            case X_WWW_FORM_URLENCODED:
                result.body = buildFormUrlEncoded(result.formUrlEncoded);
                ensureContentTypeHeader(result.headers, "application/x-www-form-urlencoded");
                break;
            case XML:
                result.body = nonEmpty(resolved.xmlBodyText, "");
                ensureContentTypeHeader(result.headers, "application/xml");
                break;
            case RAW:
                result.body = nonEmpty(resolved.rawBodyText, "");
                break;
            case JSON:
            default:
                result.body = nonEmpty(resolved.jsonBodyText, "").trim();
                if (!isEmpty(result.body)) {
                    ensureContentTypeHeader(result.headers, "application/json");
                }
                break;
        }
        for (Map.Entry<String, String> entry : result.pathParams.entrySet()) {
            result.path = result.path.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        if (endpoint != null) {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.PATH
                    && parameter.isRequired()
                    && result.path.contains("{" + parameter.getName() + "}")) {
                    throw new IllegalArgumentException("缺少路径参数: " + parameter.getName());
                }
            }
        }
        if (isEmpty(result.method)) {
            result.method = "GET";
        }
        if (isEmpty(result.path)) {
            result.path = endpoint == null ? "/" : endpoint.getPath();
        }
        return result;
    }

    private Map<String, String> rowsToSelectedMap(List<RequestKeyValueRow> rows) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (rows == null) {
            return values;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key)) {
                continue;
            }
            values.put(row.key.trim(), nonEmpty(row.value, ""));
        }
        return values;
    }

    private Map<String, String> rowsToSelectedTextMap(List<RequestKeyValueRow> rows) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (rows == null) {
            return values;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key) || row.valueType == RequestValueType.FILE) {
                continue;
            }
            values.put(row.key.trim(), nonEmpty(row.value, ""));
        }
        return values;
    }

    private List<com.aitest.plugin.core.model.HttpMultipartFilePart> rowsToMultipartFileParts(List<RequestKeyValueRow> rows) {
        List<com.aitest.plugin.core.model.HttpMultipartFilePart> fileParts =
            new ArrayList<com.aitest.plugin.core.model.HttpMultipartFilePart>();
        if (rows == null) {
            return fileParts;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key) || row.valueType != RequestValueType.FILE || isEmpty(row.value)) {
                continue;
            }
            Path path = Paths.get(row.value.trim());
            if (!Files.exists(path) || Files.isDirectory(path)) {
                throw new IllegalArgumentException("上传文件不存在: " + row.value);
            }
            try {
                String fileName = path.getFileName() == null ? "upload.bin" : path.getFileName().toString();
                String contentType = Files.probeContentType(path);
                if (isEmpty(contentType)) {
                    contentType = "application/octet-stream";
                }
                fileParts.add(new com.aitest.plugin.core.model.HttpMultipartFilePart(
                    row.key.trim(),
                    fileName,
                    contentType,
                    Files.readAllBytes(path)
                ));
            } catch (IllegalArgumentException exception) {
                throw exception;
            } catch (Exception exception) {
                throw new IllegalArgumentException("读取上传文件失败: " + row.value + " - " + safeMessage(exception), exception);
            }
        }
        return fileParts;
    }

    private void ensureContentTypeHeader(Map<String, String> headers, String contentType) {
        if (headers == null || isEmpty(contentType)) {
            return;
        }
        for (String key : headers.keySet()) {
            if ("content-type".equalsIgnoreCase(key)) {
                return;
            }
        }
        headers.put("Content-Type", contentType);
    }

    private String buildFormUrlEncoded(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (!first) {
                builder.append('&');
            }
            first = false;
            builder.append(urlEncode(entry.getKey()))
                .append('=')
                .append(urlEncode(nonEmpty(entry.getValue(), "")));
        }
        return builder.toString();
    }

    private String buildMultipartFormData(Map<String, String> values,
                                          String boundary,
                                          List<com.aitest.plugin.core.model.HttpMultipartFilePart> fileParts) {
        if ((values == null || values.isEmpty()) && (fileParts == null || fileParts.isEmpty())) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        if (values != null) {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                builder.append("--").append(boundary).append("\r\n");
                builder.append("Content-Disposition: form-data; name=\"").append(entry.getKey()).append("\"\r\n\r\n");
                builder.append(nonEmpty(entry.getValue(), "")).append("\r\n");
            }
        }
        if (fileParts != null) {
            for (com.aitest.plugin.core.model.HttpMultipartFilePart filePart : fileParts) {
                if (filePart == null) {
                    continue;
                }
                builder.append("--").append(boundary).append("\r\n");
                builder.append("Content-Disposition: form-data; name=\"")
                    .append(filePart.getFieldName())
                    .append("\"; filename=\"")
                    .append(filePart.getFileName())
                    .append("\"\r\n");
                builder.append("Content-Type: ")
                    .append(nonEmpty(filePart.getContentType(), "application/octet-stream"))
                    .append("\r\n\r\n");
                builder.append("[binary ").append(filePart.getBytes().length).append(" bytes]").append("\r\n");
            }
        }
        builder.append("--").append(boundary).append("--\r\n");
        return builder.toString();
    }

    private String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to encode form field", exception);
        }
    }

    private Map<String, String> parseKeyValueText(String text) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (isEmpty(text)) {
            return values;
        }
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int colonIndex = trimmed.indexOf(':');
            if (colonIndex <= 0) {
                continue;
            }
            values.put(trimmed.substring(0, colonIndex).trim(), trimmed.substring(colonIndex + 1).trim());
        }
        return values;
    }

    private String formatManualResponse(HttpTestResponse response) {
        if (response == null) {
            return "没有响应";
        }
        String contentType = firstHeaderValue(response.getHeaders(), "Content-Type").toLowerCase();
        String contentDisposition = firstHeaderValue(response.getHeaders(), "Content-Disposition");
        boolean downloadable = isBinaryResponse(contentType, contentDisposition, response.getBodyBytes());
        StringBuilder builder = new StringBuilder();
        builder.append("状态码：").append(response.getStatusCode()).append('\n');
        builder.append('\n').append("响应体").append('\n');
        if (downloadable) {
            builder.append("文件响应").append('\n');
            if (!isEmpty(contentType)) {
                builder.append("类型：").append(contentType).append('\n');
            }
            String fileName = suggestResponseFileName(response, contentType, contentDisposition);
            if (!isEmpty(fileName)) {
                builder.append("文件名：").append(fileName).append('\n');
            }
            builder.append("大小：").append(response.getBodyBytes() == null ? 0 : response.getBodyBytes().length).append(" bytes");
        } else {
            builder.append(formatResponseBodyText(response.getBody(), contentType));
        }
        return builder.toString().trim();
    }

    private ResponseDisplay buildManualResponseDisplay(HttpTestResponse response) {
        if (response == null) {
            return new ResponseDisplay("没有响应", "无响应", 0, "", 0, false, false, new byte[0], "");
        }
        String contentType = firstHeaderValue(response.getHeaders(), "Content-Type").toLowerCase();
        String contentDisposition = firstHeaderValue(response.getHeaders(), "Content-Disposition");
        byte[] bodyBytes = response.getBodyBytes();
        String bodyText = nonEmpty(response.getBody(), "");
        boolean downloadable = isBinaryResponse(contentType, contentDisposition, bodyBytes);
        if (downloadable) {
            String fileName = suggestResponseFileName(response, contentType, contentDisposition);
            StringBuilder builder = new StringBuilder();
            builder.append("检测到文件响应").append('\n')
                .append("状态码: ").append(response.getStatusCode()).append('\n');
            if (!isEmpty(contentType)) {
                builder.append("Content-Type: ").append(contentType).append('\n');
            }
            if (!isEmpty(fileName)) {
                builder.append("文件名: ").append(fileName).append('\n');
            }
            builder.append("大小: ").append(bodyBytes == null ? 0 : bodyBytes.length).append(" bytes").append('\n')
                .append('\n')
                .append("请点击“下载响应”保存文件。");
            return new ResponseDisplay(
                builder.toString().trim(),
                buildHttpSummaryText(response.getStatusCode(), contentType, bodyBytes == null ? 0 : bodyBytes.length, true),
                response.getStatusCode(),
                contentType,
                bodyBytes == null ? 0 : bodyBytes.length,
                false,
                true,
                bodyBytes,
                fileName
            );
        }
        String displayText = formatResponseBodyText(bodyText, contentType);
        return new ResponseDisplay(
            nonEmpty(displayText, "<空>"),
            buildHttpSummaryText(response.getStatusCode(), contentType, bodyBytes == null ? 0 : bodyBytes.length, false),
            response.getStatusCode(),
            contentType,
            bodyBytes == null ? 0 : bodyBytes.length,
            true,
            false,
            new byte[0],
            ""
        );
    }

    private String buildAiSummaryText(EndpointTestReport report) {
        if (report == null) {
            return "AI 未执行";
        }
        return "发现 " + report.getFindings().size()
            + " 项 · HTTP " + report.getHttpResponses().size()
            + " 次 · SQL " + report.getSqlResults().size() + " 次";
    }

    private String buildAiHttpSummaryText(EndpointTestReport report) {
        if (report == null || report.getHttpResponses().isEmpty()) {
            return "AI 未发起 HTTP 请求";
        }
        HttpTestResponse last = report.getHttpResponses().get(report.getHttpResponses().size() - 1);
        byte[] bodyBytes = last.getBodyBytes();
        String contentType = firstHeaderValue(last.getHeaders(), "Content-Type").toLowerCase();
        return buildHttpSummaryText(last.getStatusCode(), contentType, bodyBytes == null ? 0 : bodyBytes.length, false)
            + " · 共 " + report.getHttpResponses().size() + " 次";
    }

    private int resolveLatestHttpStatusCode(EndpointTestReport report) {
        if (report == null || report.getHttpResponses().isEmpty()) {
            return 0;
        }
        return report.getHttpResponses().get(report.getHttpResponses().size() - 1).getStatusCode();
    }

    private String resolveLatestHttpContentType(EndpointTestReport report) {
        if (report == null || report.getHttpResponses().isEmpty()) {
            return "";
        }
        HttpTestResponse response = report.getHttpResponses().get(report.getHttpResponses().size() - 1);
        return firstHeaderValue(response.getHeaders(), "Content-Type").toLowerCase();
    }

    private int resolveLatestHttpSize(EndpointTestReport report) {
        if (report == null || report.getHttpResponses().isEmpty()) {
            return 0;
        }
        byte[] bodyBytes = report.getHttpResponses().get(report.getHttpResponses().size() - 1).getBodyBytes();
        return bodyBytes == null ? 0 : bodyBytes.length;
    }

    private String summarizeContentType(String contentType) {
        String normalized = nonEmpty(contentType, "").toLowerCase();
        if (normalized.contains("json")) {
            return "JSON";
        }
        if (normalized.contains("xml")) {
            return "XML";
        }
        if (normalized.contains("html")) {
            return "HTML";
        }
        if (normalized.contains("text/plain")) {
            return "TEXT";
        }
        if (normalized.contains("form-urlencoded")) {
            return "FORM";
        }
        if (normalized.contains("pdf")) {
            return "PDF";
        }
        if (normalized.startsWith("image/")) {
            return "IMAGE";
        }
        if (normalized.contains("octet-stream") || normalized.contains("zip")) {
            return "BINARY";
        }
        return isEmpty(normalized) ? "—" : normalized.toUpperCase(java.util.Locale.ROOT);
    }

    private String buildHttpSummaryText(int statusCode, String contentType, int bytes, boolean downloadable) {
        StringBuilder builder = new StringBuilder();
        builder.append("HTTP ").append(statusCode <= 0 ? "-" : statusCode);
        if (!isEmpty(contentType)) {
            builder.append(" · ").append(contentType);
        }
        builder.append(" · ").append(formatByteCount(bytes));
        if (downloadable) {
            builder.append(" · 文件");
        }
        return builder.toString();
    }

    private String formatByteCount(int bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0d);
        }
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0d * 1024.0d));
    }

    private String formatResponseBodyText(String bodyText, String contentType) {
        String normalizedBody = bodyText == null ? "" : bodyText.trim();
        if (normalizedBody.isEmpty()) {
            return "<空>";
        }
        String normalizedContentType = contentType == null ? "" : contentType.toLowerCase();
        if (normalizedContentType.contains("json") || normalizedBody.startsWith("{") || normalizedBody.startsWith("[")) {
            return formatJsonLikeText(normalizedBody, "<空>");
        }
        if (normalizedContentType.contains("xml") || (normalizedBody.startsWith("<") && !normalizedContentType.contains("html"))) {
            return formatXmlLikeText(normalizedBody);
        }
        return normalizedBody;
    }

    private String formatXmlLikeText(String text) {
        String normalized = text == null ? "" : text.trim();
        if (normalized.isEmpty()) {
            return "<空>";
        }
        try {
            javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            org.w3c.dom.Document document = factory.newDocumentBuilder().parse(
                new org.xml.sax.InputSource(new java.io.StringReader(normalized))
            );
            javax.xml.transform.Transformer transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(javax.xml.transform.OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            java.io.StringWriter writer = new java.io.StringWriter();
            transformer.transform(new javax.xml.transform.dom.DOMSource(document), new javax.xml.transform.stream.StreamResult(writer));
            return writer.toString().trim();
        } catch (Exception ignored) {
            return normalized;
        }
    }

    private boolean isBinaryResponse(String contentType, String contentDisposition, byte[] bodyBytes) {
        String normalizedContentType = contentType == null ? "" : contentType.toLowerCase();
        String normalizedDisposition = contentDisposition == null ? "" : contentDisposition.toLowerCase();
        if (normalizedDisposition.contains("attachment")) {
            return true;
        }
        if (normalizedContentType.startsWith("image/")
            || normalizedContentType.startsWith("audio/")
            || normalizedContentType.startsWith("video/")
            || normalizedContentType.contains("application/pdf")
            || normalizedContentType.contains("application/octet-stream")
            || normalizedContentType.contains("application/zip")
            || normalizedContentType.contains("application/vnd")
            || normalizedContentType.contains("application/msword")) {
            return true;
        }
        if (normalizedContentType.startsWith("text/")
            || normalizedContentType.contains("json")
            || normalizedContentType.contains("xml")
            || normalizedContentType.contains("javascript")
            || normalizedContentType.contains("yaml")
            || normalizedContentType.contains("x-www-form-urlencoded")) {
            return false;
        }
        return looksLikeBinaryContent(bodyBytes);
    }

    private boolean looksLikeBinaryContent(byte[] bodyBytes) {
        if (bodyBytes == null || bodyBytes.length == 0) {
            return false;
        }
        int sampleLength = Math.min(bodyBytes.length, 256);
        int suspicious = 0;
        for (int i = 0; i < sampleLength; i++) {
            int value = bodyBytes[i] & 0xFF;
            if (value == 0) {
                return true;
            }
            if (value < 0x09 || (value > 0x0D && value < 0x20)) {
                suspicious++;
            }
        }
        return suspicious > sampleLength / 10;
    }

    private String firstHeaderValue(Map<String, List<String>> headers, String headerName) {
        if (headers == null || isEmpty(headerName)) {
            return "";
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (!headerName.equalsIgnoreCase(entry.getKey())) {
                continue;
            }
            List<String> values = entry.getValue();
            if (values == null || values.isEmpty()) {
                return "";
            }
            return nonEmpty(values.get(0), "");
        }
        return "";
    }

    private String suggestResponseFileName(HttpTestResponse response, String contentType, String contentDisposition) {
        String fromDisposition = extractDispositionFileName(contentDisposition);
        if (!isEmpty(fromDisposition)) {
            return fromDisposition;
        }
        String extension = extensionFromContentType(contentType);
        try {
            URI uri = URI.create(response.getRequest().getUrl());
            String path = uri.getPath();
            if (!isEmpty(path)) {
                String candidate = path.substring(path.lastIndexOf('/') + 1).trim();
                if (!candidate.isEmpty()) {
                    if (candidate.contains(".")) {
                        return candidate;
                    }
                    return candidate + extension;
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        return "response" + extension;
    }

    private String extractDispositionFileName(String contentDisposition) {
        if (isEmpty(contentDisposition)) {
            return "";
        }
        Matcher encodedMatcher = Pattern.compile("filename\\*=([^']*)''([^;]+)", Pattern.CASE_INSENSITIVE).matcher(contentDisposition);
        if (encodedMatcher.find()) {
            try {
                return URLDecoder.decode(encodedMatcher.group(2).trim(), StandardCharsets.UTF_8.name());
            } catch (Exception ignored) {
                return encodedMatcher.group(2).trim();
            }
        }
        Matcher plainMatcher = Pattern.compile("filename=\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE).matcher(contentDisposition);
        return plainMatcher.find() ? plainMatcher.group(1).trim() : "";
    }

    private String extensionFromContentType(String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase();
        if (normalized.contains("image/png")) {
            return ".png";
        }
        if (normalized.contains("image/jpeg")) {
            return ".jpg";
        }
        if (normalized.contains("image/gif")) {
            return ".gif";
        }
        if (normalized.contains("image/webp")) {
            return ".webp";
        }
        if (normalized.contains("image/svg")) {
            return ".svg";
        }
        if (normalized.contains("application/pdf")) {
            return ".pdf";
        }
        if (normalized.contains("application/zip")) {
            return ".zip";
        }
        if (normalized.contains("application/json")) {
            return ".json";
        }
        if (normalized.contains("xml")) {
            return ".xml";
        }
        if (normalized.contains("text/plain")) {
            return ".txt";
        }
        return ".bin";
    }

    private String formatHttpResponseHistory(List<HttpTestResponse> responses) {
        if (responses == null || responses.isEmpty()) {
            return "AI 测试尚未产生 HTTP 请求。";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < responses.size(); i++) {
            if (i > 0) {
                builder.append('\n').append('\n');
            }
            builder.append(formatResponseAttemptTitle(i + 1)).append('\n')
                .append("--------------------------------").append('\n')
                .append(formatManualResponse(responses.get(i)));
        }
        return builder.toString().trim();
    }

    private String formatResponseAttemptTitle(int index) {
        switch (index) {
            case 1:
                return "第一次";
            case 2:
                return "第二次";
            case 3:
                return "第三次";
            case 4:
                return "第四次";
            case 5:
                return "第五次";
            default:
                return "第 " + index + " 次";
        }
    }

    private String buildCurrentRequestDraftText() {
        RequestEditorState state = captureRequestEditorState(null);
        return buildRequestDraftText(state);
    }

    private String buildRequestDraftText(RequestEditorState state) {
        StringBuilder builder = new StringBuilder();
        builder.append("METHOD: ").append(state.method).append('\n');
        builder.append("PATH: ").append(state.path).append('\n');
        builder.append('\n').append("PATH PARAMS").append('\n');
        builder.append(buildRequestRowsText(state.pathParamRows, "# 无")).append('\n');
        builder.append('\n').append("QUERY PARAMS").append('\n');
        builder.append(buildRequestRowsText(state.queryParamRows, "# 无")).append('\n');
        builder.append('\n').append("HEADERS").append('\n');
        builder.append(buildRequestRowsText(state.headerRows, "# 无")).append('\n');
        builder.append('\n').append("BODY MODE").append('\n');
        builder.append(state.bodyMode == null ? RequestBodyMode.NONE.label : state.bodyMode.label).append('\n');
        builder.append('\n').append("BODY").append('\n');
        builder.append(nonEmpty(resolveBodyText(state), "{}"));
        return builder.toString().trim();
    }

    private RequestEditorState resolveRequestStateForEndpoint(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return new RequestEditorState();
        }
        RequestEditorState state = copyRequestEditorState(requestDraftsByEndpoint.get(endpoint.getEndpointId()));
        if (state == null || isEmpty(state.method) || isEmpty(state.path)) {
            state = buildDefaultRequestDraft(endpoint);
        }
        return copyRequestEditorState(state);
    }

    private RequestEditorState captureRequestEditorState(RequestEditorField changedField) {
        RequestEditorState state = selectedEndpoint == null
            ? new RequestEditorState()
            : copyRequestEditorState(requestDraftsByEndpoint.get(selectedEndpoint.getEndpointId()));
        state.method = selectedEndpoint == null ? requestMethodField.getText().trim() : nonEmpty(selectedEndpoint.getHttpMethod(), "GET");
        state.path = selectedEndpoint == null ? requestPathField.getText().trim() : nonEmpty(selectedEndpoint.getPath(), "");
        state.pathParamRows = requestPathParamsEditor.getRows();
        state.queryParamRows = requestQueryParamsEditor.getRows();
        state.headerRows = requestHeadersEditor.getRows();
        state.formDataRows = requestFormDataEditor.getRows();
        state.formUrlEncodedRows = requestFormUrlEncodedEditor.getRows();
        state.bodyMode = currentRequestBodyMode();
        state.jsonBodyText = requestBodyArea.getText().trim();
        state.xmlBodyText = requestXmlBodyArea.getText().trim();
        state.rawBodyText = requestRawBodyArea.getText().trim();
        if (changedField != null) {
            markDirty(state, changedField);
        }
        return state;
    }

    private void resetRequestEditors() {
        loadingRequestDraft = true;
        try {
            requestMethodField.setText("GET");
            requestMethodField.setCaretPosition(0);
            requestPathField.setText("");
            requestPathField.setToolTipText("");
            requestPathField.setCaretPosition(0);
            refreshRequestMetaFieldStyles();
            requestPathParamsEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
            requestQueryParamsEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
            requestHeadersEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
            requestFormDataEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
            requestFormUrlEncodedEditor.setRows(Collections.<RequestKeyValueRow>emptyList());
            requestBodyArea.setText("{}");
            requestXmlBodyArea.setText("");
            requestRawBodyArea.setText("");
            setRequestBodyMode(RequestBodyMode.JSON, false);
            updateRequestEditorTabTitles();
        } finally {
            loadingRequestDraft = false;
        }
    }

    private void resetResultPanels() {
        applyResultStateToUi(null);
    }

    private void restoreSelectedEndpointResultState() {
        if (selectedEndpoint == null) {
            applyResultStateToUi(null);
            return;
        }
        applyResultStateToUi(resultStateByEndpoint.get(selectedEndpoint.getEndpointId()));
    }

    private void applyResultStateToUi(EndpointResultState state) {
        EndpointResultState resolved = state == null ? EndpointResultState.empty() : state.copy();
        latestAiReport = resolved.latestAiReport;
        applyResultAreaPresentation(responseArea, resolved.responseText, EMPTY_RESPONSE_HINT_TEXT);
        applyResultAreaPresentation(aiConclusionArea, resolved.aiConclusionText, EMPTY_AI_TEXT);
        applyResultAreaPresentation(aiEvidenceArea, resolved.aiEvidenceText, EMPTY_AI_TEXT);
        applyResultAreaPresentation(sqlHistoryArea, resolved.sqlHistoryText, EMPTY_SQL_HISTORY_TEXT);
        if (selectedEndpoint == null) {
            applyResultAreaPresentation(logArea, generalLogText, EMPTY_GENERAL_LOG_TEXT);
            uiLogEmpty = isEmpty(generalLogText) || EMPTY_GENERAL_LOG_TEXT.equals(generalLogText);
        } else {
            applyResultAreaPresentation(logArea, resolved.logText, EMPTY_ENDPOINT_LOG_TEXT);
            uiLogEmpty = isEmpty(resolved.logText) || EMPTY_ENDPOINT_LOG_TEXT.equals(resolved.logText);
        }
        resultTabs.setSelectedIndex(Math.max(0, Math.min(resolved.selectedTabIndex, resultTabs.getTabCount() - 1)));
        updateResultSummary(resolved);
        updateResultActionState(resolved);
    }

    private void applyResultAreaPresentation(JTextArea area, String value, String placeholder) {
        if (area == null) {
            return;
        }
        String resolved = isEmpty(value) ? placeholder : value;
        area.setText(resolved);
        Color foreground = isEmpty(value) || placeholder.equals(resolved)
            ? UIManager.getColor("Label.disabledForeground")
            : UIManager.getColor("TextArea.foreground");
        area.setForeground(foreground == null ? UIManager.getColor("Label.foreground") : foreground);
        area.setCaretPosition(0);
    }

    private void updateResultSummary(EndpointResultState state) {
        EndpointResultState resolved = state == null ? EndpointResultState.empty() : state;
        resultStatusSummaryLabel.setText(resolveResultStatusSummary(resolved));
        resultStatusSummaryLabel.setForeground(resolveResultStatusSummaryColor(resolved));
        resultHttpSummaryLabel.setText(nonEmpty(resolved.responseSummaryText, selectedEndpoint == null ? "等待选择接口" : "尚无响应"));
        resultAiSummaryLabel.setText(nonEmpty(resolved.aiSummaryText, selectedEndpoint == null ? "等待选择接口" : "AI 未执行"));
        responseStatusBadgeLabel.setText(resolved.responseStatusCode > 0 ? String.valueOf(resolved.responseStatusCode) : "—");
        responseTypeBadgeLabel.setText(summarizeContentType(resolved.responseContentType));
        responseSizeBadgeLabel.setText(resolved.responseSizeBytes > 0 ? formatByteCount(resolved.responseSizeBytes) : "—");
        applySummaryBadgeStyle(resultStatusBadgePanel, resolveResultStatusSummaryColor(resolved));
        applySummaryBadgeStyle(resultHttpBadgePanel, resolveHttpSummaryColor(resolved));
        applySummaryBadgeStyle(resultAiBadgePanel, resolveAiSummaryColor(resolved));
        applySummaryBadgeStyle(responseStatusBadgePanel, resolveHttpSummaryColor(resolved));
        applySummaryBadgeStyle(responseTypeBadgePanel, resolved.responseSizeBytes > 0 ? resolveInfoColor() : UIManager.getColor("Label.foreground"));
        applySummaryBadgeStyle(responseSizeBadgePanel, resolved.responseSizeBytes > 0 ? resolveInfoColor() : UIManager.getColor("Label.foreground"));
    }

    private String resolveResultStatusSummary(EndpointResultState state) {
        if (selectedEndpoint != null
            && selectedEndpoint.getEndpointId().equals(activeOperationEndpointId)
            && activeOperationRunId > 0L) {
            return "执行中";
        }
        if (state == null || state.aiTestStatus == null || state.aiTestStatus == EndpointAiTestStatus.NONE) {
            return hasResponseContent(state) ? "手工请求完成" : "未执行";
        }
        switch (state.aiTestStatus) {
            case SUCCESS:
                return "AI 测试通过";
            case PARTIAL_SUCCESS:
                return "AI 测试部分通过";
            case FAILED:
                return "AI 测试失败";
            case NONE:
            default:
                return hasResponseContent(state) ? "手工请求完成" : "未执行";
        }
    }

    private Color resolveResultStatusSummaryColor(EndpointResultState state) {
        if (selectedEndpoint != null
            && selectedEndpoint.getEndpointId().equals(activeOperationEndpointId)
            && activeOperationRunId > 0L) {
            return resolveInfoColor();
        }
        if (state == null || state.aiTestStatus == null) {
            return UIManager.getColor("Label.foreground");
        }
        switch (state.aiTestStatus) {
            case SUCCESS:
                return SERVICE_RUNNING_COLOR;
            case PARTIAL_SUCCESS:
                return STATUS_WARN_COLOR;
            case FAILED:
                return STATUS_ERROR_COLOR;
            case NONE:
            default:
                return UIManager.getColor("Label.foreground");
        }
    }

    private boolean hasResponseContent(EndpointResultState state) {
        return state != null
            && !isEmpty(state.responseText)
            && !EMPTY_RESPONSE_TEXT.equals(state.responseText);
    }

    private Color resolveHttpSummaryColor(EndpointResultState state) {
        if (state == null || state.responseStatusCode <= 0) {
            return UIManager.getColor("Label.foreground");
        }
        if (state.responseStatusCode >= 500) {
            return STATUS_ERROR_COLOR;
        }
        if (state.responseStatusCode >= 400) {
            return STATUS_WARN_COLOR;
        }
        if (state.responseStatusCode >= 200 && state.responseStatusCode < 300) {
            return SERVICE_RUNNING_COLOR;
        }
        return resolveInfoColor();
    }

    private Color resolveAiSummaryColor(EndpointResultState state) {
        if (state == null || state.aiTestStatus == null) {
            return UIManager.getColor("Label.foreground");
        }
        switch (state.aiTestStatus) {
            case SUCCESS:
                return SERVICE_RUNNING_COLOR;
            case PARTIAL_SUCCESS:
                return STATUS_WARN_COLOR;
            case FAILED:
                return STATUS_ERROR_COLOR;
            case NONE:
            default:
                return UIManager.getColor("Label.foreground");
        }
    }

    private Color resolveInfoColor() {
        Color infoColor = UIManager.getColor("Component.infoForeground");
        return infoColor == null ? UIManager.getColor("Label.foreground") : infoColor;
    }

    private void applySummaryBadgeStyle(JPanel panel, Color accentColor) {
        if (panel == null) {
            return;
        }
        Color background = tintColor(accentColor == null ? resolveSectionBorderColor() : accentColor, 0.88f);
        panel.setBackground(background);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accentColor == null ? resolveSectionBorderColor() : accentColor),
            BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));
    }

    private Color tintColor(Color color, float ratioToBackground) {
        Color base = color == null ? resolveSectionBorderColor() : color;
        Color background = UIManager.getColor("Panel.background");
        if (background == null) {
            background = Color.WHITE;
        }
        float ratio = Math.max(0.0f, Math.min(1.0f, ratioToBackground));
        int red = Math.round(base.getRed() * (1.0f - ratio) + background.getRed() * ratio);
        int green = Math.round(base.getGreen() * (1.0f - ratio) + background.getGreen() * ratio);
        int blue = Math.round(base.getBlue() * (1.0f - ratio) + background.getBlue() * ratio);
        return new Color(red, green, blue);
    }

    private EndpointResultState getOrCreateResultState(String endpointId) {
        EndpointResultState state = resultStateByEndpoint.get(endpointId);
        if (state == null) {
            state = EndpointResultState.empty();
            resultStateByEndpoint.put(endpointId, state);
        }
        return state;
    }

    private EndpointTestReport findLatestAiReport(ApiEndpoint endpoint) {
        if (endpoint == null || isEmpty(endpoint.getEndpointId())) {
            return null;
        }
        EndpointResultState state = resultStateByEndpoint.get(endpoint.getEndpointId());
        return state == null ? null : state.latestAiReport;
    }

    private EndpointContextMemory getOrCreateContextMemory(String endpointId) {
        EndpointContextMemory memory = contextMemoryByEndpoint.get(endpointId);
        if (memory == null) {
            memory = new EndpointContextMemory();
            contextMemoryByEndpoint.put(endpointId, memory);
        }
        return memory;
    }

    private EndpointContextMemory findContextMemory(ApiEndpoint endpoint) {
        if (endpoint == null || isEmpty(endpoint.getEndpointId())) {
            return null;
        }
        return contextMemoryByEndpoint.get(endpoint.getEndpointId());
    }

    private void updateContextMemory(ApiEndpoint endpoint, ContextMemoryUpdater updater) {
        if (endpoint == null || isEmpty(endpoint.getEndpointId()) || updater == null) {
            return;
        }
        EndpointContextMemory memory = getOrCreateContextMemory(endpoint.getEndpointId()).copy();
        updater.update(memory);
        memory.touch();
        contextMemoryByEndpoint.put(endpoint.getEndpointId(), memory);
    }

    private String reconcileEndpointReuseState(ApiAnalysisResult apiAnalysisResult) {
        Map<String, String> currentSignatures = buildEndpointReuseSignatures(apiAnalysisResult);
        if (currentSignatures.isEmpty() && endpointReuseSignatureByEndpoint.isEmpty()) {
            return "";
        }

        int clearedContextCount = 0;
        int clearedResultCount = 0;
        List<String> staleEndpointIds = new ArrayList<String>();
        for (String endpointId : new ArrayList<String>(endpointReuseSignatureByEndpoint.keySet())) {
            if (!currentSignatures.containsKey(endpointId)) {
                staleEndpointIds.add(endpointId);
            }
        }
        for (String endpointId : staleEndpointIds) {
            if (contextMemoryByEndpoint.remove(endpointId) != null) {
                clearedContextCount++;
            }
            if (resultStateByEndpoint.remove(endpointId) != null) {
                clearedResultCount++;
            }
        }

        int changedEndpointCount = 0;
        for (Map.Entry<String, String> entry : currentSignatures.entrySet()) {
            String previousSignature = endpointReuseSignatureByEndpoint.get(entry.getKey());
            if (previousSignature == null || previousSignature.equals(entry.getValue())) {
                continue;
            }
            changedEndpointCount++;
            if (contextMemoryByEndpoint.remove(entry.getKey()) != null) {
                clearedContextCount++;
            }
            if (resultStateByEndpoint.remove(entry.getKey()) != null) {
                clearedResultCount++;
            }
        }

        endpointReuseSignatureByEndpoint.clear();
        endpointReuseSignatureByEndpoint.putAll(currentSignatures);
        if (clearedContextCount <= 0 && clearedResultCount <= 0) {
            return "";
        }
        return "提示: 已清理 "
            + (changedEndpointCount + staleEndpointIds.size())
            + " 个接口的复用上下文。"
            + " ContextMemory=" + clearedContextCount
            + "，AI结果缓存=" + clearedResultCount
            + "。";
    }

    private Map<String, String> buildEndpointReuseSignatures(ApiAnalysisResult apiAnalysisResult) {
        Map<String, String> signatures = new LinkedHashMap<String, String>();
        if (apiAnalysisResult == null || apiAnalysisResult.getEndpoints().isEmpty()) {
            return signatures;
        }
        for (ApiEndpoint endpoint : apiAnalysisResult.getEndpoints()) {
            if (endpoint == null || isEmpty(endpoint.getEndpointId())) {
                continue;
            }
            signatures.put(endpoint.getEndpointId(), buildEndpointReuseSignature(endpoint, apiAnalysisResult));
        }
        return signatures;
    }

    private String buildEndpointReuseSignature(ApiEndpoint endpoint, ApiAnalysisResult apiAnalysisResult) {
        StringBuilder builder = new StringBuilder();
        builder.append("source=").append(nonEmpty(endpoint.getSourceFile(), "<unknown>")).append('\n');
        builder.append("controller=").append(nonEmpty(endpoint.getControllerClass(), "")).append('\n');
        builder.append("method=").append(nonEmpty(endpoint.getMethodName(), "")).append('\n');
        builder.append("http=").append(nonEmpty(endpoint.getHttpMethod(), "")).append('\n');
        builder.append("path=").append(nonEmpty(endpoint.getPath(), "")).append('\n');
        builder.append("requestBodyType=").append(nonEmpty(endpoint.getRequestBodyType(), "<none>")).append('\n');
        builder.append("displayName=").append(nonEmpty(endpoint.getDisplayName(), "")).append('\n');
        builder.append("swaggerSummary=").append(nonEmpty(endpoint.getSwaggerSummary(), "")).append('\n');
        builder.append("swaggerDescription=").append(nonEmpty(endpoint.getSwaggerDescription(), "")).append('\n');
        for (EndpointParameter parameter : endpoint.getParameters()) {
            builder.append("param|")
                .append(parameter.getLocation()).append('|')
                .append(nonEmpty(parameter.getName(), "")).append('|')
                .append(nonEmpty(parameter.getJavaType(), "")).append('|')
                .append(parameter.isRequired())
                .append('\n');
        }

        Set<String> visitedDtos = new LinkedHashSet<String>();
        appendDtoSignature(builder, apiAnalysisResult, endpoint.getRequestBodyType(), "body", visitedDtos, 0);
        for (EndpointParameter parameter : endpoint.getParameters()) {
            if (parameter.getLocation() != com.aitest.plugin.core.model.ParameterLocation.MODEL_ATTRIBUTE) {
                continue;
            }
            appendDtoSignature(builder, apiAnalysisResult, parameter.getJavaType(), "model:" + parameter.getName(), visitedDtos, 0);
        }
        return builder.toString();
    }

    private void appendDtoSignature(StringBuilder builder,
                                    ApiAnalysisResult apiAnalysisResult,
                                    String javaType,
                                    String context,
                                    Set<String> visitedDtos,
                                    int depth) {
        if (builder == null || apiAnalysisResult == null || isEmpty(javaType) || depth > 3) {
            return;
        }
        DtoDefinition definition = resolveSignatureDtoDefinition(apiAnalysisResult, javaType);
        if (definition == null) {
            return;
        }
        String dtoKey = nonEmpty(definition.getClassName(), javaType);
        if (!visitedDtos.add(dtoKey)) {
            builder.append("dtoRef|").append(context).append('|').append(dtoKey).append('\n');
            return;
        }
        builder.append("dto|").append(context).append('|')
            .append(dtoKey).append('|')
            .append(nonEmpty(definition.getSourceFile(), "<unknown>"))
            .append('\n');
        for (DtoField field : definition.getFields()) {
            builder.append("field|")
                .append(nonEmpty(field.getName(), "")).append('|')
                .append(nonEmpty(field.getJavaType(), "")).append('|')
                .append(field.isRequired()).append('|')
                .append(field.getConstraints())
                .append('\n');
            appendDtoSignature(builder, apiAnalysisResult, field.getJavaType(), dtoKey + "." + field.getName(), visitedDtos, depth + 1);
        }
    }

    private DtoDefinition resolveSignatureDtoDefinition(ApiAnalysisResult apiAnalysisResult, String javaType) {
        if (apiAnalysisResult == null || isEmpty(javaType)) {
            return null;
        }
        for (String candidate : expandSignatureTypeCandidates(javaType)) {
            DtoDefinition definition = apiAnalysisResult.getDtoDefinitions().get(candidate);
            if (definition != null) {
                return definition;
            }
        }
        return null;
    }

    private List<String> expandSignatureTypeCandidates(String javaType) {
        LinkedHashSet<String> candidates = new LinkedHashSet<String>();
        collectSignatureTypeCandidates(candidates, javaType);
        return new ArrayList<String>(candidates);
    }

    private void collectSignatureTypeCandidates(Set<String> output, String javaType) {
        if (output == null || isEmpty(javaType)) {
            return;
        }
        String normalized = javaType.trim();
        if (normalized.endsWith("[]")) {
            normalized = normalized.substring(0, normalized.length() - 2).trim();
        }
        int extendsIndex = normalized.indexOf("? extends ");
        if (extendsIndex >= 0) {
            normalized = normalized.substring(extendsIndex + 10).trim();
        }
        int superIndex = normalized.indexOf("? super ");
        if (superIndex >= 0) {
            normalized = normalized.substring(superIndex + 8).trim();
        }
        if ("?".equals(normalized) || isEmpty(normalized)) {
            return;
        }
        output.add(normalized);
        int lastDot = normalized.lastIndexOf('.');
        if (lastDot >= 0 && lastDot < normalized.length() - 1) {
            output.add(normalized.substring(lastDot + 1));
        }
        int genericStart = normalized.indexOf('<');
        if (genericStart < 0) {
            return;
        }
        String outerType = normalized.substring(0, genericStart).trim();
        if (!isEmpty(outerType)) {
            output.add(outerType);
            int outerDot = outerType.lastIndexOf('.');
            if (outerDot >= 0 && outerDot < outerType.length() - 1) {
                output.add(outerType.substring(outerDot + 1));
            }
        }
        int genericEnd = normalized.lastIndexOf('>');
        if (genericEnd <= genericStart) {
            return;
        }
        for (String genericPart : normalized.substring(genericStart + 1, genericEnd).split(",")) {
            collectSignatureTypeCandidates(output, genericPart);
        }
    }

    private void clearEndpointResultState(String endpointId, long runId) {
        if (isEmpty(endpointId)) {
            return;
        }
        EndpointResultState state = EndpointResultState.empty();
        state.runId = runId;
        resultStateByEndpoint.put(endpointId, state);
        if (selectedEndpoint != null && endpointId.equals(selectedEndpoint.getEndpointId())) {
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    restoreSelectedEndpointResultState();
                }
            });
        }
    }

    private void updateEndpointResultState(String endpointId,
                                           long runId,
                                           boolean requireActiveRun,
                                           EndpointResultUpdater updater) {
        if (isEmpty(endpointId) || updater == null) {
            return;
        }
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                if (requireActiveRun && !isEndpointRunCurrent(endpointId, runId)) {
                    return;
                }
                EndpointResultState currentState = getOrCreateResultState(endpointId);
                if (requireActiveRun && currentState.runId > 0L && currentState.runId != runId) {
                    return;
                }
                EndpointResultState state = currentState.copy();
                if (requireActiveRun && state.runId <= 0L) {
                    state.runId = runId;
                }
                updater.update(state);
                resultStateByEndpoint.put(endpointId, state);
                apiTree.repaint();
                if (selectedEndpoint != null && endpointId.equals(selectedEndpoint.getEndpointId())) {
                    applyResultStateToUi(state);
                }
            }
        });
    }

    private void resetEndpointResultState(String endpointId) {
        if (isEmpty(endpointId)) {
            return;
        }
        resultStateByEndpoint.remove(endpointId);
        apiTree.repaint();
        if (selectedEndpoint != null && endpointId.equals(selectedEndpoint.getEndpointId())) {
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    restoreSelectedEndpointResultState();
                }
            });
        }
    }

    private void updateResultActionState(EndpointResultState state) {
        EndpointResultState resolved = state == null ? EndpointResultState.empty() : state;
        copyResponseButton.setEnabled(resolved.responseCopyEnabled
            && !isEmpty(responseArea.getText())
            && !EMPTY_RESPONSE_TEXT.equals(responseArea.getText()));
        downloadResponseButton.setEnabled(resolved.responseDownloadAvailable
            && resolved.responseDownloadBytes != null
            && resolved.responseDownloadBytes.length > 0);
        copyAiConclusionButton.setEnabled(latestAiReport != null && !isEmpty(latestAiReport.getSummary()));
        copyAiEvidenceButton.setEnabled(latestAiReport != null && !isEmpty(buildAiEvidenceText(latestAiReport)));
        copySqlHistoryButton.setEnabled(!isEmpty(sqlHistoryArea.getText()) && !sqlHistoryArea.getText().contains("暂无 SQL") && !EMPTY_SQL_HISTORY_TEXT.equals(sqlHistoryArea.getText()));
        copySelectedSqlButton.setEnabled(copySqlHistoryButton.isEnabled());
    }

    private RequestEditorState copyRequestEditorState(RequestEditorState source) {
        RequestEditorState state = new RequestEditorState();
        if (source == null) {
            return state;
        }
        state.method = source.method;
        state.path = source.path;
        state.pathParamRows = copyRows(source.pathParamRows);
        state.queryParamRows = copyRows(source.queryParamRows);
        state.headerRows = copyRows(source.headerRows);
        state.formDataRows = copyRows(source.formDataRows);
        state.formUrlEncodedRows = copyRows(source.formUrlEncodedRows);
        state.bodyMode = source.bodyMode;
        state.jsonBodyText = source.jsonBodyText;
        state.xmlBodyText = source.xmlBodyText;
        state.rawBodyText = source.rawBodyText;
        state.methodDirty = source.methodDirty;
        state.pathDirty = source.pathDirty;
        state.pathParamsDirty = source.pathParamsDirty;
        state.queryParamsDirty = source.queryParamsDirty;
        state.headersDirty = source.headersDirty;
        state.bodyDirty = source.bodyDirty;
        return state;
    }

    private List<RequestKeyValueRow> copyRows(List<RequestKeyValueRow> rows) {
        List<RequestKeyValueRow> copies = new ArrayList<RequestKeyValueRow>();
        if (rows == null) {
            return copies;
        }
        for (RequestKeyValueRow row : rows) {
            if (row != null) {
                copies.add(row.copy());
            }
        }
        return copies;
    }

    private List<RequestKeyValueRow> rowsFromMap(Map<String, String> values, boolean enabled) {
        List<RequestKeyValueRow> rows = new ArrayList<RequestKeyValueRow>();
        if (values == null) {
            return rows;
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            RequestKeyValueRow row = new RequestKeyValueRow();
            row.key = entry.getKey();
            row.value = entry.getValue();
            row.valueType = RequestValueType.TEXT;
            rows.add(row);
        }
        return rows;
    }

    private List<RequestKeyValueRow> buildInitialHeaderRows(ApiEndpoint endpoint) {
        List<RequestKeyValueRow> rows = rowsFromMap(buildHeaderParameterValues(endpoint), true);
        Map<String, String> globalHeaders = currentGlobalHeaders();
        List<RequestKeyValueRow> filtered = new ArrayList<RequestKeyValueRow>();
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key) || globalHeaders.containsKey(row.key.trim())) {
                continue;
            }
            filtered.add(row);
        }
        return filtered;
    }

    private Map<String, String> currentGlobalHeaders() {
        return parseHeaders(globalHeadersArea.getText());
    }

    private List<RequestKeyValueRow> mergeHeaderRowsWithGlobalHeaders(List<RequestKeyValueRow> endpointRows) {
        LinkedHashMap<String, RequestKeyValueRow> merged = new LinkedHashMap<String, RequestKeyValueRow>();
        for (Map.Entry<String, String> entry : currentGlobalHeaders().entrySet()) {
            RequestKeyValueRow row = new RequestKeyValueRow();
            row.key = entry.getKey();
            row.value = entry.getValue();
            merged.put(row.key, row);
        }
        if (endpointRows != null) {
            for (RequestKeyValueRow row : endpointRows) {
                if (row == null || isEmpty(row.key)) {
                    continue;
                }
                merged.put(row.key.trim(), row.copy());
            }
        }
        return new ArrayList<RequestKeyValueRow>(merged.values());
    }

    private RequestEditorState toStoredRequestEditorState(RequestEditorState state) {
        RequestEditorState copy = copyRequestEditorState(state);
        copy.headerRows = stripGlobalHeaderRows(copy.headerRows);
        return copy;
    }

    private List<RequestKeyValueRow> stripGlobalHeaderRows(List<RequestKeyValueRow> displayedRows) {
        Map<String, String> globalHeaders = currentGlobalHeaders();
        List<RequestKeyValueRow> storedRows = new ArrayList<RequestKeyValueRow>();
        if (displayedRows == null) {
            return storedRows;
        }
        for (RequestKeyValueRow row : displayedRows) {
            if (row == null || isEmpty(row.key)) {
                continue;
            }
            String key = row.key.trim();
            if (globalHeaders.containsKey(key)
                && Objects.equals(nonEmpty(row.value, ""), nonEmpty(globalHeaders.get(key), ""))) {
                continue;
            }
            RequestKeyValueRow copy = row.copy();
            copy.key = key;
            storedRows.add(copy);
        }
        return storedRows;
    }

    private Map<String, RequestKeyValueRow> rowsByKey(List<RequestKeyValueRow> rows) {
        Map<String, RequestKeyValueRow> values = new LinkedHashMap<String, RequestKeyValueRow>();
        if (rows == null) {
            return values;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key)) {
                continue;
            }
            values.put(row.key.trim(), row.copy());
        }
        return values;
    }

    private void markDirty(RequestEditorState state, RequestEditorField field) {
        if (state == null || field == null) {
            return;
        }
        switch (field) {
            case METHOD:
                state.methodDirty = true;
                return;
            case PATH:
                state.pathDirty = true;
                return;
            case PATH_PARAMS:
                state.pathParamsDirty = true;
                return;
            case QUERY_PARAMS:
                state.queryParamsDirty = true;
                return;
            case HEADERS:
                state.headersDirty = true;
                return;
            case BODY:
                state.bodyDirty = true;
                return;
            default:
        }
    }

    private void mergeAiRequestDraft(ApiEndpoint endpoint, EndpointTestReport report) {
        if (endpoint == null || report == null || report.getHttpResponses().isEmpty()) {
            return;
        }
        HttpTestResponse latestResponse = report.getHttpResponses().get(report.getHttpResponses().size() - 1);
        HttpTestRequest request = latestResponse.getRequest();
        if (request == null) {
            return;
        }

        RequestEditorState current = copyRequestEditorState(requestDraftsByEndpoint.get(endpoint.getEndpointId()));
        URI uri;
        try {
            uri = URI.create(request.getUrl());
        } catch (IllegalArgumentException exception) {
            IDEA_LOG.warn("无法解析 AI 请求 URL: " + request.getUrl(), exception);
            return;
        }

        boolean changed = false;
        if (!current.methodDirty && !isEmpty(request.getMethod())) {
            current.method = request.getMethod();
            changed = true;
        }
        if (!current.pathDirty) {
            String resolvedPath = normalizeEditorRequestPath(baseUrlField.getText(), nonEmpty(uri.getPath(), endpoint.getPath()));
            if (!isEmpty(resolvedPath)) {
                current.path = resolvedPath;
                changed = true;
            }
        }
        if (!current.pathParamsDirty) {
            String actualPath = normalizeEditorRequestPath(baseUrlField.getText(), uri.getPath());
            current.pathParamRows = rowsFromMap(inferPathParams(endpoint.getPath(), actualPath), true);
            changed = true;
        }
        if (!current.queryParamsDirty) {
            current.queryParamRows = rowsFromMap(parseQueryParams(uri.getRawQuery()), true);
            changed = true;
        }
        if (!current.headersDirty) {
            current.headerRows = rowsFromMap(request.getHeaders(), true);
            changed = true;
        }
        if (!current.bodyDirty) {
            RequestBodyMode bodyMode = inferBodyMode(request.getHeaders(), request.getBody());
            current.bodyMode = bodyMode;
            if (bodyMode == RequestBodyMode.JSON) {
                current.jsonBodyText = nonEmpty(request.getBody(), "{}");
            } else if (bodyMode == RequestBodyMode.XML) {
                current.xmlBodyText = nonEmpty(request.getBody(), "");
            } else if (bodyMode == RequestBodyMode.X_WWW_FORM_URLENCODED) {
                current.formUrlEncodedRows = rowsFromMap(parseQueryParams(request.getBody()), true);
            } else if (bodyMode == RequestBodyMode.FORM_DATA) {
                List<RequestKeyValueRow> formDataRows = parseMultipartFormData(request.getHeaders(), request.getBody());
                if (formDataRows.isEmpty()) {
                    current.bodyMode = RequestBodyMode.RAW;
                    current.rawBodyText = nonEmpty(request.getBody(), "");
                } else {
                    current.formDataRows = formDataRows;
                }
            } else {
                current.rawBodyText = nonEmpty(request.getBody(), "");
            }
            changed = true;
        }
        if (!changed) {
            return;
        }

        requestDraftsByEndpoint.put(endpoint.getEndpointId(), current);
        if (selectedEndpoint != null && endpoint.getEndpointId().equals(selectedEndpoint.getEndpointId())) {
            loadRequestDraft(selectedEndpoint);
        }
        appendLog("提示: 已将 AI 使用的请求参数回填到结构化编辑器");
    }

    private void configureEditorArea(JTextArea area, String defaultValue) {
        area.setEditable(true);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setText(defaultValue);
    }

    private void installRequestDraftListener(JTextArea area, RequestEditorField field) {
        area.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                schedulePersistRequestDraft(field);
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                schedulePersistRequestDraft(field);
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                schedulePersistRequestDraft(field);
            }
        });
    }

    private JComponent wrapEditor(String title, JTextArea area) {
        JScrollPane scrollPane = new JScrollPane(area);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return scrollPane;
    }

    private JComponent buildEditorTab(JTextArea area) {
        JScrollPane scrollPane = new JScrollPane(area);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return scrollPane;
    }

    private JComponent wrapEditorWithActions(JComponent content, JButton... buttons) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        if (buttons != null && buttons.length > 0) {
            JPanel actionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            for (JButton button : buttons) {
                actionsPanel.add(button);
            }
            panel.add(actionsPanel, BorderLayout.NORTH);
        }
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private JButton createEditorIconButton(javax.swing.Icon icon,
                                           String tooltip,
                                           java.awt.event.ActionListener listener) {
        JButton button = new JButton(icon);
        button.setFocusable(false);
        button.setPreferredSize(new Dimension(28, 28));
        button.setToolTipText(tooltip);
        button.addActionListener(listener);
        return button;
    }

    private String combineParameterText(String first, String second) {
        String normalizedFirst = normalizeParameterText(first);
        String normalizedSecond = normalizeParameterText(second);
        if (isEmpty(normalizedFirst) && isEmpty(normalizedSecond)) {
            return "# 无";
        }
        if (isEmpty(normalizedFirst)) {
            return normalizedSecond;
        }
        if (isEmpty(normalizedSecond)) {
            return normalizedFirst;
        }
        return normalizedFirst + "\n" + normalizedSecond;
    }

    private String normalizeParameterText(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty() || "# 无".equals(normalized)) {
            return "";
        }
        return normalized;
    }

    private EndpointTestAgent.ReadonlyQueryExecutor createReadonlyQueryExecutor() {
        final IdeaExternalJdbcBridge bridge = IdeaExternalJdbcBridge.createIfAvailable();
        if (bridge == null) {
            final JdbcReadonlyExecutor fallback = new JdbcReadonlyExecutor();
            return new EndpointTestAgent.ReadonlyQueryExecutor() {
                @Override
                public ReadonlySqlResult execute(com.aitest.plugin.core.model.DatasourceConfig datasourceConfig,
                                                 ReadonlySqlRequest request) throws Exception {
                    return fallback.execute(datasourceConfig, request);
                }
            };
        }
        return new EndpointTestAgent.ReadonlyQueryExecutor() {
            @Override
            public ReadonlySqlResult execute(com.aitest.plugin.core.model.DatasourceConfig datasourceConfig,
                                             ReadonlySqlRequest request) throws Exception {
                return bridge.executeReadonlyQuery(datasourceConfig, request);
            }
        };
    }

    private void installRequestBodyModeControls() {
        ButtonGroup group = new ButtonGroup();
        registerRequestBodyModeButton(group, requestBodyNoneButton, RequestBodyMode.NONE);
        registerRequestBodyModeButton(group, requestBodyFormDataButton, RequestBodyMode.FORM_DATA);
        registerRequestBodyModeButton(group, requestBodyFormUrlEncodedButton, RequestBodyMode.X_WWW_FORM_URLENCODED);
        registerRequestBodyModeButton(group, requestBodyJsonButton, RequestBodyMode.JSON);
        registerRequestBodyModeButton(group, requestBodyXmlButton, RequestBodyMode.XML);
        registerRequestBodyModeButton(group, requestBodyRawButton, RequestBodyMode.RAW);
        refreshRequestBodyModeButtonStyles();
    }

    private void registerRequestBodyModeButton(ButtonGroup group, JToggleButton button, RequestBodyMode mode) {
        group.add(button);
        configureRequestBodyModeButton(button);
        button.addActionListener(event -> {
            setRequestBodyMode(mode, true);
            schedulePersistRequestDraft(RequestEditorField.BODY);
        });
    }

    private void setRequestBodyMode(RequestBodyMode mode, boolean normalizeContent) {
        RequestBodyMode resolved = mode == null ? RequestBodyMode.NONE : mode;
        switch (resolved) {
            case NONE:
                requestBodyNoneButton.setSelected(true);
                break;
            case FORM_DATA:
                requestBodyFormDataButton.setSelected(true);
                break;
            case X_WWW_FORM_URLENCODED:
                requestBodyFormUrlEncodedButton.setSelected(true);
                break;
            case XML:
                requestBodyXmlButton.setSelected(true);
                break;
            case RAW:
                requestBodyRawButton.setSelected(true);
                break;
            case JSON:
            default:
                requestBodyJsonButton.setSelected(true);
                break;
        }
        requestBodyCardLayout.show(requestBodyCardPanel, resolved.name());
        refreshRequestBodyModeButtonStyles();
        updateRequestBodyActionState(resolved);
        if (normalizeContent) {
            normalizeBodyEditorContent(resolved);
        }
        updateRequestEditorTabTitles();
    }

    private void configureRequestBodyModeButton(JToggleButton button) {
        if (button == null) {
            return;
        }
        button.setFocusable(false);
        button.setOpaque(true);
        button.setMargin(new Insets(4, 10, 4, 10));
        button.setBorderPainted(true);
        button.setFocusPainted(false);
        button.setIcon(null);
        button.setHorizontalAlignment(JTextField.CENTER);
    }

    private void refreshRequestBodyModeButtonStyles() {
        JToggleButton[] buttons = new JToggleButton[] {
            requestBodyNoneButton,
            requestBodyFormDataButton,
            requestBodyFormUrlEncodedButton,
            requestBodyJsonButton,
            requestBodyXmlButton,
            requestBodyRawButton
        };
        Color accent = resolveInfoColor();
        Color border = resolveSectionBorderColor();
        Color background = tintColor(border, 0.96f);
        Color selectedBackground = tintColor(accent, 0.9f);
        for (JToggleButton button : buttons) {
            if (button == null) {
                continue;
            }
            boolean selected = button.isSelected();
            button.setBackground(selected ? selectedBackground : background);
            button.setForeground(selected ? accent : UIManager.getColor("Label.foreground"));
            button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(selected ? accent : border),
                BorderFactory.createEmptyBorder(2, 4, 2, 4)
            ));
        }
    }

    private void refreshRequestMetaFieldStyles() {
        String method = requestMethodField == null ? "" : requestMethodField.getText().trim();
        Color accent = parseHtmlColor(httpMethodColor(method));
        requestMethodField.setForeground(accent);
        requestMethodField.setBackground(tintColor(accent, 0.9f));
        requestPathField.setForeground(UIManager.getColor("TextField.foreground"));
        requestPathField.setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
    }

    private RequestBodyMode currentRequestBodyMode() {
        if (requestBodyFormDataButton.isSelected()) {
            return RequestBodyMode.FORM_DATA;
        }
        if (requestBodyFormUrlEncodedButton.isSelected()) {
            return RequestBodyMode.X_WWW_FORM_URLENCODED;
        }
        if (requestBodyXmlButton.isSelected()) {
            return RequestBodyMode.XML;
        }
        if (requestBodyRawButton.isSelected()) {
            return RequestBodyMode.RAW;
        }
        if (requestBodyNoneButton.isSelected()) {
            return RequestBodyMode.NONE;
        }
        return RequestBodyMode.JSON;
    }

    private void updateRequestBodyActionState(RequestBodyMode mode) {
        boolean dtoSupported = selectedEndpoint != null && !isEmpty(selectedEndpoint.getRequestBodyType());
        boolean jsonMode = mode == RequestBodyMode.JSON;
        boolean xmlMode = mode == RequestBodyMode.XML;
        fullBodyDraftButton.setEnabled(dtoSupported && jsonMode);
        formatBodyButton.setEnabled(jsonMode || xmlMode);
    }

    private void syncPathParamsFromTemplate() {
        Map<String, RequestKeyValueRow> current = rowsByKey(requestPathParamsEditor.getRows());
        List<RequestKeyValueRow> synced = new ArrayList<RequestKeyValueRow>();
        Matcher matcher = PATH_VARIABLE_PATTERN.matcher(nonEmpty(requestPathField.getText(), ""));
        while (matcher.find()) {
            String name = matcher.group(1);
            RequestKeyValueRow existing = current.get(name);
            RequestKeyValueRow row = new RequestKeyValueRow();
            row.key = name;
            row.value = existing == null ? "" : existing.value;
            row.valueType = existing == null ? RequestValueType.TEXT : existing.valueType;
            synced.add(row);
        }
        requestPathParamsEditor.setRows(synced);
        schedulePersistRequestDraft(RequestEditorField.PATH_PARAMS);
    }

    private void applyBodyDraft(boolean includeOptional) {
        if (selectedEndpoint == null) {
            return;
        }
        String bodyDraft = buildBodyDraft(selectedEndpoint.getRequestBodyType(), 0, includeOptional);
        setRequestBodyMode(RequestBodyMode.JSON, false);
        requestBodyArea.setText(isEmpty(bodyDraft) ? "{}" : bodyDraft);
        requestBodyArea.setCaretPosition(0);
        normalizeBodyEditorContent(RequestBodyMode.JSON);
        schedulePersistRequestDraft(RequestEditorField.BODY);
    }

    private void generateAiQueryDraft() {
        runAiDraftGeneration(AiDraftTarget.QUERY_PARAMS);
    }

    private void generateAiBodyDraft() {
        runAiDraftGeneration(AiDraftTarget.REQUEST_BODY);
    }

    private void runAiDraftGeneration(final AiDraftTarget target) {
        if (selectedEndpoint == null) {
            setStatus(PluginStatus.ENDPOINT_REQUIRED);
            return;
        }
        if (latestAnalysis == null) {
            setStatus(PluginStatus.ANALYSIS_REQUIRED);
            return;
        }
        if (activeOperationEndpointId != null) {
            setStatus(PluginStatus.ENDPOINT_OPERATION_RUNNING);
            return;
        }
        final AiAgentConfig aiConfig = buildAiAgentConfig();
        if (aiConfig == null) {
            return;
        }
        final ApiEndpoint endpoint = selectedEndpoint;
        aiDraftGenerationRunning = true;
        updateEndpointActionButtons(endpointActionsAvailable);
        setStatus("AI 正在生成" + target.label + "草稿", PluginStatus.Level.INFO);
        appendLog("开始 AI 生成" + target.label + "草稿: " + endpoint.getHttpMethod() + " " + endpoint.getPath());

        Task.Backgroundable task = new Task.Backgroundable(project, "AI 生成" + target.label + "草稿", true) {
            private String responseText;
            private Throwable failure;

            @Override
            public void run(ProgressIndicator indicator) {
                try {
                    indicator.setIndeterminate(false);
                    indicator.setText("AI 正在生成" + target.label + "草稿");
                    indicator.setFraction(0.2d);
                    responseText = requestAiDraftCompletion(endpoint, aiConfig, target);
                    indicator.setFraction(1.0d);
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }

            @Override
            public void onSuccess() {
                aiDraftGenerationRunning = false;
                updateEndpointActionButtons(endpointActionsAvailable);
                if (failure != null) {
                    IDEA_LOG.warn("AI 生成" + target.label + "草稿失败", failure);
                    appendLog("AI 生成" + target.label + "草稿失败: " + safeMessage(failure));
                    setStatus("AI 生成" + target.label + "草稿失败", PluginStatus.Level.ERROR);
                    return;
                }
                try {
                    applyAiDraftContent(endpoint, target, responseText);
                    appendLog("AI 已生成" + target.label + "草稿");
                    setStatus("AI 已生成" + target.label + "草稿", PluginStatus.Level.INFO);
                } catch (RuntimeException exception) {
                    IDEA_LOG.warn("AI 生成" + target.label + "草稿解析失败", exception);
                    appendLog("AI 生成" + target.label + "草稿解析失败: " + safeMessage(exception));
                    setStatus("AI 生成" + target.label + "草稿解析失败", PluginStatus.Level.ERROR);
                }
            }

            @Override
            public void onThrowable(Throwable error) {
                aiDraftGenerationRunning = false;
                updateEndpointActionButtons(endpointActionsAvailable);
                IDEA_LOG.warn("AI 生成" + target.label + "草稿异常", error);
                appendLog("AI 生成" + target.label + "草稿异常: " + safeMessage(error));
                setStatus("AI 生成" + target.label + "草稿失败", PluginStatus.Level.ERROR);
            }
        };
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(
            task,
            new BackgroundableProcessIndicator(task)
        );
    }

    private String requestAiDraftCompletion(ApiEndpoint endpoint,
                                            AiAgentConfig aiConfig,
                                            AiDraftTarget target) throws Exception {
        return new AiDraftAgentRunner(endpoint, aiConfig, target).run();
    }

    private List<Map<String, Object>> buildAiDraftMessages(ApiEndpoint endpoint, AiDraftTarget target) {
        List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
        EndpointTestReport previousReport = findLatestAiReport(endpoint);
        EndpointContextMemory contextMemory = findContextMemory(endpoint);
        if (previousReport != null) {
            appendEndpointLog(endpoint.getEndpointId(), "AI 草稿生成: 已复用最近一次 AI 自动测试结果作为初始上下文");
            fileLogger.appendAi("DRAFT " + target.name() + " 阶段一：复用上下文\n复用最近一次 AI 自动测试结果: findings="
                + previousReport.getFindings().size()
                + ", sql=" + previousReport.getSqlResults().size()
                + ", http=" + previousReport.getHttpResponses().size());
        } else {
            appendEndpointLog(endpoint.getEndpointId(), "AI 草稿生成: 当前没有可复用的 AI 自动测试结果，将按需读取源码和数据库");
            fileLogger.appendAi("DRAFT " + target.name() + " 阶段一：复用上下文\n未找到可复用的 AI 自动测试结果");
        }

        Map<String, Object> systemMessage = new LinkedHashMap<String, Object>();
        systemMessage.put("role", "system");
        systemMessage.put("content",
            "你是一个 Spring Boot 接口请求草稿生成代理。"
                + "你只能为当前选中的接口生成" + target.label + "草稿。"
                + "你可以读取代码、查看数据库结构、执行只读 SQL。"
                + "你不能写库，不能发送 HTTP 请求。"
                + "如果上下文中已经提供了最近一次 AI 自动测试得到的请求、SQL、HTTP、结论证据，你应优先复用这些结果。"
                + "只有在这些结果不足以生成可靠草稿时，才继续调用 read_source、list_schema、query_db_readonly。"
                + "你必须先枚举接口 DTO/参数中的字段，并对每个字段做处理决策，不能只返回部分字段。"
                + "需要真实 ID、枚举值、编码、名称时，应主动查询代码或数据库，而不是瞎猜。"
                + "遇到 *Id、*Ids、*Code、*No、*Type、*Status 这类字段时，应优先视为关系字段或字典字段。"
                + "对关系字段，优先查看 dto、call_chain、mapper_xml、数据库结构和 SQL 样例，再决定如何补值。"
                + "如果 DTO 注释较弱，但 entity 注解、mapper.xml、分页/详情/统计 SQL 提供了更强证据，应以这些更强证据为准。"
                + "如果发现字段属于字典（例如 字典:xxx、dict_type='xxx'），必须传 item_value，不要传中文 label。"
                + "如果 SQL 中已经出现 field='code' 或 IN ('code1','code2') 这类常量，应优先复用这些真实存储值。"
                + "如果字段是 *Ids、描述里有逗号分隔、或服务层会 split 后查询 sys_user/sys_dept 等，必须查真实存在的 ID，不得使用 1,2,3 之类假值。"
                + "如果最终仍然无法可靠补值，也要在字段决策里明确写出原因，而不是直接遗漏字段。"
                + "当任意工具返回 limitExceeded=true 或 error 字段时，不要重复调用同类工具，应基于已有证据继续生成。"
                + "最终只返回 JSON，不要 markdown，不要解释。");
        messages.add(systemMessage);

        Map<String, Object> userMessage = new LinkedHashMap<String, Object>();
        userMessage.put("role", "user");
        userMessage.put("content", buildAiDraftPrompt(endpoint, target, previousReport, contextMemory));
        messages.add(userMessage);
        return messages;
    }

    private String buildAiDraftPrompt(ApiEndpoint endpoint,
                                      AiDraftTarget target,
                                      EndpointTestReport previousReport,
                                      EndpointContextMemory contextMemory) {
        StringBuilder builder = new StringBuilder();
        builder.append("目标\n");
        builder.append("- 生成目标: ").append(target.label).append('\n');
        builder.append("- 当前请求体模式: ").append(currentRequestBodyMode().label).append('\n');
        builder.append('\n').append("接口信息").append('\n');
        builder.append(buildEndpointDetail(endpoint)).append('\n');
        builder.append('\n').append("当前请求草稿").append('\n');
        builder.append(buildCurrentRequestDraftText()).append('\n');
        builder.append('\n').append("字段补全策略").append('\n');
        builder.append("- 先枚举所有字段，再逐个决定：已填值 / 显式留空 / 需要查库 / 需要读源码进一步判断").append('\n');
        builder.append("- 不允许无故遗漏字段，尤其是 DTO 中的字段").append('\n');
        builder.append("- 对关系字段优先读取 mapper_xml、call_chain、dto，再查数据库真实样例").append('\n');
        builder.append("- 若 DTO 注释较弱，但 entity 注解、mapper.xml、分页/详情/统计 SQL 提供了更强证据，应以这些更强证据为准").append('\n');
        builder.append("- 若发现字典字段（如注解里有 字典:xxx、mapper.xml 有 dict_type='xxx'），必须传 item_value，不要传中文 label").append('\n');
        builder.append("- 若 mapper/SQL 中已经出现 field = 'code'、IN ('code1','code2') 之类常量，应优先复用这些真实存储值").append('\n');
        builder.append("- 若字段是 *Ids、描述里写了 逗号分隔/ID列表，或服务层会 split 后查询 sys_user/sys_dept 等，必须查真实 ID，不得使用 1,2,3 之类假值").append('\n');
        builder.append("- 当字段不是必填且当前证据不足时，可以显式留空，但必须写入字段决策").append('\n');
        builder.append('\n').append("字段清单").append('\n');
        builder.append(buildAiDraftFieldChecklist(endpoint, target)).append('\n');
        builder.append('\n').append("字段关系提示").append('\n');
        builder.append(formatFieldHintLines(inferRelationHints(endpoint))).append('\n');
        builder.append('\n').append("候选相关表").append('\n');
        builder.append(buildAiDraftSchemaSummary(endpoint)).append('\n');
        builder.append('\n').append("数据库样例").append('\n');
        builder.append(buildAiDraftDatabaseSamples(endpoint)).append('\n');
        if (contextMemory != null && !contextMemory.isEmpty()) {
            builder.append('\n').append("可复用上下文记忆（优先使用）").append('\n');
            builder.append(formatContextMemory(contextMemory, target)).append('\n');
        }
        if (previousReport != null) {
            builder.append('\n').append("最近一次 AI 自动测试结果（优先复用）").append('\n');
            builder.append("结论").append('\n')
                .append(formatAiConclusion(previousReport)).append('\n');
            builder.append('\n').append("证据").append('\n')
                .append(buildAiEvidenceText(previousReport)).append('\n');
            builder.append('\n').append("SQL 历史").append('\n')
                .append(formatSqlHistory(previousReport)).append('\n');
            builder.append('\n').append("HTTP 历史").append('\n')
                .append(formatHttpResponseHistory(previousReport.getHttpResponses())).append('\n');
        }
        builder.append('\n').append("可用工具").append('\n');
        builder.append("- get_endpoint_details: 获取接口元数据、参数、DTO 信息").append('\n');
        builder.append("- read_source: 读取 controller/service/dto/call_chain/mapper_xml 等源码").append('\n');
        builder.append("- list_schema: 查看数据库表结构").append('\n');
        builder.append("- query_db_readonly: 执行只读 SQL，获取真实样例数据").append('\n');
        builder.append('\n').append("输出要求").append('\n');
        if (target == AiDraftTarget.QUERY_PARAMS) {
            builder.append("只返回 JSON。");
            builder.append("格式为 {");
            builder.append("\"fieldDecisions\":[{\"field\":\"字段名\",\"decision\":\"filled|empty|needs_db|needs_source\",\"reason\":\"原因\",\"value\":\"建议值或空字符串\"}],");
            builder.append("\"draft\":{\"queryParams\":[{\"key\":\"字段名\",\"value\":\"建议值\",\"enabled\":true}]}}。");
        } else {
            builder.append("只返回 JSON。");
            builder.append("格式为 {");
            builder.append("\"fieldDecisions\":[{\"field\":\"字段名\",\"decision\":\"filled|empty|needs_db|needs_source\",\"reason\":\"原因\",\"value\":\"建议值或空字符串\"}],");
            builder.append("\"draft\":{\"bodyMode\":\"json|form-data|x-www-form-urlencoded|xml|raw|none\",");
            builder.append("\"jsonBody\":对象或数组,");
            builder.append("\"formRows\":[{\"key\":\"字段名\",\"value\":\"建议值\",\"enabled\":true}],");
            builder.append("\"rawBody\":\"字符串\",");
            builder.append("\"xmlBody\":\"XML字符串\"}}。");
            builder.append("draft 内必须尽量包含所有已确定字段。优先根据接口真实情况选择最合适的 bodyMode。");
        }
        return builder.toString();
    }

    private String buildAiDraftFieldChecklist(ApiEndpoint endpoint, AiDraftTarget target) {
        StringBuilder builder = new StringBuilder();
        List<String> lines = new ArrayList<String>();
        if (target == AiDraftTarget.QUERY_PARAMS) {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.QUERY
                    || parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.MODEL_ATTRIBUTE) {
                    lines.add("- " + parameter.getName()
                        + " type=" + parameter.getJavaType()
                        + " required=" + parameter.isRequired()
                        + " current=" + findCurrentDraftValue(endpoint, parameter.getName(), target));
                }
            }
        }
        DtoDefinition dtoDefinition = findDtoDefinition(endpoint.getRequestBodyType());
        if (dtoDefinition != null && !dtoDefinition.getFields().isEmpty() && target == AiDraftTarget.REQUEST_BODY) {
            for (DtoField field : dtoDefinition.getFields()) {
                lines.add("- " + field.getName()
                    + " type=" + field.getJavaType()
                    + " required=" + field.isRequired()
                    + " constraints=" + field.getConstraints()
                    + " current=" + findCurrentDraftValue(endpoint, field.getName(), target));
            }
        }
        if (lines.isEmpty()) {
            return "# 无";
        }
        for (String line : lines) {
            builder.append(line).append('\n');
        }
        return builder.toString().trim();
    }

    private String formatContextMemory(EndpointContextMemory memory, AiDraftTarget target) {
        if (memory == null || memory.isEmpty()) {
            return "# 无";
        }
        StringBuilder builder = new StringBuilder();
        if (!isEmpty(memory.aiConclusion)) {
            builder.append("AI 结论").append('\n')
                .append(trimForLog(memory.aiConclusion, 1200)).append('\n');
        }
        if (!isEmpty(memory.aiEvidence)) {
            builder.append('\n').append("AI 证据摘要").append('\n')
                .append(trimForLog(memory.aiEvidence, 1600)).append('\n');
        }
        if (!isEmpty(memory.sqlSummary)) {
            builder.append('\n').append("SQL 摘要").append('\n')
                .append(trimForLog(memory.sqlSummary, 1600)).append('\n');
        }
        if (!isEmpty(memory.httpSummary)) {
            builder.append('\n').append("HTTP 摘要").append('\n')
                .append(trimForLog(memory.httpSummary, 1400)).append('\n');
        }
        if (!isEmpty(memory.schemaSummary)) {
            builder.append('\n').append("数据库结构摘要").append('\n')
                .append(trimForLog(memory.schemaSummary, 800)).append('\n');
        }
        if (!memory.relationHints.isEmpty()) {
            builder.append('\n').append("关系提示").append('\n');
            int count = 0;
            for (Map.Entry<String, String> entry : memory.relationHints.entrySet()) {
                if (count >= 8) {
                    builder.append("- ...").append('\n');
                    break;
                }
                count++;
                builder.append("- ").append(entry.getKey()).append(": ")
                    .append(trimForLog(entry.getValue(), 180)).append('\n');
            }
        }
        if (!memory.sampleValues.isEmpty()) {
            builder.append('\n').append("样例值").append('\n');
            int count = 0;
            for (Map.Entry<String, List<String>> entry : memory.sampleValues.entrySet()) {
                if (count >= 8) {
                    builder.append("- ...").append('\n');
                    break;
                }
                count++;
                builder.append("- ").append(entry.getKey()).append(": ")
                    .append(trimForLog(String.valueOf(entry.getValue()), 180)).append('\n');
            }
        }
        String fieldDecision = target == AiDraftTarget.QUERY_PARAMS ? memory.queryFieldDecisions : memory.bodyFieldDecisions;
        if (!isEmpty(fieldDecision)) {
            builder.append('\n').append("最近字段决策").append('\n')
                .append(trimForLog(fieldDecision, 1400)).append('\n');
        }
        if (!memory.sourceSummaries.isEmpty()) {
            builder.append('\n').append("源码/结构摘要").append('\n');
            int count = 0;
            for (Map.Entry<String, String> entry : memory.sourceSummaries.entrySet()) {
                if (count >= 6) {
                    builder.append("- ...").append('\n');
                    break;
                }
                count++;
                builder.append("- ").append(entry.getKey()).append(": ")
                    .append(trimForLog(entry.getValue(), 220)).append('\n');
            }
        }
        return builder.length() == 0 ? "# 无" : builder.toString().trim();
    }

    private String buildAiTestContextSummary(ApiEndpoint endpoint) {
        EndpointContextMemory memory = findContextMemory(endpoint);
        if (memory == null || memory.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        if (!isEmpty(memory.aiConclusion)) {
            builder.append("历史 AI 结论").append('\n')
                .append(trimForLog(memory.aiConclusion, 1200)).append('\n');
        }
        if (!isEmpty(memory.aiEvidence)) {
            builder.append('\n').append("历史 AI 证据摘要").append('\n')
                .append(trimForLog(memory.aiEvidence, 1400)).append('\n');
        }
        if (!isEmpty(memory.sqlSummary)) {
            builder.append('\n').append("历史 SQL 摘要").append('\n')
                .append(trimForLog(memory.sqlSummary, 1200)).append('\n');
        }
        if (!isEmpty(memory.httpSummary)) {
            builder.append('\n').append("历史 HTTP 摘要").append('\n')
                .append(trimForLog(memory.httpSummary, 1200)).append('\n');
        }
        if (!memory.relationHints.isEmpty()) {
            builder.append('\n').append("关系提示").append('\n');
            int count = 0;
            for (Map.Entry<String, String> entry : memory.relationHints.entrySet()) {
                if (count >= 8) {
                    builder.append("- ...").append('\n');
                    break;
                }
                count++;
                builder.append("- ").append(entry.getKey()).append(": ")
                    .append(trimForLog(entry.getValue(), 160)).append('\n');
            }
        }
        if (!memory.sampleValues.isEmpty()) {
            builder.append('\n').append("字段样例值").append('\n');
            int count = 0;
            for (Map.Entry<String, List<String>> entry : memory.sampleValues.entrySet()) {
                if (count >= 8) {
                    builder.append("- ...").append('\n');
                    break;
                }
                count++;
                builder.append("- ").append(entry.getKey()).append(": ")
                    .append(trimForLog(String.valueOf(entry.getValue()), 160)).append('\n');
            }
        }
        return builder.toString().trim();
    }

    private String formatFieldHintLines(Map<String, String> hints) {
        if (hints == null || hints.isEmpty()) {
            return "# 无";
        }
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, String> entry : hints.entrySet()) {
            if (count >= 10) {
                builder.append("- ...").append('\n');
                break;
            }
            count++;
            builder.append("- ").append(entry.getKey()).append(": ")
                .append(trimForLog(entry.getValue(), 240)).append('\n');
        }
        return builder.toString().trim();
    }

    private String formatSampleValueLines(Map<String, List<String>> values, int limit) {
        if (values == null || values.isEmpty()) {
            return "# 无";
        }
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, List<String>> entry : values.entrySet()) {
            if (count >= limit) {
                builder.append("- ...").append('\n');
                break;
            }
            count++;
            builder.append("- ").append(entry.getKey()).append(": ")
                .append(trimForLog(String.valueOf(entry.getValue()), 240)).append('\n');
        }
        return builder.toString().trim();
    }

    private Map<String, List<String>> copySampleValuesMap(Map<String, List<String>> values) {
        Map<String, List<String>> copy = new LinkedHashMap<String, List<String>>();
        if (values == null || values.isEmpty()) {
            return copy;
        }
        for (Map.Entry<String, List<String>> entry : values.entrySet()) {
            copy.put(entry.getKey(), entry.getValue() == null
                ? new ArrayList<String>()
                : new ArrayList<String>(entry.getValue()));
        }
        return copy;
    }

    private String findCurrentDraftValue(ApiEndpoint endpoint, String fieldName, AiDraftTarget target) {
        if (endpoint == null || isEmpty(fieldName)) {
            return "<空>";
        }
        RequestEditorState state = copyRequestEditorState(requestDraftsByEndpoint.get(endpoint.getEndpointId()));
        if (target == AiDraftTarget.QUERY_PARAMS) {
            return findValueInRows(state.queryParamRows, fieldName);
        }
        if (state.bodyMode == RequestBodyMode.JSON) {
            String text = nonEmpty(state.jsonBodyText, "");
            if (!isEmpty(text)) {
                try {
                    Object parsed = com.aitest.plugin.core.util.Jsons.parse(text);
                    if (parsed instanceof Map) {
                        Object value = findValueIgnoreCase(com.aitest.plugin.core.util.Jsons.asObject(parsed), fieldName);
                        return value == null ? "<空>" : String.valueOf(value);
                    }
                } catch (Exception ignored) {
                    // ignore
                }
            }
        } else if (state.bodyMode == RequestBodyMode.FORM_DATA) {
            return findValueInRows(state.formDataRows, fieldName);
        } else if (state.bodyMode == RequestBodyMode.X_WWW_FORM_URLENCODED) {
            return findValueInRows(state.formUrlEncodedRows, fieldName);
        }
        return "<空>";
    }

    private String findValueInRows(List<RequestKeyValueRow> rows, String fieldName) {
        if (rows == null) {
            return "<空>";
        }
        for (RequestKeyValueRow row : rows) {
            if (row != null && !isEmpty(row.key) && row.key.equalsIgnoreCase(fieldName)) {
                return isEmpty(row.value) ? "<空>" : row.value;
            }
        }
        return "<空>";
    }

    private Object findValueIgnoreCase(Map<String, Object> map, String fieldName) {
        if (map == null || isEmpty(fieldName)) {
            return null;
        }
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!isEmpty(entry.getKey()) && entry.getKey().equalsIgnoreCase(fieldName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private void rememberDraftToolContext(ApiEndpoint endpoint,
                                          String toolName,
                                          Map<String, Object> arguments,
                                          Object result) {
        if (endpoint == null || isEmpty(toolName)) {
            return;
        }
        final String normalizedToolName = toolName;
        final Map<String, Object> argumentMap = arguments == null ? Collections.<String, Object>emptyMap() : arguments;
        final Object toolResult = result;
        updateContextMemory(endpoint, new ContextMemoryUpdater() {
            @Override
            public void update(EndpointContextMemory memory) {
                if ("read_source".equals(normalizedToolName)) {
                    String key = nonEmpty(com.aitest.plugin.core.util.Jsons.asString(argumentMap.get("target")), "endpoint_method");
                    String summary = summarizeDraftSourceResult(toolResult);
                    if (!isEmpty(summary)) {
                        memory.sourceSummaries.put(key, summary);
                    }
                    mergeRelationHints(memory.relationHints, inferRelationHints(endpoint));
                    mergeRelationHints(memory.relationHints, extractSourceRelationHints(endpoint, toolResult));
                    mergeSampleValues(memory.sampleValues, extractSourceSampleValues(endpoint, toolResult));
                } else if ("list_schema".equals(normalizedToolName)) {
                    String summary = summarizeSchemaToolResult(toolResult);
                    if (!isEmpty(summary)) {
                        memory.schemaSummary = summary;
                    }
                    mergeRelationHints(memory.relationHints, inferRelationHints(endpoint));
                } else if ("query_db_readonly".equals(normalizedToolName)) {
                    String summary = summarizeSqlToolResult(argumentMap, toolResult);
                    if (!isEmpty(summary)) {
                        memory.sqlSummary = mergeContextText(memory.sqlSummary, summary, 1600);
                    }
                    mergeSampleValues(memory.sampleValues, extractSampleValuesFromSqlToolResult(endpoint, toolResult));
                }
            }
        });
    }

    private String summarizeDraftSourceResult(Object result) {
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(result);
        Object source = root.get("source");
        if (source != null) {
            return trimForLog(String.valueOf(source), 500);
        }
        Object sources = root.get("sources");
        if (sources instanceof Map) {
            StringBuilder builder = new StringBuilder();
            int count = 0;
            for (Map.Entry<String, Object> entry : com.aitest.plugin.core.util.Jsons.asObject(sources).entrySet()) {
                if (count >= 3) {
                    builder.append(" ...");
                    break;
                }
                if (count > 0) {
                    builder.append(" | ");
                }
                count++;
                builder.append(entry.getKey()).append(": ").append(trimForLog(String.valueOf(entry.getValue()), 120));
            }
            return builder.toString().trim();
        }
        return "";
    }

    private String summarizeSchemaToolResult(Object result) {
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(result);
        List<Object> tables = com.aitest.plugin.core.util.Jsons.asArray(root.get("tables"));
        if (tables.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (Object tableObject : tables) {
            if (count >= 4) {
                builder.append(" ...");
                break;
            }
            Map<String, Object> table = com.aitest.plugin.core.util.Jsons.asObject(tableObject);
            if (count > 0) {
                builder.append(" | ");
            }
            count++;
            builder.append(com.aitest.plugin.core.util.Jsons.asString(table.get("tableName")));
        }
        return builder.toString().trim();
    }

    private String summarizeSqlToolResult(Map<String, Object> arguments, Object result) {
        String sql = com.aitest.plugin.core.util.Jsons.asString(arguments.get("sql"));
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(result);
        List<Object> rows = com.aitest.plugin.core.util.Jsons.asArray(root.get("rows"));
        return "SQL=" + trimForLog(sql, 180) + " | rows=" + rows.size();
    }

    private Map<String, String> extractSourceRelationHints(ApiEndpoint endpoint, Object result) {
        Map<String, String> hints = new LinkedHashMap<String, String>();
        if (endpoint == null) {
            return hints;
        }
        Map<String, String> sourceTexts = extractSourceTextMap(result);
        if (sourceTexts.isEmpty()) {
            return hints;
        }
        for (String fieldName : collectRelationCandidateFields(endpoint)) {
            String hint = buildSourceDerivedRelationHint(fieldName, sourceTexts);
            if (!isEmpty(hint)) {
                hints.put(fieldName, hint);
            }
        }
        return hints;
    }

    private Map<String, List<String>> extractSourceSampleValues(ApiEndpoint endpoint, Object result) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (endpoint == null) {
            return values;
        }
        Map<String, String> sourceTexts = extractSourceTextMap(result);
        if (sourceTexts.isEmpty()) {
            return values;
        }
        for (String fieldName : collectRelationCandidateFields(endpoint)) {
            List<String> fieldValues = detectStoredValuesForField(fieldName, sourceTexts);
            if (!fieldValues.isEmpty()) {
                values.put(normalizeSchemaName(fieldName), fieldValues);
            }
        }
        return values;
    }

    private Map<String, String> extractSourceTextMap(Object result) {
        Map<String, String> texts = new LinkedHashMap<String, String>();
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(result);
        Object source = root.get("source");
        if (source != null && !isEmpty(String.valueOf(source))) {
            texts.put("source", String.valueOf(source));
        }
        Object sources = root.get("sources");
        if (sources instanceof Map) {
            for (Map.Entry<String, Object> entry : com.aitest.plugin.core.util.Jsons.asObject(sources).entrySet()) {
                String value = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
                if (!isEmpty(value)) {
                    texts.put(entry.getKey(), value);
                }
            }
        }
        return texts;
    }

    private String buildSourceDerivedRelationHint(String fieldName, Map<String, String> sourceTexts) {
        List<String> segments = new ArrayList<String>();
        String dictType = detectDictTypeForField(fieldName, sourceTexts);
        if (!isEmpty(dictType)) {
            segments.add("字典字段，dict_type=" + dictType + "，应传 item_value");
        }
        List<String> storedValues = detectStoredValuesForField(fieldName, sourceTexts);
        if (!storedValues.isEmpty()) {
            segments.add("源码/SQL 中出现的真实存储值: " + storedValues);
        }
        String relation = detectSpecialRelationHint(fieldName, sourceTexts);
        if (!isEmpty(relation)) {
            segments.add(relation);
        }
        if (segments.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            if (i > 0) {
                builder.append("；");
            }
            builder.append(segments.get(i));
        }
        return builder.toString();
    }

    private String detectDictTypeForField(String fieldName, Map<String, String> sourceTexts) {
        if (isEmpty(fieldName) || sourceTexts == null || sourceTexts.isEmpty()) {
            return "";
        }
        String camelField = fieldName.trim();
        String snakeField = camelToSnake(camelField);
        Pattern dictPattern = Pattern.compile("(?:字典\\s*[:：]\\s*|dict(?:_type)?\\s*[:：=]\\s*'?)([A-Za-z0-9_]+)");
        for (String source : sourceTexts.values()) {
            List<String> snippets = extractFieldSnippets(source, camelField, snakeField, 220);
            for (String snippet : snippets) {
                Matcher matcher = dictPattern.matcher(snippet);
                if (matcher.find()) {
                    return matcher.group(1);
                }
            }
            Matcher mapperMatcher = Pattern.compile("dict_type\\s*=\\s*'([^']+)'.{0,240}" + Pattern.quote(snakeField),
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(source);
            if (mapperMatcher.find()) {
                return mapperMatcher.group(1);
            }
            Matcher reverseMatcher = Pattern.compile(Pattern.quote(snakeField) + ".{0,240}dict_type\\s*=\\s*'([^']+)'",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(source);
            if (reverseMatcher.find()) {
                return reverseMatcher.group(1);
            }
        }
        return "";
    }

    private List<String> detectStoredValuesForField(String fieldName, Map<String, String> sourceTexts) {
        LinkedHashSet<String> values = new LinkedHashSet<String>();
        if (isEmpty(fieldName) || sourceTexts == null || sourceTexts.isEmpty()) {
            return new ArrayList<String>();
        }
        String snakeField = camelToSnake(fieldName.trim());
        Pattern equalsPattern = Pattern.compile(Pattern.quote(snakeField) + "\\s*=\\s*'([^']+)'", Pattern.CASE_INSENSITIVE);
        Pattern inPattern = Pattern.compile(Pattern.quote(snakeField) + "\\s+IN\\s*\\(([^\\)]*)\\)", Pattern.CASE_INSENSITIVE);
        Pattern quotedPattern = Pattern.compile("'([^']+)'");
        for (String source : sourceTexts.values()) {
            Matcher equalsMatcher = equalsPattern.matcher(source);
            while (equalsMatcher.find() && values.size() < 8) {
                values.add(equalsMatcher.group(1));
            }
            Matcher inMatcher = inPattern.matcher(source);
            while (inMatcher.find() && values.size() < 8) {
                Matcher quoted = quotedPattern.matcher(inMatcher.group(1));
                while (quoted.find() && values.size() < 8) {
                    values.add(quoted.group(1));
                }
            }
        }
        return new ArrayList<String>(values);
    }

    private String detectSpecialRelationHint(String fieldName, Map<String, String> sourceTexts) {
        if (isEmpty(fieldName)) {
            return "";
        }
        String lower = fieldName.trim().toLowerCase();
        String joined = joinSourceTexts(sourceTexts).toLowerCase();
        if (lower.endsWith("userids") || lower.endsWith("userid")) {
            StringBuilder hint = new StringBuilder("关联 sys_user.user_id");
            if (lower.endsWith("ids") || joined.contains("逗号分隔") || joined.contains("split(\",\")")) {
                hint.append("，多个ID通常使用逗号拼接");
            }
            hint.append("，应查询真实用户ID");
            return hint.toString();
        }
        if (lower.endsWith("deptid")) {
            return "关联 sys_dept.dept_id，应查询真实部门ID";
        }
        if (lower.endsWith("hospitalid")) {
            return "关联 b_coop_hospital.id，应查询真实医院ID";
        }
        if ((lower.endsWith("type") || lower.endsWith("level") || lower.endsWith("status")) && joined.contains("sys_dict_item")) {
            return "疑似字典字段，应优先依据 mapper.xml 中的 dict_type 查询 item_value 与 label";
        }
        return "";
    }

    private List<String> extractFieldSnippets(String source, String camelField, String snakeField, int radius) {
        List<String> snippets = new ArrayList<String>();
        appendFieldSnippets(snippets, source, camelField, radius);
        appendFieldSnippets(snippets, source, snakeField, radius);
        return snippets;
    }

    private void appendFieldSnippets(List<String> snippets, String source, String token, int radius) {
        if (snippets == null || isEmpty(source) || isEmpty(token)) {
            return;
        }
        int searchFrom = 0;
        while (searchFrom >= 0 && searchFrom < source.length()) {
            int index = source.indexOf(token, searchFrom);
            if (index < 0) {
                break;
            }
            int start = Math.max(0, index - radius);
            int end = Math.min(source.length(), index + token.length() + radius);
            snippets.add(source.substring(start, end));
            if (snippets.size() >= 6) {
                return;
            }
            searchFrom = index + token.length();
        }
    }

    private String joinSourceTexts(Map<String, String> sourceTexts) {
        if (sourceTexts == null || sourceTexts.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String source : sourceTexts.values()) {
            if (isEmpty(source)) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(source);
        }
        return builder.toString();
    }

    private String mergeContextText(String existing, String addition, int maxLength) {
        if (isEmpty(addition)) {
            return nonEmpty(existing, "");
        }
        if (isEmpty(existing)) {
            return trimForLog(addition, maxLength);
        }
        String merged = existing + "\n" + addition;
        return trimForLog(merged, maxLength);
    }

    private Map<String, String> inferRelationHints(ApiEndpoint endpoint) {
        Map<String, String> hints = new LinkedHashMap<String, String>();
        if (endpoint == null) {
            return hints;
        }
        List<String> fields = collectRelationCandidateFields(endpoint);
        if (fields.isEmpty()) {
            return hints;
        }
        List<TableSchema> tables = selectRelevantSchemaTables(endpoint);
        for (String fieldName : fields) {
            String hint = buildRelationHint(fieldName, tables);
            if (!isEmpty(hint)) {
                hints.put(fieldName, hint);
            }
        }
        return hints;
    }

    private List<String> collectRelationCandidateFields(ApiEndpoint endpoint) {
        List<String> fields = new ArrayList<String>();
        if (endpoint == null) {
            return fields;
        }
        for (EndpointParameter parameter : endpoint.getParameters()) {
            String name = parameter.getName();
            if (looksLikeRelationField(name) && !containsStringIgnoreCase(fields, name)) {
                fields.add(name);
            }
        }
        DtoDefinition dtoDefinition = findDtoDefinition(endpoint.getRequestBodyType());
        if (dtoDefinition != null) {
            for (DtoField field : dtoDefinition.getFields()) {
                String name = field.getName();
                if (looksLikeRelationField(name) && !containsStringIgnoreCase(fields, name)) {
                    fields.add(name);
                }
            }
        }
        return fields;
    }

    private boolean looksLikeRelationField(String fieldName) {
        if (isEmpty(fieldName)) {
            return false;
        }
        String lower = fieldName.toLowerCase();
        return lower.endsWith("id")
            || lower.endsWith("ids")
            || lower.endsWith("code")
            || lower.endsWith("type")
            || lower.endsWith("status")
            || lower.endsWith("no");
    }

    private String buildRelationHint(String fieldName, List<TableSchema> tables) {
        if (isEmpty(fieldName) || tables == null || tables.isEmpty()) {
            return buildSemanticRelationHint(fieldName);
        }
        String normalizedField = normalizeSchemaName(fieldName);
        String baseName = relationBaseName(fieldName);
        for (TableSchema table : tables) {
            boolean matchedIdColumn = false;
            boolean matchedNameColumn = false;
            String idColumn = "";
            String nameColumn = "";
            for (SchemaColumn column : table.getColumns()) {
                String normalizedColumn = normalizeSchemaName(column.getName());
                if (normalizedColumn.equals(normalizedField) || normalizedColumn.equals(normalizeSchemaName(camelToSnake(fieldName)))) {
                    matchedIdColumn = true;
                    idColumn = column.getName();
                }
                if (!isEmpty(baseName)
                    && (normalizedColumn.equals(baseName + "name")
                        || normalizedColumn.equals(baseName + "code")
                        || normalizedColumn.equals(baseName + "title")
                        || normalizedColumn.equals(baseName + "no"))) {
                    matchedNameColumn = true;
                    nameColumn = column.getName();
                }
            }
            if (matchedIdColumn && matchedNameColumn) {
                return "疑似关联表 " + table.getTableName() + "，可关注列 " + idColumn + " / " + nameColumn;
            }
            if (matchedIdColumn) {
                return "疑似关联表 " + table.getTableName() + "，可先查列 " + idColumn;
            }
        }
        return buildSemanticRelationHint(fieldName);
    }

    private String buildSemanticRelationHint(String fieldName) {
        if (isEmpty(fieldName)) {
            return "";
        }
        String lower = fieldName.trim().toLowerCase();
        if (lower.endsWith("userids") || lower.endsWith("userid")) {
            return lower.endsWith("ids")
                ? "疑似关联 sys_user.user_id，多个ID通常使用逗号拼接，应查询真实用户ID"
                : "疑似关联 sys_user.user_id，应查询真实用户ID";
        }
        if (lower.endsWith("deptid")) {
            return "疑似关联 sys_dept.dept_id，应查询真实部门ID";
        }
        if (lower.endsWith("hospitalid")) {
            return "疑似关联 b_coop_hospital.id，应查询真实医院ID";
        }
        if (lower.endsWith("type") || lower.endsWith("level") || lower.endsWith("status")) {
            return "疑似字典字段，应优先检查 entity 注解和 mapper.xml 中的 dict_type，传 item_value 不传中文label";
        }
        return "";
    }

    private String relationBaseName(String fieldName) {
        if (isEmpty(fieldName)) {
            return "";
        }
        String normalized = normalizeSchemaName(fieldName);
        if (normalized.endsWith("ids")) {
            return normalized.substring(0, normalized.length() - 3);
        }
        if (normalized.endsWith("id") || normalized.endsWith("no")) {
            return normalized.substring(0, normalized.length() - 2);
        }
        if (normalized.endsWith("code") || normalized.endsWith("type")) {
            return normalized.substring(0, normalized.length() - 4);
        }
        if (normalized.endsWith("status")) {
            return normalized.substring(0, normalized.length() - 6);
        }
        return normalized;
    }

    private Map<String, List<String>> extractSampleValuesFromReport(ApiEndpoint endpoint, EndpointTestReport report) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (endpoint == null || report == null || report.getSqlResults().isEmpty()) {
            return values;
        }
        for (ReadonlySqlResult sqlResult : report.getSqlResults()) {
            mergeSampleValues(values, extractSampleValuesFromRows(endpoint, sqlResult.getRows()));
        }
        return values;
    }

    private Map<String, List<String>> extractModuleOutputValues(EndpointTestReport report) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (report == null) {
            return values;
        }
        for (ReadonlySqlResult sqlResult : report.getSqlResults()) {
            mergeSampleValues(values, extractGenericSampleValuesFromRows(sqlResult.getRows()));
        }
        mergeSampleValues(values, extractSampleValuesFromHttpResponses(report));
        return values;
    }

    private Map<String, List<String>> extractSampleValuesFromRequestState(RequestEditorState state) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (state == null) {
            return values;
        }
        mergeSampleValues(values, extractSampleValuesFromRows(state.pathParamRows));
        mergeSampleValues(values, extractSampleValuesFromRows(state.queryParamRows));
        mergeSampleValues(values, extractSampleValuesFromRows(state.formDataRows));
        mergeSampleValues(values, extractSampleValuesFromRows(state.formUrlEncodedRows));
        if (state.bodyMode == RequestBodyMode.JSON && !isEmpty(state.jsonBodyText)) {
            mergeSampleValues(values, extractSampleValuesFromJsonText(state.jsonBodyText));
        }
        return values;
    }

    private Map<String, List<String>> extractSampleValuesFromRows(List<RequestKeyValueRow> rows) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (rows == null) {
            return values;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key) || isEmpty(row.value) || row.valueType == RequestValueType.FILE) {
                continue;
            }
            String key = normalizeSchemaName(row.key);
            if (!looksLikeModuleBindableField(key)) {
                continue;
            }
            List<String> fieldValues = values.get(key);
            if (fieldValues == null) {
                fieldValues = new ArrayList<String>();
                values.put(key, fieldValues);
            }
            if (!fieldValues.contains(row.value)) {
                fieldValues.add(row.value);
            }
        }
        return values;
    }

    private Map<String, List<String>> extractSampleValuesFromHttpResponses(EndpointTestReport report) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (report == null || report.getHttpResponses().isEmpty()) {
            return values;
        }
        HttpTestResponse response = report.getHttpResponses().get(report.getHttpResponses().size() - 1);
        mergeSampleValues(values, extractSampleValuesFromJsonText(response == null ? "" : response.getBody()));
        return values;
    }

    private Map<String, List<String>> extractSampleValuesFromJsonText(String text) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (isEmpty(text)) {
            return values;
        }
        try {
            Object parsed = com.aitest.plugin.core.util.Jsons.parse(text);
            collectJsonScalarValues(parsed, values, 0);
        } catch (Exception ignored) {
            return values;
        }
        return values;
    }

    private void collectJsonScalarValues(Object node, Map<String, List<String>> values, int depth) {
        if (node == null || values == null || depth > 4) {
            return;
        }
        if (node instanceof Map) {
            for (Map.Entry<String, Object> entry : com.aitest.plugin.core.util.Jsons.asObject(node).entrySet()) {
                String normalizedKey = normalizeSchemaName(entry.getKey());
                Object value = entry.getValue();
                if (value == null) {
                    continue;
                }
                if (value instanceof Map || value instanceof List) {
                    collectJsonScalarValues(value, values, depth + 1);
                    continue;
                }
                if (!looksLikeModuleBindableField(normalizedKey)) {
                    continue;
                }
                List<String> fieldValues = values.get(normalizedKey);
                if (fieldValues == null) {
                    fieldValues = new ArrayList<String>();
                    values.put(normalizedKey, fieldValues);
                }
                String text = String.valueOf(value);
                if (!isEmpty(text) && !fieldValues.contains(text)) {
                    fieldValues.add(text);
                }
            }
            return;
        }
        if (node instanceof List) {
            List<Object> items = com.aitest.plugin.core.util.Jsons.asArray(node);
            for (int i = 0; i < items.size() && i < 3; i++) {
                collectJsonScalarValues(items.get(i), values, depth + 1);
            }
        }
    }

    private Map<String, List<String>> extractGenericSampleValuesFromRows(List<Map<String, Object>> rows) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (rows == null || rows.isEmpty()) {
            return values;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                String key = normalizeSchemaName(entry.getKey());
                if (!looksLikeModuleBindableField(key)) {
                    continue;
                }
                String text = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
                if (isEmpty(text)) {
                    continue;
                }
                List<String> fieldValues = values.get(key);
                if (fieldValues == null) {
                    fieldValues = new ArrayList<String>();
                    values.put(key, fieldValues);
                }
                if (!fieldValues.contains(text)) {
                    fieldValues.add(text);
                }
                if (fieldValues.size() >= 5) {
                    continue;
                }
            }
        }
        return values;
    }

    private boolean looksLikeModuleBindableField(String fieldName) {
        if (isEmpty(fieldName)) {
            return false;
        }
        String normalized = normalizeSchemaName(fieldName);
        return "id".equals(normalized)
            || normalized.endsWith("id")
            || normalized.endsWith("ids")
            || normalized.endsWith("code")
            || normalized.endsWith("no")
            || normalized.endsWith("type")
            || normalized.endsWith("status")
            || normalized.endsWith("name")
            || normalized.endsWith("title");
    }

    private Map<String, List<String>> extractSampleValuesFromSqlToolResult(ApiEndpoint endpoint, Object result) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (endpoint == null) {
            return values;
        }
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(result);
        List<Object> rows = com.aitest.plugin.core.util.Jsons.asArray(root.get("rows"));
        List<Map<String, Object>> normalizedRows = new ArrayList<Map<String, Object>>();
        for (Object row : rows) {
            normalizedRows.add(com.aitest.plugin.core.util.Jsons.asObject(row));
        }
        return extractSampleValuesFromRows(endpoint, normalizedRows);
    }

    private Map<String, List<String>> extractSampleValuesFromRows(ApiEndpoint endpoint, List<Map<String, Object>> rows) {
        Map<String, List<String>> values = new LinkedHashMap<String, List<String>>();
        if (endpoint == null || rows == null || rows.isEmpty()) {
            return values;
        }
        Set<String> fieldNames = collectRelevantFieldNames(endpoint);
        for (String normalizedField : fieldNames) {
            List<String> matches = new ArrayList<String>();
            for (Map<String, Object> row : rows) {
                String value = findRowValueByNormalizedName(row, normalizedField);
                if (!isEmpty(value) && !matches.contains(value)) {
                    matches.add(value);
                }
                if (matches.size() >= 3) {
                    break;
                }
            }
            if (!matches.isEmpty()) {
                values.put(normalizedField, matches);
            }
        }
        return values;
    }

    private String findRowValueByNormalizedName(Map<String, Object> row, String normalizedField) {
        if (row == null || isEmpty(normalizedField)) {
            return "";
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (normalizedField.equals(normalizeSchemaName(entry.getKey()))) {
                return entry.getValue() == null ? "" : String.valueOf(entry.getValue());
            }
        }
        return "";
    }

    private void mergeSampleValues(Map<String, List<String>> target, Map<String, List<String>> additions) {
        if (target == null || additions == null || additions.isEmpty()) {
            return;
        }
        for (Map.Entry<String, List<String>> entry : additions.entrySet()) {
            List<String> values = target.get(entry.getKey());
            if (values == null) {
                values = new ArrayList<String>();
                target.put(entry.getKey(), values);
            }
            for (String value : entry.getValue()) {
                if (!isEmpty(value) && !values.contains(value)) {
                    values.add(value);
                }
                if (values.size() >= 5) {
                    break;
                }
            }
        }
    }

    private void mergeRelationHints(Map<String, String> target, Map<String, String> additions) {
        if (target == null || additions == null || additions.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> entry : additions.entrySet()) {
            if (isEmpty(entry.getKey()) || isEmpty(entry.getValue())) {
                continue;
            }
            String existing = target.get(entry.getKey());
            if (isEmpty(existing) || entry.getValue().length() > existing.length()) {
                target.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private boolean containsStringIgnoreCase(List<String> values, String target) {
        if (values == null || isEmpty(target)) {
            return false;
        }
        for (String value : values) {
            if (!isEmpty(value) && value.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private String buildAiDraftSchemaSummary(ApiEndpoint endpoint) {
        if (latestAnalysis == null || latestAnalysis.getSchemaReadResult() == null || latestAnalysis.getSchemaReadResult().getSnapshot() == null) {
            return "# 无";
        }
        List<TableSchema> tables = selectRelevantSchemaTables(endpoint);
        if (tables.isEmpty()) {
            return "# 无";
        }
        StringBuilder builder = new StringBuilder();
        for (TableSchema table : tables) {
            builder.append("- ").append(table.getTableName()).append(": ");
            List<String> columns = new ArrayList<String>();
            for (SchemaColumn column : table.getColumns()) {
                columns.add(column.getName());
                if (columns.size() >= 10) {
                    break;
                }
            }
            builder.append(columns);
            builder.append('\n');
        }
        return builder.toString().trim();
    }

    private String buildAiDraftDatabaseSamples(ApiEndpoint endpoint) {
        if (latestAnalysis == null || latestAnalysis.getResolvedDatasourceConfig() == null || !latestAnalysis.getResolvedDatasourceConfig().isComplete()) {
            return "# 无";
        }
        List<TableSchema> tables = selectRelevantSchemaTables(endpoint);
        if (tables.isEmpty()) {
            return "# 无";
        }
        StringBuilder builder = new StringBuilder();
        EndpointTestAgent.ReadonlyQueryExecutor executor = createReadonlyQueryExecutor();
        int count = 0;
        for (TableSchema table : tables) {
            if (count >= 3) {
                break;
            }
            String sql = buildSampleSql(table, endpoint);
            if (isEmpty(sql)) {
                continue;
            }
            try {
                ReadonlySqlResult result = executor.execute(
                    latestAnalysis.getResolvedDatasourceConfig(),
                    new ReadonlySqlRequest(sql, 3)
                );
                builder.append("- SQL: ").append(result.getSql()).append('\n');
                builder.append("  ROWS: ").append(formatJsonLikeText(com.aitest.plugin.core.util.Jsons.stringify(result.getRows()), "[]").replace("\n", "\n  ")).append('\n');
                count++;
            } catch (Exception exception) {
                builder.append("- SQL: ").append(sql).append('\n');
                builder.append("  ERROR: ").append(safeMessage(exception)).append('\n');
            }
        }
        return builder.length() == 0 ? "# 无" : builder.toString().trim();
    }

    private List<TableSchema> selectRelevantSchemaTables(ApiEndpoint endpoint) {
        List<TableSchema> tables = latestAnalysis == null || latestAnalysis.getSchemaReadResult() == null || latestAnalysis.getSchemaReadResult().getSnapshot() == null
            ? Collections.<TableSchema>emptyList()
            : latestAnalysis.getSchemaReadResult().getSnapshot().getTables();
        if (tables.isEmpty()) {
            return Collections.<TableSchema>emptyList();
        }
        Set<String> fieldNames = collectRelevantFieldNames(endpoint);
        List<TableSchema> matches = new ArrayList<TableSchema>();
        for (TableSchema table : tables) {
            int score = 0;
            for (SchemaColumn column : table.getColumns()) {
                if (fieldNames.contains(normalizeSchemaName(column.getName()))) {
                    score++;
                }
            }
            if (score > 0) {
                matches.add(table);
            }
        }
        Collections.sort(matches, new Comparator<TableSchema>() {
            @Override
            public int compare(TableSchema left, TableSchema right) {
                return scoreTable(right, fieldNames) - scoreTable(left, fieldNames);
            }
        });
        if (matches.size() > 4) {
            matches = new ArrayList<TableSchema>(matches.subList(0, 4));
        }
        for (String preferredTableName : inferAnchorTableNames(endpoint)) {
            TableSchema preferred = findTableByName(tables, preferredTableName);
            if (preferred != null && !containsTable(matches, preferred.getTableName())) {
                matches.add(preferred);
            }
        }
        return matches;
    }

    private List<String> inferAnchorTableNames(ApiEndpoint endpoint) {
        List<String> tableNames = new ArrayList<String>();
        if (endpoint == null) {
            return tableNames;
        }
        for (String fieldName : collectRelationCandidateFields(endpoint)) {
            String lower = fieldName.toLowerCase();
            if ((lower.endsWith("userids") || lower.endsWith("userid")) && !tableNames.contains("sys_user")) {
                tableNames.add("sys_user");
            }
            if (lower.endsWith("deptid") && !tableNames.contains("sys_dept")) {
                tableNames.add("sys_dept");
            }
            if (lower.endsWith("hospitalid") && !tableNames.contains("b_coop_hospital")) {
                tableNames.add("b_coop_hospital");
            }
            if ((lower.endsWith("type") || lower.endsWith("level") || lower.endsWith("status")) && !tableNames.contains("sys_dict_item")) {
                tableNames.add("sys_dict_item");
            }
        }
        return tableNames;
    }

    private TableSchema findTableByName(List<TableSchema> tables, String tableName) {
        if (tables == null || isEmpty(tableName)) {
            return null;
        }
        for (TableSchema table : tables) {
            if (table != null && tableName.equalsIgnoreCase(table.getTableName())) {
                return table;
            }
        }
        return null;
    }

    private boolean containsTable(List<TableSchema> tables, String tableName) {
        return findTableByName(tables, tableName) != null;
    }

    private int scoreTable(TableSchema table, Set<String> fieldNames) {
        int score = 0;
        for (SchemaColumn column : table.getColumns()) {
            if (fieldNames.contains(normalizeSchemaName(column.getName()))) {
                score++;
            }
        }
        return score;
    }

    private Set<String> collectRelevantFieldNames(ApiEndpoint endpoint) {
        Set<String> names = new LinkedHashSet<String>();
        if (endpoint == null) {
            return names;
        }
        for (EndpointParameter parameter : endpoint.getParameters()) {
            names.add(normalizeSchemaName(parameter.getName()));
            names.add(normalizeSchemaName(camelToSnake(parameter.getName())));
            if (parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.MODEL_ATTRIBUTE) {
                collectDtoFieldNames(names, parameter.getJavaType());
            }
        }
        collectDtoFieldNames(names, endpoint.getRequestBodyType());
        return names;
    }

    private void collectDtoFieldNames(Set<String> names, String javaType) {
        DtoDefinition definition = findDtoDefinition(javaType);
        if (definition == null) {
            return;
        }
        for (DtoField field : definition.getFields()) {
            names.add(normalizeSchemaName(field.getName()));
            names.add(normalizeSchemaName(camelToSnake(field.getName())));
        }
    }

    private String buildSampleSql(TableSchema table, ApiEndpoint endpoint) {
        if (table == null) {
            return "";
        }
        if ("sys_user".equalsIgnoreCase(table.getTableName())) {
            return "SELECT user_id, name, dept_id FROM sys_user WHERE del_flag = '0' LIMIT 3";
        }
        if ("sys_dept".equalsIgnoreCase(table.getTableName())) {
            return "SELECT dept_id, name, parent_id FROM sys_dept WHERE del_flag = '0' LIMIT 3";
        }
        if ("b_coop_hospital".equalsIgnoreCase(table.getTableName())) {
            return "SELECT id, hospital_name FROM b_coop_hospital WHERE del_flag = '0' LIMIT 3";
        }
        if ("sys_dict_item".equalsIgnoreCase(table.getTableName())) {
            return "SELECT dict_type, item_value, label FROM sys_dict_item WHERE del_flag = '0' LIMIT 5";
        }
        Set<String> names = collectRelevantFieldNames(endpoint);
        List<String> selectedColumns = new ArrayList<String>();
        for (SchemaColumn column : table.getColumns()) {
            String normalized = normalizeSchemaName(column.getName());
            if (names.contains(normalized) && !selectedColumns.contains(column.getName())) {
                selectedColumns.add(column.getName());
            }
            if (selectedColumns.size() >= 6) {
                break;
            }
        }
        if (selectedColumns.isEmpty()) {
            for (SchemaColumn column : table.getColumns()) {
                selectedColumns.add(column.getName());
                if (selectedColumns.size() >= 4) {
                    break;
                }
            }
        }
        if (selectedColumns.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("SELECT ");
        for (int i = 0; i < selectedColumns.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(selectedColumns.get(i));
        }
        builder.append(" FROM ").append(table.getTableName()).append(" LIMIT 3");
        return builder.toString();
    }

    private String normalizeSchemaName(String value) {
        return value == null ? "" : value.replace("_", "").trim().toLowerCase();
    }

    private String camelToSnake(String value) {
        if (isEmpty(value)) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isUpperCase(current) && i > 0) {
                builder.append('_');
            }
            builder.append(Character.toLowerCase(current));
        }
        return builder.toString();
    }

    private void applyAiDraftContent(ApiEndpoint endpoint, AiDraftTarget target, String responseText) {
        Object parsed = com.aitest.plugin.core.util.Jsons.parse(extractAiJsonPayload(responseText));
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(parsed);
        appendAiDraftFieldDecisionLog(endpoint, target, root.get("fieldDecisions"));
        Object draftPayload = root.containsKey("draft") ? root.get("draft") : parsed;
        if (target == AiDraftTarget.QUERY_PARAMS) {
            applyAiQueryDraftContent(endpoint, draftPayload);
            return;
        }
        applyAiBodyDraftContent(endpoint, draftPayload);
    }

    private String extractAiJsonPayload(String responseText) {
        String text = responseText == null ? "" : responseText.trim();
        if (text.startsWith("```")) {
            int firstLine = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstLine >= 0 && lastFence > firstLine) {
                text = text.substring(firstLine + 1, lastFence).trim();
            }
        }
        int objectStart = text.indexOf('{');
        int objectEnd = text.lastIndexOf('}');
        if (objectStart >= 0 && objectEnd > objectStart) {
            return text.substring(objectStart, objectEnd + 1);
        }
        int arrayStart = text.indexOf('[');
        int arrayEnd = text.lastIndexOf(']');
        if (arrayStart >= 0 && arrayEnd > arrayStart) {
            return text.substring(arrayStart, arrayEnd + 1);
        }
        return text;
    }

    private void applyAiQueryDraftContent(ApiEndpoint endpoint, Object parsed) {
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(parsed);
        List<RequestKeyValueRow> rows = parseKeyValueRows(root.get("queryParams"));
        if (rows.isEmpty()) {
            rows = parseKeyValueRows(root.get("params"));
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("AI 未返回有效的参数草稿");
        }
        RequestEditorState state = copyRequestEditorState(requestDraftsByEndpoint.get(endpoint.getEndpointId()));
        state.queryParamRows = rows;
        markDirty(state, RequestEditorField.QUERY_PARAMS);
        requestDraftsByEndpoint.put(endpoint.getEndpointId(), toStoredRequestEditorState(state));
        if (selectedEndpoint != null && endpoint.getEndpointId().equals(selectedEndpoint.getEndpointId())) {
            loadRequestDraft(selectedEndpoint);
        }
    }

    private void applyAiBodyDraftContent(ApiEndpoint endpoint, Object parsed) {
        Map<String, Object> root = com.aitest.plugin.core.util.Jsons.asObject(parsed);
        RequestBodyMode bodyMode = parseAiBodyMode(com.aitest.plugin.core.util.Jsons.asString(root.get("bodyMode")));
        RequestEditorState state = copyRequestEditorState(requestDraftsByEndpoint.get(endpoint.getEndpointId()));
        state.bodyMode = bodyMode;
        if (bodyMode == RequestBodyMode.JSON) {
            Object jsonBody = root.get("jsonBody");
            if (jsonBody == null) {
                jsonBody = root.get("body");
            }
            state.jsonBodyText = jsonBody instanceof String
                ? String.valueOf(jsonBody).trim()
                : prettyJson(jsonBody, 0);
        } else if (bodyMode == RequestBodyMode.XML) {
            state.xmlBodyText = com.aitest.plugin.core.util.Jsons.asString(root.get("xmlBody"));
        } else if (bodyMode == RequestBodyMode.RAW) {
            state.rawBodyText = com.aitest.plugin.core.util.Jsons.asString(root.get("rawBody"));
        } else if (bodyMode == RequestBodyMode.FORM_DATA) {
            state.formDataRows = parseKeyValueRows(root.get("formRows"));
        } else if (bodyMode == RequestBodyMode.X_WWW_FORM_URLENCODED) {
            state.formUrlEncodedRows = parseKeyValueRows(root.get("formRows"));
        }
        markDirty(state, RequestEditorField.BODY);
        requestDraftsByEndpoint.put(endpoint.getEndpointId(), toStoredRequestEditorState(state));
        if (selectedEndpoint != null && endpoint.getEndpointId().equals(selectedEndpoint.getEndpointId())) {
            loadRequestDraft(selectedEndpoint);
            normalizeBodyEditorContent(bodyMode);
        }
    }

    private void appendAiDraftFieldDecisionLog(ApiEndpoint endpoint, AiDraftTarget target, Object value) {
        List<Object> items = com.aitest.plugin.core.util.Jsons.asArray(value);
        if (endpoint == null || items.isEmpty()) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (Object item : items) {
            Map<String, Object> row = com.aitest.plugin.core.util.Jsons.asObject(item);
            String field = com.aitest.plugin.core.util.Jsons.asString(row.get("field"));
            String decision = com.aitest.plugin.core.util.Jsons.asString(row.get("decision"));
            String reason = com.aitest.plugin.core.util.Jsons.asString(row.get("reason"));
            if (isEmpty(field) && isEmpty(decision) && isEmpty(reason)) {
                continue;
            }
            if (count == 0) {
                builder.append("AI 字段决策").append('\n');
            }
            count++;
            builder.append("- ").append(nonEmpty(field, "<unknown>"));
            if (!isEmpty(decision)) {
                builder.append(" -> ").append(decision);
            }
            if (!isEmpty(reason)) {
                builder.append(" | ").append(trimForLog(reason, 160));
            }
            builder.append('\n');
            if (count >= 12) {
                builder.append("- ...").append('\n');
                break;
            }
        }
        if (builder.length() > 0) {
            final String decisionText = builder.toString().trim();
            updateContextMemory(endpoint, new ContextMemoryUpdater() {
                @Override
                public void update(EndpointContextMemory memory) {
                    if (target == AiDraftTarget.QUERY_PARAMS) {
                        memory.queryFieldDecisions = decisionText;
                    } else {
                        memory.bodyFieldDecisions = decisionText;
                    }
                }
            });
            appendEndpointLog(endpoint.getEndpointId(), decisionText);
        }
    }

    private RequestBodyMode parseAiBodyMode(String text) {
        String normalized = text == null ? "" : text.trim().toLowerCase();
        if ("form-data".equals(normalized)) {
            return RequestBodyMode.FORM_DATA;
        }
        if ("x-www-form-urlencoded".equals(normalized) || "form".equals(normalized)) {
            return RequestBodyMode.X_WWW_FORM_URLENCODED;
        }
        if ("xml".equals(normalized)) {
            return RequestBodyMode.XML;
        }
        if ("raw".equals(normalized)) {
            return RequestBodyMode.RAW;
        }
        if ("none".equals(normalized)) {
            return RequestBodyMode.NONE;
        }
        return RequestBodyMode.JSON;
    }

    private List<RequestKeyValueRow> parseKeyValueRows(Object value) {
        List<RequestKeyValueRow> rows = new ArrayList<RequestKeyValueRow>();
        if (value == null) {
            return rows;
        }
        if (value instanceof Map) {
            Map<String, Object> map = com.aitest.plugin.core.util.Jsons.asObject(value);
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                RequestKeyValueRow row = new RequestKeyValueRow();
                row.key = entry.getKey();
                row.value = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
                row.valueType = RequestValueType.TEXT;
                rows.add(row);
            }
            return rows;
        }
        for (Object item : com.aitest.plugin.core.util.Jsons.asArray(value)) {
            Map<String, Object> rowMap = com.aitest.plugin.core.util.Jsons.asObject(item);
            String key = com.aitest.plugin.core.util.Jsons.asString(rowMap.get("key"));
            if (isEmpty(key)) {
                continue;
            }
            RequestKeyValueRow row = new RequestKeyValueRow();
            row.key = key;
            Object rowValue = rowMap.containsKey("value") ? rowMap.get("value") : rowMap.get("example");
            row.value = rowValue == null ? "" : String.valueOf(rowValue);
            String valueType = com.aitest.plugin.core.util.Jsons.asString(
                rowMap.containsKey("valueType") ? rowMap.get("valueType") : rowMap.get("type")
            ).trim().toLowerCase(Locale.ROOT);
            row.valueType = "file".equals(valueType) ? RequestValueType.FILE : RequestValueType.TEXT;
            rows.add(row);
        }
        return rows;
    }

    private void formatCurrentBodyEditor() {
        RequestBodyMode mode = currentRequestBodyMode();
        normalizeBodyEditorContent(mode);
        schedulePersistRequestDraft(RequestEditorField.BODY);
    }

    private void normalizeBodyEditorContent(RequestBodyMode mode) {
        if (mode == RequestBodyMode.JSON) {
            formatRequestBodyJson();
            return;
        }
        if (mode == RequestBodyMode.XML) {
            formatRequestBodyXml();
        }
    }

    private void formatRequestBodyJson() {
        String text = requestBodyArea.getText().trim();
        if (isEmpty(text)) {
            requestBodyArea.setText("{}");
            requestBodyArea.setCaretPosition(0);
            return;
        }
        try {
            Object parsed = com.aitest.plugin.core.util.Jsons.parse(text);
            requestBodyArea.setText(prettyJson(parsed, 0));
            requestBodyArea.setCaretPosition(0);
        } catch (RuntimeException exception) {
            setStatus(PluginStatus.JSON_INVALID);
        }
    }

    private void formatRequestBodyXml() {
        String text = requestXmlBodyArea.getText().trim();
        if (isEmpty(text)) {
            requestXmlBodyArea.setText("");
            return;
        }
        try {
            javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            org.w3c.dom.Document document = factory.newDocumentBuilder().parse(
                new org.xml.sax.InputSource(new java.io.StringReader(text))
            );
            javax.xml.transform.Transformer transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(javax.xml.transform.OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            java.io.StringWriter writer = new java.io.StringWriter();
            transformer.transform(new javax.xml.transform.dom.DOMSource(document), new javax.xml.transform.stream.StreamResult(writer));
            requestXmlBodyArea.setText(writer.toString().trim());
            requestXmlBodyArea.setCaretPosition(0);
        } catch (Exception exception) {
            setStatus("请求体不是合法 XML", PluginStatus.Level.ERROR);
        }
    }

    private String prettyJson(Object value, int indent) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String) {
            return com.aitest.plugin.core.util.Jsons.stringify(value);
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            if (map.isEmpty()) {
                return "{}";
            }
            StringBuilder builder = new StringBuilder();
            builder.append("{\n");
            int index = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                builder.append(spaces(indent + 2))
                    .append(com.aitest.plugin.core.util.Jsons.stringify(String.valueOf(entry.getKey())))
                    .append(": ")
                    .append(prettyJson(entry.getValue(), indent + 2));
                if (index < map.size() - 1) {
                    builder.append(',');
                }
                builder.append('\n');
                index++;
            }
            builder.append(spaces(indent)).append('}');
            return builder.toString();
        }
        if (value instanceof Iterable) {
            List<Object> values = new ArrayList<Object>();
            for (Object item : (Iterable<?>) value) {
                values.add(item);
            }
            if (values.isEmpty()) {
                return "[]";
            }
            StringBuilder builder = new StringBuilder();
            builder.append("[\n");
            for (int i = 0; i < values.size(); i++) {
                builder.append(spaces(indent + 2))
                    .append(prettyJson(values.get(i), indent + 2));
                if (i < values.size() - 1) {
                    builder.append(',');
                }
                builder.append('\n');
            }
            builder.append(spaces(indent)).append(']');
            return builder.toString();
        }
        return com.aitest.plugin.core.util.Jsons.stringify(value);
    }

    private String formatJsonLikeText(String text, String fallback) {
        if (isEmpty(text)) {
            return fallback;
        }
        String trimmed = text.trim();
        if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) {
            return trimmed;
        }
        try {
            return prettyJson(com.aitest.plugin.core.util.Jsons.parse(trimmed), 0);
        } catch (RuntimeException ignored) {
            return trimmed;
        }
    }

    private String spaces(int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < count; i++) {
            builder.append(' ');
        }
        return builder.toString();
    }

    private String buildParseSummary(IdeaProjectAnalysis analysis) {
        int endpointCount = analysis.getApiAnalysisResult().getEndpoints().size();
        int dtoCount = analysis.getApiAnalysisResult().getDtoDefinitions().size();
        int packageCount = analysis.getEndpointTree().getPackages().size();
        int controllerCount = countControllers(analysis.getEndpointTree());
        int moduleCount = countModules(analysis.getApiAnalysisResult());
        StringBuilder builder = new StringBuilder();
        builder.append("识别成功: 模块 ").append(moduleCount)
            .append(" 个, 包 ").append(packageCount)
            .append(" 个, 控制器 ").append(controllerCount)
            .append(" 个, 接口 ").append(endpointCount)
            .append(" 个, DTO ").append(dtoCount).append(" 个");
        return builder.toString();
    }

    private IdeaJdbcConfig buildJdbcConfig(IdeaAnalysisMode mode) {
        if (mode != IdeaAnalysisMode.CUSTOM_JDBC) {
            return null;
        }
        String jdbcUrl = jdbcUrlField.getText().trim();
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        String driverClassName = driverClassField.getText().trim();

        if (isEmpty(jdbcUrl)) {
            setStatus(PluginStatus.JDBC_URL_REQUIRED);
            jdbcUrlField.requestFocusInWindow();
            return null;
        }
        if (isEmpty(driverClassName)) {
            setStatus(PluginStatus.JDBC_DRIVER_REQUIRED);
            driverClassField.requestFocusInWindow();
            return null;
        }
        return new IdeaJdbcConfig(jdbcUrl, username, password, driverClassName);
    }

    private AiAgentConfig buildAiAgentConfig() {
        String aiBaseUrl = aiBaseUrlField.getText().trim();
        String apiKey = new String(aiApiKeyField.getPassword()).trim();
        String model = aiModelField.getText().trim();
        if (isEmpty(aiBaseUrl)) {
            setStatus(PluginStatus.AI_BASE_URL_REQUIRED);
            aiBaseUrlField.requestFocusInWindow();
            return null;
        }
        if (isEmpty(apiKey)) {
            setStatus(PluginStatus.AI_API_KEY_REQUIRED);
            aiApiKeyField.requestFocusInWindow();
            return null;
        }
        if (isEmpty(model)) {
            setStatus(PluginStatus.AI_MODEL_REQUIRED);
            aiModelField.requestFocusInWindow();
            return null;
        }
        PluginSettingsService.PluginSettingsSnapshot settings = currentSettingsSnapshot();
        return new AiAgentConfig(
            aiBaseUrl,
            apiKey,
            model,
            settings.getAiConnectTimeoutMillis(),
            settings.getAiReadTimeoutMillis(),
            settings.getAiMaxSteps(),
            settings.getAiMaxSqlQueries(),
            settings.getAiMaxHttpRequests(),
            settings.getAiMaxSourceReads(),
            settings.getAiMaxSourceResponseBytes(),
            settings.getAiRequestsPerMinute(),
            settings.getAiMaxRetries(),
            settings.getAiRetryBackoffMillis()
        );
    }

    private void testAiConnection() {
        final AiAgentConfig aiConfig = buildAiAgentConfig();
        if (aiConfig == null) {
            return;
        }

        testAiButton.setEnabled(false);
        setStatus(PluginStatus.AI_CONNECTION_TESTING);
        appendLog("开始测试 AI 连接");

        new Task.Backgroundable(project, "测试 AI 连接", true) {
            private AiConnectionTestResult result;

            @Override
            public void run(ProgressIndicator indicator) {
                indicator.setIndeterminate(true);
                result = new OpenAiCompatibleClient(aiConfig, AiRateLimiterService.getInstance(project).getLimiter(aiConfig)).testConnection();
            }

            @Override
            public void onSuccess() {
                testAiButton.setEnabled(true);
                IDEA_LOG.info("AI 连接测试结果: " + result.getMessage());
                appendLog("AI 连接测试: " + result.getMessage());
                setStatus(result.isSuccess() ? PluginStatus.AI_CONNECTION_AVAILABLE : PluginStatus.AI_CONNECTION_FAILED);
            }

            @Override
            public void onThrowable(Throwable error) {
                testAiButton.setEnabled(true);
                IDEA_LOG.warn("AI 连接测试异常", error);
                appendLog("AI 连接测试失败: " + safeMessage(error));
                setStatus(PluginStatus.AI_CONNECTION_FAILED);
            }
        }.queue();
    }

    private void testJdbcConnection() {
        final IdeaAnalysisMode mode = (IdeaAnalysisMode) modeComboBox.getSelectedItem();
        final IdeaJdbcConfig jdbcConfig = buildJdbcConfig(mode);
        if (mode == IdeaAnalysisMode.CUSTOM_JDBC && jdbcConfig == null) {
            return;
        }

        testJdbcButton.setEnabled(false);
        setStatus(PluginStatus.JDBC_CONNECTION_TESTING);
        appendLog("开始测试 JDBC 连接");

        new Task.Backgroundable(project, "测试 JDBC 连接", true) {
            private JdbcConnectionTestResult result;

            @Override
            public void run(ProgressIndicator indicator) {
                try {
                    indicator.setIndeterminate(false);
                    indicator.setFraction(0.2d);
                    IdeaProjectAnalysis analysis = latestAnalysis;
                    if (analysis == null && project.getBasePath() != null && mode != IdeaAnalysisMode.CUSTOM_JDBC) {
                        analysis = IdeaAnalysisRunner.analyze(project, Paths.get(project.getBasePath()), mode, jdbcConfig);
                    }
                    com.aitest.plugin.core.model.DatasourceConfig datasourceConfig = mode == IdeaAnalysisMode.CUSTOM_JDBC
                        ? new com.aitest.plugin.core.model.DatasourceConfig(
                            "custom",
                            "idea-tool-window",
                            jdbcConfig.getJdbcUrl(),
                            jdbcConfig.getUsername(),
                            jdbcConfig.getPassword(),
                            jdbcConfig.getDriverClassName(),
                            true,
                            false
                        )
                        : resolveJdbcTestDatasource(analysis);
                    IdeaExternalJdbcBridge bridge = IdeaExternalJdbcBridge.createIfAvailable();
                    result = bridge != null
                        ? bridge.testConnection(datasourceConfig)
                        : new JdbcReadonlyExecutor().testConnection(datasourceConfig);
                    indicator.setFraction(1.0d);
                } catch (Exception exception) {
                    result = new JdbcConnectionTestResult(false,
                        exception.getClass().getSimpleName() + ": " + (exception.getMessage() == null ? "<无详细信息>" : exception.getMessage()));
                }
            }

            @Override
            public void onSuccess() {
                testJdbcButton.setEnabled(true);
                IDEA_LOG.info("JDBC 连接测试结果: " + result.getMessage());
                appendLog("JDBC 连接测试: " + result.getMessage());
                setStatus(result.isSuccess() ? PluginStatus.JDBC_CONNECTION_AVAILABLE : PluginStatus.JDBC_CONNECTION_FAILED);
            }

            @Override
            public void onThrowable(Throwable error) {
                testJdbcButton.setEnabled(true);
                IDEA_LOG.warn("JDBC 连接测试异常", error);
                appendLog("JDBC 连接测试失败: " + safeMessage(error));
                setStatus(PluginStatus.JDBC_CONNECTION_FAILED);
            }
        }.queue();
    }

    private com.aitest.plugin.core.model.DatasourceConfig resolveJdbcTestDatasource(IdeaProjectAnalysis analysis) {
        if (analysis == null) {
            return null;
        }
        if (analysis.getResolvedDatasourceConfig() != null) {
            return analysis.getResolvedDatasourceConfig();
        }
        if (analysis.getDatasourceResult() == null) {
            return null;
        }
        for (com.aitest.plugin.core.model.DatasourceConfig datasource : analysis.getDatasourceResult().getDatasources()) {
            if (datasource.isComplete()) {
                return datasource;
            }
        }
        return null;
    }

    private Map<String, String> parseHeaders(String text) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        if (isEmpty(text)) {
            return headers;
        }
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int colonIndex = trimmed.indexOf(':');
            if (colonIndex <= 0) {
                continue;
            }
            headers.put(trimmed.substring(0, colonIndex).trim(), trimmed.substring(colonIndex + 1).trim());
        }
        return headers;
    }

    private Map<String, String> parseQueryParams(String rawQuery) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (isEmpty(rawQuery)) {
            return values;
        }
        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            if (isEmpty(pair)) {
                continue;
            }
            int equalsIndex = pair.indexOf('=');
            if (equalsIndex < 0) {
                values.put(pair.trim(), "");
            } else {
                values.put(pair.substring(0, equalsIndex).trim(), pair.substring(equalsIndex + 1).trim());
            }
        }
        return values;
    }

    private Map<String, String> inferPathParams(String templatePath, String actualPath) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (isEmpty(templatePath) || isEmpty(actualPath)) {
            return values;
        }
        String[] templateSegments = templatePath.split("/");
        String[] actualSegments = actualPath.split("/");
        int length = Math.min(templateSegments.length, actualSegments.length);
        for (int i = 0; i < length; i++) {
            String templateSegment = templateSegments[i];
            if (templateSegment.startsWith("{") && templateSegment.endsWith("}") && templateSegment.length() > 2) {
                values.put(templateSegment.substring(1, templateSegment.length() - 1), actualSegments[i]);
            }
        }
        return values;
    }

    private String normalizeEditorRequestPath(String baseUrl, String requestPath) {
        String normalizedPath = normalizePathValue(requestPath);
        String basePath = extractBasePath(baseUrl);
        if (isEmpty(basePath) || "/".equals(normalizedPath)) {
            return normalizedPath;
        }
        if (normalizedPath.equals(basePath)) {
            return "/";
        }
        String prefix = basePath + "/";
        if (normalizedPath.startsWith(prefix)) {
            String stripped = normalizedPath.substring(basePath.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        return normalizedPath;
    }

    private String extractBasePath(String baseUrl) {
        if (isEmpty(baseUrl)) {
            return "";
        }
        try {
            return normalizePathValue(URI.create(baseUrl.trim()).getPath());
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private String normalizePathValue(String path) {
        if (isEmpty(path)) {
            return "/";
        }
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String buildKeyValueText(Map<String, String> values, String fallback) {
        if (values == null || values.isEmpty()) {
            return fallback;
        }
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(entry.getKey()).append(": ").append(nonEmpty(entry.getValue(), ""));
        }
        return builder.toString();
    }

    private String buildRequestRowsText(List<RequestKeyValueRow> rows, String fallback) {
        Map<String, String> values = rowsToSelectedMap(rows);
        return buildKeyValueText(values, fallback);
    }

    private void updateRequestEditorTabTitles() {
        if (requestEditorTabTitleRefreshRunning) {
            return;
        }
        if (requestEditorTabs.getTabCount() < 4) {
            return;
        }
        requestEditorTabTitleRefreshRunning = true;
        try {
            updateRequestEditorTabTitle(0, "请求头", countSelectedRows(requestHeadersEditor.getRowsSnapshot()));
            updateRequestEditorTabTitle(1, "参数", countSelectedRows(requestQueryParamsEditor.getRowsSnapshot()));
            updateRequestEditorTabTitle(2, "路径", countSelectedRows(requestPathParamsEditor.getRowsSnapshot()));
            updateRequestEditorTabTitle(3, "请求体", countRequestBodyItems());
            updateRequestEditorTabComponentWidths();
        } finally {
            requestEditorTabTitleRefreshRunning = false;
        }
    }

    private String buildRequestEditorTabTitle(String title, int count) {
        return count > 0 ? title + "(" + count + ")" : title;
    }

    private void installRequestEditorTabComponents() {
        for (int i = 0; i < 4 && i < requestEditorTabs.getTabCount(); i++) {
            SimpleColoredComponent label = new SimpleColoredComponent();
            label.setOpaque(false);
            label.setIconTextGap(0);
            label.setIpad(new Insets(0, 0, 0, 0));
            label.setMyBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            label.setFont(requestEditorTabs.getFont());
            requestEditorTabLabels[i] = label;
            requestEditorTabs.setTabComponentAt(i, label);
        }
    }

    private void updateRequestEditorTabTitle(int index, String title, int count) {
        requestEditorTabs.setTitleAt(index, buildRequestEditorTabTitle(title, count));
        SimpleColoredComponent label = index >= 0 && index < requestEditorTabLabels.length ? requestEditorTabLabels[index] : null;
        if (label == null) {
            return;
        }
        label.clear();
        label.setFont(requestEditorTabs.getFont());
        label.append(title, SimpleTextAttributes.REGULAR_ATTRIBUTES);
        if (count > 0) {
            label.append("(" + count + ")", new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, resolveRequestTabCountColor()));
        }
    }

    private void updateRequestEditorTabComponentWidths() {
        int maxWidth = 0;
        int maxHeight = 0;
        for (SimpleColoredComponent label : requestEditorTabLabels) {
            if (label == null) {
                continue;
            }
            Dimension preferredSize = label.getPreferredSize();
            maxWidth = Math.max(maxWidth, preferredSize.width);
            maxHeight = Math.max(maxHeight, preferredSize.height);
        }
        int tabWidth = Math.max(56, maxWidth + 12);
        int tabHeight = Math.max(22, maxHeight);
        for (SimpleColoredComponent label : requestEditorTabLabels) {
            if (label == null) {
                continue;
            }
            label.setPreferredSize(new Dimension(tabWidth, tabHeight));
            label.revalidate();
        }
    }

    private Color resolveRequestTabCountColor() {
        Color color = UIManager.getColor("Component.linkColor");
        if (color != null) {
            return color;
        }
        color = UIManager.getColor("Link.activeForeground");
        if (color != null) {
            return color;
        }
        return new Color(0x3574F0);
    }

    private void scheduleRequestEditorTabTitleRefresh() {
        if (requestEditorTabTitleRefreshQueued) {
            return;
        }
        requestEditorTabTitleRefreshQueued = true;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                requestEditorTabTitleRefreshQueued = false;
                updateRequestEditorTabTitles();
            }
        });
    }

    private int countSelectedRows(List<RequestKeyValueRow> rows) {
        int count = 0;
        if (rows == null) {
            return 0;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key)) {
                continue;
            }
            count++;
        }
        return count;
    }

    private int countRequestBodyItems() {
        RequestBodyMode mode = currentRequestBodyMode();
        switch (mode) {
            case NONE:
                return 0;
            case FORM_DATA:
                return countSelectedRows(requestFormDataEditor.getRowsSnapshot());
            case X_WWW_FORM_URLENCODED:
                return countSelectedRows(requestFormUrlEncodedEditor.getRowsSnapshot());
            case XML:
                return isEmpty(requestXmlBodyArea.getText().trim()) ? 0 : 1;
            case RAW:
                return isEmpty(requestRawBodyArea.getText().trim()) ? 0 : 1;
            case JSON:
            default:
                return isEmpty(requestBodyArea.getText().trim()) ? 0 : 1;
        }
    }

    private RequestBodyMode inferBodyMode(Map<String, String> headers, String body) {
        String contentType = "";
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if ("content-type".equalsIgnoreCase(entry.getKey())) {
                    contentType = nonEmpty(entry.getValue(), "").toLowerCase();
                    break;
                }
            }
        }
        String trimmedBody = body == null ? "" : body.trim();
        if (contentType.contains("multipart/form-data")) {
            return RequestBodyMode.FORM_DATA;
        }
        if (contentType.contains("application/x-www-form-urlencoded")) {
            return RequestBodyMode.X_WWW_FORM_URLENCODED;
        }
        if (contentType.contains("application/json")) {
            return RequestBodyMode.JSON;
        }
        if (contentType.contains("application/xml") || contentType.contains("text/xml")) {
            return RequestBodyMode.XML;
        }
        if (contentType.contains("text/plain")) {
            return RequestBodyMode.RAW;
        }
        if (trimmedBody.isEmpty()) {
            return RequestBodyMode.NONE;
        }
        if (trimmedBody.startsWith("{") || trimmedBody.startsWith("[")) {
            return RequestBodyMode.JSON;
        }
        if (trimmedBody.startsWith("<")) {
            return RequestBodyMode.XML;
        }
        return RequestBodyMode.RAW;
    }

    private List<RequestKeyValueRow> parseMultipartFormData(Map<String, String> headers, String body) {
        List<RequestKeyValueRow> rows = new ArrayList<RequestKeyValueRow>();
        if (headers == null || isEmpty(body)) {
            return rows;
        }
        String boundary = "";
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (!"content-type".equalsIgnoreCase(entry.getKey())) {
                continue;
            }
            String value = nonEmpty(entry.getValue(), "");
            int boundaryIndex = value.toLowerCase().indexOf("boundary=");
            if (boundaryIndex >= 0) {
                boundary = value.substring(boundaryIndex + "boundary=".length()).trim();
                break;
            }
        }
        if (isEmpty(boundary)) {
            return rows;
        }
        if (boundary.startsWith("\"") && boundary.endsWith("\"") && boundary.length() > 1) {
            boundary = boundary.substring(1, boundary.length() - 1);
        }
        String delimiter = "--" + boundary;
        String[] parts = body.split(Pattern.quote(delimiter));
        for (String part : parts) {
            String normalized = part == null ? "" : part.trim();
            if (normalized.isEmpty() || "--".equals(normalized)) {
                continue;
            }
            int headerSplit = normalized.indexOf("\r\n\r\n");
            int separatorLength = 4;
            if (headerSplit < 0) {
                headerSplit = normalized.indexOf("\n\n");
                separatorLength = 2;
            }
            if (headerSplit < 0) {
                continue;
            }
            String partHeaders = normalized.substring(0, headerSplit);
            String partBody = normalized.substring(headerSplit + separatorLength);
            Matcher nameMatcher = Pattern.compile("name=\"([^\"]+)\"").matcher(partHeaders);
            if (!nameMatcher.find()) {
                continue;
            }
            RequestKeyValueRow row = new RequestKeyValueRow();
            row.key = nameMatcher.group(1);
            Matcher fileMatcher = Pattern.compile("filename=\"([^\"]*)\"").matcher(partHeaders);
            if (fileMatcher.find()) {
                row.valueType = RequestValueType.FILE;
                row.value = fileMatcher.group(1);
            } else {
                row.valueType = RequestValueType.TEXT;
                row.value = partBody.replaceFirst("(\\r?\\n)--$", "").trim();
            }
            rows.add(row);
        }
        return rows;
    }

    private String resolveBodyText(RequestEditorState state) {
        if (state == null) {
            return "{}";
        }
        RequestBodyMode mode = state.bodyMode == null ? RequestBodyMode.NONE : state.bodyMode;
        switch (mode) {
            case NONE:
                return "";
            case FORM_DATA:
                return buildRequestRowsText(state.formDataRows, "# 无");
            case X_WWW_FORM_URLENCODED:
                return buildRequestRowsText(state.formUrlEncodedRows, "# 无");
            case XML:
                return state.xmlBodyText;
            case RAW:
                return state.rawBodyText;
            case JSON:
            default:
                return state.jsonBodyText;
        }
    }

    private LocalRequestValidation validateLocalRequest(ApiEndpoint endpoint, RequestDraftParseResult requestDraft) {
        LocalRequestValidation validation = new LocalRequestValidation();
        if (endpoint == null || requestDraft == null) {
            return validation;
        }

        Map<String, String> mergedHeaders = new LinkedHashMap<String, String>();
        mergedHeaders.putAll(requestDraft.headers);

        for (EndpointParameter parameter : endpoint.getParameters()) {
            if (parameter.getLocation() == com.aitest.plugin.core.model.ParameterLocation.HEADER
                && parameter.isRequired()
                && isEmpty(mergedHeaders.get(parameter.getName()))) {
                validation.warnings.add("缺少必填请求头: " + parameter.getName());
            }
        }
        return validation;
    }

    private boolean confirmLocalValidationWarnings(LocalRequestValidation validation) {
        if (validation == null || validation.warnings.isEmpty()) {
            return true;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("本地校验发现以下警告：").append('\n').append('\n');
        for (String warning : validation.warnings) {
            builder.append("- ").append(warning).append('\n');
        }
        builder.append('\n').append("是否继续？");
        int option = Messages.showDialog(
            project,
            builder.toString().trim(),
            "本地校验警告",
            new String[] {"继续", "取消"},
            0,
            Messages.getWarningIcon()
        );
        return option == 0;
    }

    private String formatUiReport(EndpointTestReport report) {
        StringBuilder builder = new StringBuilder();
        builder.append("AI 测试报告").append('\n')
            .append(report.getSummary()).append('\n');
        if (!report.getFindings().isEmpty()) {
            builder.append('\n').append("发现").append('\n');
            for (AgentFinding finding : report.getFindings()) {
                builder.append("- ")
                    .append(finding.getSeverity()).append(' ')
                    .append(finding.getTitle()).append('\n')
                    .append("  证据: ").append(finding.getEvidence()).append('\n');
            }
        }
        builder.append('\n')
            .append("请求次数: HTTP ").append(report.getHttpResponses().size())
            .append(" 次, SQL ").append(report.getSqlResults().size()).append(" 次");
        return builder.toString().trim();
    }

    private String formatAiConclusion(EndpointTestReport report) {
        if (report == null) {
            return "暂无 AI 结果。";
        }
        StringBuilder builder = new StringBuilder();
        builder.append(nonEmpty(report.getSummary(), "<无>")).append('\n');
        builder.append('\n').append("问题概览").append('\n');
        if (report.getFindings().isEmpty()) {
            builder.append("- 未记录明确问题");
        } else {
            for (AgentFinding finding : report.getFindings()) {
                builder.append("- [")
                    .append(nonEmpty(finding.getSeverity(), "INFO"))
                    .append("] ")
                    .append(nonEmpty(finding.getTitle(), "<无标题>"))
                    .append('\n');
                if (!isEmpty(finding.getEvidence())) {
                    builder.append("  证据已记录在下方证据区").append('\n');
                }
            }
        }
        builder.append('\n').append("执行摘要").append('\n')
            .append("- HTTP 请求 ").append(report.getHttpResponses().size()).append(" 次").append('\n')
            .append("- SQL 查询 ").append(report.getSqlResults().size()).append(" 次").append('\n')
            .append("- AI 日志 ").append(report.getLogs().size()).append(" 条");
        return builder.toString().trim();
    }

    private String buildAiEvidenceText(EndpointTestReport report) {
        if (report == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        if (!report.getFindings().isEmpty()) {
            for (AgentFinding finding : report.getFindings()) {
                if (builder.length() > 0) {
                    builder.append('\n').append('\n');
                }
                builder.append("发现").append('\n')
                    .append("[")
                    .append(nonEmpty(finding.getSeverity(), "INFO"))
                    .append("] ")
                    .append(nonEmpty(finding.getTitle(), "<无标题>"));
                if (!isEmpty(finding.getEvidence())) {
                    builder.append('\n').append("证据: ").append(finding.getEvidence());
                }
            }
        }
        if (!report.getHttpResponses().isEmpty()) {
            for (int i = 0; i < report.getHttpResponses().size(); i++) {
                HttpTestResponse response = report.getHttpResponses().get(i);
                if (builder.length() > 0) {
                    builder.append('\n').append('\n');
                }
                builder.append("HTTP 证据 ").append(i + 1).append('\n')
                    .append("请求: ")
                    .append(response.getRequest().getMethod())
                    .append(' ')
                    .append(response.getRequest().getUrl())
                    .append('\n')
                    .append("状态: ")
                    .append(response.getStatusCode());
            }
        }
        if (!report.getSqlResults().isEmpty()) {
            for (int i = 0; i < report.getSqlResults().size(); i++) {
                ReadonlySqlResult sqlResult = report.getSqlResults().get(i);
                if (builder.length() > 0) {
                    builder.append('\n').append('\n');
                }
                builder.append("SQL 证据 ").append(i + 1).append('\n')
                    .append("SQL: ").append(sqlResult.getSql()).append('\n')
                    .append("返回行数: ").append(sqlResult.getRows().size())
                    .append("，截断: ").append(sqlResult.isTruncated() ? "是" : "否");
            }
        }
        if (builder.length() == 0) {
            return "暂无证据。";
        }
        return builder.toString().trim();
    }

    private String formatSqlHistory(EndpointTestReport report) {
        if (report == null || report.getSqlResults().isEmpty()) {
            return "本次 AI 测试未执行 SQL。";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < report.getSqlResults().size(); i++) {
            ReadonlySqlResult result = report.getSqlResults().get(i);
            if (i > 0) {
                builder.append('\n').append('\n')
                    .append("--------------------------------------------------")
                    .append('\n').append('\n');
            }
            builder.append("第 ").append(i + 1).append(" 条 SQL").append('\n')
                .append("SQL: ").append(result.getSql()).append('\n')
                .append("列: ").append(result.getColumns()).append('\n')
                .append("返回行数: ").append(result.getRows().size())
                .append("，截断: ").append(result.isTruncated() ? "是" : "否").append('\n')
                .append("示例数据: ").append(result.getRows());
        }
        return builder.toString().trim();
    }

    private String buildAiInteractionSummary(EndpointTestReport report) {
        if (report == null) {
            return "AI 测试完成。";
        }
        return "AI 测试完成: HTTP " + report.getHttpResponses().size()
            + " 次, SQL " + report.getSqlResults().size()
            + " 次, Findings " + report.getFindings().size() + " 条";
    }

    private String formatDetailedReport(EndpointTestReport report) {
        StringBuilder builder = new StringBuilder();
        builder.append(formatUiReport(report));
        if (!report.getLogs().isEmpty()) {
            builder.append('\n').append('\n').append("AI 过程").append('\n');
            for (com.aitest.plugin.core.model.AgentLogEntry entry : report.getLogs()) {
                builder.append("- [")
                    .append(entry.getCategory())
                    .append("] ")
                    .append(entry.getMessage())
                    .append('\n');
            }
        }
        if (!report.getSqlResults().isEmpty()) {
            builder.append('\n').append("SQL 详情").append('\n');
            for (ReadonlySqlResult result : report.getSqlResults()) {
                builder.append("- SQL: ").append(result.getSql()).append('\n')
                    .append("  列: ").append(result.getColumns()).append('\n')
                    .append("  返回行数: ").append(result.getRows().size())
                    .append(" 截断=").append(result.isTruncated()).append('\n')
                    .append("  示例数据: ").append(result.getRows()).append('\n');
            }
        }
        if (!report.getHttpResponses().isEmpty()) {
            builder.append('\n').append("HTTP 详情").append('\n');
            for (HttpTestResponse response : report.getHttpResponses()) {
                String contentType = firstHeaderValue(response.getHeaders(), "Content-Type").toLowerCase();
                String contentDisposition = firstHeaderValue(response.getHeaders(), "Content-Disposition");
                boolean downloadable = isBinaryResponse(contentType, contentDisposition, response.getBodyBytes());
                builder.append("- ")
                    .append(response.getRequest().getMethod()).append(' ')
                    .append(response.getRequest().getUrl())
                    .append(" -> ").append(response.getStatusCode()).append('\n')
                    .append("  请求头: ").append(response.getRequest().getHeaders()).append('\n')
                    .append("  请求体: ").append(trimForLog(response.getRequest().getBody(), 4000)).append('\n')
                    .append("  响应头: ").append(response.getHeaders()).append('\n')
                    .append("  响应体: ")
                    .append(downloadable
                        ? "[文件响应] " + suggestResponseFileName(response, contentType, contentDisposition)
                            + " (" + (response.getBodyBytes() == null ? 0 : response.getBodyBytes().length) + " bytes)"
                        : trimForLog(response.getBody(), 4000))
                    .append('\n');
            }
        }
        return builder.toString().trim();
    }

    private void appendLog(final String text) {
        fileLogger.appendPlugin(text);
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                generalLogText = appendBlock(nonEmpty(generalLogText, EMPTY_GENERAL_LOG_TEXT), EMPTY_GENERAL_LOG_TEXT, text);
                if (selectedEndpoint == null) {
                    logArea.setText(generalLogText);
                    uiLogEmpty = isEmpty(generalLogText) || EMPTY_GENERAL_LOG_TEXT.equals(generalLogText);
                    logArea.setCaretPosition(logArea.getDocument().getLength());
                }
            }
        });
    }

    private void appendEndpointLog(String endpointId, long runId, String text) {
        if (isEmpty(endpointId) || isEmpty(text)) {
            return;
        }
        fileLogger.appendPlugin(text);
        updateEndpointResultState(endpointId, runId, true, new EndpointResultUpdater() {
            @Override
            public void update(EndpointResultState state) {
                state.logText = appendBlock(state.logText, EMPTY_ENDPOINT_LOG_TEXT, text);
            }
        });
    }

    private void appendEndpointLog(String endpointId, String text) {
        if (isEmpty(endpointId) || isEmpty(text)) {
            return;
        }
        fileLogger.appendPlugin(text);
        updateEndpointResultState(endpointId, 0L, false, new EndpointResultUpdater() {
            @Override
            public void update(EndpointResultState state) {
                state.logText = appendBlock(state.logText, EMPTY_ENDPOINT_LOG_TEXT, text);
            }
        });
    }

    private void clearUiLog() {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                if (selectedEndpoint == null) {
                    generalLogText = EMPTY_GENERAL_LOG_TEXT;
                    logArea.setText(EMPTY_GENERAL_LOG_TEXT);
                    uiLogEmpty = true;
                    return;
                }
                EndpointResultState state = getOrCreateResultState(selectedEndpoint.getEndpointId()).copy();
                state.logText = EMPTY_ENDPOINT_LOG_TEXT;
                resultStateByEndpoint.put(selectedEndpoint.getEndpointId(), state);
                applyResultStateToUi(state);
            }
        });
    }

    private String appendBlock(String existing, String emptyText, String next) {
        String normalizedExisting = nonEmpty(existing, emptyText);
        String normalizedNext = next == null ? "" : next.trim();
        if (normalizedNext.isEmpty()) {
            return normalizedExisting;
        }
        if (isEmpty(normalizedExisting) || emptyText.equals(normalizedExisting)) {
            return normalizedNext;
        }
        return normalizedExisting + "\n\n" + normalizedNext;
    }

    private void appendParseStatus(IdeaProjectAnalysis analysis) {
        if (analysis.getResolvedDatasourceConfig() != null && analysis.getResolvedDatasourceConfig().isComplete()) {
            appendLog("识别成功: 已识别项目数据源");
        }
        if (!analysis.getApplicationModuleNames().isEmpty()) {
            appendLog("识别成功: 已识别应用模块 " + analysis.getApplicationModuleNames());
        }
        if (analysis.getServiceConfig() != null && analysis.getServiceConfig().hasInferredBaseUrl()) {
            appendLog("识别成功: 已推断 Base URL = " + analysis.getServiceConfig().getInferredBaseUrl());
        }
        if (analysis.getSchemaReadResult() != null && analysis.getSchemaReadResult().getSnapshot() != null) {
            appendLog("识别成功: 已读取数据库结构，表 "
                + analysis.getSchemaReadResult().getSnapshot().getTables().size() + " 个");
        }
        if (analysis.getServiceConfig() != null) {
            for (String warning : analysis.getServiceConfig().getWarnings()) {
                appendLog(toUiParseWarning(warning));
            }
        }
        if (analysis.getSchemaReadResult() != null) {
            for (String warning : analysis.getSchemaReadResult().getWarnings()) {
                appendLog(toUiParseWarning(warning));
            }
        }
    }

    private int countControllers(EndpointTree endpointTree) {
        if (endpointTree == null) {
            return 0;
        }
        int count = 0;
        for (ApiPackageNode packageNode : endpointTree.getPackages()) {
            count += packageNode.getControllers().size();
        }
        return count;
    }

    private int countModules(ApiAnalysisResult apiAnalysisResult) {
        if (apiAnalysisResult == null) {
            return 0;
        }
        Set<String> modules = new LinkedHashSet<String>();
        for (ApiEndpoint endpoint : apiAnalysisResult.getEndpoints()) {
            modules.add(safeNodeName(endpoint.getModuleName(), "<default-module>"));
        }
        return modules.size();
    }

    private Map<String, Map<String, Map<String, List<ApiEndpoint>>>> groupEndpointsByModule(ApiAnalysisResult apiAnalysisResult) {
        return groupEndpointsByModule(apiAnalysisResult == null ? Collections.<ApiEndpoint>emptyList() : apiAnalysisResult.getEndpoints());
    }

    private Map<String, Map<String, Map<String, List<ApiEndpoint>>>> groupEndpointsByModule(List<ApiEndpoint> endpointsInput) {
        Map<String, Map<String, Map<String, List<ApiEndpoint>>>> modules = new LinkedHashMap<String, Map<String, Map<String, List<ApiEndpoint>>>>();
        if (endpointsInput == null) {
            return modules;
        }
        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>(endpointsInput);
        Collections.sort(endpoints, new Comparator<ApiEndpoint>() {
            @Override
            public int compare(ApiEndpoint left, ApiEndpoint right) {
                int moduleCompare = safeNodeName(left.getModuleName(), "<default-module>").compareTo(safeNodeName(right.getModuleName(), "<default-module>"));
                if (moduleCompare != 0) {
                    return moduleCompare;
                }
                int packageCompare = safeNodeName(left.getPackageName(), "<default>").compareTo(safeNodeName(right.getPackageName(), "<default>"));
                if (packageCompare != 0) {
                    return packageCompare;
                }
                int controllerCompare = safeNodeName(left.getControllerClass(), "<unknown>").compareTo(safeNodeName(right.getControllerClass(), "<unknown>"));
                if (controllerCompare != 0) {
                    return controllerCompare;
                }
                int pathCompare = left.getPath().compareTo(right.getPath());
                if (pathCompare != 0) {
                    return pathCompare;
                }
                return left.getMethodName().compareTo(right.getMethodName());
            }
        });

        for (ApiEndpoint endpoint : endpoints) {
            if (!isVisibleByModuleFilter(endpoint)) {
                continue;
            }
            String moduleName = safeNodeName(endpoint.getModuleName(), "<default-module>");
            String packageName = safeNodeName(endpoint.getPackageName(), "<default>");
            String controllerName = safeNodeName(endpoint.getControllerClass(), "<unknown>");

            Map<String, Map<String, List<ApiEndpoint>>> packages = modules.get(moduleName);
            if (packages == null) {
                packages = new LinkedHashMap<String, Map<String, List<ApiEndpoint>>>();
                modules.put(moduleName, packages);
            }

            Map<String, List<ApiEndpoint>> controllers = packages.get(packageName);
            if (controllers == null) {
                controllers = new LinkedHashMap<String, List<ApiEndpoint>>();
                packages.put(packageName, controllers);
            }

            List<ApiEndpoint> controllerEndpoints = controllers.get(controllerName);
            if (controllerEndpoints == null) {
                controllerEndpoints = new ArrayList<ApiEndpoint>();
                controllers.put(controllerName, controllerEndpoints);
            }
            controllerEndpoints.add(endpoint);
        }
        return modules;
    }

    private boolean isVisibleByModuleFilter(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return false;
        }
        ModuleFilterMode filterMode = (ModuleFilterMode) moduleFilterComboBox.getSelectedItem();
        if (filterMode != ModuleFilterMode.APPLICATION_MODULES) {
            return true;
        }
        if (latestAnalysis == null || latestAnalysis.getApplicationModuleNames().isEmpty()) {
            return true;
        }
        return latestAnalysis.getApplicationModuleNames().contains(endpoint.getModuleName());
    }

    private List<ApiEndpoint> filterEndpoints(ApiAnalysisResult apiAnalysisResult, String query) {
        if (apiAnalysisResult == null) {
            return Collections.emptyList();
        }
        String normalizedQuery = normalizeSearchText(query);
        List<ApiEndpoint> matches = new ArrayList<ApiEndpoint>();
        for (ApiEndpoint endpoint : apiAnalysisResult.getEndpoints()) {
            if (!isVisibleByModuleFilter(endpoint)) {
                continue;
            }
            if (!matchesEndpointResultFilter(endpoint)) {
                continue;
            }
            if (normalizedQuery.isEmpty() || matchesEndpointSearch(endpoint, normalizedQuery)) {
                matches.add(endpoint);
            }
        }
        return matches;
    }

    private boolean matchesEndpointResultFilter(ApiEndpoint endpoint) {
        if (endpoint == null || endpointResultFilterMode == null || endpointResultFilterMode == EndpointResultFilterMode.ALL) {
            return true;
        }
        EndpointResultState state = resultStateByEndpoint.get(endpoint.getEndpointId());
        EndpointAiTestStatus status = state == null ? EndpointAiTestStatus.NONE : state.aiTestStatus;
        boolean hasHttpResponse = state != null && state.responseStatusCode > 0;
        switch (endpointResultFilterMode) {
            case AI_SUCCESS:
                return status == EndpointAiTestStatus.SUCCESS;
            case AI_WARNING:
                return status == EndpointAiTestStatus.PARTIAL_SUCCESS;
            case AI_FAILED:
                return status == EndpointAiTestStatus.FAILED;
            case HTTP_ONLY:
                return hasHttpResponse;
            case NOT_RUN:
                return !hasHttpResponse && (status == null || status == EndpointAiTestStatus.NONE);
            case ALL:
            default:
                return true;
        }
    }

    private boolean matchesEndpointSearch(ApiEndpoint endpoint, String query) {
        if (endpoint == null || query.isEmpty()) {
            return false;
        }
        ControllerSwaggerMeta controllerSwaggerMeta = resolveControllerSwaggerMeta(endpoint);
        return containsSearchToken(endpoint.getPath(), query)
            || containsSearchToken(endpoint.getDisplayName(), query)
            || containsSearchToken(endpoint.getSwaggerSummary(), query)
            || containsSearchToken(endpoint.getSwaggerDescription(), query)
            || containsSearchToken(endpoint.getControllerClass(), query)
            || containsSearchToken(controllerSwaggerMeta.name, query)
            || containsSearchToken(controllerSwaggerMeta.description, query)
            || containsSearchToken(endpoint.getMethodName(), query)
            || containsSearchToken(endpoint.getHttpMethod() + " " + endpoint.getPath(), query);
    }

    private boolean containsSearchToken(String text, String query) {
        return normalizeSearchText(text).contains(query);
    }

    private String normalizeSearchText(String text) {
        return text == null ? "" : text.trim().toLowerCase();
    }

    private void restoreSelectedEndpoint(String endpointId) {
        if (isEmpty(endpointId)) {
            apiTree.clearSelection();
            return;
        }
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) apiTree.getModel().getRoot();
        TreePath targetPath = findEndpointTreePath(root, endpointId);
        if (targetPath != null) {
            expandTreePath(targetPath.getParentPath());
            apiTree.setSelectionPath(targetPath);
            apiTree.scrollPathToVisible(targetPath);
            return;
        }
        apiTree.clearSelection();
    }

    private void expandTreePath(TreePath path) {
        TreePath currentPath = path;
        while (currentPath != null) {
            apiTree.expandPath(currentPath);
            currentPath = currentPath.getParentPath();
        }
    }

    private TreePath findEndpointTreePath(DefaultMutableTreeNode node, String endpointId) {
        if (node == null || isEmpty(endpointId)) {
            return null;
        }
        Object userObject = node.getUserObject();
        if (userObject instanceof ApiEndpoint) {
            ApiEndpoint endpoint = (ApiEndpoint) userObject;
            if (endpointId.equals(endpoint.getEndpointId())) {
                return new TreePath(node.getPath());
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            TreePath childPath = findEndpointTreePath((DefaultMutableTreeNode) node.getChildAt(i), endpointId);
            if (childPath != null) {
                return childPath;
            }
        }
        return null;
    }

    private String safeNodeName(String value, String fallback) {
        return isEmpty(value) ? fallback : value.trim();
    }

    private ControllerTreeItem createControllerTreeItem(String controllerName, List<ApiEndpoint> endpoints) {
        ApiEndpoint sample = endpoints == null || endpoints.isEmpty() ? null : endpoints.get(0);
        ControllerSwaggerMeta swaggerMeta = resolveControllerSwaggerMeta(sample);
        return new ControllerTreeItem(
            safeNodeName(controllerName, "<controller>"),
            swaggerMeta.name,
            swaggerMeta.description,
            sample == null ? "" : sample.getSourceFile(),
            endpoints == null ? 0 : endpoints.size()
        );
    }

    private ControllerSwaggerMeta resolveControllerSwaggerMeta(ApiEndpoint endpoint) {
        if (endpoint == null || isEmpty(endpoint.getSourceFile())) {
            return new ControllerSwaggerMeta("", "");
        }
        String sourceFile = endpoint.getSourceFile();
        String cached = controllerSwaggerNameCache.get(sourceFile);
        String descriptionCacheKey = sourceFile + "#description";
        String cachedDescription = controllerSwaggerNameCache.get(descriptionCacheKey);
        if (cached != null && cachedDescription != null) {
            return new ControllerSwaggerMeta(cached, cachedDescription);
        }
        String resolvedName = "";
        String resolvedDescription = "";
        try {
            String source = Files.readString(Paths.get(sourceFile));
            resolvedName = firstRegexGroup(source, TAG_NAME_PATTERN);
            if (isEmpty(resolvedName)) {
                resolvedName = firstRegexGroup(source, API_TAGS_PATTERN);
            }
            resolvedDescription = firstRegexGroup(source, TAG_DESCRIPTION_PATTERN);
        } catch (Exception ignored) {
            resolvedName = "";
            resolvedDescription = "";
        }
        controllerSwaggerNameCache.put(sourceFile, resolvedName == null ? "" : resolvedName);
        controllerSwaggerNameCache.put(descriptionCacheKey, resolvedDescription == null ? "" : resolvedDescription);
        return new ControllerSwaggerMeta(resolvedName, resolvedDescription);
    }

    private String firstRegexGroup(String text, Pattern pattern) {
        if (isEmpty(text) || pattern == null) {
            return "";
        }
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private void navigateFromTreePath(TreePath path) {
        if (path == null) {
            return;
        }
        Object userObject = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (userObject instanceof ApiEndpoint) {
            navigateToEndpoint((ApiEndpoint) userObject);
            return;
        }
        if (userObject instanceof ControllerTreeItem) {
            navigateToSource(((ControllerTreeItem) userObject).sourceFile, "class " + ((ControllerTreeItem) userObject).name, "class ");
        }
    }

    private void navigateToEndpoint(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return;
        }
        if (!navigateToSource(endpoint.getSourceFile(), endpoint.getMethodName() + "(", "class " + endpoint.getControllerClass())) {
            setStatus(PluginStatus.SOURCE_NAVIGATION_FAILED);
        }
    }

    private boolean navigateToSource(String sourceFile, String primaryNeedle, String fallbackNeedle) {
        if (isEmpty(sourceFile)) {
            return false;
        }
        try {
            Path path = Paths.get(sourceFile);
            if (!Files.exists(path)) {
                return false;
            }
            VirtualFile virtualFile = LocalFileSystem.getInstance().findFileByPath(sourceFile);
            if (virtualFile == null) {
                return false;
            }
            String source = Files.readString(path);
            int offset = findSourceOffset(source, primaryNeedle, fallbackNeedle);
            new OpenFileDescriptor(project, virtualFile, Math.max(offset, 0)).navigate(true);
            return true;
        } catch (Exception exception) {
            IDEA_LOG.warn("源码定位失败: " + sourceFile, exception);
            return false;
        }
    }

    private int findSourceOffset(String source, String primaryNeedle, String fallbackNeedle) {
        if (isEmpty(source)) {
            return 0;
        }
        if (!isEmpty(primaryNeedle)) {
            int index = source.indexOf(primaryNeedle);
            if (index >= 0) {
                return index;
            }
        }
        if (!isEmpty(fallbackNeedle)) {
            int index = source.indexOf(fallbackNeedle);
            if (index >= 0) {
                return index;
            }
        }
        return 0;
    }

    private String toUiAgentMessage(String category, String message) {
        if (isEmpty(message)) {
            return null;
        }
        if ("agent".equals(category)) {
            return "AI: " + message;
        }
        if ("tool".equals(category)) {
            return "工具: " + message;
        }
        if ("finding".equals(category)) {
            return "发现: " + message;
        }
        if ("http".equals(category)) {
            return "HTTP: " + message;
        }
        if ("sql".equals(category)) {
            return "SQL: 已执行只读查询";
        }
        return null;
    }

    private String trimForLog(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, maxLength) + "...(已截断)";
    }

    private String toUiParseWarning(String warning) {
        if (isEmpty(warning)) {
            return "提示: 详细告警已写入 IDEA 日志";
        }
        if (warning.contains("读取数据库结构失败")) {
            return "提示: 项目数据源已识别，但数据库结构读取失败，已降级为仅分析项目。详细原因见 IDEA 日志";
        }
        if (warning.contains("未找到可用的完整项目数据源配置")) {
            return "提示: 未识别到完整项目数据源，当前仅分析项目代码";
        }
        if (warning.contains("没有可用于分析的完整自定义 JDBC 配置")) {
            return "提示: 当前未提供完整 JDBC 配置";
        }
        if (warning.contains("Base URL 推断失败")) {
            return "提示: Base URL 推断失败，请手动填写。详细原因见 IDEA 日志";
        }
        if (warning.contains("未解析占位符")) {
            return "提示: 服务配置存在未解析占位符，Base URL 可能需要手动确认";
        }
        return "提示: " + warning;
    }

    private void applyInferredBaseUrl(IdeaProjectAnalysis analysis) {
        if (analysis == null || analysis.getServiceConfig() == null) {
            inferredBaseUrlLabel.setText("推断值: 未识别");
            inferredBaseUrlLabel.setForeground(Color.GRAY);
            return;
        }
        IdeaServiceConfig serviceConfig = analysis.getServiceConfig();
        String inferredBaseUrl = serviceConfig.getInferredBaseUrl();
        if (isEmpty(inferredBaseUrl)) {
            inferredBaseUrlLabel.setText("推断值: 未推断成功");
            inferredBaseUrlLabel.setForeground(Color.GRAY);
            return;
        }
        StringBuilder label = new StringBuilder("推断值: ").append(inferredBaseUrl);
        if (!isEmpty(serviceConfig.getSourceSummary())) {
            label.append("  [").append(serviceConfig.getSourceSummary()).append(']');
        }
        inferredBaseUrlLabel.setText(label.toString());
        inferredBaseUrlLabel.setForeground(new Color(0x2E7D32));

        String currentBaseUrl = baseUrlField.getText().trim();
        if (isEmpty(currentBaseUrl) || DEFAULT_BASE_URL.equals(currentBaseUrl) || currentBaseUrl.equals(lastSuggestedBaseUrl)) {
            loadingSettings = true;
            try {
                baseUrlField.setText(inferredBaseUrl);
            } finally {
                loadingSettings = false;
            }
            lastSuggestedBaseUrl = inferredBaseUrl;
            persistSettings();
        } else {
            lastSuggestedBaseUrl = inferredBaseUrl;
        }
    }

    private void applyResolvedDatasource(IdeaProjectAnalysis analysis) {
        if (analysis == null || analysis.getResolvedDatasourceConfig() == null) {
            return;
        }
        com.aitest.plugin.core.model.DatasourceConfig datasourceConfig = analysis.getResolvedDatasourceConfig();
        if (!datasourceConfig.isComplete()) {
            return;
        }
        loadingSettings = true;
        try {
            jdbcUrlField.setText(nonEmpty(datasourceConfig.getUrl(), ""));
            usernameField.setText(nonEmpty(datasourceConfig.getUsername(), ""));
            passwordField.setText(nonEmpty(datasourceConfig.getPassword(), ""));
            driverClassField.setText(nonEmpty(datasourceConfig.getDriverClassName(), ""));
        } finally {
            loadingSettings = false;
        }
        persistSettings();
    }

    private void setStatus(final String text, final PluginStatus.Level level) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                statusLabel.setText(text);
                statusLabel.setForeground(resolveStatusColor(level));
            }
        });
    }

    private void setStatus(PluginStatus status) {
        if (status == null) {
            return;
        }
        setStatus(status, "");
    }

    private void setStatus(PluginStatus status, String detail) {
        if (status == null) {
            return;
        }
        setStatus(status.formatMessage(detail), status.level());
    }

    private void updateServiceState(final PluginStatus status, final String text) {
        updateServiceState(status == PluginStatus.SERVICE_STATUS_RUNNING, status, text);
    }

    private void updateServiceState(final boolean available, final PluginStatus status, final String text) {
        PluginStatus resolved = status == null ? PluginStatus.SERVICE_STATUS_UNKNOWN : status;
        if (available) {
            serviceStatusTracker.markAvailable(baseUrlField.getText().trim(), resolved, text);
            return;
        }
        serviceStatusTracker.markUnavailable(resolved, text);
    }

    private String buildServiceIndicatorText(ServiceStatusTracker.Snapshot snapshot,
                                             boolean baseUrlConfigured,
                                             boolean matchesBaseUrl) {
        if (snapshot == null) {
            return PluginStatus.SERVICE_STATUS_UNKNOWN.displayMessage();
        }
        if (snapshot.isAvailable() && baseUrlConfigured && !matchesBaseUrl) {
            String address = snapshot.getHost();
            if (snapshot.getPort() > 0) {
                address = address.isEmpty() ? String.valueOf(snapshot.getPort()) : address + ":" + snapshot.getPort();
            }
            return address.isEmpty()
                ? "已检测到服务运行，当前 Base URL 未匹配"
                : "已检测到服务运行 (" + address + ")，当前 Base URL 未匹配";
        }
        return nonEmpty(snapshot.getIndicatorText(), snapshot.getStatus().displayMessage());
    }

    private Color resolveServiceIndicatorColor(ServiceStatusTracker.Snapshot snapshot,
                                               boolean baseUrlConfigured,
                                               boolean matchesBaseUrl) {
        if (snapshot != null && snapshot.isAvailable() && (!baseUrlConfigured || matchesBaseUrl)) {
            return SERVICE_RUNNING_COLOR;
        }
        PluginStatus.Level level = snapshot == null ? PluginStatus.Level.WARN : snapshot.getStatus().level();
        if (level == PluginStatus.Level.ERROR) {
            return SERVICE_STOPPED_COLOR;
        }
        return SERVICE_WARNING_COLOR;
    }

    private Color resolveStatusColor(PluginStatus.Level level) {
        if (level == null || level == PluginStatus.Level.INFO) {
            return null;
        }
        if (level == PluginStatus.Level.WARN) {
            return STATUS_WARN_COLOR;
        }
        return STATUS_ERROR_COLOR;
    }

    private synchronized long beginOperation(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return -1L;
        }
        return beginOperation(endpoint.getEndpointId());
    }

    private synchronized long beginOperation(String operationId) {
        if (isEmpty(operationId) || activeOperationEndpointId != null) {
            return -1L;
        }
        activeOperationEndpointId = operationId;
        activeOperationRunId = ++operationSequence;
        endpointRunWatermarks.put(activeOperationEndpointId, Long.valueOf(activeOperationRunId));
        activeOperationIndicator = null;
        activeOperationStopRequested = false;
        activeOperationThread = null;
        return activeOperationRunId;
    }

    private synchronized boolean isEndpointRunCurrent(String endpointId, long runId) {
        if (isEmpty(endpointId) || runId <= 0L) {
            return false;
        }
        Long watermark = endpointRunWatermarks.get(endpointId);
        return watermark != null && watermark.longValue() == runId;
    }

    private synchronized boolean isActiveOperation(String endpointId, long runId) {
        return !isEmpty(endpointId)
            && endpointId.equals(activeOperationEndpointId)
            && runId > 0L
            && runId == activeOperationRunId;
    }

    private synchronized void attachOperationIndicator(String endpointId, long runId, ProgressIndicator indicator) {
        if (!isActiveOperation(endpointId, runId)) {
            if (indicator != null) {
                indicator.cancel();
            }
            return;
        }
        activeOperationIndicator = indicator;
        activeOperationThread = Thread.currentThread();
        if (activeOperationStopRequested) {
            if (indicator != null) {
                indicator.cancel();
            }
            activeOperationThread.interrupt();
        }
    }

    private synchronized void finishOperation(String endpointId, long runId) {
        if (!isActiveOperation(endpointId, runId)) {
            return;
        }
        activeOperationEndpointId = null;
        activeOperationRunId = 0L;
        activeOperationIndicator = null;
        activeOperationStopRequested = false;
        activeOperationThread = null;
    }

    private synchronized boolean isOperationStopRequested(String endpointId, long runId) {
        return !isEmpty(endpointId)
            && endpointId.equals(activeOperationEndpointId)
            && runId > 0L
            && runId == activeOperationRunId
            && activeOperationStopRequested;
    }

    private boolean completeStoppedOperation(String endpointId, long runId, String message) {
        if (!isOperationStopRequested(endpointId, runId)) {
            return false;
        }
        finishOperation(endpointId, runId);
        if (!isEmpty(message)) {
            appendEndpointLog(endpointId, message);
        }
        apiTree.repaint();
        updateEndpointActionButtons(true);
        setStatus(PluginStatus.CANCELLED);
        return true;
    }

    private void appendOperationLog(String operationId, String text) {
        if (isEmpty(operationId) || isEmpty(text)) {
            return;
        }
        if (operationId.startsWith("@module-")) {
            appendModuleTestLog(text);
            return;
        }
        appendEndpointLog(operationId, text);
    }

    private void stopActiveOperation() {
        final String endpointId;
        final long runId;
        final ProgressIndicator indicator;
        final Thread operationThread;
        final boolean alreadyStopping;
        synchronized (this) {
            endpointId = activeOperationEndpointId;
            runId = activeOperationRunId;
            indicator = activeOperationIndicator;
            operationThread = activeOperationThread;
            if (isEmpty(endpointId) || runId <= 0L) {
                return;
            }
            alreadyStopping = activeOperationStopRequested;
            if (!alreadyStopping) {
                activeOperationStopRequested = true;
                endpointRunWatermarks.put(endpointId, Long.valueOf(++operationSequence));
            }
        }
        if (indicator != null) {
            indicator.cancel();
        }
        if (operationThread != null) {
            operationThread.interrupt();
        }
        if (!alreadyStopping) {
            appendOperationLog(endpointId, "已发送停止请求，等待当前步骤结束");
        }
        apiTree.repaint();
        updateEndpointActionButtons(true);
        setStatus(PluginStatus.ENDPOINT_OPERATION_STOPPING);
    }

    private void updateEndpointActionButtons(final boolean applyAvailabilityState) {
        endpointActionsAvailable = applyAvailabilityState;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                boolean enabled = endpointActionsAvailable && selectedEndpoint != null && serviceAvailable;
                if (enabled && activeOperationEndpointId != null) {
                    enabled = false;
                }
                startTestButton.setEnabled(enabled);
                sendRequestButton.setEnabled(enabled);
                stopTestButton.setEnabled(activeOperationEndpointId != null);
                boolean aiDraftEnabled = selectedEndpoint != null
                    && latestAnalysis != null
                    && activeOperationEndpointId == null
                    && !aiDraftGenerationRunning;
                aiQueryDraftButton.setEnabled(aiDraftEnabled);
                aiBodyDraftButton.setEnabled(aiDraftEnabled);
                updateModuleTestActionButtons();
            }
        });
    }

    private String safeMessage(Throwable throwable) {
        return throwable.getClass().getSimpleName() + ": "
            + (throwable.getMessage() == null ? "<无详细信息>" : throwable.getMessage());
    }

    private String nonEmpty(String value, String fallback) {
        return isEmpty(value) ? fallback : value.trim();
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private void installPersistenceListeners() {
        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                handleSettingsDocumentChanged(event);
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                handleSettingsDocumentChanged(event);
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                handleSettingsDocumentChanged(event);
            }
        };
        jdbcUrlField.getDocument().addDocumentListener(listener);
        usernameField.getDocument().addDocumentListener(listener);
        passwordField.getDocument().addDocumentListener(listener);
        driverClassField.getDocument().addDocumentListener(listener);
        baseUrlField.getDocument().addDocumentListener(listener);
        globalHeadersArea.getDocument().addDocumentListener(listener);
        aiBaseUrlField.getDocument().addDocumentListener(listener);
        aiApiKeyField.getDocument().addDocumentListener(listener);
        aiModelField.getDocument().addDocumentListener(listener);
    }

    private void applySavedSettings() {
        if (settingsService == null) {
            return;
        }
        applySettingsSnapshot(settingsService.snapshot());
    }

    private void applySettingsSnapshot(PluginSettingsService.PluginSettingsSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        Map<String, String> previousGlobalHeaders = new LinkedHashMap<String, String>(lastKnownGlobalHeaders);
        loadingSettings = true;
        try {
            modeComboBox.setSelectedItem(resolveSavedAnalysisMode(snapshot.getAnalysisMode()));
            jdbcUrlField.setText(snapshot.getJdbcUrl());
            usernameField.setText(snapshot.getJdbcUsername());
            passwordField.setText(snapshot.getJdbcPassword());
            driverClassField.setText(snapshot.getJdbcDriver());
            baseUrlField.setText(snapshot.getBaseUrl());
            globalHeadersArea.setText(normalizeGlobalHeaders(snapshot.getGlobalHeaders()));
            aiBaseUrlField.setText(snapshot.getAiBaseUrl());
            aiApiKeyField.setText(snapshot.getAiApiKey());
            aiModelField.setText(snapshot.getAiModel());
        } finally {
            loadingSettings = false;
        }
        syncRequestDraftsWithGlobalHeaders(previousGlobalHeaders, currentGlobalHeaders());
    }

    private void persistSettings() {
        if (loadingSettings || settingsService == null) {
            return;
        }
        settingsService.update(currentSettingsSnapshot());
    }

    private void handleSettingsDocumentChanged(DocumentEvent event) {
        persistSettings();
        applyTrackedServiceSnapshot(serviceStatusTracker.getSnapshot());
        if (!loadingSettings && event != null && event.getDocument() == globalHeadersArea.getDocument()) {
            syncRequestDraftsWithGlobalHeaders(lastKnownGlobalHeaders, currentGlobalHeaders());
        }
    }

    private void refreshSelectedEndpointHeadersFromGlobalHeaders() {
        if (loadingRequestDraft || selectedEndpoint == null) {
            return;
        }
        requestDraftsByEndpoint.put(selectedEndpoint.getEndpointId(), toStoredRequestEditorState(captureRequestEditorState(null)));
        loadRequestDraft(selectedEndpoint);
    }

    private void syncRequestDraftsWithGlobalHeaders(Map<String, String> previousGlobalHeaders,
                                                    Map<String, String> nextGlobalHeaders) {
        Map<String, String> oldHeaders = copyHeaderMap(previousGlobalHeaders);
        Map<String, String> newHeaders = copyHeaderMap(nextGlobalHeaders);
        if (oldHeaders.equals(newHeaders)) {
            lastKnownGlobalHeaders = newHeaders;
            return;
        }

        if (requestDraftSaveTimer.isRunning()) {
            requestDraftSaveTimer.stop();
        }
        pendingRequestDraftFields.clear();

        if (selectedEndpoint != null && !loadingRequestDraft) {
            RequestEditorState selectedState = captureRequestEditorState(null);
            selectedState.headerRows = normalizeHeaderRowsForGlobalChange(selectedState.headerRows, oldHeaders, newHeaders);
            requestDraftsByEndpoint.put(selectedEndpoint.getEndpointId(), toStoredRequestEditorState(selectedState));
        }

        for (Map.Entry<String, RequestEditorState> entry : requestDraftsByEndpoint.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            if (selectedEndpoint != null && entry.getKey().equals(selectedEndpoint.getEndpointId())) {
                continue;
            }
            RequestEditorState state = copyRequestEditorState(entry.getValue());
            state.headerRows = normalizeHeaderRowsForGlobalChange(state.headerRows, oldHeaders, newHeaders);
            entry.setValue(toStoredRequestEditorState(state));
        }

        lastKnownGlobalHeaders = newHeaders;
        if (selectedEndpoint != null && !loadingRequestDraft) {
            loadRequestDraft(selectedEndpoint);
        }
    }

    private Map<String, String> copyHeaderMap(Map<String, String> headers) {
        LinkedHashMap<String, String> copy = new LinkedHashMap<String, String>();
        if (headers == null) {
            return copy;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry == null || isEmpty(entry.getKey())) {
                continue;
            }
            copy.put(entry.getKey().trim(), nonEmpty(entry.getValue(), ""));
        }
        return copy;
    }

    private List<RequestKeyValueRow> normalizeHeaderRowsForGlobalChange(List<RequestKeyValueRow> rows,
                                                                        Map<String, String> previousGlobalHeaders,
                                                                        Map<String, String> nextGlobalHeaders) {
        List<RequestKeyValueRow> normalized = new ArrayList<RequestKeyValueRow>();
        if (rows == null) {
            return normalized;
        }
        for (RequestKeyValueRow row : rows) {
            if (row == null || isEmpty(row.key)) {
                continue;
            }
            String key = row.key.trim();
            String value = nonEmpty(row.value, "");
            String previousValue = previousGlobalHeaders.get(key);
            String nextValue = nextGlobalHeaders.get(key);
            if (previousGlobalHeaders.containsKey(key)
                && Objects.equals(value, nonEmpty(previousValue, ""))) {
                continue;
            }
            if (nextGlobalHeaders.containsKey(key)
                && Objects.equals(value, nonEmpty(nextValue, ""))) {
                continue;
            }
            RequestKeyValueRow copy = row.copy();
            copy.key = key;
            copy.value = value;
            normalized.add(copy);
        }
        return normalized;
    }

    private String normalizeGlobalHeaders(String value) {
        if (LEGACY_DEFAULT_GLOBAL_HEADERS.equals(value == null ? "" : value.trim())) {
            return DEFAULT_GLOBAL_HEADERS;
        }
        return value == null ? "" : value;
    }

    private PluginSettingsService.PluginSettingsSnapshot currentSettingsSnapshot() {
        PluginSettingsService.PluginSettingsSnapshot persisted = settingsService == null
            ? null
            : settingsService.snapshot();
        return new PluginSettingsService.PluginSettingsSnapshot(
            ((IdeaAnalysisMode) modeComboBox.getSelectedItem()).name(),
            jdbcUrlField.getText(),
            usernameField.getText(),
            new String(passwordField.getPassword()),
            driverClassField.getText(),
            baseUrlField.getText(),
            globalHeadersArea.getText(),
            aiBaseUrlField.getText(),
            new String(aiApiKeyField.getPassword()),
            aiModelField.getText(),
            persisted == null ? 10_000 : persisted.getAiConnectTimeoutMillis(),
            persisted == null ? 60_000 : persisted.getAiReadTimeoutMillis(),
            persisted == null ? 12 : persisted.getAiMaxSteps(),
            persisted == null ? 3 : persisted.getAiMaxSqlQueries(),
            persisted == null ? 3 : persisted.getAiMaxHttpRequests(),
            persisted == null ? 8 : persisted.getAiMaxSourceReads(),
            persisted == null ? 8 * 1024 : persisted.getAiMaxSourceResponseBytes(),
            persisted == null ? 30 : persisted.getAiRequestsPerMinute(),
            persisted == null ? 2 : persisted.getAiMaxRetries(),
            persisted == null ? 1500 : persisted.getAiRetryBackoffMillis(),
            persisted == null ? 10_000 : persisted.getManualHttpConnectTimeoutMillis(),
            persisted == null ? 60_000 : persisted.getManualHttpReadTimeoutMillis(),
            persisted == null ? 3_000 : persisted.getPrecheckTcpTimeoutMillis(),
            persisted == null ? 3_000 : persisted.getPrecheckHttpTimeoutMillis(),
            persisted == null ? 7 : persisted.getSchemaCacheTtlDays(),
            persisted == null || persisted.isSchemaMarkdownExportEnabled()
        );
    }

    private IdeaAnalysisMode resolveSavedAnalysisMode(String savedMode) {
        if (isEmpty(savedMode)) {
            return IdeaAnalysisMode.AUTO_PROJECT_DATASOURCE;
        }
        if ("PROJECT_ONLY".equals(savedMode) || "DETECTED_DATASOURCE".equals(savedMode)) {
            return IdeaAnalysisMode.AUTO_PROJECT_DATASOURCE;
        }
        for (IdeaAnalysisMode mode : IdeaAnalysisMode.values()) {
            if (mode.name().equals(savedMode)) {
                return mode;
            }
        }
        return IdeaAnalysisMode.AUTO_PROJECT_DATASOURCE;
    }

    private final class ApiTreeCellRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree,
                                                      Object value,
                                                      boolean selected,
                                                      boolean expanded,
                                                      boolean leaf,
                                                      int row,
                                                      boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
            setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
            Object userObject = value instanceof DefaultMutableTreeNode
                ? ((DefaultMutableTreeNode) value).getUserObject()
                : null;
            String primaryColor = selected ? colorToHex(getTextSelectionColor()) : colorToHex(getTextNonSelectionColor());
            String secondaryColor = selected ? colorToHex(getTextSelectionColor()) : "#70757f";
            String tertiaryColor = selected ? colorToHex(getTextSelectionColor()) : "#8c9199";
            if (userObject instanceof ApiEndpoint) {
                setIcon(AllIcons.Nodes.Method);
                ApiEndpoint endpoint = (ApiEndpoint) userObject;
                String statusBadge = buildEndpointStatusBadge(endpoint, selected);
                setText("<html><table cellpadding='0' cellspacing='0' width='100%'>"
                    + "<tr>"
                    + "<td>"
                    + methodBadgeHtml(endpoint.getHttpMethod(), selected)
                    + "&nbsp;"
                    + "<span style='font-weight:bold'>"
                    + escapeHtml(nonEmpty(endpoint.getPath(), "/"))
                    + "</span>"
                    + "</td>"
                    + "<td align='right'>"
                    + statusBadge
                    + "</td>"
                    + "</tr>"
                    + "<tr><td colspan='2'>"
                    + "<span style='color:" + secondaryColor + "'>"
                    + escapeHtml(endpointSecondaryText(endpoint))
                    + "</span>"
                    + "</td></tr>"
                    + "</table></html>");
                setToolTipText(buildEndpointTreeTooltip(endpoint));
            } else if (userObject instanceof ControllerTreeItem) {
                setIcon(AllIcons.Nodes.Class);
                ControllerTreeItem controller = (ControllerTreeItem) userObject;
                setText("<html><div style='line-height:1.35'>"
                    + "<span style='color:" + primaryColor + ";font-weight:bold'>"
                    + escapeHtml(nonEmpty(controller.name, "<controller>"))
                    + "</span>"
                    + "<span style='color:" + tertiaryColor + ";font-size:90%'>  ·  "
                    + controller.endpointCount + " 个接口"
                    + "</span><br/>"
                    + "<span style='color:" + tertiaryColor + ";font-size:90%'>"
                    + escapeHtml(nonEmpty(controller.swaggerName, nonEmpty(controller.swaggerDescription, "")))
                    + "</span>"
                    + "</div></html>");
                setToolTipText(nonEmpty(controller.sourceFile, controller.name));
            } else if (userObject instanceof PackageTreeItem) {
                setIcon(AllIcons.Nodes.Package);
                PackageTreeItem packageItem = (PackageTreeItem) userObject;
                setText("<html><div style='line-height:1.2'>"
                    + "<span style='color:" + tertiaryColor + ";font-size:90%'>"
                    + escapeHtml(nonEmpty(packageItem.name, "<package>"))
                    + "</span>"
                    + "</div></html>");
                setToolTipText(nonEmpty(packageItem.name, "<package>"));
            } else if (userObject instanceof ModuleTreeItem) {
                setIcon(AllIcons.Nodes.Module);
                ModuleTreeItem moduleItem = (ModuleTreeItem) userObject;
                setText("<html><div style='line-height:1.2'>"
                    + "<span style='color:" + secondaryColor + ";font-weight:bold;font-size:90%'>"
                    + escapeHtml(nonEmpty(moduleItem.name, "<module>"))
                    + "</span>"
                    + "</div></html>");
                setToolTipText(nonEmpty(moduleItem.name, "<module>"));
            } else {
                setToolTipText(null);
            }
            return this;
        }
    }

    private String methodBadgeHtml(String httpMethod, boolean selected) {
        String method = escapeHtml(nonEmpty(httpMethod, "GET"));
        Color selectionColor = UIManager.getColor("Tree.selectionForeground");
        String color = selected && selectionColor != null ? colorToHex(selectionColor) : httpMethodColor(httpMethod);
        return "<span style='font-size:85%;font-weight:bold;color:" + color + "'>[" + method + "]</span>";
    }

    private String buildEndpointTreeTooltip(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return null;
        }
        StringBuilder builder = new StringBuilder("<html>");
        builder.append(escapeHtml(nonEmpty(endpoint.getHttpMethod(), "GET")))
            .append(" ")
            .append(escapeHtml(nonEmpty(endpoint.getPath(), "/")));
        if (!isEmpty(endpoint.getDisplayName())) {
            builder.append("<br/>").append(escapeHtml(endpoint.getDisplayName()));
        }
        builder.append("<br/>")
            .append(escapeHtml(nonEmpty(endpoint.getControllerClass(), "<controller>")))
            .append("#")
            .append(escapeHtml(nonEmpty(endpoint.getMethodName(), "<method>")));
        if (!isEmpty(endpoint.getSourceFile())) {
            builder.append("<br/>").append(escapeHtml(endpoint.getSourceFile()));
        }
        builder.append("</html>");
        return builder.toString();
    }

    private String buildEndpointStatusBadge(ApiEndpoint endpoint, boolean selected) {
        if (endpoint == null) {
            return "";
        }
        if (endpoint.getEndpointId().equals(activeOperationEndpointId) && activeOperationRunId > 0L) {
            boolean stopping = activeOperationStopRequested;
            String color = colorToHex(stopping ? STATUS_WARN_COLOR : resolveInfoColor());
            return "<span style='color:" + color + ";font-size:85%;font-weight:bold'>"
                + (stopping ? "停止中" : "运行中")
                + "</span>";
        }
        EndpointResultState state = resultStateByEndpoint.get(endpoint.getEndpointId());
        if (state != null && state.aiTestStatus == EndpointAiTestStatus.NONE && state.responseStatusCode > 0) {
            String color = colorToHex(resolveHttpSummaryColor(state));
            return "<span style='color:" + color + ";font-size:85%;font-weight:bold'>HTTP "
                + state.responseStatusCode + "</span>";
        }
        EndpointAiTestStatus status = state == null ? EndpointAiTestStatus.NONE : state.aiTestStatus;
        if (status == null || status == EndpointAiTestStatus.NONE) {
            return "";
        }
        return "<span style='color:" + status.color + ";font-size:85%;font-weight:bold'>"
            + escapeHtml(endpointStatusLabel(status))
            + "</span>";
    }

    private String endpointStatusLabel(EndpointAiTestStatus status) {
        if (status == null) {
            return "";
        }
        switch (status) {
            case SUCCESS:
                return "通过";
            case PARTIAL_SUCCESS:
                return "告警";
            case FAILED:
                return "失败";
            case NONE:
            default:
                return "";
        }
    }

    private EndpointAiTestStatus resolveAiTestStatus(EndpointTestReport report) {
        if (report == null) {
            return EndpointAiTestStatus.FAILED;
        }
        if (report.getFindings() == null || report.getFindings().isEmpty()) {
            return EndpointAiTestStatus.SUCCESS;
        }
        for (AgentFinding finding : report.getFindings()) {
            String severity = nonEmpty(finding.getSeverity(), "INFO").trim().toUpperCase();
            if ("ERROR".equals(severity) || "WARN".equals(severity)) {
                return EndpointAiTestStatus.PARTIAL_SUCCESS;
            }
        }
        return EndpointAiTestStatus.SUCCESS;
    }

    private String endpointSecondaryText(ApiEndpoint endpoint) {
        if (endpoint == null) {
            return "";
        }
        if (!isEmpty(endpoint.getSwaggerSummary())) {
            return endpoint.getSwaggerSummary();
        }
        if (!isEmpty(endpoint.getDisplayName())) {
            String displayName = endpoint.getDisplayName().trim();
            String defaultDisplayName = nonEmpty(endpoint.getHttpMethod(), "GET") + " " + nonEmpty(endpoint.getPath(), "/");
            if (!displayName.equals(defaultDisplayName)) {
                return displayName;
            }
        }
        if (!isEmpty(endpoint.getSwaggerDescription())) {
            return endpoint.getSwaggerDescription();
        }
        return endpoint.getControllerClass() + "#" + endpoint.getMethodName();
    }

    private String colorToHex(Color color) {
        if (color == null) {
            return "#666666";
        }
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    private Color parseHtmlColor(String color) {
        if (isEmpty(color)) {
            return resolveInfoColor();
        }
        try {
            return Color.decode(color.trim());
        } catch (NumberFormatException ignore) {
            return resolveInfoColor();
        }
    }

    private String httpMethodColor(String method) {
        if ("POST".equalsIgnoreCase(method)) {
            return "#EF6C00";
        }
        if ("PUT".equalsIgnoreCase(method)) {
            return "#1565C0";
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            return "#C62828";
        }
        if ("PATCH".equalsIgnoreCase(method)) {
            return "#6A1B9A";
        }
        return "#2E7D32";
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;");
    }

    private final class SettingsDialog extends DialogWrapper {
        private final JTabbedPane settingsTabs;
        private final SimpleColoredComponent[] settingsTabLabels;
        private final JComboBox<IdeaAnalysisMode> analysisModeField;
        private final JTextField baseUrlValueField;
        private final KeyValueTableEditor globalHeadersValueEditor;
        private final JTextField aiBaseUrlValueField;
        private final JPasswordField aiApiKeyValueField;
        private final JTextField aiModelValueField;
        private final JTextField aiConnectTimeoutField;
        private final JTextField aiReadTimeoutField;
        private final JTextField aiMaxStepsField;
        private final JTextField aiMaxSqlQueriesField;
        private final JTextField aiMaxHttpRequestsField;
        private final JTextField aiMaxSourceReadsField;
        private final JTextField aiMaxSourceResponseBytesField;
        private final JTextField aiRequestsPerMinuteField;
        private final JTextField aiMaxRetriesField;
        private final JTextField aiRetryBackoffMillisField;
        private final JTextField jdbcUrlValueField;
        private final JTextField jdbcUsernameValueField;
        private final JPasswordField jdbcPasswordValueField;
        private final JTextField jdbcDriverValueField;
        private final JTextField manualHttpConnectTimeoutField;
        private final JTextField manualHttpReadTimeoutField;
        private final JTextField precheckTcpTimeoutField;
        private final JTextField precheckHttpTimeoutField;
        private final JTextField schemaCacheTtlDaysField;
        private final JCheckBox schemaMarkdownExportCheckBox;
        private final JButton clearAllCacheButton;

        private SettingsDialog() {
            super(project);
            settingsTabs = new JTabbedPane();
            settingsTabLabels = new SimpleColoredComponent[4];
            PluginSettingsService.PluginSettingsSnapshot snapshot = currentSettingsSnapshot();
            analysisModeField = new JComboBox<IdeaAnalysisMode>(IdeaAnalysisMode.values());
            baseUrlValueField = new JTextField(snapshot.getBaseUrl());
            globalHeadersValueEditor = new KeyValueTableEditor();
            aiBaseUrlValueField = new JTextField(snapshot.getAiBaseUrl());
            aiApiKeyValueField = new JPasswordField(snapshot.getAiApiKey());
            aiModelValueField = new JTextField(snapshot.getAiModel());
            aiConnectTimeoutField = new JTextField(String.valueOf(snapshot.getAiConnectTimeoutMillis()));
            aiReadTimeoutField = new JTextField(String.valueOf(snapshot.getAiReadTimeoutMillis()));
            aiMaxStepsField = new JTextField(String.valueOf(snapshot.getAiMaxSteps()));
            aiMaxSqlQueriesField = new JTextField(String.valueOf(snapshot.getAiMaxSqlQueries()));
            aiMaxHttpRequestsField = new JTextField(String.valueOf(snapshot.getAiMaxHttpRequests()));
            aiMaxSourceReadsField = new JTextField(String.valueOf(snapshot.getAiMaxSourceReads()));
            aiMaxSourceResponseBytesField = new JTextField(String.valueOf(snapshot.getAiMaxSourceResponseBytes()));
            aiRequestsPerMinuteField = new JTextField(String.valueOf(snapshot.getAiRequestsPerMinute()));
            aiMaxRetriesField = new JTextField(String.valueOf(snapshot.getAiMaxRetries()));
            aiRetryBackoffMillisField = new JTextField(String.valueOf(snapshot.getAiRetryBackoffMillis()));
            jdbcUrlValueField = new JTextField(snapshot.getJdbcUrl());
            jdbcUsernameValueField = new JTextField(snapshot.getJdbcUsername());
            jdbcPasswordValueField = new JPasswordField(snapshot.getJdbcPassword());
            jdbcDriverValueField = new JTextField(snapshot.getJdbcDriver());
            manualHttpConnectTimeoutField = new JTextField(String.valueOf(snapshot.getManualHttpConnectTimeoutMillis()));
            manualHttpReadTimeoutField = new JTextField(String.valueOf(snapshot.getManualHttpReadTimeoutMillis()));
            precheckTcpTimeoutField = new JTextField(String.valueOf(snapshot.getPrecheckTcpTimeoutMillis()));
            precheckHttpTimeoutField = new JTextField(String.valueOf(snapshot.getPrecheckHttpTimeoutMillis()));
            schemaCacheTtlDaysField = new JTextField(String.valueOf(snapshot.getSchemaCacheTtlDays()));
            schemaMarkdownExportCheckBox = new JCheckBox("导出数据库结构 Markdown", snapshot.isSchemaMarkdownExportEnabled());
            clearAllCacheButton = new JButton("清除所有缓存");

            analysisModeField.setSelectedItem(resolveSavedAnalysisMode(snapshot.getAnalysisMode()));
            globalHeadersValueEditor.setPlaceholder("# 无");
            globalHeadersValueEditor.setText(nonEmpty(snapshot.getGlobalHeaders(), "# 无"));
            configureActionButton(clearAllCacheButton, false);
            clearAllCacheButton.setMargin(new Insets(4, 12, 4, 12));
            styleSettingsFormComponent(inferredBaseUrlLabel);
            styleSettingsFormComponent(schemaMarkdownExportCheckBox);

            setTitle("AI 测试设置");
            init();
            updateJdbcFieldState();
            analysisModeField.addActionListener(event -> updateJdbcFieldState());
            clearAllCacheButton.addActionListener(event -> clearAllCachesWithConfirm());
        }

        @Override
        protected JComponent createCenterPanel() {
            settingsTabs.removeAll();
            settingsTabs.addTab("请求", buildRequestSettingsPanel());
            settingsTabs.addTab("AI", buildAiSettingsPanel());
            settingsTabs.addTab("JDBC", buildJdbcSettingsPanel());
            settingsTabs.addTab("运行与维护", buildRuntimeSettingsPanel());
            settingsTabs.setPreferredSize(new Dimension(720, 440));
            settingsTabs.setOpaque(false);
            settingsTabs.setFont(settingsTabs.getFont().deriveFont(Font.PLAIN, 12f));
            installSettingsTabComponents();
            updateSettingsTabPresentation();
            settingsTabs.addChangeListener(event -> updateSettingsTabPresentation());
            return settingsTabs;
        }

        private void installSettingsTabComponents() {
            String[] titles = new String[] {"请求", "AI", "JDBC", "运行与维护"};
            javax.swing.Icon[] icons = new javax.swing.Icon[] {
                AllIcons.Toolwindows.ToolWindowMessages,
                AllIcons.Actions.IntentionBulb,
                AllIcons.Nodes.DataTables,
                AllIcons.General.GearPlain
            };
            for (int i = 0; i < titles.length && i < settingsTabs.getTabCount(); i++) {
                SimpleColoredComponent label = new SimpleColoredComponent();
                label.setOpaque(false);
                label.setIpad(new Insets(0, 0, 0, 0));
                label.setMyBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
                label.setIcon(icons[i]);
                label.setIconTextGap(6);
                label.setFont(settingsTabs.getFont());
                settingsTabLabels[i] = label;
                settingsTabs.setTabComponentAt(i, label);
            }
        }

        private void updateSettingsTabPresentation() {
            int selectedIndex = settingsTabs.getSelectedIndex();
            Color selectedColor = UIManager.getColor("TabbedPane.selectedForeground");
            if (selectedColor == null) {
                selectedColor = UIManager.getColor("Label.foreground");
            }
            Color normalColor = UIManager.getColor("TabbedPane.foreground");
            if (normalColor == null) {
                normalColor = UIManager.getColor("Label.disabledForeground");
            }
            String[] titles = new String[] {"请求", "AI", "JDBC", "运行与维护"};
            int maxHeight = 0;
            for (int i = 0; i < settingsTabLabels.length; i++) {
                SimpleColoredComponent label = settingsTabLabels[i];
                if (label == null) {
                    continue;
                }
                label.clear();
                label.setFont(settingsTabs.getFont());
                label.append(titles[i], new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, i == selectedIndex ? selectedColor : normalColor));
                maxHeight = Math.max(maxHeight, label.getPreferredSize().height);
            }
            int tabHeight = Math.max(22, maxHeight);
            for (SimpleColoredComponent label : settingsTabLabels) {
                if (label == null) {
                    continue;
                }
                Dimension preferred = label.getPreferredSize();
                label.setPreferredSize(new Dimension(preferred.width, tabHeight));
                label.revalidate();
            }
        }

        private JComponent buildRequestSettingsPanel() {
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(6, 6, 6, 6);
            constraints.anchor = GridBagConstraints.WEST;
            constraints.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            addRow(panel, constraints, row++, "分析模式", analysisModeField);
            addRow(panel, constraints, row++, "Base URL", baseUrlValueField);
            addRow(panel, constraints, row++, "推断值", inferredBaseUrlLabel);
            addAreaRow(panel, constraints, row++, "全局 Header", globalHeadersValueEditor.getComponent());

            constraints.gridx = 0;
            constraints.gridy = row;
            constraints.gridwidth = 2;
            constraints.weightx = 1.0d;
            panel.add(createSettingsHintLabel("这里配置手工发送和 AI 测试共用的请求基础信息。"), constraints);
            addSettingsBottomFiller(panel, constraints, row + 1);
            return buildSectionPanel("请求设置", "统一配置解析、Base URL 与全局 Header", null, panel);
        }

        private JComponent buildAiSettingsPanel() {
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(6, 6, 6, 6);
            constraints.anchor = GridBagConstraints.WEST;
            constraints.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            addRow(panel, constraints, row++, "AI Base URL", aiBaseUrlValueField);
            addRow(panel, constraints, row++, "AI API Key", aiApiKeyValueField);
            addRow(panel, constraints, row++, "AI Model", aiModelValueField);
            addRow(panel, constraints, row++, "AI 连接超时(ms)", aiConnectTimeoutField);
            addRow(panel, constraints, row++, "AI 读取超时(ms)", aiReadTimeoutField);
            addRow(panel, constraints, row++, "AI 最大轮数", aiMaxStepsField);
            addRow(panel, constraints, row++, "AI 最大 SQL 次数", aiMaxSqlQueriesField);
            addRow(panel, constraints, row++, "AI 最大 HTTP 次数", aiMaxHttpRequestsField);
            addRow(panel, constraints, row++, "AI 最大源码次数", aiMaxSourceReadsField);
            addRow(panel, constraints, row++, "AI 源码上限(byte)", aiMaxSourceResponseBytesField);
            addRow(panel, constraints, row++, "AI RPM", aiRequestsPerMinuteField);
            addRow(panel, constraints, row++, "AI 重试次数", aiMaxRetriesField);
            addRow(panel, constraints, row++, "AI 退避基线(ms)", aiRetryBackoffMillisField);

            constraints.gridx = 0;
            constraints.gridy = row++;
            constraints.gridwidth = 2;
            panel.add(buildSettingsActionRow(testAiButton), constraints);

            constraints.gridx = 0;
            constraints.gridy = row;
            constraints.gridwidth = 2;
            constraints.weightx = 1.0d;
            panel.add(createSettingsHintLabel("默认值: AI 12轮 / SQL 3次 / HTTP 3次 / RPM 30 / 重试 2次 / 退避 1500ms。"), constraints);
            addSettingsBottomFiller(panel, constraints, row + 1);
            return buildSectionPanel("AI 设置", "限制 AI 执行预算与连接超时，保持稳定和可控", null, panel);
        }

        private JComponent buildJdbcSettingsPanel() {
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(6, 6, 6, 6);
            constraints.anchor = GridBagConstraints.WEST;
            constraints.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            addRow(panel, constraints, row++, "JDBC URL", jdbcUrlValueField);
            addRow(panel, constraints, row++, "用户名", jdbcUsernameValueField);
            addRow(panel, constraints, row++, "密码", jdbcPasswordValueField);
            addRow(panel, constraints, row++, "驱动类", jdbcDriverValueField);

            constraints.gridx = 0;
            constraints.gridy = row++;
            constraints.gridwidth = 2;
            panel.add(buildSettingsActionRow(testJdbcButton), constraints);

            constraints.gridx = 0;
            constraints.gridy = row;
            constraints.gridwidth = 2;
            constraints.weightx = 1.0d;
            panel.add(createSettingsHintLabel("仅在分析模式为“自定义 JDBC”时，上述连接信息会生效。"), constraints);
            addSettingsBottomFiller(panel, constraints, row + 1);
            return buildSectionPanel("JDBC 设置", "为自定义 JDBC 分析模式提供连接与驱动信息", null, panel);
        }

        private JComponent buildRuntimeSettingsPanel() {
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(6, 6, 6, 6);
            constraints.anchor = GridBagConstraints.WEST;
            constraints.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            addRow(panel, constraints, row++, "手工请求连接超时(ms)", manualHttpConnectTimeoutField);
            addRow(panel, constraints, row++, "手工请求读取超时(ms)", manualHttpReadTimeoutField);
            addRow(panel, constraints, row++, "预检 TCP 超时(ms)", precheckTcpTimeoutField);
            addRow(panel, constraints, row++, "预检 HTTP 超时(ms)", precheckHttpTimeoutField);
            addRow(panel, constraints, row++, "缓存 TTL(天)", schemaCacheTtlDaysField);

            constraints.gridx = 0;
            constraints.gridy = row++;
            constraints.gridwidth = 2;
            panel.add(schemaMarkdownExportCheckBox, constraints);

            constraints.gridx = 0;
            constraints.gridy = row++;
            constraints.gridwidth = 2;
            panel.add(buildSettingsActionRow(clearLogButton, clearAllCacheButton), constraints);

            constraints.gridx = 0;
            constraints.gridy = row;
            constraints.gridwidth = 2;
            constraints.weightx = 1.0d;
            panel.add(createSettingsHintLabel("运行超时、日志与缓存维护统一放在这里。"), constraints);
            addSettingsBottomFiller(panel, constraints, row + 1);
            return buildSectionPanel("运行与维护", "调整超时、缓存策略与日志维护操作", null, panel);
        }

        private JComponent buildSettingsActionRow(JButton... buttons) {
            JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            panel.setOpaque(false);
            if (buttons != null) {
                for (JButton button : buttons) {
                    if (button != null) {
                        panel.add(button);
                    }
                }
            }
            return panel;
        }

        private JComponent createSettingsHintLabel(String text) {
            JLabel label = new JLabel(text);
            label.setForeground(UIManager.getColor("Label.disabledForeground"));
            label.setFont(label.getFont().deriveFont(Font.PLAIN, Math.max(11.0f, label.getFont().getSize2D() - 1.0f)));
            label.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            return label;
        }

        private void addSettingsBottomFiller(JPanel panel, GridBagConstraints constraints, int row) {
            constraints.gridx = 0;
            constraints.gridy = row;
            constraints.gridwidth = 2;
            constraints.weightx = 1.0d;
            constraints.weighty = 1.0d;
            constraints.fill = GridBagConstraints.BOTH;
            JPanel filler = new JPanel();
            filler.setOpaque(false);
            panel.add(filler, constraints);
            constraints.weighty = 0;
            constraints.fill = GridBagConstraints.HORIZONTAL;
        }

        private void clearAllCachesWithConfirm() {
            int option = Messages.showDialog(
                project,
                "将清除当前项目的全部数据库结构缓存和导出的 schema Markdown，是否继续？",
                "清除所有缓存",
                new String[] {"清除", "取消"},
                1,
                Messages.getWarningIcon()
            );
            if (option == 0) {
                clearAllSchemaCaches();
            }
        }

        private void updateJdbcFieldState() {
            boolean customJdbc = analysisModeField.getSelectedItem() == IdeaAnalysisMode.CUSTOM_JDBC;
            jdbcUrlValueField.setEnabled(customJdbc);
            jdbcUsernameValueField.setEnabled(customJdbc);
            jdbcPasswordValueField.setEnabled(customJdbc);
            jdbcDriverValueField.setEnabled(customJdbc);
        }

        private PluginSettingsService.PluginSettingsSnapshot toSnapshot() {
            return new PluginSettingsService.PluginSettingsSnapshot(
                ((IdeaAnalysisMode) analysisModeField.getSelectedItem()).name(),
                jdbcUrlValueField.getText(),
                jdbcUsernameValueField.getText(),
                new String(jdbcPasswordValueField.getPassword()),
                jdbcDriverValueField.getText(),
                baseUrlValueField.getText(),
                globalHeadersValueEditor.getText(),
                aiBaseUrlValueField.getText(),
                new String(aiApiKeyValueField.getPassword()),
                aiModelValueField.getText(),
                parsePositiveInt(aiConnectTimeoutField.getText(), 10_000),
                parsePositiveInt(aiReadTimeoutField.getText(), 60_000),
                parsePositiveInt(aiMaxStepsField.getText(), 12),
                parsePositiveInt(aiMaxSqlQueriesField.getText(), 3),
                parsePositiveInt(aiMaxHttpRequestsField.getText(), 3),
                parsePositiveInt(aiMaxSourceReadsField.getText(), 8),
                parsePositiveInt(aiMaxSourceResponseBytesField.getText(), 8 * 1024),
                parsePositiveInt(aiRequestsPerMinuteField.getText(), 30),
                parsePositiveInt(aiMaxRetriesField.getText(), 2),
                parsePositiveInt(aiRetryBackoffMillisField.getText(), 1500),
                parsePositiveInt(manualHttpConnectTimeoutField.getText(), 10_000),
                parsePositiveInt(manualHttpReadTimeoutField.getText(), 60_000),
                parsePositiveInt(precheckTcpTimeoutField.getText(), 3_000),
                parsePositiveInt(precheckHttpTimeoutField.getText(), 3_000),
                parsePositiveInt(schemaCacheTtlDaysField.getText(), 7),
                schemaMarkdownExportCheckBox.isSelected()
            );
        }

        private int parsePositiveInt(String text, int fallback) {
            try {
                int value = Integer.parseInt(text == null ? "" : text.trim());
                return value > 0 ? value : fallback;
            } catch (NumberFormatException exception) {
                return fallback;
            }
        }
    }

    private enum ModuleTestScopeMode {
        CURRENT_CONTROLLER("当前控制器"),
        CURRENT_MODULE("当前模块");

        private final String label;

        ModuleTestScopeMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum ModuleTestStepKind {
        IMPORT(10, "导入/上传", "优先准备导入型数据或批量上传前置步骤"),
        CREATE(20, "新增/创建", "先创建数据，再驱动后续修改、查询和删除"),
        UPDATE(30, "修改/状态流转", "在已有实体上做修改、提交、启停用等变更"),
        QUERY(40, "查询/校验", "读取详情、列表和分页，验证新增或修改结果"),
        EXPORT(50, "导出/下载", "在数据稳定后执行导出，便于与查询结果比对"),
        DELETE(60, "删除/清理", "最后做删除或清理，避免影响前面的验证"),
        OTHER(70, "其他", "无法可靠识别语义，放在最后并允许人工调整");

        private final int priority;
        private final String label;
        private final String description;

        ModuleTestStepKind(int priority, String label, String description) {
            this.priority = priority;
            this.label = label;
            this.description = description;
        }
    }

    private enum ModuleTestStepStatus {
        PENDING("待执行"),
        RUNNING("执行中"),
        PASSED("通过"),
        FAILED("失败"),
        SKIPPED("跳过");

        private final String label;

        ModuleTestStepStatus(String label) {
            this.label = label;
        }
    }

    private static final class ModuleTestSelectionContext {
        private final String moduleName;
        private final String controllerName;
        private final String controllerSourceFile;
        private final List<ApiEndpoint> moduleEndpoints;
        private final List<ApiEndpoint> controllerEndpoints;

        private ModuleTestSelectionContext(String moduleName,
                                           String controllerName,
                                           String controllerSourceFile,
                                           List<ApiEndpoint> moduleEndpoints,
                                           List<ApiEndpoint> controllerEndpoints) {
            this.moduleName = moduleName == null ? "" : moduleName;
            this.controllerName = controllerName == null ? "" : controllerName;
            this.controllerSourceFile = controllerSourceFile == null ? "" : controllerSourceFile;
            this.moduleEndpoints = moduleEndpoints == null ? Collections.<ApiEndpoint>emptyList() : Collections.unmodifiableList(new ArrayList<ApiEndpoint>(moduleEndpoints));
            this.controllerEndpoints = controllerEndpoints == null ? Collections.<ApiEndpoint>emptyList() : Collections.unmodifiableList(new ArrayList<ApiEndpoint>(controllerEndpoints));
        }

        private static ModuleTestSelectionContext empty() {
            return new ModuleTestSelectionContext("", "", "", Collections.<ApiEndpoint>emptyList(), Collections.<ApiEndpoint>emptyList());
        }
    }

    private static final class ModuleTestTarget {
        private final ModuleTestScopeMode scopeMode;
        private final String targetKey;
        private final String displayName;
        private final List<ApiEndpoint> endpoints;

        private ModuleTestTarget(ModuleTestScopeMode scopeMode, String targetKey, String displayName, List<ApiEndpoint> endpoints) {
            this.scopeMode = scopeMode == null ? ModuleTestScopeMode.CURRENT_CONTROLLER : scopeMode;
            this.targetKey = targetKey == null ? "" : targetKey;
            this.displayName = displayName == null ? "" : displayName;
            this.endpoints = endpoints == null ? Collections.<ApiEndpoint>emptyList() : Collections.unmodifiableList(new ArrayList<ApiEndpoint>(endpoints));
        }
    }

    private static final class ModuleTestStep {
        private int order;
        private final ApiEndpoint endpoint;
        private final ModuleTestStepKind kind;
        private final String reason;
        private String aiReason = "";
        private String manualBindingText = "";
        private String bindingSummary = "";
        private String outputSummary = "";
        private final Map<String, List<String>> producedValues = new LinkedHashMap<String, List<String>>();
        private boolean enabled = true;
        private ModuleTestStepStatus status = ModuleTestStepStatus.PENDING;
        private String executionSummary = "";

        private ModuleTestStep(int order, ApiEndpoint endpoint, ModuleTestStepKind kind, String reason) {
            this.order = order;
            this.endpoint = endpoint;
            this.kind = kind == null ? ModuleTestStepKind.OTHER : kind;
            this.reason = reason == null ? "" : reason;
        }
    }

    private static final class ModuleTestPlan {
        private final String targetKey;
        private final String displayName;
        private final List<ModuleTestStep> steps;

        private ModuleTestPlan(String targetKey, String displayName, List<ModuleTestStep> steps) {
            this.targetKey = targetKey == null ? "" : targetKey;
            this.displayName = displayName == null ? "" : displayName;
            this.steps = steps == null ? new ArrayList<ModuleTestStep>() : new ArrayList<ModuleTestStep>(steps);
        }

        private boolean hasEnabledSteps() {
            return enabledStepCount() > 0;
        }

        private int enabledStepCount() {
            int count = 0;
            for (ModuleTestStep step : steps) {
                if (step != null && step.enabled) {
                    count++;
                }
            }
            return count;
        }

        private boolean hasAiAdjustedStep() {
            for (ModuleTestStep step : steps) {
                if (step != null && step.aiReason != null && !step.aiReason.trim().isEmpty()) {
                    return true;
                }
            }
            return false;
        }
    }

    private final class ModuleTestPlanTableModel extends AbstractTableModel {
        private ModuleTestPlan plan;

        private void setPlan(ModuleTestPlan plan) {
            this.plan = plan;
            fireTableDataChanged();
        }

        private ModuleTestStep getStepAt(int row) {
            if (plan == null || row < 0 || row >= plan.steps.size()) {
                return null;
            }
            return plan.steps.get(row);
        }

        private int indexOf(ModuleTestStep step) {
            return plan == null || step == null ? -1 : plan.steps.indexOf(step);
        }

        @Override
        public int getRowCount() {
            return plan == null ? 0 : plan.steps.size();
        }

        @Override
        public int getColumnCount() {
            return 6;
        }

        @Override
        public String getColumnName(int column) {
            switch (column) {
                case 0:
                    return "执行";
                case 1:
                    return "#";
                case 2:
                    return "分类";
                case 3:
                    return "方法";
                case 4:
                    return "路径";
                case 5:
                    return "状态";
                default:
                    return "";
            }
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 0;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ModuleTestStep step = getStepAt(rowIndex);
            if (step == null) {
                return "";
            }
            switch (columnIndex) {
                case 0:
                    return Boolean.valueOf(step.enabled);
                case 1:
                    return String.valueOf(step.order);
                case 2:
                    return step.kind.label;
                case 3:
                    return nonEmpty(step.endpoint.getHttpMethod(), "GET");
                case 4:
                    return nonEmpty(step.endpoint.getPath(), "/");
                case 5:
                    return step.status.label;
                default:
                    return "";
            }
        }

        @Override
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            ModuleTestStep step = getStepAt(rowIndex);
            if (step == null || columnIndex != 0) {
                return;
            }
            step.enabled = Boolean.TRUE.equals(aValue);
            if (!step.enabled) {
                step.status = ModuleTestStepStatus.SKIPPED;
                step.executionSummary = "已手工禁用";
            } else if (step.status == ModuleTestStepStatus.SKIPPED && "已手工禁用".equals(step.executionSummary)) {
                step.status = ModuleTestStepStatus.PENDING;
                step.executionSummary = "";
            }
            fireTableRowsUpdated(rowIndex, rowIndex);
            refreshModuleTestPlanSummaryLabel();
            updateModuleTestStepDetail();
            updateModuleTestActionButtons();
        }
    }

    private final class ModulePlanTableTransferHandler extends TransferHandler {
        private final DataFlavor rowFlavor = new DataFlavor(Integer.class, "ModulePlanRow");

        @Override
        protected Transferable createTransferable(JComponent component) {
            if (!(component instanceof JTable) || activeOperationEndpointId != null) {
                return null;
            }
            int row = ((JTable) component).getSelectedRow();
            if (row < 0) {
                return null;
            }
            return new ModulePlanRowTransferable(rowFlavor, row);
        }

        @Override
        public int getSourceActions(JComponent component) {
            return MOVE;
        }

        @Override
        public boolean canImport(TransferSupport support) {
            if (activeOperationEndpointId != null || moduleTestPlan == null || moduleTestPlan.steps.isEmpty()) {
                return false;
            }
            if (!support.isDrop() || !support.isDataFlavorSupported(rowFlavor)) {
                return false;
            }
            JTable.DropLocation dropLocation = (JTable.DropLocation) support.getDropLocation();
            return dropLocation != null && dropLocation.getRow() >= 0;
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            try {
                Object value = support.getTransferable().getTransferData(rowFlavor);
                if (!(value instanceof Integer)) {
                    return false;
                }
                JTable.DropLocation dropLocation = (JTable.DropLocation) support.getDropLocation();
                return moveModuleTestStepTo(((Integer) value).intValue(), dropLocation.getRow());
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    private static final class ModulePlanRowTransferable implements Transferable {
        private final DataFlavor flavor;
        private final Integer row;

        private ModulePlanRowTransferable(DataFlavor flavor, int row) {
            this.flavor = flavor;
            this.row = Integer.valueOf(row);
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {flavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor queryFlavor) {
            return flavor.equals(queryFlavor);
        }

        @Override
        public Object getTransferData(DataFlavor queryFlavor) {
            return row;
        }
    }

    private static final class ModuleTestPlanAdjustment {
        private final List<String> orderedEndpointIds;
        private final Map<String, String> reasonByEndpointId;
        private final String summary;

        private ModuleTestPlanAdjustment(List<String> orderedEndpointIds,
                                         Map<String, String> reasonByEndpointId,
                                         String summary) {
            this.orderedEndpointIds = orderedEndpointIds == null ? Collections.<String>emptyList() : new ArrayList<String>(orderedEndpointIds);
            this.reasonByEndpointId = reasonByEndpointId == null ? Collections.<String, String>emptyMap() : new LinkedHashMap<String, String>(reasonByEndpointId);
            this.summary = summary == null ? "" : summary.trim();
        }
    }

    private static final class ModuleExecutionMemory {
        private final StringBuilder timeline = new StringBuilder();
        private final Map<String, String> relationHints = new LinkedHashMap<String, String>();
        private final Map<String, List<String>> sampleValues = new LinkedHashMap<String, List<String>>();
        private final Map<Integer, Map<String, List<String>>> stepOutputValuesByOrder = new LinkedHashMap<Integer, Map<String, List<String>>>();
        private final Map<String, List<String>> latestOutputValues = new LinkedHashMap<String, List<String>>();
    }

    private final class BindingApplicationResult {
        private final RequestEditorState state;
        private final List<String> entries = new ArrayList<String>();
        private String summary = "";

        private BindingApplicationResult(RequestEditorState state) {
            this.state = state == null ? new RequestEditorState() : state;
        }

        private void record(String mode, String targetField, String sourceField, String resolvedValue) {
            StringBuilder builder = new StringBuilder();
            builder.append("- ").append(nonEmpty(mode, "自动")).append(" ")
                .append(nonEmpty(targetField, "<unknown>"));
            if (!isEmpty(sourceField)) {
                builder.append(" <- ").append(sourceField);
            }
            builder.append(" = ").append(trimForLog(nonEmpty(resolvedValue, "<空>"), 120));
            entries.add(builder.toString());
            summary = joinEntries(entries);
        }

        private String joinEntries(List<String> values) {
            if (values == null || values.isEmpty()) {
                return "";
            }
            StringBuilder builder = new StringBuilder();
            for (String value : values) {
                if (isEmpty(value)) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append('\n');
                }
                builder.append(value);
            }
            return builder.toString().trim();
        }
    }

    private static final class ModuleTreeItem {
        private final String name;

        private ModuleTreeItem(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static final class PackageTreeItem {
        private final String name;

        private PackageTreeItem(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static final class ControllerTreeItem {
        private final String name;
        private final String swaggerName;
        private final String swaggerDescription;
        private final String sourceFile;
        private final int endpointCount;

        private ControllerTreeItem(String name, String swaggerName, String swaggerDescription, String sourceFile, int endpointCount) {
            this.name = name;
            this.swaggerName = swaggerName == null ? "" : swaggerName;
            this.swaggerDescription = swaggerDescription == null ? "" : swaggerDescription;
            this.sourceFile = sourceFile == null ? "" : sourceFile;
            this.endpointCount = Math.max(0, endpointCount);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static final class ControllerSwaggerMeta {
        private final String name;
        private final String description;

        private ControllerSwaggerMeta(String name, String description) {
            this.name = name == null ? "" : name;
            this.description = description == null ? "" : description;
        }
    }

    private static final class DatasourceTarget {
        private final com.aitest.plugin.core.model.DatasourceConfig datasourceConfig;

        private DatasourceTarget(com.aitest.plugin.core.model.DatasourceConfig datasourceConfig) {
            this.datasourceConfig = datasourceConfig;
        }
    }

    private static final class RequestDraftParseResult {
        private String method = "GET";
        private String path = "/";
        private final Map<String, String> pathParams = new LinkedHashMap<String, String>();
        private final Map<String, Object> queryParams = new LinkedHashMap<String, Object>();
        private final Map<String, String> headers = new LinkedHashMap<String, String>();
        private final Map<String, String> formData = new LinkedHashMap<String, String>();
        private final List<com.aitest.plugin.core.model.HttpMultipartFilePart> multipartFileParts =
            new ArrayList<com.aitest.plugin.core.model.HttpMultipartFilePart>();
        private final Map<String, String> formUrlEncoded = new LinkedHashMap<String, String>();
        private RequestBodyMode bodyMode = RequestBodyMode.NONE;
        private String multipartBoundary = "";
        private String body = "";
    }

    private static final class RequestEditorState {
        private String method = "GET";
        private String path = "";
        private List<RequestKeyValueRow> pathParamRows = new ArrayList<RequestKeyValueRow>();
        private List<RequestKeyValueRow> queryParamRows = new ArrayList<RequestKeyValueRow>();
        private List<RequestKeyValueRow> headerRows = new ArrayList<RequestKeyValueRow>();
        private List<RequestKeyValueRow> formDataRows = new ArrayList<RequestKeyValueRow>();
        private List<RequestKeyValueRow> formUrlEncodedRows = new ArrayList<RequestKeyValueRow>();
        private RequestBodyMode bodyMode = RequestBodyMode.JSON;
        private String jsonBodyText = "{}";
        private String xmlBodyText = "";
        private String rawBodyText = "";
        private boolean methodDirty;
        private boolean pathDirty;
        private boolean pathParamsDirty;
        private boolean queryParamsDirty;
        private boolean headersDirty;
        private boolean bodyDirty;
    }

    private static final class RequestKeyValueRow {
        private String key = "";
        private String value = "";
        private RequestValueType valueType = RequestValueType.TEXT;

        private RequestKeyValueRow copy() {
            RequestKeyValueRow copy = new RequestKeyValueRow();
            copy.key = key;
            copy.value = value;
            copy.valueType = valueType;
            return copy;
        }
    }

    private static final class PendingEndpointSelection {
        private final String sourceFile;
        private final String controllerClass;
        private final String methodName;

        private PendingEndpointSelection(String sourceFile, String controllerClass, String methodName) {
            this.sourceFile = sourceFile == null ? "" : sourceFile;
            this.controllerClass = controllerClass == null ? "" : controllerClass;
            this.methodName = methodName == null ? "" : methodName;
        }

        private boolean matches(ApiEndpoint endpoint) {
            if (endpoint == null) {
                return false;
            }
            if (!isBlank(sourceFile) && sourceFile.equals(endpoint.getSourceFile()) && methodName.equals(endpoint.getMethodName())) {
                return true;
            }
            return controllerClass.equals(endpoint.getControllerClass()) && methodName.equals(endpoint.getMethodName());
        }

        private boolean isBlank(String value) {
            return value == null || value.trim().isEmpty();
        }
    }

    private static final class LocalRequestValidation {
        private final List<String> warnings = new ArrayList<String>();
    }

    private interface EndpointResultUpdater {
        void update(EndpointResultState state);
    }

    private interface ContextMemoryUpdater {
        void update(EndpointContextMemory memory);
    }

    private static final class EndpointResultState {
        private long runId;
        private EndpointAiTestStatus aiTestStatus = EndpointAiTestStatus.NONE;
        private String responseText = EMPTY_RESPONSE_TEXT;
        private String responseSummaryText = "";
        private int responseStatusCode;
        private String responseContentType = "";
        private int responseSizeBytes;
        private boolean responseCopyEnabled;
        private boolean responseDownloadAvailable;
        private byte[] responseDownloadBytes = new byte[0];
        private String responseDownloadFileName = "";
        private String aiConclusionText = EMPTY_AI_TEXT;
        private String aiEvidenceText = EMPTY_AI_TEXT;
        private String aiSummaryText = "";
        private String sqlHistoryText = EMPTY_SQL_HISTORY_TEXT;
        private String logText = EMPTY_ENDPOINT_LOG_TEXT;
        private EndpointTestReport latestAiReport;
        private int selectedTabIndex;

        private static EndpointResultState empty() {
            return new EndpointResultState();
        }

        private EndpointResultState copy() {
            EndpointResultState copy = new EndpointResultState();
            copy.runId = runId;
            copy.aiTestStatus = aiTestStatus;
            copy.responseText = responseText;
            copy.responseSummaryText = responseSummaryText;
            copy.responseStatusCode = responseStatusCode;
            copy.responseContentType = responseContentType;
            copy.responseSizeBytes = responseSizeBytes;
            copy.responseCopyEnabled = responseCopyEnabled;
            copy.responseDownloadAvailable = responseDownloadAvailable;
            copy.responseDownloadBytes = responseDownloadBytes == null ? new byte[0] : responseDownloadBytes.clone();
            copy.responseDownloadFileName = responseDownloadFileName;
            copy.aiConclusionText = aiConclusionText;
            copy.aiEvidenceText = aiEvidenceText;
            copy.aiSummaryText = aiSummaryText;
            copy.sqlHistoryText = sqlHistoryText;
            copy.logText = logText;
            copy.latestAiReport = latestAiReport;
            copy.selectedTabIndex = selectedTabIndex;
            return copy;
        }
    }

    private static final class EndpointContextMemory {
        private String aiConclusion = "";
        private String aiEvidence = "";
        private String sqlSummary = "";
        private String httpSummary = "";
        private String schemaSummary = "";
        private String queryFieldDecisions = "";
        private String bodyFieldDecisions = "";
        private final Map<String, String> sourceSummaries = new LinkedHashMap<String, String>();
        private final Map<String, String> relationHints = new LinkedHashMap<String, String>();
        private final Map<String, List<String>> sampleValues = new LinkedHashMap<String, List<String>>();
        private EndpointTestReport lastAiReport;
        private long updatedAt;

        private EndpointContextMemory copy() {
            EndpointContextMemory copy = new EndpointContextMemory();
            copy.aiConclusion = aiConclusion;
            copy.aiEvidence = aiEvidence;
            copy.sqlSummary = sqlSummary;
            copy.httpSummary = httpSummary;
            copy.schemaSummary = schemaSummary;
            copy.queryFieldDecisions = queryFieldDecisions;
            copy.bodyFieldDecisions = bodyFieldDecisions;
            copy.sourceSummaries.putAll(sourceSummaries);
            copy.relationHints.putAll(relationHints);
            for (Map.Entry<String, List<String>> entry : sampleValues.entrySet()) {
                copy.sampleValues.put(entry.getKey(), new ArrayList<String>(entry.getValue()));
            }
            copy.lastAiReport = lastAiReport;
            copy.updatedAt = updatedAt;
            return copy;
        }

        private void touch() {
            updatedAt = System.currentTimeMillis();
        }

        private boolean isEmpty() {
            return isBlank(aiConclusion)
                && isBlank(aiEvidence)
                && isBlank(sqlSummary)
                && isBlank(httpSummary)
                && isBlank(schemaSummary)
                && isBlank(queryFieldDecisions)
                && isBlank(bodyFieldDecisions)
                && sourceSummaries.isEmpty()
                && relationHints.isEmpty()
                && sampleValues.isEmpty()
                && lastAiReport == null;
        }

        private boolean isBlank(String value) {
            return value == null || value.trim().isEmpty();
        }
    }

    private enum EndpointAiTestStatus {
        NONE("", ""),
        SUCCESS("#2E7D32", "\u25cf"),
        PARTIAL_SUCCESS("#F9A825", "\u25cf"),
        FAILED("#C62828", "\u25cf");

        private final String color;
        private final String symbol;

        EndpointAiTestStatus(String color, String symbol) {
            this.color = color;
            this.symbol = symbol;
        }
    }

    private static final class ResponseDisplay {
        private final String text;
        private final String summaryText;
        private final int statusCode;
        private final String contentType;
        private final int sizeBytes;
        private final boolean copyEnabled;
        private final boolean downloadAvailable;
        private final byte[] downloadBytes;
        private final String downloadFileName;

        private ResponseDisplay(String text,
                                String summaryText,
                                int statusCode,
                                String contentType,
                                int sizeBytes,
                                boolean copyEnabled,
                                boolean downloadAvailable,
                                byte[] downloadBytes,
                                String downloadFileName) {
            this.text = text == null ? "" : text;
            this.summaryText = summaryText == null ? "" : summaryText;
            this.statusCode = statusCode;
            this.contentType = contentType == null ? "" : contentType;
            this.sizeBytes = sizeBytes;
            this.copyEnabled = copyEnabled;
            this.downloadAvailable = downloadAvailable;
            this.downloadBytes = downloadBytes == null ? new byte[0] : downloadBytes.clone();
            this.downloadFileName = downloadFileName == null ? "" : downloadFileName;
        }
    }

    private enum ModuleFilterMode {
        APPLICATION_MODULES("应用模块"),
        ALL_MODULES("全部模块");

        private final String label;

        ModuleFilterMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum EndpointResultFilterMode {
        ALL("结果: 全部"),
        AI_SUCCESS("结果: AI 通过"),
        AI_WARNING("结果: AI 告警"),
        AI_FAILED("结果: AI 失败"),
        HTTP_ONLY("结果: 有 HTTP"),
        NOT_RUN("结果: 未执行");

        private final String label;

        EndpointResultFilterMode(String label) {
            this.label = label;
        }
    }

    private enum RequestEditorField {
        METHOD,
        PATH,
        PATH_PARAMS,
        QUERY_PARAMS,
        HEADERS,
        BODY
    }

    private enum AiDraftTarget {
        QUERY_PARAMS("参数"),
        REQUEST_BODY("请求体");

        private final String label;

        AiDraftTarget(String label) {
            this.label = label;
        }
    }

    private final class AiDraftAgentRunner {
        private final ApiEndpoint endpoint;
        private final AiAgentConfig aiConfig;
        private final AiDraftTarget target;
        private final OpenAiCompatibleClient aiClient;
        private final IdeaPsiSourceProvider sourceProvider;
        private final EndpointTestAgent.ReadonlyQueryExecutor sqlExecutor;
        private final com.aitest.plugin.core.model.SchemaSnapshot schemaSnapshot;
        private final com.aitest.plugin.core.model.DatasourceConfig datasourceConfig;
        private int sourceReadCount;
        private int sqlQueryCount;

        private AiDraftAgentRunner(ApiEndpoint endpoint, AiAgentConfig aiConfig, AiDraftTarget target) {
            this.endpoint = endpoint;
            this.aiConfig = aiConfig;
            this.target = target;
            this.aiClient = new OpenAiCompatibleClient(aiConfig, AiRateLimiterService.getInstance(project).getLimiter(aiConfig));
            this.sourceProvider = new IdeaPsiSourceProvider(project, Paths.get(project.getBasePath()));
            this.sqlExecutor = createReadonlyQueryExecutor();
            this.schemaSnapshot = latestAnalysis == null || latestAnalysis.getSchemaReadResult() == null
                ? null
                : latestAnalysis.getSchemaReadResult().getSnapshot();
            this.datasourceConfig = latestAnalysis == null ? null : latestAnalysis.getResolvedDatasourceConfig();
        }

        private String run() throws Exception {
            List<Map<String, Object>> messages = buildAiDraftMessages(endpoint, target);
            List<DraftTool> tools = buildTools();
            List<Map<String, Object>> toolDefinitions = buildToolDefinitions(tools);
            String finalContent = "";
            for (int step = 0; step < aiConfig.getMaxSteps(); step++) {
                int round = step + 1;
                log("agent", "调用 AI，第 " + round + " 轮");
                OpenAiCompatibleClient.CompletionResponse response = aiClient.completeWithToolDefinitions(messages, toolDefinitions);
                fileLogger.appendAi("DRAFT " + target.name() + " 阶段二：补充工具调用 ROUND " + round + " REQUEST\n" + response.getRequestJson());
                fileLogger.appendAi("DRAFT " + target.name() + " 阶段二：补充工具调用 ROUND " + round + " RESPONSE\n" + response.getRawResponseJson());
                appendEndpointLog(endpoint.getEndpointId(), "AI 草稿 第 " + round + " 轮响应已返回");
                if (!response.getToolCalls().isEmpty()) {
                    messages.add(assistantToolCallMessage(response.getToolCalls()));
                    for (OpenAiCompatibleClient.ToolCall toolCall : response.getToolCalls()) {
                        DraftTool tool = findTool(tools, toolCall.getName());
                        if (tool == null) {
                            throw new IllegalStateException("Unknown draft tool requested by model: " + toolCall.getName());
                        }
                        log("tool", "执行工具 " + toolCall.getName());
                        Object result;
                        try {
                            Map<String, Object> arguments = parseToolArguments(toolCall);
                            result = tool.execute(arguments);
                            rememberDraftToolContext(endpoint, toolCall.getName(), arguments, result);
                            fileLogger.appendAi("DRAFT " + target.name() + " 阶段二：补充工具调用 TOOL " + toolCall.getName() + " ARGS\n"
                                + toolCall.getArgumentsJson() + "\nRESULT\n"
                                + com.aitest.plugin.core.util.Jsons.stringify(result));
                            appendEndpointLog(endpoint.getEndpointId(), "工具执行完成: " + toolCall.getName());
                        } catch (Exception exception) {
                            result = toolError(toolCall.getName(), exception);
                            fileLogger.appendAi("DRAFT " + target.name() + " 阶段二：补充工具调用 TOOL " + toolCall.getName() + " ARGS\n"
                                + toolCall.getArgumentsJson() + "\nERROR\n"
                                + exception.getClass().getSimpleName() + ": " + safeMessage(exception));
                            appendEndpointLog(endpoint.getEndpointId(), "工具执行失败: " + toolCall.getName() + " -> " + safeMessage(exception));
                        }
                        messages.add(toolMessage(toolCall.getId(), com.aitest.plugin.core.util.Jsons.stringify(result)));
                    }
                    continue;
                }
                finalContent = response.getContent();
                if (!isEmpty(finalContent)) {
                    log("agent", "AI 已返回最终草稿");
                    fileLogger.appendAi("DRAFT " + target.name() + " 阶段三：最终草稿\n" + finalContent);
                    return finalContent;
                }
            }
            throw new IllegalStateException("AI 未在限制步数内输出最终草稿");
        }

        private Map<String, Object> parseToolArguments(OpenAiCompatibleClient.ToolCall toolCall) {
            String argumentsJson = toolCall == null ? "" : toolCall.getArgumentsJson();
            if (isEmpty(argumentsJson)) {
                return new LinkedHashMap<String, Object>();
            }
            try {
                return com.aitest.plugin.core.util.Jsons.asObject(
                    com.aitest.plugin.core.util.Jsons.parse(argumentsJson)
                );
            } catch (IllegalArgumentException strictFailure) {
                try {
                    Map<String, Object> parsed = com.aitest.plugin.core.util.Jsons.asObject(
                        com.aitest.plugin.core.util.Jsons.parseLenient(argumentsJson)
                    );
                    appendEndpointLog(endpoint.getEndpointId(), "工具参数已按宽松 JSON 模式解析: " + toolCall.getName());
                    return parsed;
                } catch (IllegalArgumentException ignored) {
                    throw new IllegalArgumentException("工具参数 JSON 解析失败: " + safeMessage(strictFailure));
                }
            }
        }

        private List<DraftTool> buildTools() {
            List<DraftTool> tools = new ArrayList<DraftTool>();
            tools.add(new DraftTool("get_endpoint_details", "获取当前选中接口的元数据、参数和 DTO 信息", schemaObject(new LinkedHashMap<String, Object>(), new ArrayList<String>())) {
                @Override
                Object execute(Map<String, Object> arguments) {
                    Map<String, Object> details = new LinkedHashMap<String, Object>();
                    details.put("displayName", endpoint.getDisplayName());
                    details.put("controller", endpoint.getControllerClass());
                    details.put("methodName", endpoint.getMethodName());
                    details.put("httpMethod", endpoint.getHttpMethod());
                    details.put("path", endpoint.getPath());
                    details.put("requestBodyType", endpoint.getRequestBodyType());
                    details.put("currentBodyMode", currentRequestBodyMode().label);
                    List<Map<String, Object>> parameters = new ArrayList<Map<String, Object>>();
                    for (EndpointParameter parameter : endpoint.getParameters()) {
                        Map<String, Object> parameterMap = new LinkedHashMap<String, Object>();
                        parameterMap.put("name", parameter.getName());
                        parameterMap.put("javaType", parameter.getJavaType());
                        parameterMap.put("location", parameter.getLocation().name());
                        parameterMap.put("required", parameter.isRequired());
                        parameters.add(parameterMap);
                    }
                    details.put("parameters", parameters);
                    DtoDefinition dtoDefinition = findDtoDefinition(endpoint.getRequestBodyType());
                    if (dtoDefinition != null) {
                        List<Map<String, Object>> dtoFields = new ArrayList<Map<String, Object>>();
                        for (DtoField field : dtoDefinition.getFields()) {
                            Map<String, Object> fieldMap = new LinkedHashMap<String, Object>();
                            fieldMap.put("name", field.getName());
                            fieldMap.put("javaType", field.getJavaType());
                            fieldMap.put("required", field.isRequired());
                            fieldMap.put("constraints", field.getConstraints());
                            dtoFields.add(fieldMap);
                        }
                        details.put("requestDtoFields", dtoFields);
                    }
                    return details;
                }
            });
            Map<String, Object> readSourceProps = new LinkedHashMap<String, Object>();
            readSourceProps.put("target", stringSchema("endpoint_method、endpoint_context、class、method、dto、call_chain、class_structure、mapper_xml"));
            readSourceProps.put("name", stringSchema("类名或 DTO 名称，支持简单类名和全限定类名"));
            readSourceProps.put("method", stringSchema("方法名"));
            tools.add(new DraftTool("read_source", "读取当前接口相关源码", schemaObject(readSourceProps, new ArrayList<String>())) {
                @Override
                Object execute(Map<String, Object> arguments) throws Exception {
                    if (sourceReadCount >= aiConfig.getMaxSourceReads()) {
                        return limitExceeded("source", "源码读取次数已达上限", aiConfig.getMaxSourceReads());
                    }
                    sourceReadCount++;
                    String targetType = com.aitest.plugin.core.util.Jsons.asString(arguments.get("target"));
                    String name = com.aitest.plugin.core.util.Jsons.asString(arguments.get("name"));
                    String methodName = com.aitest.plugin.core.util.Jsons.asString(arguments.get("method"));
                    if ("class".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readClass(name));
                    }
                    if ("method".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readMethod(isEmpty(name) ? endpoint.getControllerClass() : name,
                            isEmpty(methodName) ? endpoint.getMethodName() : methodName));
                    }
                    if ("dto".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readDto(isEmpty(name) ? endpoint.getRequestBodyType() : name,
                            latestAnalysis.getApiAnalysisResult(), 3));
                    }
                    if ("call_chain".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readCallChain(isEmpty(name) ? endpoint.getControllerClass() : name,
                            isEmpty(methodName) ? endpoint.getMethodName() : methodName, 2));
                    }
                    if ("class_structure".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readClassStructure(name));
                    }
                    if ("mapper_xml".equalsIgnoreCase(targetType)) {
                        return sourceResult(sourceProvider.readMapperXml(name));
                    }
                    if ("endpoint_context".equalsIgnoreCase(targetType)) {
                        return normalizeSourcesResult(sourceProvider.readEndpointContext(endpoint, latestAnalysis.getApiAnalysisResult(), 6, 2));
                    }
                    return sourceResult(sourceProvider.readEndpointMethod(endpoint));
                }
            });
            Map<String, Object> schemaProps = new LinkedHashMap<String, Object>();
            schemaProps.put("tableFilter", stringSchema("可选，按表名过滤"));
            tools.add(new DraftTool("list_schema", "查看数据库表结构摘要", schemaObject(schemaProps, new ArrayList<String>())) {
                @Override
                Object execute(Map<String, Object> arguments) {
                    if (schemaSnapshot == null) {
                        return mapOf("warning", "当前没有数据库结构可用");
                    }
                    String filter = com.aitest.plugin.core.util.Jsons.asString(arguments.get("tableFilter")).toLowerCase();
                    List<Map<String, Object>> tables = new ArrayList<Map<String, Object>>();
                    for (TableSchema table : schemaSnapshot.getTables()) {
                        if (!isEmpty(filter) && !table.getTableName().toLowerCase().contains(filter)) {
                            continue;
                        }
                        Map<String, Object> tableMap = new LinkedHashMap<String, Object>();
                        tableMap.put("tableName", table.getTableName());
                        List<Map<String, Object>> columns = new ArrayList<Map<String, Object>>();
                        for (SchemaColumn column : table.getColumns()) {
                            Map<String, Object> columnMap = new LinkedHashMap<String, Object>();
                            columnMap.put("name", column.getName());
                            columnMap.put("type", column.getDatabaseTypeName());
                            columnMap.put("nullable", column.isNullable());
                            columns.add(columnMap);
                        }
                        tableMap.put("columns", columns);
                        tables.add(tableMap);
                    }
                    return mapOf("tables", tables);
                }
            });
            Map<String, Object> sqlProps = new LinkedHashMap<String, Object>();
            sqlProps.put("sql", stringSchema("只允许 SELECT/WITH"));
            tools.add(new DraftTool("query_db_readonly", "执行只读 SQL 查询，禁止任何写操作", schemaObject(sqlProps, Arrays.asList("sql"))) {
                @Override
                Object execute(Map<String, Object> arguments) throws Exception {
                    if (datasourceConfig == null || !datasourceConfig.isComplete()) {
                        return mapOf("warning", "当前没有数据库连接");
                    }
                    if (sqlQueryCount >= aiConfig.getMaxSqlQueries()) {
                        return limitExceeded("sql", "SQL 查询次数已达上限", aiConfig.getMaxSqlQueries());
                    }
                    sqlQueryCount++;
                    ReadonlySqlResult result = sqlExecutor.execute(
                        datasourceConfig,
                        new ReadonlySqlRequest(com.aitest.plugin.core.util.Jsons.asString(arguments.get("sql")), 20)
                    );
                    return mapOf("columns", result.getColumns(), "rows", result.getRows(), "truncated", result.isTruncated());
                }
            });
            return tools;
        }

        private DraftTool findTool(List<DraftTool> tools, String name) {
            for (DraftTool tool : tools) {
                if (tool.name.equals(name)) {
                    return tool;
                }
            }
            return null;
        }

        private List<Map<String, Object>> buildToolDefinitions(List<DraftTool> tools) {
            List<Map<String, Object>> definitions = new ArrayList<Map<String, Object>>();
            for (DraftTool tool : tools) {
                Map<String, Object> function = new LinkedHashMap<String, Object>();
                function.put("name", tool.name);
                function.put("description", tool.description);
                function.put("parameters", tool.parametersSchema);
                Map<String, Object> wrapper = new LinkedHashMap<String, Object>();
                wrapper.put("type", "function");
                wrapper.put("function", function);
                definitions.add(wrapper);
            }
            return definitions;
        }

        private Map<String, Object> assistantToolCallMessage(List<OpenAiCompatibleClient.ToolCall> toolCalls) {
            Map<String, Object> message = new LinkedHashMap<String, Object>();
            message.put("role", "assistant");
            message.put("content", null);
            List<Map<String, Object>> toolCallEntries = new ArrayList<Map<String, Object>>();
            for (OpenAiCompatibleClient.ToolCall toolCall : toolCalls) {
                Map<String, Object> function = new LinkedHashMap<String, Object>();
                function.put("name", toolCall.getName());
                function.put("arguments", toolCall.getArgumentsJson());
                Map<String, Object> entry = new LinkedHashMap<String, Object>();
                entry.put("id", toolCall.getId());
                entry.put("type", "function");
                entry.put("function", function);
                toolCallEntries.add(entry);
            }
            message.put("tool_calls", toolCallEntries);
            return message;
        }

        private Map<String, Object> toolMessage(String toolCallId, String content) {
            Map<String, Object> message = new LinkedHashMap<String, Object>();
            message.put("role", "tool");
            message.put("tool_call_id", toolCallId);
            message.put("content", content);
            return message;
        }

        private Map<String, Object> limitExceeded(String toolType, String message, int limit) {
            return mapOf("error", message, "limitExceeded", true, "toolType", toolType, "limit", limit);
        }

        private Map<String, Object> toolError(String toolName, Exception exception) {
            return mapOf(
                "error", exception.getClass().getSimpleName() + ": " + safeMessage(exception),
                "toolType", toolName
            );
        }

        private Map<String, Object> sourceResult(String source) {
            String normalized = truncateDraftSource(source);
            Map<String, Object> result = mapOf("source", normalized);
            if (!normalized.equals(source == null ? "" : source.trim())) {
                result.put("truncated", true);
            }
            return result;
        }

        private Map<String, Object> normalizeSourcesResult(Map<String, String> sources) {
            Map<String, String> normalizedSources = new LinkedHashMap<String, String>();
            boolean truncated = false;
            for (Map.Entry<String, String> entry : sources.entrySet()) {
                String normalized = truncateDraftSource(entry.getValue());
                normalizedSources.put(entry.getKey(), normalized);
                if (!normalized.equals(entry.getValue() == null ? "" : entry.getValue().trim())) {
                    truncated = true;
                }
            }
            Map<String, Object> result = mapOf("sources", normalizedSources);
            if (truncated) {
                result.put("truncated", true);
            }
            return result;
        }

        private String truncateDraftSource(String source) {
            String normalized = source == null ? "" : source.trim();
            int maxBytes = aiConfig.getMaxSourceResponseBytes();
            if (maxBytes <= 0 || normalized.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
                return normalized;
            }
            String suffix = "\n[内容已截断]";
            int allowedChars = Math.max(0, normalized.length() - suffix.length());
            String candidate = normalized.substring(0, allowedChars) + suffix;
            while (allowedChars > 0 && candidate.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
                allowedChars--;
                candidate = normalized.substring(0, allowedChars) + suffix;
            }
            return candidate;
        }

        private Map<String, Object> schemaObject(Map<String, Object> properties, List<String> required) {
            Map<String, Object> schema = new LinkedHashMap<String, Object>();
            schema.put("type", "object");
            schema.put("properties", properties);
            if (required != null && !required.isEmpty()) {
                schema.put("required", required);
            }
            return schema;
        }

        private Map<String, Object> stringSchema(String description) {
            Map<String, Object> schema = new LinkedHashMap<String, Object>();
            schema.put("type", "string");
            schema.put("description", description);
            return schema;
        }

        private Map<String, Object> mapOf(Object... items) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            for (int i = 0; i + 1 < items.length; i += 2) {
                map.put(String.valueOf(items[i]), items[i + 1]);
            }
            return map;
        }

        private void log(String category, String message) {
            if ("tool".equals(category)) {
                appendEndpointLog(endpoint.getEndpointId(), "AI 草稿生成: 信息不足，继续调用工具 -> " + message);
            }
            appendEndpointLog(endpoint.getEndpointId(), "AI草稿[" + category + "] " + message);
        }

        private abstract class DraftTool {
            private final String name;
            private final String description;
            private final Map<String, Object> parametersSchema;

            private DraftTool(String name, String description, Map<String, Object> parametersSchema) {
                this.name = name;
                this.description = description;
                this.parametersSchema = parametersSchema;
            }

            abstract Object execute(Map<String, Object> arguments) throws Exception;
        }
    }

    private enum RequestBodyMode {
        NONE("None"),
        FORM_DATA("form-data"),
        X_WWW_FORM_URLENCODED("x-www-form-urlencoded"),
        JSON("json"),
        XML("xml"),
        RAW("raw");

        private final String label;

        RequestBodyMode(String label) {
            this.label = label;
        }
    }

    private enum RequestValueType {
        TEXT("文本"),
        FILE("文件");

        private final String label;

        RequestValueType(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final class RequestKeyValueTableEditor {
        private static final int COLUMN_KEY = 0;
        private static final int COLUMN_TYPE = 1;
        private static final int COLUMN_VALUE = 2;
        private static final int COLUMN_BROWSE = 3;
        private static final int COLUMN_DELETE = 4;

        private final JPanel panel;
        private final JPanel toolbar;
        private final JBTable table;
        private final RequestKeyValueTableModel model;
        private final JButton addRowButton;
        private final boolean supportsValueType;
        private Runnable changeListener;
        private boolean adjusting;
        private int hoveredRow = -1;

        private RequestKeyValueTableEditor(boolean supportsValueType) {
            this.supportsValueType = supportsValueType;
            panel = new JPanel(new BorderLayout(0, 6));
            panel.setOpaque(false);
            model = new RequestKeyValueTableModel();
            table = new JBTable(model) {
                @Override
                public void changeSelection(int rowIndex, int columnIndex, boolean toggle, boolean extend) {
                    if (isEditing() && (getEditingRow() != rowIndex || getEditingColumn() != columnIndex)) {
                        TableUtil.stopEditing(this);
                    }
                    super.changeSelection(rowIndex, columnIndex, toggle, extend);
                }
            };
            table.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            table.setRowHeight(30);
            table.setShowGrid(false);
            table.setIntercellSpacing(new Dimension(0, 0));
            table.setFillsViewportHeight(true);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setSelectionBackground(resolveRequestTableBackground());
            table.setSelectionForeground(resolveRequestTableForeground());
            table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            table.putClientProperty("JTable.autoStartsEdit", Boolean.TRUE);
            table.putClientProperty("JTable.surrendersFocusOnKeystroke", Boolean.TRUE);
            table.getTableHeader().setReorderingAllowed(false);
            table.getTableHeader().setResizingAllowed(true);
            table.getTableHeader().setPreferredSize(new Dimension(0, 30));
            table.getTableHeader().setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
            table.getTableHeader().setForeground(resolveRequestTableForeground());
            table.getTableHeader().setFont(table.getFont().deriveFont(Font.PLAIN));
            table.getTableHeader().setDefaultRenderer(new RequestTableHeaderRenderer());
            table.getEmptyText().setText(supportsValueType ? "暂无表单字段，点击左上角新增" : "暂无键值对，点击左上角新增");
            table.setDefaultRenderer(String.class, new RequestTextCellRenderer());
            table.setDefaultRenderer(RequestValueType.class, new RequestValueTypeRenderer());
            table.getColumnModel().getColumn(COLUMN_KEY).setPreferredWidth(180);
            table.getColumnModel().getColumn(COLUMN_VALUE).setPreferredWidth(340);
            if (supportsValueType) {
                table.getColumnModel().getColumn(COLUMN_TYPE).setMinWidth(76);
                table.getColumnModel().getColumn(COLUMN_TYPE).setMaxWidth(76);
                table.getColumnModel().getColumn(COLUMN_TYPE).setPreferredWidth(76);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setMinWidth(74);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setMaxWidth(74);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setPreferredWidth(74);
                table.getColumnModel().getColumn(COLUMN_TYPE).setCellEditor(new RequestValueTypeCellEditor());
                table.getColumnModel().getColumn(COLUMN_BROWSE).setCellRenderer(new BrowseButtonRenderer());
                table.getColumnModel().getColumn(COLUMN_BROWSE).setCellEditor(new BrowseButtonEditor());
            } else {
                table.getColumnModel().getColumn(COLUMN_TYPE).setMinWidth(0);
                table.getColumnModel().getColumn(COLUMN_TYPE).setMaxWidth(0);
                table.getColumnModel().getColumn(COLUMN_TYPE).setPreferredWidth(0);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setMinWidth(0);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setMaxWidth(0);
                table.getColumnModel().getColumn(COLUMN_BROWSE).setPreferredWidth(0);
            }
            table.getColumnModel().getColumn(COLUMN_DELETE).setMinWidth(32);
            table.getColumnModel().getColumn(COLUMN_DELETE).setMaxWidth(32);
            table.getColumnModel().getColumn(COLUMN_DELETE).setPreferredWidth(32);
            table.getColumnModel().getColumn(COLUMN_DELETE).setCellRenderer(new DeleteButtonRenderer());
            table.getColumnModel().getColumn(COLUMN_DELETE).setCellEditor(new DeleteButtonEditor());
            table.setDefaultEditor(String.class, new FocusCommitTextCellEditor());

            addRowButton = createEditorIconButton(AllIcons.General.Add, "新增键值对", event -> addRow());

            toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            toolbar.setOpaque(false);
            toolbar.add(addRowButton);

            JBScrollPane scrollPane = new JBScrollPane(table);
            scrollPane.setBorder(BorderFactory.createEmptyBorder());
            scrollPane.getViewport().setBackground(resolveRequestTableBackground());
            panel.add(toolbar, BorderLayout.NORTH);
            panel.add(wrapRequestTablePane(scrollPane), BorderLayout.CENTER);

            model.addTableModelListener(new TableModelListener() {
                @Override
                public void tableChanged(TableModelEvent event) {
                    fireChange();
                }
            });
            table.addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    updateHoveredRow(table.rowAtPoint(event.getPoint()));
                }
            });
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent event) {
                    updateHoveredRow(-1);
                }
            });
        }

        private JComponent getComponent() {
            return panel;
        }

        private JButton getAddButton() {
            return addRowButton;
        }

        private void setToolbarVisible(boolean visible) {
            toolbar.setVisible(visible);
        }

        private void setChangeListener(Runnable changeListener) {
            this.changeListener = changeListener;
        }

        private List<RequestKeyValueRow> getRows() {
            stopEditing();
            return copyRows(model.rows);
        }

        private List<RequestKeyValueRow> getRowsSnapshot() {
            return copyRows(model.rows);
        }

        private void setRows(List<RequestKeyValueRow> rows) {
            adjusting = true;
            try {
                model.setRows(copyRows(rows));
            } finally {
                adjusting = false;
            }
        }

        private void addRow() {
            stopEditing();
            RequestKeyValueRow row = new RequestKeyValueRow();
            adjusting = true;
            try {
                model.addRow(row);
            } finally {
                adjusting = false;
            }
            int rowIndex = model.getRowCount() - 1;
            if (rowIndex >= 0) {
                table.changeSelection(rowIndex, COLUMN_KEY, false, false);
            }
            fireChange();
        }

        private void removeRow(int rowIndex) {
            if (rowIndex < 0 || rowIndex >= model.getRowCount()) {
                return;
            }
            stopEditing();
            adjusting = true;
            try {
                model.removeRow(rowIndex);
            } finally {
                adjusting = false;
            }
            fireChange();
        }

        private void stopEditing() {
            TableUtil.stopEditing(table);
            if (table.isEditing()) {
                TableCellEditor cellEditor = table.getCellEditor();
                if (cellEditor != null) {
                    cellEditor.stopCellEditing();
                }
            }
        }

        private void fireChange() {
            if (adjusting || changeListener == null) {
                return;
            }
            changeListener.run();
        }

        private JComponent wrapRequestTablePane(JComponent content) {
            JPanel shell = new JPanel(new BorderLayout());
            shell.setOpaque(true);
            shell.setBackground(resolveRequestTableBackground());
            shell.setBorder(BorderFactory.createLineBorder(resolveSectionBorderColor()));
            shell.add(content, BorderLayout.CENTER);
            return shell;
        }

        private Color resolveRequestTableBackground() {
            Color color = UIManager.getColor("Table.background");
            if (color != null) {
                return color;
            }
            color = UIManager.getColor("Panel.background");
            return color == null ? Color.WHITE : color;
        }

        private Color resolveRequestTableForeground() {
            Color color = UIManager.getColor("Table.foreground");
            if (color != null) {
                return color;
            }
            color = UIManager.getColor("Label.foreground");
            return color == null ? Color.BLACK : color;
        }

        private Color resolveRequestTableMutedForeground() {
            Color color = UIManager.getColor("Label.disabledForeground");
            if (color != null) {
                return color;
            }
            return tintColor(resolveSectionBorderColor(), 0.35f);
        }

        private Color resolveRequestTableRowBackground(int row) {
            if (row >= 0 && row == hoveredRow) {
                return resolveRequestTableHoverBackground();
            }
            if ((row & 1) == 0) {
                return resolveRequestTableBackground();
            }
            return tintColor(resolveSectionBorderColor(), 0.985f);
        }

        private Color resolveRequestTableHoverBackground() {
            return tintColor(resolveRequestTabCountColor(), 0.93f);
        }

        private Color resolveRequestTableControlBackground() {
            return tintColor(resolveSectionBorderColor(), 0.955f);
        }

        private Color resolveRequestTableControlForeground() {
            Color color = UIManager.getColor("Button.foreground");
            if (color != null) {
                return color;
            }
            return resolveRequestTableForeground();
        }

        private Color resolveRequestTableControlBorder() {
            Color color = UIManager.getColor("Button.startBorderColor");
            if (color != null) {
                return color;
            }
            return tintColor(resolveSectionBorderColor(), 0.2f);
        }

        private void styleRequestTableActionButton(JButton button, boolean iconOnly) {
            button.setFocusable(false);
            button.setOpaque(true);
            button.setForeground(resolveRequestTableControlForeground());
            button.setBackground(resolveRequestTableControlBackground());
            button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(resolveRequestTableControlBorder()),
                BorderFactory.createEmptyBorder(0, iconOnly ? 0 : 8, 0, iconOnly ? 0 : 8)
            ));
            button.setContentAreaFilled(true);
            button.setFont(table.getFont().deriveFont(Font.PLAIN, 12f));
            if (iconOnly) {
                button.setPreferredSize(new Dimension(22, 22));
                button.setMinimumSize(new Dimension(22, 22));
            } else {
                button.setPreferredSize(new Dimension(52, 22));
                button.setMinimumSize(new Dimension(52, 22));
            }
        }

        private void styleRequestTextEditorField(JTextField textField, int row) {
            textField.setFont(table.getFont().deriveFont(Font.PLAIN, 12f));
            textField.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            textField.setBackground(resolveRequestTableRowBackground(row));
            textField.setForeground(resolveRequestTableForeground());
            textField.setCaretColor(resolveRequestTableForeground());
            textField.setMargin(new Insets(0, 0, 0, 0));
        }

        private void styleRequestTypeEditorCombo(JComboBox<?> comboBox, int row) {
            comboBox.setFont(table.getFont().deriveFont(Font.PLAIN, 12f));
            comboBox.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(resolveRequestTableControlBorder()),
                BorderFactory.createEmptyBorder(0, 4, 0, 4)
            ));
            comboBox.setBackground(resolveRequestTableRowBackground(row));
            comboBox.setForeground(resolveRequestTableForeground());
        }

        private void updateHoveredRow(int row) {
            if (hoveredRow == row) {
                return;
            }
            int oldRow = hoveredRow;
            hoveredRow = row;
            if (oldRow >= 0) {
                model.fireTableRowsUpdated(oldRow, oldRow);
            }
            if (hoveredRow >= 0) {
                model.fireTableRowsUpdated(hoveredRow, hoveredRow);
            }
        }

        private final class RequestKeyValueTableModel extends AbstractTableModel {
            private final List<RequestKeyValueRow> rows = new ArrayList<RequestKeyValueRow>();

            @Override
            public int getRowCount() {
                return rows.size();
            }

            @Override
            public int getColumnCount() {
                return 5;
            }

            @Override
            public String getColumnName(int column) {
                switch (column) {
                    case COLUMN_KEY:
                        return "键";
                    case COLUMN_TYPE:
                        return supportsValueType ? "类型" : "";
                    case COLUMN_VALUE:
                        return supportsValueType ? "值 / 文件" : "值";
                    case COLUMN_BROWSE:
                        return "";
                    case COLUMN_DELETE:
                        return "";
                    default:
                        return "";
                }
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                if (supportsValueType && columnIndex == COLUMN_TYPE) {
                    return RequestValueType.class;
                }
                if (columnIndex == COLUMN_DELETE || (supportsValueType && columnIndex == COLUMN_BROWSE)) {
                    return Object.class;
                }
                return String.class;
            }

            @Override
            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return columnIndex == COLUMN_KEY
                    || (supportsValueType && columnIndex == COLUMN_TYPE)
                    || columnIndex == COLUMN_VALUE
                    || (supportsValueType && columnIndex == COLUMN_BROWSE)
                    || columnIndex == COLUMN_DELETE;
            }

            @Override
            public Object getValueAt(int rowIndex, int columnIndex) {
                RequestKeyValueRow row = rows.get(rowIndex);
                switch (columnIndex) {
                    case COLUMN_KEY:
                        return row.key;
                    case COLUMN_TYPE:
                        return row.valueType == null ? RequestValueType.TEXT : row.valueType;
                    case COLUMN_VALUE:
                        return row.value;
                    case COLUMN_BROWSE:
                        return "browse";
                    case COLUMN_DELETE:
                        return "delete";
                    default:
                        return "";
                }
            }

            @Override
            public void setValueAt(Object value, int rowIndex, int columnIndex) {
                RequestKeyValueRow row = rows.get(rowIndex);
                if (columnIndex == COLUMN_KEY) {
                    row.key = value == null ? "" : String.valueOf(value);
                } else if (supportsValueType && columnIndex == COLUMN_TYPE) {
                    row.valueType = value instanceof RequestValueType ? (RequestValueType) value : RequestValueType.TEXT;
                } else if (columnIndex == COLUMN_VALUE) {
                    row.value = value == null ? "" : String.valueOf(value);
                }
                fireTableRowsUpdated(rowIndex, rowIndex);
            }

            private void setRows(List<RequestKeyValueRow> newRows) {
                rows.clear();
                if (newRows != null) {
                    rows.addAll(newRows);
                }
                fireTableDataChanged();
            }

            private void addRow(RequestKeyValueRow row) {
                int index = rows.size();
                rows.add(row);
                fireTableRowsInserted(index, index);
            }

            private void removeRow(int rowIndex) {
                rows.remove(rowIndex);
                fireTableRowsDeleted(rowIndex, rowIndex);
            }
        }

        private final class RequestTextCellRenderer extends JTextField implements TableCellRenderer {
            private RequestTextCellRenderer() {
                setEditable(false);
                setFocusable(false);
                setOpaque(true);
                setHorizontalAlignment(LEFT);
            }

            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                styleRequestTextEditorField(this, row);
                String text = value == null ? "" : String.valueOf(value);
                if (supportsValueType && column == COLUMN_VALUE) {
                    RequestKeyValueRow item = row >= 0 && row < model.rows.size() ? model.rows.get(row) : null;
                    if (item != null && item.valueType == RequestValueType.FILE && isEmpty(text)) {
                        setText("选择文件...");
                        setForeground(resolveRequestTableMutedForeground());
                        return this;
                    }
                }
                setText(text);
                return this;
            }
        }

        private final class RequestTableHeaderRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                super.getTableCellRendererComponent(table, value, false, false, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
                setForeground(resolveRequestTableMutedForeground());
                setFont(table.getFont().deriveFont(Font.PLAIN, 11f));
                setHorizontalAlignment(column == COLUMN_TYPE ? CENTER : LEFT);
                return this;
            }
        }

        private final class RequestValueTypeRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                super.getTableCellRendererComponent(table, value, false, hasFocus, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                setBackground(resolveRequestTableRowBackground(row));
                setForeground(resolveRequestTableForeground());
                setHorizontalAlignment(CENTER);
                setText(value == null ? RequestValueType.TEXT.toString() : String.valueOf(value));
                return this;
            }
        }

        private final class DeleteButtonRenderer extends JButton implements TableCellRenderer {
            private DeleteButtonRenderer() {
                super(AllIcons.General.Remove);
                styleRequestTableActionButton(this, true);
            }

            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                setBackground(resolveRequestTableRowBackground(row));
                return this;
            }
        }

        private final class BrowseButtonRenderer extends JButton implements TableCellRenderer {
            private BrowseButtonRenderer() {
                super("文件");
                styleRequestTableActionButton(this, false);
            }

            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                RequestKeyValueRow item = row >= 0 && row < RequestKeyValueTableEditor.this.model.rows.size()
                    ? RequestKeyValueTableEditor.this.model.rows.get(row)
                    : null;
                boolean enabled = item != null && item.valueType == RequestValueType.FILE;
                setEnabled(enabled);
                if (!enabled) {
                    setForeground(resolveRequestTableMutedForeground());
                } else {
                    setForeground(resolveRequestTableControlForeground());
                }
                setBackground(resolveRequestTableControlBackground());
                return this;
            }
        }

        private final class DeleteButtonEditor extends AbstractCellEditor implements TableCellEditor {
            private final JButton button;
            private int editingRow = -1;

            private DeleteButtonEditor() {
                button = new JButton(AllIcons.General.Remove);
                styleRequestTableActionButton(button, true);
                button.addActionListener(event -> {
                    int row = editingRow;
                    fireEditingStopped();
                    removeRow(row);
                });
            }

            @Override
            public Object getCellEditorValue() {
                return null;
            }

            @Override
            public Component getTableCellEditorComponent(JTable table,
                                                         Object value,
                                                         boolean isSelected,
                                                         int row,
                                                         int column) {
                editingRow = row;
                return button;
            }
        }

        private final class BrowseButtonEditor extends AbstractCellEditor implements TableCellEditor {
            private final JButton button;
            private int editingRow = -1;

            private BrowseButtonEditor() {
                button = new JButton("文件");
                styleRequestTableActionButton(button, false);
                button.addActionListener(event -> {
                    int row = editingRow;
                    fireEditingStopped();
                    chooseFileForRow(row);
                });
            }

            @Override
            public Object getCellEditorValue() {
                return null;
            }

            @Override
            public Component getTableCellEditorComponent(JTable table,
                                                         Object value,
                                                         boolean isSelected,
                                                         int row,
                                                         int column) {
                editingRow = row;
                RequestKeyValueRow item = row >= 0 && row < RequestKeyValueTableEditor.this.model.rows.size()
                    ? RequestKeyValueTableEditor.this.model.rows.get(row)
                    : null;
                button.setEnabled(item != null && item.valueType == RequestValueType.FILE);
                if (!button.isEnabled()) {
                    button.setForeground(resolveRequestTableMutedForeground());
                } else {
                    button.setForeground(resolveRequestTableControlForeground());
                }
                return button;
            }
        }

        private final class RequestValueTypeCellEditor extends DefaultCellEditor {
            private final JComboBox<?> comboBox;
            private boolean suppressCommit;

            private RequestValueTypeCellEditor() {
                super(new JComboBox<RequestValueType>(RequestValueType.values()));
                comboBox = (JComboBox<?>) getComponent();
                comboBox.setFocusable(false);
                styleRequestTypeEditorCombo(comboBox, -1);
                comboBox.addActionListener(event -> {
                    if (!suppressCommit && table.isEditing()) {
                        stopCellEditing();
                    }
                });
            }

            @Override
            public Component getTableCellEditorComponent(JTable table,
                                                         Object value,
                                                         boolean isSelected,
                                                         int row,
                                                         int column) {
                suppressCommit = true;
                try {
                    Component component = super.getTableCellEditorComponent(table, value, isSelected, row, column);
                    styleRequestTypeEditorCombo(comboBox, row);
                    return component;
                } finally {
                    suppressCommit = false;
                }
            }
        }

        private final class FocusCommitTextCellEditor extends DefaultCellEditor {
            private final JTextField field;

            private FocusCommitTextCellEditor() {
                super(new JTextField());
                field = (JTextField) getComponent();
                styleRequestTextEditorField(field, -1);
                field.addFocusListener(new java.awt.event.FocusAdapter() {
                    @Override
                    public void focusLost(java.awt.event.FocusEvent event) {
                        if (table.isEditing()) {
                            stopCellEditing();
                        }
                    }
                });
                setClickCountToStart(1);
            }

            @Override
            public Component getTableCellEditorComponent(JTable table,
                                                         Object value,
                                                         boolean isSelected,
                                                         int row,
                                                         int column) {
                Component component = super.getTableCellEditorComponent(table, value, isSelected, row, column);
                styleRequestTextEditorField(field, row);
                return component;
            }
        }

        private void chooseFileForRow(int rowIndex) {
            if (rowIndex < 0 || rowIndex >= model.getRowCount()) {
                return;
            }
            RequestKeyValueRow row = model.rows.get(rowIndex);
            if (row == null || row.valueType != RequestValueType.FILE) {
                return;
            }
            JFileChooser chooser = new JFileChooser(project == null ? null : project.getBasePath());
            chooser.setDialogTitle("选择上传文件");
            if (!isEmpty(row.value)) {
                chooser.setSelectedFile(new File(row.value));
            }
            if (chooser.showOpenDialog(panel) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            File file = chooser.getSelectedFile();
            if (file == null) {
                return;
            }
            row.value = file.getAbsolutePath();
            model.fireTableRowsUpdated(rowIndex, rowIndex);
            fireChange();
        }
    }

    private final class KeyValueTableEditor {
        private final JPanel panel;
        private final JBTable table;
        private final DefaultTableModel model;
        private final JButton addRowButton;
        private final JButton removeRowButton;
        private Runnable changeListener;
        private boolean adjusting;
        private String placeholder = "# 无";
        private int hoveredRow = -1;

        private KeyValueTableEditor() {
            panel = new JPanel(new BorderLayout(0, 6));
            panel.setOpaque(false);
            model = new DefaultTableModel(new Object[] {"键", "值"}, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return true;
                }
            };
            table = new JBTable(model) {
                @Override
                public void changeSelection(int rowIndex, int columnIndex, boolean toggle, boolean extend) {
                    if (isEditing() && (getEditingRow() != rowIndex || getEditingColumn() != columnIndex)) {
                        TableUtil.stopEditing(this);
                    }
                    super.changeSelection(rowIndex, columnIndex, toggle, extend);
                }
            };
            table.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            table.setRowHeight(30);
            table.setShowGrid(false);
            table.setIntercellSpacing(new Dimension(0, 0));
            table.setFillsViewportHeight(true);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setSelectionBackground(resolveSettingsTableBackground());
            table.setSelectionForeground(resolveSettingsTableForeground());
            table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            table.putClientProperty("JTable.autoStartsEdit", Boolean.TRUE);
            table.putClientProperty("JTable.surrendersFocusOnKeystroke", Boolean.TRUE);
            table.getTableHeader().setReorderingAllowed(false);
            table.getTableHeader().setResizingAllowed(true);
            table.getTableHeader().setPreferredSize(new Dimension(0, 30));
            table.getTableHeader().setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
            table.getTableHeader().setForeground(resolveSettingsTableForeground());
            table.getTableHeader().setFont(table.getFont().deriveFont(Font.PLAIN));
            table.getTableHeader().setDefaultRenderer(new SettingsTableHeaderRenderer());
            table.setDefaultRenderer(String.class, new SettingsTextCellRenderer());
            table.setDefaultEditor(Object.class, new SettingsTextCellEditor());
            table.setDefaultEditor(String.class, new SettingsTextCellEditor());
            table.getColumnModel().getColumn(0).setPreferredWidth(180);
            table.getColumnModel().getColumn(1).setPreferredWidth(320);

            addRowButton = createEditorIconButton(AllIcons.General.Add, "新增键值对", event -> addEmptyRowAndNotify());
            removeRowButton = createEditorIconButton(AllIcons.General.Remove, "删除当前行", event -> removeSelectedRowAndNotify());

            JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            toolbar.setOpaque(false);
            toolbar.add(addRowButton);
            toolbar.add(removeRowButton);

            JBScrollPane scrollPane = new JBScrollPane(table);
            scrollPane.setBorder(BorderFactory.createEmptyBorder());
            scrollPane.getViewport().setBackground(resolveSettingsTableBackground());
            panel.add(toolbar, BorderLayout.NORTH);
            panel.add(wrapSettingsTablePane(scrollPane), BorderLayout.CENTER);

            model.addTableModelListener(new TableModelListener() {
                @Override
                public void tableChanged(TableModelEvent event) {
                    if (adjusting) {
                        return;
                    }
                    ensureTrailingBlankRow();
                    fireChange();
                }
            });
            table.addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    updateHoveredRow(table.rowAtPoint(event.getPoint()));
                }
            });
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent event) {
                    updateHoveredRow(-1);
                }
            });

            setText(placeholder);
        }

        private JComponent getComponent() {
            return panel;
        }

        private void setPlaceholder(String placeholder) {
            this.placeholder = placeholder == null ? "# 无" : placeholder;
            if (model.getRowCount() == 0) {
                setText(this.placeholder);
            }
        }

        private void setChangeListener(Runnable changeListener) {
            this.changeListener = changeListener;
        }

        private void setText(String text) {
            stopEditing();
            adjusting = true;
            try {
                model.setRowCount(0);
                Map<String, String> values = parseKeyValueText(text);
                if (values.isEmpty()) {
                    model.addRow(new Object[] {"", ""});
                } else {
                    for (Map.Entry<String, String> entry : values.entrySet()) {
                        model.addRow(new Object[] {entry.getKey(), entry.getValue()});
                    }
                    model.addRow(new Object[] {"", ""});
                }
            } finally {
                adjusting = false;
            }
        }

        private String getText() {
            stopEditing();
            StringBuilder builder = new StringBuilder();
            for (int row = 0; row < model.getRowCount(); row++) {
                String key = cellValue(row, 0);
                String value = cellValue(row, 1);
                if (isEmpty(key) && isEmpty(value)) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append('\n');
                }
                builder.append(key).append(": ").append(value);
            }
            return builder.length() == 0 ? placeholder : builder.toString();
        }

        private void addEmptyRowAndNotify() {
            stopEditing();
            adjusting = true;
            try {
                model.addRow(new Object[] {"", ""});
            } finally {
                adjusting = false;
            }
            int row = model.getRowCount() - 1;
            if (row >= 0) {
                table.changeSelection(row, 0, false, false);
            }
            fireChange();
        }

        private void removeSelectedRowAndNotify() {
            stopEditing();
            int selectedRow = table.getSelectedRow();
            if (selectedRow < 0 || selectedRow >= model.getRowCount()) {
                return;
            }
            adjusting = true;
            try {
                model.removeRow(selectedRow);
                if (model.getRowCount() == 0) {
                    model.addRow(new Object[] {"", ""});
                }
                ensureTrailingBlankRow();
            } finally {
                adjusting = false;
            }
            fireChange();
        }

        private void ensureTrailingBlankRow() {
            if (adjusting) {
                return;
            }
            adjusting = true;
            try {
                while (model.getRowCount() > 1 && isBlankRow(model.getRowCount() - 1) && isBlankRow(model.getRowCount() - 2)) {
                    model.removeRow(model.getRowCount() - 1);
                }
                if (model.getRowCount() == 0 || !isBlankRow(model.getRowCount() - 1)) {
                    model.addRow(new Object[] {"", ""});
                }
            } finally {
                adjusting = false;
            }
        }

        private boolean isBlankRow(int row) {
            return isEmpty(cellValue(row, 0)) && isEmpty(cellValue(row, 1));
        }

        private String cellValue(int row, int column) {
            Object value = model.getValueAt(row, column);
            return value == null ? "" : String.valueOf(value).trim();
        }

        private void stopEditing() {
            TableUtil.stopEditing(table);
            if (table.isEditing()) {
                TableCellEditor cellEditor = table.getCellEditor();
                if (cellEditor != null) {
                    cellEditor.stopCellEditing();
                }
            }
        }

        private JComponent wrapSettingsTablePane(JComponent content) {
            JPanel shell = new JPanel(new BorderLayout());
            shell.setOpaque(true);
            shell.setBackground(resolveSettingsTableBackground());
            shell.setBorder(BorderFactory.createLineBorder(resolveSectionBorderColor()));
            shell.add(content, BorderLayout.CENTER);
            return shell;
        }

        private Color resolveSettingsTableBackground() {
            Color color = UIManager.getColor("Table.background");
            if (color != null) {
                return color;
            }
            color = UIManager.getColor("Panel.background");
            return color == null ? Color.WHITE : color;
        }

        private Color resolveSettingsTableForeground() {
            Color color = UIManager.getColor("Table.foreground");
            if (color != null) {
                return color;
            }
            color = UIManager.getColor("Label.foreground");
            return color == null ? Color.BLACK : color;
        }

        private Color resolveSettingsTableMutedForeground() {
            Color color = UIManager.getColor("Label.disabledForeground");
            if (color != null) {
                return color;
            }
            return tintColor(resolveSectionBorderColor(), 0.35f);
        }

        private Color resolveSettingsTableRowBackground(int row) {
            if (row >= 0 && row == hoveredRow) {
                return tintColor(resolveRequestTabCountColor(), 0.93f);
            }
            if ((row & 1) == 0) {
                return resolveSettingsTableBackground();
            }
            return tintColor(resolveSectionBorderColor(), 0.985f);
        }

        private void styleSettingsTextField(JTextField field, int row) {
            field.setFont(table.getFont().deriveFont(Font.PLAIN, 12f));
            field.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            field.setBackground(resolveSettingsTableRowBackground(row));
            field.setForeground(resolveSettingsTableForeground());
            field.setCaretColor(resolveSettingsTableForeground());
            field.setMargin(new Insets(0, 0, 0, 0));
        }

        private void updateHoveredRow(int row) {
            if (hoveredRow == row) {
                return;
            }
            int oldRow = hoveredRow;
            hoveredRow = row;
            if (oldRow >= 0) {
                model.fireTableRowsUpdated(oldRow, oldRow);
            }
            if (hoveredRow >= 0) {
                model.fireTableRowsUpdated(hoveredRow, hoveredRow);
            }
        }

        private final class SettingsTextCellRenderer extends JTextField implements TableCellRenderer {
            private SettingsTextCellRenderer() {
                setEditable(false);
                setFocusable(false);
                setOpaque(true);
            }

            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                styleSettingsTextField(this, row);
                setText(value == null ? "" : String.valueOf(value));
                return this;
            }
        }

        private final class SettingsTableHeaderRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable table,
                                                           Object value,
                                                           boolean isSelected,
                                                           boolean hasFocus,
                                                           int row,
                                                           int column) {
                super.getTableCellRendererComponent(table, value, false, false, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                setBackground(tintColor(resolveSectionBorderColor(), 0.95f));
                setForeground(resolveSettingsTableMutedForeground());
                setFont(table.getFont().deriveFont(Font.PLAIN, 11f));
                setHorizontalAlignment(LEFT);
                return this;
            }
        }

        private final class SettingsTextCellEditor extends DefaultCellEditor {
            private final JTextField field;

            private SettingsTextCellEditor() {
                super(new JTextField());
                field = (JTextField) getComponent();
                styleSettingsTextField(field, -1);
                field.addFocusListener(new java.awt.event.FocusAdapter() {
                    @Override
                    public void focusLost(java.awt.event.FocusEvent event) {
                        if (table.isEditing()) {
                            stopCellEditing();
                        }
                    }
                });
                setClickCountToStart(1);
            }

            @Override
            public Component getTableCellEditorComponent(JTable table,
                                                         Object value,
                                                         boolean isSelected,
                                                         int row,
                                                         int column) {
                Component component = super.getTableCellEditorComponent(table, value, isSelected, row, column);
                styleSettingsTextField(field, row);
                return component;
            }
        }

        private void fireChange() {
            if (adjusting || changeListener == null) {
                return;
            }
            changeListener.run();
        }
    }
}
