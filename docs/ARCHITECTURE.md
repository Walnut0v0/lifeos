# 系统架构与技术方案

## 本机补充计划
LocalFocusPolicy为纯合并/编辑校验，LocalFocusStore私有文档独立于PlanStore。PlanRuntime先派生云端暂停有效时段，再与本地段合并；云端focus/未知优先，free被本地focus拆分。内部本地任务ID含冒号，线上任务ID校验不允许冒号，因此无跨来源ID碰撞。执行视图不回写或抬高云端revision；每次重算重新排除过期云端。LocalPlanActivity仅提供本机段编辑，提交在PlanStore快照锁内重新校验，IO准备扫描在后台，不增加依赖/权限或保活服务。

LifeOS 规划端 → 版本化计划接口 → 本地计划存储 → 调度与状态机 → 策略引擎 → Android 管控适配器 → 本地诊断/执行记录 → 授权同步/复盘。

## 技术选型
Kotlin、Jetpack Compose、Gradle Kotlin DSL、Android SDK，Android Studio/ADB 调试，VS Code/Codex 开发，GitHub Actions 构建。SDK 版本根据可用稳定工具链和实机 API 选择并锁定。第一阶段使用最少依赖和 DataStore 或 SharedPreferences 保存必要状态；后续 Room 保存计划和记录，WorkManager 用于非精确定时同步，网络模块独立。
 
## 模块职责
- device/permissions：设备、权限、连接状态、自启动/后台设置操作说明。
- apps：PackageManager 启动入口查询、应用元数据与后续分类库。
- focus：纯 Kotlin 状态机（Idle、Scheduled、Active、Bypass、Fault）；手动会话使用 elapsedRealtime 单调时钟；计划使用绝对时间及明确时区。重启后单调时钟不可沿用，手动会话只在可安全确认原截止时间时恢复，否则停止。过期和异常配置放行。
- scheduler：AlarmManager 精确闹钟（授权时），开始/结束均注册，时间改变、开机、解锁、重连重新计算。Doze 配额和厂商限制可能造成延迟；每次事件检查时间，禁止延迟回调造成超期管控。WorkManager 不承担精确边界。
- policy：安全白名单、单应用覆盖、分类策略；Phase 01 仅明确选择的非关键测试目标黑名单。
- enforcement：AccessibilityService，仅必要窗口事件包名；GLOBAL_ACTION_HOME 与无障碍覆盖层独立实验，处理自身窗口、重复事件、防循环。到点时尝试利用当前已知前台包名，信息不足不得误拦截；必要时测试 UsageStats 补充方案并说明独立授权与局限。
- diagnostics：本地结构化事件、时间误差、服务连接状态、测试结果；默认不持久化完整应用打开历史。可选详细记录仅在正式功能获得同意后开启。
- sync（后期）：可替换数据源接口；OAuth/HTTPS；校验 schema、版本、时间和冲突，离线缓存、失败重试、导出预览。不得将个人数据写入公共仓库。

## 接口示例（模拟数据）
```json
{"schema_version":1,"schedule_version":12,"timezone":"Asia/Shanghai","tasks":[{"task_id":"T001","title":"示例学习任务","start_at":"2026-12-01T10:00:00+08:00","end_at":"2026-12-01T11:30:00+08:00","focus_mode":"study"}]}
```
实际字段、同步源和冲突策略在 Phase 05 确认。任务标题也可能含个人信息，按数据最小化原则处理。

## 工程目录
android/（app、Gradle wrapper、构建配置）；docs/；tests/；tasks/ACTIVE.md；README.md；AGENTS.md；handoff.md。依赖版本锁定，测试 APK 使用独立测试签名；正式密钥不进仓库。
 
## 参考文档
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService
- https://developer.android.com/training/package-visibility
- https://developer.android.com/develop/background-work/services/alarms/schedule
- https://developer.android.com/reference/android/os/SystemClock
- https://developer.android.com/topic/security/data

## Phase 01 能力探索
以 tests/PHASE01_CAPABILITY_MATRIX.md 为完整验证矩阵。权限诊断区分公开 API 检测与厂商手动确认；UsageStats 可选补充前台事件与使用时长，前台服务、悬浮窗、屏幕固定独立验证，依据结果选择最少必要权限。荣耀卡片锁定和后台管理通过手动系统配置验证。高级受管设备机制仅调查，另行授权专用设备实验；普通应用不承诺禁止用户强停、撤权或卸载。

## 在线同步方向（待后续实现）
用户在ChatGPT调整日程 → 授权工具/自定义GPT Action → 私有版本化计划数据源 → 手机自动同步并校验 → 本地执行。现有私有Sheets可作为候选数据源，部署和连接方式后续验证。当前普通聊天能否写入该目的地必须实测，不能假设任意会话自动可读。同步服务采用认证、最小数据范围、可撤销授权和最近同步状态；手机号、消息内容和屏幕信息不参与此流程。当前API与Action文档依据：[开发quickstart](https://developers.openai.com/api/docs/quickstart)、[GPT Actions](https://developers.openai.com/api/docs/actions/introduction)。当前仅记录技术方向，未部署服务或创建凭证。

## 分类与白名单实现
AppClassifier为纯Kotlin：用户修正 > 内置公开常见包名 > Android分类 > 名称/包名关键词 > 待分类，带来源和置信度。AppRules在私有SharedPreferences保存人工分类、类别允许、三态应用例外和最近分类；旧白名单迁移为单独允许，人工修正不被刷新覆盖。新发现应用先单独关闭。运行策略仍以安全保护优先，单应用例外高于类别。会话开始固定有效白名单和非关键第三方集合，专注中禁止编辑。

FocusHome及无障碍计时覆盖层均提供白名单启动、普通退出10秒确认、明确应急解除。通知仅提供返回计时，旧Lab通知仍保留立即停止。没有自动系统锁屏、隐藏安全入口、阻止撤权或卸载。

## v0.4.0在线计划初版
ScheduleEngine/Codec为纯绝对时间规则与完整快照校验；PlanStore AtomicFile持久化，SyncAdapter隔离HTTPS源。PlanRuntime在主线程重新判定当前任务，AlarmManager下一边界；手动会话仍单调时钟，计划会话显式planned且最长24小时，不因重启延长。锁屏不拉起Activity。WorkManager负责非精确同步与统计，缓存执行不等待网络。UsageTimeline纯逻辑重排去重/切分/未知状态，UsageCollector仅UsageStats必要事件与私有文件。IntegrationHooks由flavor提供，lab不引用网络或WorkManager。桥接服务仅单用户参考实现，稳定HTTPS与ChatGPT授权发布端尚待配置。

## v0.4.2重连与暂停原因
绝对计划的执行就绪状态和用户暂停决定分开。PLAN_PERMISSION_LOST、WHITELIST_PERMISSION_LOST、SERVICE_UNBOUND只停止当前管控并放行，不将整段任务记录成用户解除；已有自动执行许可且服务/使用访问真实恢复后，按原绝对起止重新执行，不延长截止时间。用户确认结束、应急结束、USER_STOP和执行故障继续抑制本段自动重启。PlanStopPolicy为两变体共享纯逻辑并有回归测试。

## v0.4.6 暂停预算与退出配额
FocusBudgetPolicy/PauseState为纯逻辑；FocusBudget在独立私有SharedPreferences保存当前任务键、已用/预留暂停、单调钟起点/启动编号、自然月计数及退出回执，不保存理由正文。预留额度让截止时间一次更新，提前继续结算实际耗时，避免每个tick重建会话；重启结束临时暂停并计入预留额度。
EffectiveSchedule从不可变云端快照派生本地时段，顺延焦点任务并封顶下一任务起点、有效期和24小时上限；原始计划版本与云端时段不回写。PlanRuntime、今日时间轴、GPT申请上下文与同步状态采用有效时段。手动会话保持elapsedRealtime并记录有限pauseExtension。
FocusExitDialog统一暂停、GPT及理由结束，所有生产专注直接退出按钮移除；锁屏精简页先交系统解锁。按会话随机token防止对话框跨任务误扣，配额先同步提交幂等回执再停止；按有效时段抑制理由结束后的本段重启。旧Lab调试短测仍可停止。断开同步清凭证与上传，不清有效缓存/自动执行许可。

## v0.4.7 到点展示与桌面小组件
FocusArrival在每次有效计划协调后尝试一次主页到达请求；持久化attempted/visible键避免无限抢回前台，Main专注页面在RESUMED且未锁屏时确认visible。服务仅在当前Usage与无障碍已知普通应用/桌面一致时请求，系统安全与未知窗口延后；锁屏不消耗尝试。网络同步、逻辑生效、覆盖层和页面展示分别记状态。
FocusWidgetProvider使用原生RemoteViews与128px圆环，只展示通用时段/进度及下段时间。边界和暂停更新；已有识别服务顺便每分钟刷新，不新建保活服务或精确轮询。公开系统桌面pin流程由用户确认，支持移除，无新依赖/权限。
临时专注的GPT变更入口绑定本次随机token和请求时计划版本；只有新有效版本且当前为自由/无专注时才交接停止。单纯打开/返回、旧版本、其他会话或无效计划不能结束临时专注。

## v0.4.8 执行连续性
ExecutionContinuityPolicy在事件入口以uptime拒绝积压/逆序窗口；旧事件不提供现在的前台依据。FocusExecution只复用既有无障碍服务做已授权的有限专注foreground工作，按flavor隔离specialUse。RuntimeJournal与原100条窗口ring独立，异步批量保存固定关键状态；ExecutionPulse用uptime检测清醒调度间断并将本进程主线程栈就地归为固定类别，不保存原栈。FOREGROUND_SERVICE_SPECIAL_USE并不绕过后台启动限制或系统强停，失败受预算限制。BOOT_COUNT缓存仅进程内。

## v0.4.10 设置入口的页面级判定
SettingsEntryCatalog解析公开Settings Intent的根组件、alias与控制组件，SettingsEntryPolicy以控制优先判断。在ForegroundContinuity只携带已验证设置包的Activity类名；切换、暂停、监测间断或撤权丢弃。AS使用此精确首页判定作为单独例外，不把设置整包加入managed。根组件与控制组件冲突或不识别时放行，保护系统最终控制；周期检查在页面改变时及时撤层。

## v0.4.11 预装应用逐项许可
AppRules.managedSystemApps默认空，写入前要求系统且可启动、非关键角色并校验全部所选项目，保存明确单应用关闭例外。AppCatalog默认保护系统应用，只有正式白名单扫描/执行显式manageSelectedSystem=true时才使用许可；Lab独立路径默认不受影响。PlanRuntime.prepare及手动正式专注刷新managed快照，普通策略继续以关键保护和单应用例外优先。配置拒绝不停止会话。


## v0.4.12 过时窗口后的有限重确认
晚到且早于已有新鲜窗口的事件不擦除更新证据；其它过时窗口仍放行。内存仅保存非关键受限目标提示，与同目标更晚的新鲜ACTIVITY_RESUMED交叉确认；未知/系统新鲜窗口优先并清除提示，旧候选或交互不能恢复。独立观察线程固定间断码/心跳年龄不含包名或栈内容、不上传，保留原2048条/48小时限制。此修正不代表解决进程暂停，见tests/CALL_UNLOCK_VERIFICATION.md。


v0.4.13：覆盖层编号可能在addView返回后才分配，事件匹配前仅从自身已附着View刷新编号；不读取其它窗口/节点，不持久化编号。真实Home和系统事件继续优先放行；该候选仍需完整电话/解锁真机验证。


## v0.4.14 有限系统托管检查
online有效白名单会话内使用已有精确闹钟权限的ELAPSED_REALTIME一次性显式私有广播，约30秒/实际剩余时间，非唤醒、过期/撤权/停止取消、原token和抑制有效，不绕过强停。无新权限/内容采集/上传，Lab无此组件。普通设置首页确证后请求HOME，控制/未知页不退出；同步排队离开主线程。后台回调不等于厂商永不暂停，见EXECUTION_GUARD_VERIFICATION报告。
