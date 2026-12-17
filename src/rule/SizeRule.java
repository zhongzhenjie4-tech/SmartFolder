package rule;

import java.io.File;

public class SizeRule extends AbstractClassifyRule {
    private static final long BYTES_PER_MB = 1024L * 1024;
    private static final int SMALL_LIMIT_MB = 1;
    private static final int LARGE_LIMIT_MB = 10;

    @Override
    public String classify(File file) {
        // 直接比较字节数，恰好等于 1 MB 或 10 MB 时也能正确归类。
        long fileSize = file.length();
        if (fileSize < SMALL_LIMIT_MB * BYTES_PER_MB) {
            return "小文件";
        } else if (fileSize < LARGE_LIMIT_MB * BYTES_PER_MB) {
            return "中等文件";
        } else {
            return "大文件";
        }
    }

    @Override
    public String getRuleName() {
        return "按大小";
    }

    @Override
    public String getDescription() {
        return "小文件 < " + SMALL_LIMIT_MB + " MB，中等文件 < " + LARGE_LIMIT_MB
                + " MB，其余为大文件（1 MB = 1,048,576 字节）。";
    }
}
