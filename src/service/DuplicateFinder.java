package service;

import exception.InvalidFolderException;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public class DuplicateFinder {
    public static final String AREA = "_重复文件隔离区";
    public record Group(String md5, List<File> files) {}
    private final FolderOrganizer organizer;
    private final HistoryLogManager history;

    public DuplicateFinder(FolderOrganizer organizer, HistoryLogManager history) {
        this.organizer = organizer;
        this.history = history;
    }

    public List<Group> find(File folder, boolean recursive) throws IOException, InvalidFolderException {
        List<File> files = FileScanner.scan(organizer, folder, recursive, true);
        HashMap<Long, List<File>> sizes = new LinkedHashMap<>();
        for (File file : files) {
            sizes.computeIfAbsent(file.length(), key -> new ArrayList<>()).add(file);
        }
        // 第一阶段排除大小唯一的文件，第二阶段只读取候选文件。
        HashMap<String, List<File>> hashes = new LinkedHashMap<>();
        for (List<File> candidates : sizes.values()) {
            if (candidates.size() < 2) continue;
            for (File file : candidates) {
                hashes.computeIfAbsent(md5(file), key -> new ArrayList<>()).add(file);
            }
        }
        List<Group> result = new ArrayList<>();
        for (String hash : hashes.keySet()) {
            List<File> matches = hashes.get(hash);
            if (matches.size() > 1) {
                result.add(new Group(hash, List.copyOf(matches)));
            }
        }
        return result;
    }

    private String md5(File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("当前环境缺少 MD5。", error);
        }
    }

    public String isolate(File folder, List<Group> groups, Set<File> selected)
            throws IOException, InvalidFolderException {
        Path root = organizer.validateFolder(folder);
        Path area = root.resolve(AREA);
        if (selected.isEmpty()) throw new IOException("请至少选择一个副本。");
        Map<File, File> keepers = new LinkedHashMap<>();
        for (Group group : groups) {
            File keep = null;
            for (File file : group.files()) {
                if (!selected.contains(file)) {
                    keep = file;
                    break;
                }
            }
            if (keep == null) throw new IOException("每组必须至少保留一个文件。");
            for (File file : group.files()) {
                if (selected.contains(file)) {
                    verify(root, group.md5(), keep, file);
                    keepers.put(file, keep);
                }
            }
        }
        if (keepers.size() != selected.size()) throw new IOException("选择已失效，请重新扫描。");
        if (Files.notExists(area, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(area);
        int moved = 0;
        String warning = "";
        for (File file : keepers.keySet()) {
            try {
                checkArea(area);
                Path copy = checkedFile(root, file);
                Path original = checkedFile(root, keepers.get(file));
                if (Files.mismatch(original, copy) != -1) throw new IOException("文件内容已改变。");
                if (!Files.getFileStore(copy).equals(Files.getFileStore(area))) {
                    throw new IOException("副本与隔离区不在同一文件系统：" + copy);
                }
                Files.move(copy, availablePath(area, file.getName()));
                moved++;
            } catch (IOException error) {
                if (moved == 0) throw error;
                warning = "部分完成，请重新扫描。原因：" + error.getMessage();
                break;
            }
        }
        try {
            history.append(root, "重复文件隔离", moved);
        } catch (IOException error) {
            warning += " 历史保存失败：" + error.getMessage();
        }
        return "已移入隔离区 " + moved + " 个副本。" + warning;
    }

    private void checkArea(Path area) throws IOException {
        if (!Files.isDirectory(area, LinkOption.NOFOLLOW_LINKS) || !area.toRealPath().equals(area)) {
            throw new IOException("隔离区被其他文件或链接占用。");
        }
    }

    private Path checkedFile(Path root, File file) throws IOException {
        Path path = file.toPath();
        if (!path.startsWith(root) || path.startsWith(root.resolve(AREA))
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || !path.equals(path.toRealPath()) || file.isHidden()) {
            throw new IOException("文件位置已改变，请重新扫描：" + file);
        }
        return path;
    }

    private void verify(Path root, String hash, File keep, File copy) throws IOException {
        Path original = checkedFile(root, keep);
        Path duplicate = checkedFile(root, copy);
        // 再逐字节比较，防止扫描后文件被修改或出现哈希碰撞。
        if (!md5(keep).equals(hash) || Files.mismatch(original, duplicate) != -1) {
            throw new IOException("重复组已变化，请重新扫描：" + copy);
        }
    }

    private Path availablePath(Path area, String name) {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        Path target = area.resolve(name);
        int number = 1;
        while (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            target = area.resolve(stem + "(" + number + ")" + extension);
            number++;
        }
        return target;
    }
}
