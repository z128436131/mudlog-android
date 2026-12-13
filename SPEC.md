# 钻井液试验记录 App —— 工程实现规范（SPEC）

> 供实现 Agent 使用。严格按本规范落地，保证工程可在 Android Studio 直接打开、同步、编译、运行。

## 0. 环境事实（重要）
- 本机 **没有** JDK / Gradle / Android SDK / Android Studio，实现 Agent **无法在此编译验证**。
- 因此：代码必须写成"标准 Android Studio 工程"能编译的形态；API 只用稳定公开 API；版本用下列指定稳定版本，**不要随意升级或引入额外依赖**。
- 交付物是**工程源码 + README**，用户在装有 Android Studio 的机器上打开运行。

## 1. 技术栈与版本（锁定，勿改）
- 语言：Kotlin 1.9.24
- 构建：Gradle 8.7（gradle-wrapper.properties），AGP 8.5.2
- compileSdk = 34，minSdk = 24，targetSdk = 34
- UI：Jetpack Compose，Compose Compiler 1.5.14，Compose BOM 2024.06.00，Material3
- 数据库：Room 2.6.1（用 **kapt**，不用 KSP，减少版本匹配风险）
- 设置存储：DataStore Preferences 1.1.1
- 导航：androidx.navigation:navigation-compose:2.7.7
- 生命周期：androidx.lifecycle:lifecycle-viewmodel-compose:2.8.0、lifecycle-runtime-compose:2.8.0
- Activity：androidx.activity:activity-compose:1.9.0
- JSON：com.google.code.gson:gson:2.10.1
- 协程：org.jetbrains.kotlinx:kotlinx-coroutines-android（随 lifecycle 引入即可）
- 不使用 Hilt/DI 框架；手写简单容器（见 §8）。

## 2. 应用信息
- 包名：`com.mudlog`
- App 名称（android:label）：`钻井液试验记录`
- 根目录：`D:\gongzuo\ai\MudLog\`
- 单 Activity（MainActivity），Compose 全页面。
- 纯离线，无网络权限。

## 3. 目录结构（按此建）
```
MudLog/
  settings.gradle.kts
  build.gradle.kts                (根)
  gradle.properties
  gradle/wrapper/gradle-wrapper.properties
  gradle/wrapper/README.txt       (说明：wrapper jar 由 Android Studio 首次同步自动生成)
  gradlew.bat                     (可选，文本壳；真正 jar 由 AS 生成)
  README.md                       (见 §12)
  app/
    build.gradle.kts
    proguard-rules.pro
    src/main/AndroidManifest.xml
    src/main/res/values/strings.xml
    src/main/res/values/themes.xml
    src/main/res/xml/file_paths.xml
    src/main/res/mipmap-anydpi-v26/ (可用 base 图标引用，或省略用默认)
    src/main/java/com/mudlog/
      MudLogApp.kt
      AppContainer.kt
      MainActivity.kt
      data/
        db/RecordEntity.kt
        db/RecordDao.kt
        db/Converters.kt
        db/AppDatabase.kt
        model/FieldDef.kt
        model/FieldType.kt
        model/FieldConfig.kt
        calc/CalcEngine.kt
        repo/FieldConfigRepository.kt
        repo/RecordRepository.kt
        io/CsvUtil.kt
        io/PdfBuilder.kt
        io/PrintHelper.kt
      ui/
        theme/Theme.kt
        theme/Color.kt
        theme/Type.kt
        nav/AppNavHost.kt
        list/ListScreen.kt
        list/ListViewModel.kt
        edit/EditScreen.kt
        edit/EditViewModel.kt
        detail/DetailScreen.kt
        detail/DetailViewModel.kt
        settings/SettingsScreen.kt
        settings/SettingsViewModel.kt
```

## 4. 数据模型

### 4.1 FieldType
```kotlin
enum class FieldType { NUMBER, TEXT, CALC }
```

### 4.2 FieldDef（字段定义，可序列化到 JSON）
```kotlin
data class FieldDef(
    val key: String,        // 唯一键，内置如 "reading600"；自定义 "custom_<uuid>"
    val label: String,      // 中文显示名
    val type: FieldType,
    val unit: String = "",  // 单位，如 "格度" "mL/g"；CALC 也带单位
    val calc: String = "",  // 仅 CALC 用：AV / PV / YP / RATIO / ""（其它）
    val visible: Boolean = true,
    val isBuiltin: Boolean = true,
    val order: Int = 0
)
```

### 4.3 内置字段（key / 中文 / 类型 / 单位 / calc / 默认可见 / 默认顺序）
1. `reading600` 600转速粘度 NUMBER 格度 — 可见，order 10
2. `reading300` 300转速粘度 NUMBER 格度 — 可见，order 20
3. `ratio` 动塑比 CALC 无量纲 calc=RATIO — 可见，order 30
4. `av` 表观粘度 CALC mPa·s calc=AV — 默认**不可见**，order 40
5. `pv` 塑性粘度 CALC mPa·s calc=PV — 默认**不可见**，order 50
6. `yp` 动切力 CALC lbf/100ft² calc=YP — 默认**不可见**，order 60
7. `filtrate` 滤失率 NUMBER mL/30min — 可见，order 70
8. `swelling` 膨胀容 NUMBER mL/g — 可见，order 80
9. `colloid` 胶质价 NUMBER mL/15g — 可见，order 90
10. `material` 原料 TEXT — 可见，order 100
11. `remark` 备注 TEXT — 可见，order 110

> 说明：用户口中的"膨钠容"= 膨胀容（key=swelling）。动塑比=ratio。

### 4.4 计算引擎 CalcEngine（放 data/calc/CalcEngine.kt）
输入两个原始读数（Double?），输出派生值（都返回带格式化的字符串 + Double）：
- AV（表观粘度, mPa·s） = θ600 / 2
- PV（塑性粘度, mPa·s） = θ600 − θ300
- YP（动切力, lbf/100ft²） = θ300 − PV = 2·θ300 − θ600
- YP_Pa（Pa） = 0.511 × YP   （仅内部/可选显示）
- RATIO（动塑比，无量纲） = YP / PV （PV≠0 时；否则 null）

实现：
```kotlin
object CalcEngine {
    data class Derived(val av: Double?, val pv: Double?, val yp: Double?, val ratio: Double?)
    fun compute(r600: Double?, r300: Double?): Derived {
        if (r600 == null || r300 == null) return Derived(null, null, null, null)
        val av = r600 / 2.0
        val pv = r600 - r300
        val yp = 2.0 * r300 - r600
        val ratio = if (pv != 0.0) yp / pv else null
        return Derived(av, pv, yp, ratio)
    }
    // 统一格式化：保留最多 2 位小数，去尾零
    fun fmt(v: Double?): String = if (v == null) "" else {
        val b = java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros()
        b.toPlainString()
    }
}
```

### 4.5 RecordEntity（Room）
- id: Long PK autoGenerate
- name: String（记录名/试验名称）
- testDate: Long（试验日期，epoch millis，默认当天）
- createdAt: Long
- updatedAt: Long
- valuesJson: String（Map<String,String> 经 Gson 序列化；存放所有字段值，键=FieldDef.key；CALC 字段不存）

`Converters.kt` 用 Gson 做 `Map<String,String>` <-> String 的 TypeConverter（或直接在实体里存 String，仓库层负责解析；二选一，保持简单：实体直接存 valuesJson: String，仓库暴露解析后的 Map）。

DAO：
- `@Query("SELECT * FROM records ORDER BY testDate DESC, id DESC") fun observeAll(): Flow<List<RecordEntity>>`
- `@Query("SELECT * FROM records WHERE id=:id") suspend fun getById(id: Long): RecordEntity?`
- `@Insert(onConflict=REPLACE) suspend fun upsert(e: RecordEntity): Long`
- `@Query("DELETE FROM records WHERE id=:id") suspend fun delete(id: Long)`

## 5. 字段配置存储（FieldConfigRepository）
- 用 DataStore Preferences，键 `field_config_json` 存 `List<FieldDef>` 的 JSON（Gson）。
- `val config: Flow<List<FieldDef>>` —— 首次无数据时写入默认内置字段（§4.3）。
- `suspend fun save(list: List<FieldDef>)`
- 工具：`fun nextOrder(list): Int`、增自定义字段、删自定义字段、上下移动顺序、切换 visible。
- 合并规则：读取时确保内置字段都存在（防止旧数据缺字段）；排序按 order 升序。

## 6. 记录仓库（RecordRepository）
- `val records: Flow<List<RecordEntity>>`（直接来自 DAO）
- `suspend fun get(id): RecordEntity?`
- `suspend fun save(id: Long?, name: String, testDate: Long, values: Map<String,String>): Long`
- `suspend fun delete(id)`
- `suspend fun exportAll(fieldConfig): List<RecordEntity>` 用列表即可
- 批量导入：`suspend fun importRecords(rows: List<Pair<name, testDate, Map<String,String>>>)`

## 7. 计算展示
- 编辑页/详情页：CALC 字段的值在渲染时由 CalcEngine 从 `reading600/reading300` 的当前值实时计算，**不落库**。
- 若两个读数任一为空，CALC 显示空。

## 8. 手动 DI（AppContainer）
```kotlin
class AppContainer(context: Context) {
    val db = Room.databaseBuilder(context, AppDatabase::class.java, "mudlog.db").build()
    val recordRepo = RecordRepository(db.recordDao())
    val fieldRepo = FieldConfigRepository(context)
}
class MudLogApp : Application() {
    lateinit var container: AppContainer
    override fun onCreate() { super.onCreate(); container = AppContainer(this) }
}
```
Activity/Compose 通过 `(application as MudLogApp).container` 取仓库；ViewModel 用 `viewModel(factory = ...)` 手写 Factory 注入。

## 9. UI（Compose + Material3）
### 9.1 导航路由
- `list` 列表页（起点）
- `edit?recordId={recordId}` 新增/编辑（-1 表示新增）
- `detail/{recordId}` 详情
- `settings` 字段管理

### 9.2 列表页 ListScreen
- 顶部 TopAppBar 标题「钻井液试验记录」，右侧菜单/图标：导入(Import)、导出(Export)、打印(Print)、字段设置(Settings)。
- 正文 LazyColumn：每项卡片显示 `试验日期(yyyy-MM-dd)` + `名称`，副行显示「动塑比=xx」（若可算）。点击进详情。
- 空态提示「暂无记录，点右下角 + 新增」。
- FAB「+」进编辑页（新增）。
- 长按/滑动删除（简单起见：卡片右侧删除图标 + 确认弹窗）。

### 9.3 编辑页 EditScreen
- 顶部：名称输入框、试验日期（点开 DatePickerDialog 选择，默认当天；展示 yyyy-MM-dd）。
- 其余按 `fieldConfig`（仅 visible）的 order 顺序渲染：
  - NUMBER/TEXT：OutlinedTextField。NUMBER 限制数字键盘、只接受数字/小数点；带单位后缀。
  - CALC：只读展示框，值来自 CalcEngine 实时计算，带单位。
- 底部保存按钮：校验（名称可空则默认用日期）。
- 新增 vs 编辑：编辑时预填。

### 9.4 详情页 DetailScreen
- 顶部返回 + 标题（名称或日期）。
- 只读展示：日期、名称、各 visible 字段（含 CALC 计算值），底部按钮：编辑 / 打印本条 / 分享PDF / 删除。

### 9.5 字段管理 SettingsScreen
- 列出所有字段（内置 + 自定义），每行：拖动手柄（用上/下箭头按钮实现即可）、字段名、显隐 Switch、自定义字段可删除（内置不可删）。
- 「+ 新增自定义字段」弹窗：输入名称、选择类型(数字/文本)、可选单位 → 生成 key=`custom_<uuid>`，追加到末尾。
- 保存即持久化到 FieldConfigRepository。
- 说明文案：「不需要记录的字段可关闭显示或移到末尾」。

## 10. 导入 / 导出（CSV）
- 文件选择：`ActivityResultContracts.CreateDocument("text/csv")` 导出；`OpenDocument(arrayOf("text/csv","text/comma-separated-values","text/plain"))` 导入。
- CSV 编码：**UTF-8 带 BOM**（`\uFEFF` 开头），保证 Excel 中文不乱码。
- 导出列：`名称, 试验日期` + 当前 **visible** 字段（按 order）的 label；行值取 values map（CALC 字段导出计算值）。
- CSV 读写要正确转义：字段含逗号/引号/换行时用双引号包裹，内部引号加倍。
- 实现 `CsvUtil`：`fun build(header: List<String>, rows: List<List<String>>): String`、`fun parse(text: String): List<List<String>>`（自写解析器，支持引号与转义）。
- 导入：解析首行为表头，按 label 匹配当前字段（含自定义）→ 构造 records，逐条插入；完成后 Toast/提示「导入 N 条」。日期列支持 yyyy-MM-dd。

## 11. 打印 / PDF
- `PdfBuilder`：用 `android.graphics.pdf.PdfDocument` + `Canvas` + `Paint` 生成 A4 PDF（A4 = 595×842 pt）。中文用默认字体（Paint 默认支持中文）。
- 内容：标题「钻井液试验记录」+ 生成时间；每条记录一块：日期、名称、各 visible 字段（含 CALC 值）逐行「标签：值 单位」；超过一页自动分页。
- 生成到 `context.cacheDir` 下临时文件 `mdlog_<ts>.pdf`。
- 打印：`PrintManager.print(jobName, adapter, PrintAttributes)`，adapter 为自定义 `PrintDocumentAdapter`（`onWrite` 时把已生成 PDF 拷贝到目标 `ParcelFileDescriptor`）。
- 分享：`FileProvider` + `Intent.ACTION_SEND`（type application/pdf）。
- AndroidManifest 注册 `FileProvider`（authorities=`${applicationId}.fileprovider`），`res/xml/file_paths.xml` 暴露 `cache-path`。

## 12. README.md 内容
- 如何打开：Android Studio（Hedgehog 2023.1.1 及以上）→ Open → 选 MudLog 目录 → 等待 Gradle 同步（首次会自动下载 Gradle 8.7 与依赖，需联网）→ Run 'app'。
- 关于 gradle-wrapper.jar：本工程未附带二进制 wrapper jar，Android Studio 首次 Sync 会自动生成；若用命令行，先执行 `gradle wrapper --gradle-version 8.7`。
- 功能说明、字段说明、动塑比公式说明、导入导出/打印用法。
- 已知：纯离线；CSV 用 UTF-8 BOM 兼容 Excel。

## 13. 编码要求
- 全部 UI 文本用中文；代码注释用中文；类名/函数名英文。
- 只用上述锁定依赖，不新增库（不引 Hilt、不引 OpenCSV、不引 POI）。
- Compose 使用 Material3；确保所有 import 完整。
- Room 用 kapt：app/build.gradle.kts 里 `plugins { id("kotlin-kapt") }`，dependencies `kapt("androidx.room:room-compiler:2.6.1")`。
- gradle.properties：`android.useAndroidX=true`、`org.gradle.jvmargs=-Xmx2048m`、`kotlin.code.style=official`。
- settings.gradle.kts 用 pluginManagement + dependencyResolutionManagement(google(), mavenCentral())。
- 写完全部文件后，自查：包名/类名/导入/调用签名一致；Room 实体注解齐全；Compose 状态用 `collectAsStateWithLifecycle`（lifecycle-runtime-compose）。
- 每个关键文件顶部写一句中文用途注释。
