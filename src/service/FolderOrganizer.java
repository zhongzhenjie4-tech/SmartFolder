package service;

import exception.InvalidFolderException;
import model.MoveRecord;
import rule.ClassifyRule;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class FolderOrganizer {
    private static final Set<String> WINDOWS_SYSTEM_FOLDERS = Set.of(
            "windows", "program files", "program files (x86)", "programdata",
            "system volume information", "$recycle.bin", "recovery", "perflogs");
    private static final Set<String> UNIX_SYSTEM_FOLDERS = Set.of(
            "etc", "usr", "bin", "lib", "lib64", "sys", "proc", "dev", "boot", "sbin", "root", "system");
    private final UndoLogManager undoLog;

    public FolderOrganizer(UndoLogManager undoLog) {
        this.undoLog = undoLog;
    }

    public Path validateFolder(File folder) throws InvalidFolderException {
        return validateFolder(folder == null ? null : folder.getPath());
    }

    public Path validateFolder(String folderText) throws InvalidFolderException {
        if (folderText == null || folderText.isBlank()) {
            throw new InvalidFolderException("请输入或选择要整理的目录。");
        }
        try {
            // 解析真实路径，再检查根目录和系统目录，防止通过快捷的路径别名绕过检查。
            Path folder = Path.of(folderText.strip()).toRealPath();
            if (!Files.isDirectory(folder)) {
                throw new InvalidFolderException("所选路径不是目录：" + folder);
            }
            if (folder.equals(folder.getRoot())) {
                throw new InvalidFolderException("禁止整理磁盘根目录：" + folder);
            }
            if (isSystemDirectory(folder)) {
                throw new InvalidFolderException("禁止整理系统目录或其子目录：" + folder);
            }
            Path dataDirectory = undoLog.getDataDirectory();
            if (Files.exists(dataDirectory)) {
                dataDirectory = dataDirectory.toRealPath();
            }
            if (folder.startsWith(dataDirectory)) {
                throw new InvalidFolderException("请选择应用数据目录以外的目录。");
            }
            return folder;
        } catch (InvalidPathException | IOException | SecurityException e) {
            throw new InvalidFolderException("目录不存在或无法访问：" + folderText);
        }
    }

    private boolean isSystemDirectory(Path folder) throws IOException {
        String firstName = folder.getName(0).toString().toLowerCase(Locale.ROOT);
        if (File.separatorChar != '\\') {
            return UNIX_SYSTEM_FOLDERS.contains(firstName);
        }
        if (WINDOWS_SYSTEM_FOLDERS.contains(firstName)) {
            return true;
        }
        for (String environmentName : List.of("SystemRoot", "ProgramFiles", "ProgramFiles(x86)", "ProgramData")) {
            String value = System.getenv(environmentName);
            if (value != null && !value.isBlank()) {
                Path path = Path.of(value);
                if (Files.exists(path) && folder.startsWith(path.toRealPath())) {
                    return true;
                }
            }
        }
        return false;
    }

    public ArrayList<File> scanFiles(Path folder) throws IOException, InvalidFolderException {
        Path root = validateFolder(folder.toString());
        File[] children = root.toFile().listFiles();
        if (children == null) {
            throw new IOException("无法读取目录内容：" + root);
        }
        ArrayList<File> files = new ArrayList<>();
        for (File child : children) {
            if (isVisibleFile(child)) {
                files.add(child);
            }
        }
        files.sort(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return files;
    }

    private boolean isVisibleFile(File file) throws IOException {
        return file.isFile()
                && Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                && !file.getName().startsWith(".")
                && !file.isHidden()
                && !Files.isHidden(file.toPath());
    }

    public ArrayList<MoveRecord> buildPreviewPlan(Path folder, ClassifyRule rule)
            throws IOException, InvalidFolderException {
        Path root = validateFolder(folder.toString());
        ArrayList<MoveRecord> plan = new ArrayList<>();
        HashSet<Path> plannedTargets = new HashSet<>();
        for (File file : scanFiles(root)) {
            Path source = file.toPath();
            BasicFileAttributes attributes = Files.readAttributes(
                    source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            // 多态：这里调用接口，具体的类型、年月或体积规则由当前对象决定。
            String category = rule.classify(file);
            Path directory = categoryDirectory(root, category);
            checkCategoryDirectory(directory);
            Path target = nextAvailableTarget(directory, file.getName(), plannedTargets);
            plan.add(new MoveRecord(source, target, category, attributes.size(), attributes.lastModifiedTime()));
            plannedTargets.add(target);
        }
        return plan;
    }

    private Path nextAvailableTarget(Path directory, String name, Set<Path> plannedTargets) {
        int dot = name.lastIndexOf('.');
        String stem = name;
        String extension = "";
        if (dot > 0) {
            stem = name.substring(0, dot);
            extension = name.substring(dot);
        }
        Path candidate = directory.resolve(name);
        int suffix = 1;
        while (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) || plannedTargets.contains(candidate)) {
            candidate = directory.resolve(stem + "(" + suffix + ")" + extension);
            suffix++;
        }
        return candidate;
    }

    public int executeOrganize(Path folder, List<MoveRecord> plan) throws IOException, InvalidFolderException {
        Path root = validateFolder(folder.toString());
        if (plan.isEmpty()) {
            return 0;
        }
        try (FileChannel channel = undoLog.openLockFile(); FileLock ignored = undoLog.lock(channel)) {
            undoLog.readLatest();
            ArrayList<UndoLogManager.Entry> entries = prepareMoves(root, plan);
            // 先落盘真实目标，再开始移动，软件意外退出后仍有路径可供核验。
            undoLog.stage(entries);
            ArrayList<UndoLogManager.Entry> moved = new ArrayList<>();
            try {
                for (UndoLogManager.Entry entry : entries) {
                    MoveRecord record = entry.record;
                    checkCategoryDirectory(record.getTarget().getParent());
                    if (!entry.matches(record.getSource()) || !isVisibleFile(record.getSource().toFile())) {
                        throw new IOException("文件已变动，请重新预览：" + record.getSource());
                    }
                    // IO：无覆盖选项。目标即使在预览后出现，移动也会失败。
                    Files.move(record.getSource(), record.getTarget());
                    moved.add(entry);
                }
            } catch (IOException e) {
                try {
                    undoLog.finishBatch(undoLog.findPendingMoves());
                } catch (IOException logError) {
                    e.addSuppressed(logError);
                }
                throw new IOException("整理中止，已移动 " + moved.size() + " 个文件。"
                        + "可查看撤销记录，重新预览后再操作。原因：" + e.getMessage(), e);
            }
            try {
                undoLog.finishBatch(moved);
            } catch (IOException e) {
                throw new IOException("已移动 " + moved.size() + " 个文件，撤销记录等待恢复。"
                        + "请保留应用数据目录并重试读取记录。原因：" + e.getMessage(), e);
            }
            return moved.size();
        }
    }

    private ArrayList<UndoLogManager.Entry> prepareMoves(Path root, List<MoveRecord> plan) throws IOException {
        ArrayList<UndoLogManager.Entry> entries = new ArrayList<>();
        HashSet<Path> sourcePaths = new HashSet<>();
        HashSet<Path> targetPaths = new HashSet<>();
        HashSet<Path> directories = new HashSet<>();
        for (MoveRecord record : plan) {
            Path source = record.getSource();
            Path target = record.getTarget();
            Path directory = categoryDirectory(root, record.getCategory());
            if (!root.equals(source.getParent()) || !directory.equals(target.getParent())
                    || !source.equals(source.normalize()) || !target.equals(target.normalize())
                    || !sourcePaths.add(source) || !targetPaths.add(target)) {
                throw new IOException("预览含无效或重复路径，请重新预览。");
            }
            checkCategoryDirectory(directory);
            if (!isVisibleFile(source.toFile())) {
                throw new IOException("源文件已消失或不再符合扫描条件：" + source);
            }
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException("目标已出现，请重新预览以避开重名：" + target);
            }
            // 撤销日志按行保存，防止少数文件系统允许的控制字符破坏日志结构。
            if (containsLogSeparator(source) || containsLogSeparator(target)) {
                throw new IOException("路径中含制表符或换行，无法写入撤销日志：" + source);
            }
            directories.add(directory);
            entries.add(UndoLogManager.Entry.capture(record));
        }
        for (Path directory : directories) {
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.createDirectory(directory);
                } catch (FileAlreadyExistsException e) {
                    // 另一个窗口可能刚好创建了分类目录，由下面的校验决定能否使用。
                }
            }
            checkCategoryDirectory(directory);
            if (!Files.getFileStore(root).equals(Files.getFileStore(directory))) {
                throw new IOException("分类目录必须与原目录在同一个文件系统：" + directory);
            }
        }
        return entries;
    }

    private boolean containsLogSeparator(Path path) {
        String text = path.toString();
        return text.contains("\t") || text.contains("\r") || text.contains("\n");
    }

    private Path categoryDirectory(Path root, String category) throws IOException {
        try {
            RuleStore.validateCategory(category);
            return root.resolve(category);
        } catch (IllegalArgumentException e) {
            throw new IOException("分类目录名称无效：" + category, e);
        }
    }

    private void checkCategoryDirectory(Path directory) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !directory.equals(directory.toRealPath())) {
            throw new IOException("分类路径被文件、链接或目录别名占用：" + directory);
        }
    }

    public ArrayList<MoveRecord> undoLastOrganize() throws IOException, InvalidFolderException {
        return undoLastOrganize(null);
    }

    public ArrayList<MoveRecord> undoLastOrganize(List<MoveRecord> expected)
            throws IOException, InvalidFolderException {
        try (FileChannel channel = undoLog.openLockFile(); FileLock ignored = undoLog.lock(channel)) {
            ArrayList<UndoLogManager.Entry> entries = undoLog.readLatest();
            if (expected != null && !sameBatch(expected, entries)) {
                throw new IOException("撤销记录已变化，请重新确认要撤销的批次。");
            }
            if (entries.isEmpty()) {
                return new ArrayList<>();
            }
            ArrayList<MoveRecord> restored = new ArrayList<>();
            ArrayList<UndoLogManager.Entry> remaining = new ArrayList<>();
            String firstError = null;
            for (UndoLogManager.Entry entry : entries) {
                try {
                    if (restore(entry)) {
                        restored.add(entry.record);
                    }
                } catch (IOException | InvalidFolderException e) {
                    // 异常捕获：本条遇到冲突仍继续处理，失败记录留待下一次撤销。
                    remaining.add(entry);
                    if (firstError == null) {
                        firstError = e.getMessage();
                    }
                }
            }
            undoLog.saveRemaining(remaining);
            if (firstError != null) {
                throw new IOException("已还原 " + restored.size() + " 个文件，"
                        + remaining.size() + " 项仍可重试。首项原因：" + firstError);
            }
            return restored;
        }
    }

    private boolean restore(UndoLogManager.Entry entry) throws IOException, InvalidFolderException {
        MoveRecord record = entry.record;
        Path source = record.getSource();
        Path target = record.getTarget();
        if (!source.isAbsolute() || source.getParent() == null || !target.isAbsolute()
                || !source.equals(source.normalize()) || !target.equals(target.normalize())) {
            throw new IOException("撤销记录含无效路径。");
        }
        Path root = validateFolder(source.getParent().toString());
        Path directory = categoryDirectory(root, record.getCategory());
        if (!root.equals(source.getParent()) || !directory.equals(target.getParent())) {
            throw new IOException("原目录或分类目录位置已经改变：" + source);
        }
        checkCategoryDirectory(directory);
        if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS) && entry.matches(source)) {
            return false; // 上次已成功还原，软件可能在更新日志前退出。
        }
        if (Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAlreadyExistsException("原位置已有文件，请处理重名后重试：" + source);
        }
        if (!entry.matches(target)) {
            throw new IOException("目标文件已缺失、有改动或被替换：" + target);
        }
        Files.move(target, source);
        return true;
    }

    private boolean sameBatch(List<MoveRecord> expected, List<UndoLogManager.Entry> entries) {
        if (expected.size() != entries.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            MoveRecord before = expected.get(i);
            MoveRecord now = entries.get(i).record;
            if (!before.getSource().equals(now.getSource()) || !before.getTarget().equals(now.getTarget())
                    || !before.getCategory().equals(now.getCategory()) || before.getSize() != now.getSize()) {
                return false;
            }
        }
        return true;
    }

    public ArrayList<Map.Entry<String, Integer>> calculateStats(List<MoveRecord> records) {
        // 集合：HashMap 对分类计数，再把条目装入 ArrayList，按数量降序排列。
        HashMap<String, Integer> counts = new HashMap<>();
        for (MoveRecord record : records) {
            String category = record.getCategory();
            counts.put(category, counts.getOrDefault(category, 0) + 1);
        }
        ArrayList<Map.Entry<String, Integer>> stats = new ArrayList<>(counts.entrySet());
        stats.sort(new Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(Map.Entry<String, Integer> first, Map.Entry<String, Integer> second) {
                int countOrder = Integer.compare(second.getValue(), first.getValue());
                if (countOrder != 0) {
                    return countOrder;
                }
                return first.getKey().compareTo(second.getKey());
            }
        });
        return stats;
    }
}
