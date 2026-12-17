import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import ui.MainFrame;

public class Main {
    public static void main(String[] args) {
        // Swing 窗口在事件分派线程上创建，保证控件访问顺序一致。
        SwingUtilities.invokeLater(Main::start);
    }

    private static void start() {
        useSystemLookAndFeel();
        try {
            MainFrame window = new MainFrame();
            window.setVisible(true);
        } catch (Exception error) {
            JOptionPane.showMessageDialog(null, "启动失败：" + error.getMessage(),
                    MainFrame.TITLE, JOptionPane.ERROR_MESSAGE);
        }
    }

    private static void useSystemLookAndFeel() {
        try {
            // Windows 取到 Windows 原生 Swing 皮肤，其他系统取各自的系统皮肤。
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ClassNotFoundException | InstantiationException | IllegalAccessException
                | UnsupportedLookAndFeelException error) {
            // 系统皮肤不可用时保留 Swing 默认皮肤，窗口仍可启动。
        }
    }
}
