# 钻井液试验记录（MudLog）

一个**纯离线**的安卓应用，用于记录钻井液（泥浆）室内试验数据：600/300 转速粘度、滤失率、
膨胀容、胶质价、原料、备注等，并自动计算**表观粘度、塑性粘度、动切力、动塑比**。
支持 CSV 导入导出（UTF-8 BOM，Excel 不乱码）、生成 A4 PDF 打印、PDF 分享。

---

## 1. 如何打开与运行

1. 安装 **Android Studio Hedgehog (2023.1.1) 或更高版本**。
2. 菜单中选择 **Open**，指向本目录 `MudLog/`（不是它的父目录）。
3. 等待 **Gradle Sync** 完成：首次会自动下载 Gradle 8.7 与全部依赖，**需要联网**。
4. 选择设备/模拟器，点 **Run 'app'**。

### 关于 gradle-wrapper.jar

本工程**没有附带二进制** `gradle/wrapper/gradle-wrapper.jar`（生成环境无法产出二进制）。
两种处理方式：

- **Android Studio**：首次 Sync 会自动补生成 wrapper jar 与 `gradlew`，无需手动操作。
- **命令行**：先执行
  ```
  gradle wrapper --gradle-version 8.7
  ```
  之后可用 `gradlew.bat assembleDebug`。

`gradlew.bat` 已附带，但它是"文本壳"：如果 wrapper jar 不存在，会打印明确的解决提示后退出，
不会抛出一堆 Java 异常。

### 版本（锁定，勿改）

| 组件 | 版本 |
|---|---|
| Kotlin | 1.9.24 |
| Gradle | 8.7 |
| AGP | 8.5.2 |
| compileSdk / targetSdk | 34 |
| minSdk | 24（Android 7.0） |
| Compose Compiler | 1.5.14 |
| Compose BOM | 2024.06.00（Material3） |
| Room | 2.6.1（kapt） |
| DataStore Preferences | 1.1.1 |
| Navigation Compose | 2.7.7 |
| Lifecycle | 2.8.0 |
| Activity Compose | 1.9.0 |
| Gson | 2.10.1 |

JDK 要求 17（AGP 8.5 的要求），Android Studio 自带。

---

## 2. 目录结构

```
MudLog/
├─ settings.gradle.kts / build.gradle.kts / gradle.properties
├─ gradle/wrapper/…            # Gradle 8.7 配置（jar 由 AS 生成）
├─ gradlew.bat                 # 命令行入口（文本壳，带缺 jar 提示）
└─ app/
   ├─ build.gradle.kts         # Compose + Room(kapt) + DataStore + Navigation
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml   # 单 Activity、FileProvider、无任何网络权限
      ├─ res/values/{strings,themes}.xml, res/xml/file_paths.xml
      └─ java/com/mudlog/
         ├─ MudLogApp.kt       # Application，创建 AppContainer
         ├─ AppContainer.kt    # 手动 DI（DB / 两个仓库 / PrintHelper）
         ├─ MainActivity.kt    # 单 Activity + Compose
         ├─ data/
         │  ├─ model/          # FieldType / FieldDef / FieldConfig（内置字段与合并规则）
         │  ├─ calc/           # CalcEngine（AV/PV/YP/动塑比）
         │  ├─ db/             # RecordEntity / RecordDao / Converters / AppDatabase
         │  ├─ repo/           # FieldConfigRepository(DataStore) / RecordRepository
         │  ├─ io/             # CsvUtil / PdfBuilder / PrintHelper
         │  └─ print/          # EscPos（ESC/POS 指令）/ ThermalPrinter（BLE 通道）
         └─ ui/
            ├─ theme/          # Color / Type / Theme
            ├─ nav/            # AppNavHost + Routes
            ├─ common/         # 日期换算、单位拼接、Toast
            ├─ list/           # ListScreen + ListViewModel
            ├─ edit/           # EditScreen + EditViewModel
            ├─ detail/         # DetailScreen + DetailViewModel
            ├─ printer/        # PrinterScreen + PrinterViewModel（蓝牙小票）
            └─ settings/       # SettingsScreen + SettingsViewModel
```

---

## 3. 功能说明

### 3.1 记录列表（首页）

- 每张卡片显示 **试验日期 + 名称**，副行显示 **动塑比 = xx**（两个读数齐全时才显示）。
- 点击卡片进入**详情**；右下角 **+** 新增。
- 卡片右侧**删除**图标，二次确认后删除。
- 右上角齿轮 = 字段管理；右上角「⋮」菜单 = 导入 CSV / 导出 CSV / 打印全部。

### 3.2 新增 / 编辑

- 顶部：**名称**（留空时自动用试验日期命名）、**试验日期**（点开日历，默认当天）。
- 其余按「字段管理」里的顺序渲染：
  - **数字字段**：数字键盘，只接受数字与一个小数点；右侧显示单位。
  - **文本字段**：普通输入。
  - **CALC 字段**（动塑比 / 表观粘度 / 塑性粘度 / 动切力）：只读，输入读数时**实时算出**，不写库。
- 底部「保存」写库并返回。

### 3.3 详情

只读展示日期、名称、全部可见字段（含自动计算值），底部四个按钮：
**编辑 / 打印 / 分享 PDF / 删除**。

### 3.4 字段管理

- 列出全部字段（内置 11 个 + 自定义）。每行：名称、类型/单位/来源说明、**上移 / 下移**、
  **显示开关**；自定义字段多一个**删除**按钮（内置字段不可删）。
- 所有修改**立即持久化**（DataStore），不需要额外"保存"。
- 「+ 新增字段」：填名称、选类型（数字 / 文本）、可选单位，生成 `custom_<uuid>` 追加到末尾。

> 不需要记录的字段：关掉「显示」即可——它不再出现在录入页、详情页与导出列中，
> 历史数据仍保留在库里。

### 3.5 蓝牙小票打印（BLE 热敏机）

- 入口：列表页「⋮」→ **蓝牙小票打印**（打印全部）；详情页 → **小票打印（蓝牙热敏机）**（当前记录）。
- 流程：授予蓝牙权限 → 扫描 BLE 设备 → 点设备名连接 → 「测试打印」验证链路 → 「打印小票」。
- 连接后自动发现服务，取**第一个可写特征**（WRITE / WRITE_NO_RESPONSE）作为发送通道，
  无需在代码里写死 UUID。
- 打印参数：**58mm 热敏纸**（可打印 48mm / 每行 32 半角字符）、**ESC/POS** 指令、
  文本 **GBK** 编码、结尾走纸 3 行 + 全切纸（`GS V 0`）。
- 数据口与 PDF/CSV 一致：按「字段管理」里**可见字段的顺序**输出，CALC 字段打印实时计算值。
- 权限：Android 12+ 申请 `BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT`；Android 11 及以下申请定位权限
  （系统对 BLE 扫描的硬性要求）。

---

## 4. 计算公式（SPEC §4.4）

| 名称 | 符号 | 公式 | 单位 |
|---|---|---|---|
| 表观粘度 | AV | θ600 / 2 | mPa·s |
| 塑性粘度 | PV | θ600 − θ300 | mPa·s |
| 动切力 | YP | θ300 − PV = 2·θ300 − θ600 | lbf/100ft² |
| 动塑比 | RATIO | YP / PV（PV ≠ 0 时） | 无量纲 |

- 两个读数任一为空 → 全部计算值显示为空。
- 统一格式化：最多两位小数、去掉尾零（如 `1.50 → 1.5`，`2.005 → 2.01`）。
- 参考换算：YP(Pa) = 0.511 × YP(lbf/100ft²)（本版本不单独显示）。

---

## 5. 导入 / 导出 CSV

- **导出**：菜单 → 导出 CSV → 选保存位置。列顺序 = `名称, 试验日期` + 当前**可见**字段（按排序），
  CALC 字段导出的是**计算值**。编码 **UTF-8 带 BOM**，Excel 双击打开中文不乱码。
- **导入**：菜单 → 导入 CSV → 选文件。首行为表头，按**字段中文名**匹配（含自定义字段），
  日期列支持 `yyyy-MM-dd`（也兼容 `yyyy/M/d`）；CALC 列会被忽略（避免与计算值冲突）。
  完成后提示「导入 N 条记录」。
- 转义规则：单元格含逗号 / 双引号 / 换行时用双引号包裹，内部双引号写成两个双引号。

导出样例：

```csv
名称,试验日期,600转速粘度,300转速粘度,动塑比,滤失率,膨胀容,胶质价,原料,备注
1号井浆,2026-12-12,46,30,1.75,4.5,12,8,膨润土,"含盐,需复配"
```

---

## 6. 打印 / PDF

- **打印全部**：菜单 → 打印全部记录，调起系统打印界面（可存为 PDF 或直连打印机）。
- **打印单条 / 分享 PDF**：详情页按钮。
- PDF 为 **A4（595×842 pt）**，内容：标题「钻井液试验记录」+ 生成时间 + 记录数，
  然后逐条列出日期、名称、各可见字段「标签：值 单位」；超出一页自动分页。
- 生成文件位于应用缓存目录 `cacheDir/mdlog_<时间戳>.pdf`，分享走 `FileProvider`
  （authorities = `com.mudlog.fileprovider`）。

---

## 7. 已知说明

- **纯离线**：不声明任何网络权限，数据只存本机（Room + DataStore）。
- CSV 用 **UTF-8 BOM** 以兼容 Excel；若用其它工具导入，BOM 会被自动忽略。
- 本工程未内置启动图标（manifest 未设置 `android:icon`），系统显示默认图标；
  如需自定义，放入 `res/mipmap-*` 并在 `AndroidManifest.xml` 的 `<application>` 上加
  `android:icon="@mipmap/ic_launcher"`。
- 卸载应用会清空全部数据，重要记录请先导出 CSV 或 PDF。
