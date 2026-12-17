# 文件管理系统

一款基于 Java Swing 的桌面工具。四个标签页共用目标目录，支持在资源管理器中打开目录、生成测试沙盒和查看操作历史。项目只使用 JDK 标准库。

## 四个功能模块

| 标签页 | 功能与操作 |
| --- | --- |
| 智能分类整理 | 按类型、修改年月或体积预览顶层文件，支持自定义后缀、分类筛选和文件名搜索。同名文件自动编号。双击结果可打开所在目录，重启后可撤销最近一批分类整理。 |
| 批量重命名 | 在添加前缀、添加后缀、关键词替换和模板编号中选择一种，保留原扩展名。预览有重名冲突时禁止执行。本次运行内可撤销最近一批重命名。 |
| 重复文件查重 | 先按文件大小分组，再为候选文件计算 MD5。每组至少保留一份，移动前逐字节复核。副本移入目标目录下的 `_重复文件隔离区`，后续查重跳过该目录。 |
| 空间体检统计 | 统计各类文件数量、体积和占比，用彩色横向柱状图显示空间分布，列出最大的 10 个文件。可导出带 UTF-8 BOM 的 `文件空间分析报表.csv`，便于 Excel 打开。 |

## 运行

完整工程包含 26 个 Java 源文件。两位成员的代码合并到同一个 `src/` 目录后即可编译。

### IntelliJ IDEA

1. 打开项目根目录，选择 JDK 17 或 21，将 `src` 标记为 Sources Root。
2. 打开 `src/Main.java`，运行 `Main.main()`。
3. 选择一个练习目录，点击“生成测试沙盒”，程序会进入含 19 个样本的独立目录。

### Windows PowerShell

在项目根目录运行以下命令。使用 JDK 17 或 21 均可生成 Java 17 兼容的字节码。

```powershell
$sources = @(Get-ChildItem -LiteralPath src -Recurse -File -Filter '*.java' | ForEach-Object FullName)
javac -encoding UTF-8 --release 17 -d out $sources
if ($LASTEXITCODE -eq 0) { java -cp out Main }
```

## 源码结构

```text
src/
├── Main.java                   Swing 启动入口
├── exception/                  非法目录异常
│   └── InvalidFolderException.java
├── model/                      文件移动记录
│   └── MoveRecord.java
├── rule/                       分类接口、抽象类及三种实现
│   ├── ClassifyRule.java
│   ├── AbstractClassifyRule.java
│   ├── TypeRule.java
│   ├── DateRule.java
│   └── SizeRule.java
├── service/                    文件处理、配置与日志
│   ├── FileScanner.java
│   ├── FolderOrganizer.java
│   ├── BatchRenamer.java
│   ├── DuplicateFinder.java
│   ├── SpaceAnalyzer.java
│   ├── RuleStore.java
│   ├── UndoLogManager.java
│   ├── HistoryLogManager.java
│   └── DemoGenerator.java
└── ui/                         主窗口、四个标签页、图表与弹窗
    ├── MainFrame.java
    ├── ToolPanel.java
    ├── OrganizePanel.java
    ├── BatchRenamePanel.java
    ├── DuplicatePanel.java
    ├── SpaceAnalyzePanel.java
    ├── BarChartPanel.java
    ├── RuleConfigDialog.java
    └── HistoryDialog.java
```

## 使用说明

- 分类和重命名只处理顶层可见普通文件。分类筛选只改变表格显示，执行时会处理完整预览计划。
- 查重和体检默认包含子目录。隔离后的文件仍占用磁盘空间，体检会计入这些文件。
- 系统拒绝磁盘根目录、系统目录和无效路径。已有同名 CSV 时，请先改名或移走旧报表。
- 规则、撤销记录和操作历史默认保存在当前用户主目录的 `.smartfolder` 文件夹。历史记录用于查询，分类撤销只保留最近一批。
