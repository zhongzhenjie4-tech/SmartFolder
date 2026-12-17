package ui;

import exception.InvalidFolderException;
import service.*;
import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.function.Consumer;

public class MainFrame extends JFrame {
    public static final String TITLE = "文件管理系统";
    private static final Color SURFACE = new Color(239, 245, 243);
    private static final Color TEXT = new Color(27, 46, 46);
    private static final Font UI_TEXT = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
    private final JTextField folderField = new JTextField();
    private final JButton chooseButton = new JButton("选择目录");
    private final JButton openButton = new JButton("打开目录");
    private final JButton demoButton = new JButton("生成测试沙盒");
    private final JButton historyButton = new JButton("查看历史");
    private final JLabel statusLabel = new JLabel("只扫描所选目录顶层的普通文件。");
    final RuleStore ruleStore;
    final UndoLogManager undoLog;
    final FolderOrganizer organizer;
    final HistoryLogManager historyLog;
    boolean busy;


    private final JTabbedPane tabs = new JTabbedPane();
    private final ArrayList<Component> locked = new ArrayList<>();

    public MainFrame() {
        super(TITLE);
        Path storage = getDataDirectory();
        ruleStore = new RuleStore(storage.resolve("rules.txt"));
        undoLog = new UndoLogManager(storage.resolve("undo_log.txt"));
        organizer = new FolderOrganizer(undoLog);
        historyLog = new HistoryLogManager(storage.resolve("history_log.txt"));

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(980, 660);
        setMinimumSize(new Dimension(850, 540));
        setLocationRelativeTo(null);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        content.setBackground(SURFACE);
        content.add(buildHeader(), BorderLayout.NORTH);
        tabs.addTab("智能分类整理", new OrganizePanel(this));
        tabs.addTab("批量重命名", new BatchRenamePanel(this));
        tabs.addTab("重复文件查重", new DuplicatePanel(this));
        tabs.addTab("空间体检统计", new SpaceAnalyzePanel(this));
        content.add(tabs, BorderLayout.CENTER);
        content.add(statusLabel, BorderLayout.SOUTH);
        setContentPane(content);
        chooseButton.addActionListener(event -> chooseFolder());
        openButton.addActionListener(event -> openSelectedFolder());
        demoButton.addActionListener(event -> generateDemo());
        historyButton.addActionListener(event -> showHistory());

        ToolPanel.listenForTextChanges(folderField, this::directoryChanged);
        folderField.addActionListener(event -> currentPanel().startScan());
        tabs.addChangeListener(event -> updateStatus(currentPanel().hint()));
    }

    private ToolPanel currentPanel() {
        return (ToolPanel) tabs.getSelectedComponent();
    }

    void invalidateOtherTabs(ToolPanel sender) {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            ToolPanel panel = (ToolPanel) tabs.getComponentAt(i);
            if (panel != sender) {
                panel.resetView();
            }
        }
    }

    private void directoryChanged() {
        invalidateOtherTabs(null);
        folderField.setToolTipText(folderField.getText());
        updateStatus(currentPanel().hint());
    }

    void selectFolder(Path path) {
        folderField.setText(path.toString());
    }

    public Path getSelectedFolder() {
        return validatePath(folderField.getText());
    }

    private static Path getDataDirectory() {
        String override = System.getProperty("smartfolder.dataDir", "");
        if (!override.isBlank()) {
            return Path.of(override).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("user.home"), ".smartfolder");
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);

        JLabel title = new JLabel(TITLE);
        title.setForeground(TEXT);
        title.setFont(UI_TEXT.deriveFont(Font.BOLD, 28f));
        header.add(title, BorderLayout.NORTH);

        JPanel locationPanel = new JPanel(new BorderLayout(8, 0));
        locationPanel.setOpaque(false);
        JLabel folderLabel = new JLabel("目标目录");
        folderLabel.setLabelFor(folderField);
        folderField.setFont(UI_TEXT);
        folderField.setToolTipText("填写或粘贴目录路径，按 Enter 启动当前扫描。");
        locationPanel.add(folderLabel, BorderLayout.WEST);
        locationPanel.add(folderField, BorderLayout.CENTER);
        JPanel locationActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        locationActions.setOpaque(false);
        locationActions.add(chooseButton);
        locationActions.add(openButton);
        locationActions.add(demoButton);
        locationActions.add(historyButton);
        locationPanel.add(locationActions, BorderLayout.EAST);
        header.add(locationPanel, BorderLayout.CENTER);
        return header;
    }

    private void chooseFolder() {
        Path chosen = chooseDirectory();
        if (chosen != null) {
            folderField.setText(chosen.toString());
        }
    }

    private void openSelectedFolder() {
        Path folder = validatePath(folderField.getText());
        if (folder != null) {
            openDirectory(folder);
        }
    }

    void openDirectory(Path folder) {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            showError(new IOException("目录已不可用：" + folder));
            return;
        }
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                throw new IOException("当前系统无法打开文件管理器。");
            }
            Desktop.getDesktop().open(folder.toFile());
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            showError(exception);
        }
    }

    private Path chooseDirectory() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(TITLE);
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        String entered = folderField.getText().trim();
        if (!entered.isEmpty()) {
            File currentDirectory = new File(entered);
            if (currentDirectory.isDirectory()) {
                chooser.setCurrentDirectory(currentDirectory);
            }
        }
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return validatePath(chooser.getSelectedFile().getPath());
    }

    private Path validatePath(String text) {
        try {
            return organizer.validateFolder(new File(text.strip()));
        } catch (InvalidFolderException exception) {
            showError(exception);
            return null;
        }
    }

    private void generateDemo() {
        String entered = folderField.getText();
        Path parent = entered.isBlank() ? chooseDirectory() : validatePath(entered);
        if (parent == null) {
            return;
        }
        runTask("正在生成测试沙盒…", () -> DemoGenerator.generate(parent), demo -> {
            folderField.setText(demo.toString());
            updateStatus("已生成 19 个样本，选择标签页开始操作。");
        });
    }

    private void showHistory() {
        runTask("正在读取整理历史…", historyLog::read, entries -> {
            updateStatus("共 " + entries.size() + " 条整理历史。");
            new HistoryDialog(this, entries).setVisible(true);
        });
    }

    public void updateStatus(String message) {
        statusLabel.setText(message);
        statusLabel.setToolTipText(message);
    }

    void showError(Throwable exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        }
        updateStatus(message);
        JOptionPane.showMessageDialog(this, message, TITLE, JOptionPane.WARNING_MESSAGE);
    }


    // 后台任务进行时锁定已启用的控件，完成后只恢复这些控件。
    private void lockControls(Component component) {
        if (component.isEnabled()) {
            locked.add(component);
            component.setEnabled(false);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                lockControls(child);
            }
        }
    }

    private void updateControls() {
        if (busy) {
            lockControls(getContentPane());
        } else {
            for (Component component : locked) {
                component.setEnabled(true);
            }
            locked.clear();
        }
        setDefaultCloseOperation(busy ? JFrame.DO_NOTHING_ON_CLOSE : JFrame.DISPOSE_ON_CLOSE);
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }
    <T> void runTask(String message, Callable<T> operation, Consumer<T> onSuccess) {
        if (busy) {
            return;
        }
        busy = true;
        updateStatus(message);
        updateControls();

        // SwingWorker 把磁盘操作交给后台线程，done 再回到 Swing 事件线程更新界面。
        SwingWorker<T, Void> worker = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return operation.call();
            }

            @Override
            protected void done() {
                busy = false;
                updateControls();
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError(exception);
                } catch (ExecutionException exception) {
                    invalidateOtherTabs(null);
                    showError(exception.getCause());
                }
            }
        };
        worker.execute();
    }

}
