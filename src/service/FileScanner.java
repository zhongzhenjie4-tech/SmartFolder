package service;

import exception.InvalidFolderException;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class FileScanner {
    private FileScanner() {}

    static List<File> scan(FolderOrganizer organizer, File folder, boolean recursive, boolean skipQuarantine)
            throws IOException, InvalidFolderException {
        Path root = organizer.validateFolder(folder);
        List<File> files = new ArrayList<>();
        Queue<Path> pending = new ArrayDeque<>();
        pending.add(root);
        // 队列逐层扫描，不跟随目录链接或 Windows 联接点。
        while (!pending.isEmpty()) {
            Path directory = pending.remove();
            if (!directory.equals(directory.toRealPath())) {
                throw new IOException("扫描期间目录发生变化：" + directory);
            }
            files.addAll(organizer.scanFiles(directory));
            if (!recursive) continue;
            File[] children = directory.toFile().listFiles();
            if (children == null) throw new IOException("目录不可读：" + directory);
            for (File child : children) {
                Path path = child.toPath();
                if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                        || child.isHidden() || child.getName().startsWith(".")
                        || !path.equals(path.toRealPath())) continue;
                if (skipQuarantine && child.getName().equalsIgnoreCase(DuplicateFinder.AREA)) continue;
                try {
                    pending.add(organizer.validateFolder(child));
                } catch (InvalidFolderException ignored) {
                    // 跳过系统目录和应用数据目录。
                }
            }
        }
        return files;
    }
}
