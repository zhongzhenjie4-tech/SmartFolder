package ui;

import exception.InvalidFolderException;
import model.MoveRecord;
import rule.*;
import service.*;
import javax.swing.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class OrganizePanel extends ToolPanel {
    private static final Color TEXT = new Color(27, 46, 46);
    private static final Color ACCENT = new Color(28, 98, 87);
    private static final Color LINE = new Color(202, 215, 212);
    private static final Color RENAME_TEXT = new Color(130, 75, 0);
    private static final Font UI_TEXT = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
    private static final int NAME_COLUMN = 0;
    private static final int CATEGORY_COLUMN = 1;
    private static final int PATH_COLUMN = 3;
    private static final int NOTE_COLUMN = 4;
    private static final String RENAMED = "自动重命名";

    private final JRadioButton typeButton = new JRadioButton("按类型", true);
    private final JRadioButton dateButton = new JRadioButton("按日期");
    private final JRadioButton sizeButton = new JRadioButton("按大小");
    private final JButton rulesButton = new JButton("自定义后缀…");
    private final JButton previewButton = new JButton("预览计划");
    private final JButton executeButton = new JButton("执行整理");
    private final JButton undoButton = new JButton("撤销上次整理");
    private final JComboBox<String> categoryFilter = new JComboBox<>(new String[]{"全部"});
    private final JTextField nameFilter = new JTextField(12);
    private final JLabel viewLabel = new JLabel("请选择目录，然后预览计划。");
    private final JLabel statsLabel = new JLabel("分类统计");

    private final DefaultTableModel fileModel = readOnlyModel("文件名", "分类", "大小", "计划去向", "状态/备注");
    private final DefaultTableModel statsModel = readOnlyModel("分类", "数量");
    private final TableRowSorter<DefaultTableModel> fileSorter = new TableRowSorter<>(fileModel);
    private final JTable fileTable = new JTable(fileModel) {
        @Override
        public String getToolTipText(MouseEvent event) {
            MoveRecord row = findTableRecord(rowAtPoint(event.getPoint()));
            return row == null ? null : row.getTarget().toString();
        }
    };
    private final JTable statsTable = new JTable(statsModel);

    private final RuleStore ruleStore;
    private final UndoLogManager undoLog;
    private final FolderOrganizer organizer;
    private final HistoryLogManager historyLog;
    private List<MoveRecord> tableRecords = List.of();
    private List<MoveRecord> executablePlan = List.of();
    private Path previewFolder;
    private String previewMode;

    public OrganizePanel(MainFrame frame) {
        super(frame);
        ruleStore = frame.ruleStore;
        organizer = frame.organizer;
        undoLog = frame.undoLog;
        historyLog = frame.historyLog;
        add(buildOptions(), BorderLayout.NORTH);
        add(buildTables(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        registerEvents();
        updateControls();
    }

    @Override
    String hint() {
        return "预览顶层文件，确认后按完整计划整理。";
    }

    @Override
    void resetView() {
        clearView();
        nameFilter.setText("");
    }

    private JPanel buildOptions() {
        ButtonGroup modes = new ButtonGroup();
        modes.add(typeButton);
        modes.add(dateButton);
        modes.add(sizeButton);
        typeButton.setOpaque(false);
        dateButton.setOpaque(false);
        sizeButton.setOpaque(false);
        JPanel modeChoices = new JPanel(new FlowLayout(FlowLayout.LEFT, 9, 0));
        modeChoices.setOpaque(false);
        modeChoices.add(new JLabel("整理方式"));
        modeChoices.add(typeButton);
        modeChoices.add(dateButton);
        modeChoices.add(sizeButton);
        JPanel options = new JPanel(new BorderLayout());
        options.setOpaque(false);
        options.add(modeChoices, BorderLayout.WEST);
        options.add(rulesButton, BorderLayout.EAST);
        return options;
    }

    private JPanel buildTables() {
        JPanel center = new JPanel(new BorderLayout(12, 0));
        center.setOpaque(false);
        JPanel filePanel = new JPanel(new BorderLayout(0, 6));
        filePanel.setOpaque(false);
        viewLabel.setForeground(ACCENT);
        viewLabel.setFont(UI_TEXT.deriveFont(Font.BOLD, 14f));
        JPanel fileHeader = new JPanel(new BorderLayout(0, 4));
        fileHeader.setOpaque(false);
        fileHeader.add(viewLabel, BorderLayout.NORTH);
        fileHeader.add(buildFilterBar(), BorderLayout.SOUTH);
        filePanel.add(fileHeader, BorderLayout.NORTH);

        fileTable.setRowHeight(20);
        fileTable.setRowSorter(fileSorter);
        fileTable.getTableHeader().setReorderingAllowed(false);
        fileTable.getColumnModel().getColumn(NAME_COLUMN).setPreferredWidth(130);
        fileTable.getColumnModel().getColumn(CATEGORY_COLUMN).setPreferredWidth(85);
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(60);
        fileTable.getColumnModel().getColumn(PATH_COLUMN).setPreferredWidth(215);
        fileTable.getColumnModel().getColumn(NOTE_COLUMN).setPreferredWidth(90);
        highlightRenameNote();
        filePanel.add(tableScroll(fileTable), BorderLayout.CENTER);
        center.add(filePanel, BorderLayout.CENTER);

        JPanel statsPanel = new JPanel(new BorderLayout(0, 6));
        statsPanel.setOpaque(false);
        statsPanel.setPreferredSize(new Dimension(164, 0));
        statsLabel.setForeground(TEXT);
        statsLabel.setFont(UI_TEXT.deriveFont(Font.BOLD, 14f));
        statsPanel.add(statsLabel, BorderLayout.NORTH);
        statsTable.setRowHeight(25);
        statsTable.getTableHeader().setReorderingAllowed(false);
        statsTable.getColumnModel().getColumn(0).setPreferredWidth(107);
        statsTable.getColumnModel().getColumn(1).setPreferredWidth(49);
        statsPanel.add(tableScroll(statsTable), BorderLayout.CENTER);
        center.add(statsPanel, BorderLayout.EAST);
        return center;
    }

    private JPanel buildFilterBar() {
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        filters.setOpaque(false);
        JLabel categoryLabel = new JLabel("分类筛选");
        categoryLabel.setLabelFor(categoryFilter);
        categoryFilter.setPrototypeDisplayValue("中等文件");
        JLabel nameLabel = new JLabel("文件名关键词");
        nameLabel.setLabelFor(nameFilter);
        nameFilter.setFont(UI_TEXT);
        filters.add(categoryLabel);
        filters.add(categoryFilter);
        filters.add(nameLabel);
        filters.add(nameFilter);
        return filters;
    }

    private void highlightRenameNote() {
        fileTable.getColumnModel().getColumn(NOTE_COLUMN).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                           boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focused, row, column);
                boolean renamed = RENAMED.equals(value);
                setFont(renamed ? UI_TEXT.deriveFont(Font.BOLD) : UI_TEXT);
                if (!selected) {
                    setForeground(renamed ? RENAME_TEXT : table.getForeground());
                }
                return this;
            }
        });
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, LINE));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 7));
        actions.setOpaque(false);
        executeButton.setFont(UI_TEXT.deriveFont(Font.BOLD));
        actions.add(undoButton);
        actions.add(previewButton);
        actions.add(executeButton);
        footer.add(actions, BorderLayout.EAST);
        return footer;
    }

    private static JScrollPane tableScroll(JTable table) {
        table.setFillsViewportHeight(true);
        table.setFont(UI_TEXT);
        table.getTableHeader().setFont(UI_TEXT.deriveFont(Font.BOLD));
        table.setShowVerticalLines(false);
        table.setGridColor(LINE);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        return scroll;
    }

    private void registerEvents() {
        typeButton.addActionListener(event -> refreshIfDisplayed());
        dateButton.addActionListener(event -> refreshIfDisplayed());
        sizeButton.addActionListener(event -> refreshIfDisplayed());
        rulesButton.addActionListener(event -> openRuleConfig());
        previewButton.addActionListener(event -> startScan());
        executeButton.addActionListener(event -> executeOrganize());
        undoButton.addActionListener(event -> undoOrganize());
        categoryFilter.addActionListener(event -> applyFilters());
        listenForTextChanges(nameFilter, this::applyFilters);
        nameFilter.addActionListener(event -> applyFilters());
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (!frame.busy && event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    openRowFolder(fileTable.rowAtPoint(event.getPoint()));
                }
            }
        });
    }

    private void openRowFolder(int viewRow) {
        MoveRecord record = findTableRecord(viewRow);
        if (record == null) {
            return;
        }
        Path categoryFolder = record.getTarget().getParent();
        if (Files.isDirectory(categoryFolder, LinkOption.NOFOLLOW_LINKS)) {
            frame.openDirectory(categoryFolder);
        } else if (Files.isRegularFile(record.getSource(), LinkOption.NOFOLLOW_LINKS)) {
            frame.openDirectory(record.getSource().getParent());
        } else {
            frame.updateStatus("文件和分类目录已不可用，请重新预览。");
        }
    }

    private void openRuleConfig() {
        try {
            RuleConfigDialog dialog = new RuleConfigDialog(frame, ruleStore);
            dialog.setVisible(true);
            if (dialog.isModified()) {
                frame.invalidateOtherTabs(this);
            }
            if (dialog.isModified() && typeButton.isSelected()) {
                refreshIfDisplayed();
            }
        } catch (IOException exception) {
            frame.showError(exception);
        }
    }

    private void refreshIfDisplayed() {
        if (previewFolder != null) {
            startScan();
        }
    }

    @Override
    void startScan() {
        if (frame.busy) {
            return;
        }
        clearView();
        Path folder = frame.getSelectedFolder();
        if (folder == null) {
            return;
        }
        JRadioButton selectedMode = typeButton;
        if (dateButton.isSelected()) {
            selectedMode = dateButton;
        } else if (sizeButton.isSelected()) {
            selectedMode = sizeButton;
        }
        JRadioButton mode = selectedMode;
        frame.runTask("正在生成预览…", () -> loadPreview(folder, mode), this::displayPreview);
    }

    private PreviewResult loadPreview(Path folder, JRadioButton mode) throws IOException, InvalidFolderException {
        // 多态：同一个 ClassifyRule 变量可以持有三种规则，由整理引擎调用 classify。
        ClassifyRule rule;
        if (mode == dateButton) {
            rule = new DateRule();
        } else if (mode == sizeButton) {
            rule = new SizeRule();
        } else {
            rule = new TypeRule(ruleStore.load());
        }
        ArrayList<MoveRecord> plan = organizer.buildPreviewPlan(folder, rule);
        if (!plan.isEmpty()) {
            return new PreviewResult(folder, rule, plan, false);
        }
        ArrayList<MoveRecord> moved = findMovedFiles(folder, rule);
        return new PreviewResult(folder, rule, moved, !moved.isEmpty());
    }

    private ArrayList<MoveRecord> findMovedFiles(Path folder, ClassifyRule rule) throws IOException {
        ArrayList<MoveRecord> rows = new ArrayList<>();
        for (MoveRecord entry : undoLog.read()) {
            Path source = entry.getSource();
            Path target = entry.getTarget();
            Path categoryFolder = target.getParent();
            if (categoryFolder == null || !folder.equals(source.getParent())
                    || !folder.equals(categoryFolder.getParent())) {
                continue;
            }
            if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)
                    && Files.isDirectory(categoryFolder, LinkOption.NOFOLLOW_LINKS)
                    && categoryFolder.toRealPath().equals(categoryFolder)
                    && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                rows.add(new MoveRecord(source, target, rule.classify(target.toFile()), Files.size(target)));
            }
        }
        return rows;
    }

    private void displayPreview(PreviewResult result) {
        previewFolder = result.folder();
        executablePlan = result.readOnly() ? List.of() : result.rows();
        previewMode = result.rule().getRuleName();
        if (result.readOnly()) {
            viewLabel.setText("已整理文件（" + previewMode + "查看）");
            frame.updateStatus("当前为只读浏览。撤销后可按新方式执行整理。");
        } else if (result.rows().isEmpty()) {
            viewLabel.setText("目录顶层没有可整理的文件");
            frame.updateStatus("可点击「生成测试沙盒」体验整理流程。");
        } else {
            viewLabel.setText("移动预览（" + previewMode + "）");
            frame.updateStatus("预览完成，确认表格中的去向后可执行整理。");
        }
        viewLabel.setToolTipText(result.rule().getDescription());
        displayRows(result.rows(), result.readOnly(), result.readOnly() ? "当前位置" : "计划去向");
        updateControls();
    }

    private int displayRows(List<MoveRecord> records, boolean moved, String pathHeading) {
        tableRecords = records;
        fileTable.getColumnModel().getColumn(PATH_COLUMN).setHeaderValue(pathHeading);
        fileTable.getTableHeader().repaint();
        fileModel.setRowCount(0);
        for (MoveRecord row : records) {
            Path originalName = row.getSource().getFileName();
            Path targetName = row.getTarget().getFileName();
            String note = moved ? "已移动" : "";
            // 整理器已给冲突文件编号，比较原名与目标名即可判断是否发生改名。
            if (!originalName.toString().equals(targetName.toString())) {
                note = RENAMED;
            }
            fileModel.addRow(new Object[] {
                    moved ? targetName : originalName,
                    row.getCategory(), formatSize(row.getSize()),
                    previewFolder.relativize(row.getTarget()), note
            });
        }
        ArrayList<Map.Entry<String, Integer>> stats = organizer.calculateStats(records);
        statsModel.setRowCount(0);
        categoryFilter.removeAllItems();
        categoryFilter.addItem("全部");
        for (Map.Entry<String, Integer> row : stats) {
            statsModel.addRow(new Object[] {row.getKey(), row.getValue()});
            categoryFilter.addItem(row.getKey());
        }
        statsLabel.setText("分类统计（" + records.size() + " 个文件）");
        return stats.size();
    }

    private void applyFilters() {
        String keyword = nameFilter.getText().strip().toLowerCase(Locale.ROOT);
        String category = (String) categoryFilter.getSelectedItem();
        boolean allCategories = categoryFilter.getSelectedIndex() <= 0;
        if (allCategories && keyword.isEmpty()) {
            fileSorter.setRowFilter(null);
            return;
        }
        // 筛选只影响 JTable，完整整理计划仍由 executablePlan 保存。
        fileSorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                String name = entry.getStringValue(NAME_COLUMN).toLowerCase(Locale.ROOT);
                return name.contains(keyword)
                        && (allCategories || entry.getStringValue(CATEGORY_COLUMN).equals(category));
            }
        });
    }

    private MoveRecord findTableRecord(int viewRow) {
        if (viewRow < 0 || viewRow >= fileTable.getRowCount()) {
            return null;
        }
        // 筛选或排序后，表格显示的行号与原始列表的行号可能不同。
        return tableRecords.get(fileTable.convertRowIndexToModel(viewRow));
    }

    private void executeOrganize() {
        if (frame.busy || executablePlan.isEmpty()) {
            return;
        }
        Path folder = previewFolder;
        List<MoveRecord> plan = executablePlan;
        String mode = previewMode;
        String message = "将移动 " + plan.size() + " 个文件。\n" + folder
                + "\n仅保留最近一次整理的撤销记录。";
        if (fileTable.getRowCount() < plan.size()) {
            message += "\n本次也会移动被筛选隐藏的文件。";
        }
        int choice = JOptionPane.showConfirmDialog(this, message, MainFrame.TITLE,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        // 保留表格直到结果可显示，同时让这份计划不能重复执行。
        executablePlan = List.of();
        updateControls();
        frame.runTask("正在移动文件…", () -> organizeAndRecord(folder, mode, plan),
                result -> showOrganizeResult(folder, mode, plan, result));
    }

    private OrganizeResult organizeAndRecord(Path folder, String mode, List<MoveRecord> plan)
            throws IOException, InvalidFolderException {
        int count = organizer.executeOrganize(folder, plan);
        try {
            historyLog.append(folder, mode, count);
            return new OrganizeResult(count, null);
        } catch (IOException exception) {
            // 历史和撤销分开保存。历史写入失败时仍然显示实际整理结果。
            return new OrganizeResult(count, exception.getMessage());
        }
    }

    private void showOrganizeResult(Path folder, String mode, List<MoveRecord> plan, OrganizeResult result) {
        frame.invalidateOtherTabs(this);
        viewLabel.setText("本次整理结果（" + mode + "）");
        viewLabel.setToolTipText("双击一行可打开文件所在目录。");
        nameFilter.setText("");
        // 整理器执行成功后，预览计划中的每个目标路径就是实际落盘路径。
        int categoryCount = displayRows(plan, true, "实际去向");
        String summary = "共移动 " + result.count() + " 个文件，分入 " + categoryCount + " 个分类。";
        frame.updateStatus(summary);
        if (result.historyWarning() != null) {
            summary += "\n整理历史写入失败：" + result.historyWarning();
        }
        Object[] options = {"立即打开文件夹查看", "关闭"};
        int choice = JOptionPane.showOptionDialog(this, summary, MainFrame.TITLE, JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
        if (choice == 0) {
            frame.openDirectory(folder);
        }
    }

    private void undoOrganize() {
        frame.runTask("正在读取撤销记录…", undoLog::read, this::confirmUndo);
    }

    private void confirmUndo(ArrayList<MoveRecord> records) {
        if (records.isEmpty()) {
            frame.updateStatus("没有可撤销的整理记录。");
            JOptionPane.showMessageDialog(this, "没有可撤销的整理记录。", MainFrame.TITLE,
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Path originalFolder = records.get(0).getSource().getParent();
        String message = "将尝试把上次整理的 " + records.size() + " 个文件恢复到：\n" + originalFolder;
        int choice = JOptionPane.showConfirmDialog(this, message, MainFrame.TITLE,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            frame.updateStatus("已取消撤销。");
            return;
        }
        clearView();
        frame.runTask("正在还原文件…", () -> organizer.undoLastOrganize(records), restored -> {
            if (restored.isEmpty()) {
                frame.updateStatus("没有可撤销的整理记录。");
                return;
            }
            frame.selectFolder(restored.get(0).getSource().getParent());
            JOptionPane.showMessageDialog(this, "已还原 " + restored.size() + " 个文件。", MainFrame.TITLE,
                    JOptionPane.INFORMATION_MESSAGE);
            startScan();
        });
    }

    private void clearView() {
        previewFolder = null;
        previewMode = null;
        tableRecords = List.of();
        executablePlan = List.of();
        fileModel.setRowCount(0);
        statsModel.setRowCount(0);
        categoryFilter.removeAllItems();
        categoryFilter.addItem("全部");
        viewLabel.setText("等待预览");
        viewLabel.setToolTipText(null);
        statsLabel.setText("分类统计");
        fileTable.getColumnModel().getColumn(PATH_COLUMN).setHeaderValue("计划去向");
        fileTable.getTableHeader().repaint();
        updateControls();
    }


    private void updateControls() {
        executeButton.setEnabled(!executablePlan.isEmpty());
    }

    private record PreviewResult(Path folder, ClassifyRule rule, ArrayList<MoveRecord> rows,
                                 boolean readOnly) {
    }

    private record OrganizeResult(int count, String historyWarning) {
    }
}
