package rule;

import java.io.File;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public class DateRule extends AbstractClassifyRule {
    @Override
    public String classify(File file) {
        // lastModified 返回毫秒时间戳，转换为系统本地时间后只取年和月。
        Instant timestamp = Instant.ofEpochMilli(file.lastModified());
        ZonedDateTime localTime = timestamp.atZone(ZoneId.systemDefault());
        return YearMonth.from(localTime).toString();
    }

    @Override
    public String getRuleName() {
        return "按日期";
    }

    @Override
    public String getDescription() {
        return "按文件最后修改时间的年月归档，例如 2026-11。";
    }
}
