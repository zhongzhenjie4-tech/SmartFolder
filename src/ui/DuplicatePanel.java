package ui;

import service.DuplicateFinder;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DuplicatePanel extends ToolPanel {
    private final DuplicateFinder finder;
    private final JCheckBox recursive = new JCheckBox("包含子目录扫描", true);
    private final JButton isolate = new JButton("移入重复隔离区");
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"勾选清理", "重复组号", "文件名", "所在目录", "文件大小", "MD5前8位"}, 0) {
        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Boolean.class : Object.class;
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0;
        }
    };
    private final JTable table = fileTable(model);
    private List<DuplicateFinder.Group> groups = List.of();

    public DuplicatePanel(MainFrame frame) {
        super(frame);
        finder = new DuplicateFinder(frame.organizer, frame.historyLog);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton scan = new JButton("扫描重复文件");
        actions.add(recursive);
        actions.add(scan);
        actions.add(isolate);
        add(actions, BorderLayout.NORTH);
        table.setRowHeight(25);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);
        table.getColumnModel().getColumn(3).setPreferredWidth(300);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(new JLabel("每组至少保留一份。隔离区内的文件会在后续查重时跳过。"), BorderLayout.SOUTH);
        scan.addActionListener(event -> startScan());
        recursive.addActionListener(event -> resetView());
        isolate.addActionListener(event -> moveSelected());
        resetView();
    }

    @Override
    String hint() {
        return "先按文件大小分组，再比较 MD5。";
    }

    @Override
    void resetView() {
        model.setRowCount(0);
        groups = List.of();
        isolate.setEnabled(false);
    }

    @Override
    void startScan() {
        Path root = frame.getSelectedFolder();
        if (root == null) return;
        resetView();
        boolean nested = recursive.isSelected();
        frame.runTask("正在查重…", () -> finder.find(root.toFile(), nested), this::showGroups);
    }

    private void showGroups(List<DuplicateFinder.Group> result) {
        groups = result;
        int number = 0;
        for (DuplicateFinder.Group group : groups) {
            number++;
            boolean first = true;
            for (File file : group.files()) {
                model.addRow(new Object[]{!first, number, file.getName(), file.getParent(),
                        formatSize(file.length()), group.md5().substring(0, 8)});
                first = false;
            }
        }
        isolate.setEnabled(number > 0);
        frame.updateStatus("发现 " + number + " 组重复文件，共 " + model.getRowCount() + " 个文件。");
    }

    private void moveSelected() {
        Path root = frame.getSelectedFolder();
        if (root == null) return;
        if (table.isEditing()) table.getCellEditor().stopCellEditing();
        Set<File> selected = new HashSet<>();
        int row = 0;
        for (DuplicateFinder.Group group : groups) {
            int count = 0;
            for (File file : group.files()) {
                if (Boolean.TRUE.equals(model.getValueAt(row, 0))) {
                    selected.add(file);
                    count++;
                }
                row++;
            }
            if (count == group.files().size()) {
                inform("每组至少保留一个文件，请取消部分勾选。");
                return;
            }
        }
        if (selected.isEmpty()) {
            inform("请勾选要隔离的副本。");
            return;
        }
        Path area = root.resolve(DuplicateFinder.AREA);
        if (!confirm("将 " + selected.size() + " 个副本移动到：\n" + area)) return;
        frame.runTask("正在核对并移动副本…", () -> finder.isolate(root.toFile(), groups, selected), message -> {
            frame.invalidateOtherTabs(null);
            frame.updateStatus(message);
            if (confirm(message + "\n立即打开隔离区查看？")) frame.openDirectory(area);
        });
    }
}
