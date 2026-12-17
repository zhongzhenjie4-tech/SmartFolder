package rule;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class TypeRule extends AbstractClassifyRule {
    private final HashMap<String, String> categories = new HashMap<>();

    public TypeRule(Map<String, String> customRules) {
        addDefaultRules("图片", "png", "jpg", "jpeg", "gif", "bmp", "webp", "svg");
        addDefaultRules("文档", "txt", "md", "pdf", "doc", "docx", "xls", "xlsx", "csv", "ppt", "pptx");
        addDefaultRules("视频", "mp4", "mov", "avi", "mkv", "webm");
        addDefaultRules("音频", "mp3", "wav", "flac", "aac", "m4a");
        addDefaultRules("压缩包", "zip", "rar", "7z", "gz", "tar");
        // HashMap 同键后写入的值生效，因此用户设置可以覆盖默认分类。
        categories.putAll(customRules);
    }

    private void addDefaultRules(String category, String... extensions) {
        for (String extension : extensions) {
            categories.put(extension, category);
        }
    }

    @Override
    public String classify(File file) {
        return categories.getOrDefault(getExtension(file), "其他");
    }

    @Override
    public String getRuleName() {
        return "按类型";
    }

    @Override
    public String getDescription() {
        return "按最后一个后缀分类，自定义规则优先，未知后缀和无后缀文件归入其他。";
    }
}
