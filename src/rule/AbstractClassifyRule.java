package rule;

import java.io.File;
import java.util.Locale;

// 抽象类：集中提供分类规则可以复用的工具方法，具体分类由子类完成。
public abstract class AbstractClassifyRule implements ClassifyRule {
    protected String getExtension(File file) {
        String fileName = file.getName();
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(lastDot + 1).toLowerCase(Locale.ROOT);
    }
}
