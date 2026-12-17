package rule;

import java.io.File;

// 接口：无论选择哪一种规则，整理引擎都通过同一组方法取得分类结果。
public interface ClassifyRule {
    String classify(File file);

    String getRuleName();

    String getDescription();
}
