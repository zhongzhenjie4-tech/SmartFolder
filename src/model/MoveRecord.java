package model;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

// 封装：每条移动记录构造后保持不变，通过 getter 提供给表格、统计和撤销日志。
public class MoveRecord {
    private final Path source;
    private final Path target;
    private final String category;
    private final long size;
    private final FileTime previewModified;

    public MoveRecord(Path source, Path target, String category, long size) {
        this(source, target, category, size, null);
    }

    public MoveRecord(Path source, Path target, String category, long size, FileTime previewModified) {
        this.source = source;
        this.target = target;
        this.category = category;
        this.size = size;
        this.previewModified = previewModified;
    }

    public Path getSource() {
        return source;
    }

    public Path getTarget() {
        return target;
    }

    public String getCategory() {
        return category;
    }

    public long getSize() {
        return size;
    }

    public FileTime getPreviewModified() {
        return previewModified;
    }
}
