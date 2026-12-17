package ui;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.Locale;

abstract class ToolPanel extends JPanel {
    final MainFrame frame;

    ToolPanel(MainFrame frame) {
        super(new BorderLayout(0, 8));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(10, 10, 8, 10));
    }

    abstract void startScan();
    abstract void resetView();
    abstract String hint();

    static JTable fileTable(DefaultTableModel model) {
        return new JTable(model) {
            @Override
            public String getToolTipText(MouseEvent event) {
                int row = rowAtPoint(event.getPoint());
                int column = columnAtPoint(event.getPoint());
                if (row < 0 || column < 0) return null;
                return String.valueOf(getValueAt(row, column));
            }
        };
    }

    boolean confirm(String message) {
        return JOptionPane.showConfirmDialog(this, message, MainFrame.TITLE,
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
    }

    void inform(String message) {
        frame.updateStatus(message);
        JOptionPane.showMessageDialog(this, message, MainFrame.TITLE, JOptionPane.INFORMATION_MESSAGE);
    }

    static DefaultTableModel readOnlyModel(String... headings) {
        return new DefaultTableModel(headings, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    static void listenForTextChanges(JTextField field, Runnable onChange) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                onChange.run();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                onChange.run();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                onChange.run();
            }
        });
    }

    static String formatSize(long bytes) {
        final long kibibyte = 1024;
        final long mebibyte = kibibyte * 1024;
        if (bytes < kibibyte) {
            return bytes + " B";
        }
        if (bytes < mebibyte) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / (double) kibibyte);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (double) mebibyte);
    }


}
