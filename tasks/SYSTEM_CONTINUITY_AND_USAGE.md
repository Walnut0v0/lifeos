# P0 — 执行连续性、前台恢复与系统级使用统计

基线 ui-redesign @ df342723；手机最后核实 v0.4.13-alpha / 44。实际开始前核对本地最新成果，不回退已完成的修改。此任务优先于 UI Stage3，延续 ENFORCEMENT_REGRESSION.md 的安全/隐私边界；允许独立小版本迭代。阅读 tests/AFTERNOON_EXECUTION_GAP.md、EXECUTION_GAP_INCIDENT.md、CALL_UNLOCK_VERIFICATION.md、CONTINUITY_VERIFICATION.md。此前 applyPlannedTask 未初始化辅助识别的假设已被 reschedule 路径排除，不重复修复。

## A. P0 执行连续性：先取证，后定向修复
已确认主/独立观察线程有约25、30、16分钟近似同步的 uptime 间断，且用户报告漏拦、前台使用片段与间断重叠、到期延迟；这支持进程级或系统级执行停顿，不能单凭证据认定具体 MagicOS 冻结机制。另一条系统过渡窗口故障独立存在。
1. 用户已人工确认荣耀自启动、关联启动、后台活动三项，省电关闭；保留44号当前基线，核对真实 FGS、电池豁免和厂商确认状态。先自然使用一段至少2小时的有效专注（无持续ADB、频繁主动唤起、重装、后台诊断轮询等干扰），记录开始/结束、自然解锁及实际尝试、状态、最长清醒间断；若中途失败先保存现场。无用户测试配合标 NOT RUN，不假定通过。区分深睡眠与清醒时钟、进程存活与线程执行。
2. 在用户授权的独立复现试验中，使用电脑 ADB 或设备 System Tracing/Perfetto 进行有界系统侧诊断；提前准备一次有明确起止时间、大小上限的循环追踪（若系统支持）。优先只采调度、线程运行/等待、CPU idle、相关系统进程生命周期及本应用进程/服务重要性；不用截图、录屏、输入、通知内容、网络正文、全量无关 logcat。用进程 PID/启动代际、uptime/elapsed/wall 锚点将 EXECUTION_AWAKE_GAP 与 OBSERVER_AWAKE_GAP、旧窗口事件、计划边界对齐。检查 dumpsys activity processes/services、系统公开可见的冻结/调度状态、ApplicationExitInfo（仅本应用原因/时间/重要性）；只读且先于主动打开 LifeOS，不读取其它应用内部数据。实际可用的字段/事件由设备支持决定；系统追踪本身可能改变调度条件，分别标记自然测试和诊断测试。
3. 输出区分：主线程阻塞（观察线程仍前进）、全进程无调度/冻结证据、系统广泛停顿、退出/重启、未知。没有直接证据时保留候选；不能以当前前台标志或一次10秒成功推断历史正常。任何系统级诊断必须显式授权、有限采集、用户可停止，原始追踪仅本地私有 work、脱敏结论才入仓；无可用ADB/系统接口就报告缺口。
4. 只有根据证据再选择修复：内部阻塞走 D，厂商限制走官方用户配置及可行性评估。不要盲目增轮询、空FGS、唤醒锁、壁纸、播放音频、多进程互相拉起、隐藏API、root、自动授权或绕过强停。系统恢复后按绝对时间重新判定，过期放行，不回放陈旧事件或延长结束。无法保证进程运行时明确降级，不承诺永久保活。

## B. P0 统一前台状态机
已复现：设置普通首页识别成功→拦截层附着→部分SystemUI→安全撤层→缺少更新确认，长期放行；双线程心跳正常。现有 SystemUiRecoveryPolicy 要求保护事件之后同目标的新鲜恢复/交互事件（200–2000ms），过渡消失未必产生新事件。
- 先记录并用虚构事件序列重放当前失败链。将 ForegroundContinuity、WindowRecoveryPolicy、SystemUiRecoveryPolicy、OwnOverlayWindowPolicy 与服务中的临时字段整理为统一的、可单元测试的 reducer/state machine：事件来源/角色/时钟/序号、前台候选、真实系统过渡、证据有效期、策略判定、覆盖层状态各自独立。状态至少 confirmed_allowed / confirmed_restricted / protected / transition_unknown；生命期与计划计时分开。
- 研究公开 API 可否提供可靠的过渡结束及前台确认信号（含系统事件元数据、已授权 UsageStats）。仅在可靠确认系统控制已退出且当前确为同一普通受限应用/已验证普通设置首页时恢复；无证据时放行、degraded/unknown、可见提示及有限等待。不能靠固定延时、旧候选或忽略所有 SystemUI/Home 事件强制恢复；不扩大读屏、窗口层级、手势权限。关键系统、电话、权限页、应用详情、强停、卸载、撤权、未知设置页面优先安全放行。
- 覆盖层使用自身身份和实际附着状态；对切换、乱序/过时事件、真实Home、锁屏、电话、音量条、通知栏、最近任务、普通设置/系统控制页、暂停/到期分别回归。记录动作请求/附着/用户实际观察分开，不把覆盖层附着当视觉拦截成功。
- 保留已有明确用户退出、配额、故障放行和系统最终控制；有限故障恢复不可覆盖主动退出。避免重拉页面/无限循环。无需全量重写。

## C. P0/P1 系统侧手机使用统计（用户新增要求）
核心：依靠 Android 系统自己保留的使用事件，LifeOS 运行中断后尽可能回补；与拦截服务、专注会话独立。系统回补可证明可观测的应用使用，不证明当时管控执行成功。现有 UsageCollector.collect() 已用 UsageStatsManager.queryEvents 重算今天/昨天，不能重复造轮子；优先修复覆盖、持久化、上传及统计口径。
- 使用已授权 PACKAGE_USAGE_STATS / UsageStatsManager.queryEvents，限必要事件：ACTIVITY_RESUMED/PAUSED（可验证的停止事件补充）、SCREEN_INTERACTIVE/NON_INTERACTIVE、KEYGUARD_SHOWN/HIDDEN、DEVICE_STARTUP/SHUTDOWN；仅包名、类型、时间，必要的本地活动状态元数据不上传类名。不读页面、消息、通知正文、输入、屏幕、坐标或联系人。queryUsageStats/queryAndAggregateUsageStats 仅交叉核对粗粒度聚合，不把超出边界的时间桶当精确时间线。系统留存只有几天且用户未解锁状态可能返回 null；MagicOS 实测验证，不承诺所有事件都可恢复。
- 统计独立于是否专注、是否开着 LifeOS 界面及是否在线。正常 WorkManager 后台收集；启动、解锁/服务恢复、进程间断检测、网络恢复等触发有界回补。把采集与网络同步解耦，采集失败不能阻止日程同步；禁止秒级扫描整日事件。持久保存最后成功覆盖游标/启用时间/权限状态，按天或有限窗口增量查询+重叠去重、暖启动状态恢复；必要时重算受影响的日/区间，保留旧有效结果，不能因系统日志已过期把历史覆盖为零。仅在用户授权期间回补；撤权/关闭采集立即停止后续读取与上传，不绕过授权。
- 测试 null/空结果/异常、重启、锁屏、长间断、系统事件过期、时间回拨、跨午夜、分屏、重复事件、未闭合区间；明确来源、coverage 与缺失。空事件不必然表示未使用；未知屏幕/锁屏/前台状态不按0计。记录真实可观测覆盖，合并连续相同缺失原因，避免大量碎片占满单元格。屏幕 interactive、已解锁交互、解锁次数、各小时屏幕交互并集、应用前台区间/估计时长和次数、类别、解锁时间分布分别统计；分屏总时长不重复累计，未验证分身/工作资料标不支持。当前 UsageCollector 写 hourly_usage_ms 而 GoogleSheetsAdapter 读取 hourly_screen_ms，导致小时分布常为空；统一字段与口径，按真实屏幕交互区间计算24小时数组，未知小时 null，不能把应用前台时间冒充屏幕时长。
- 用户同意利用系统侧诊断记录手机使用情况：开发验证时经授权只读 ADB dumpsys usagestats 等系统元数据，对照应用自身回补结果及荣耀健康使用手机报告；限定时间范围/目标/字段，原始输出私有本地处理，不上传其它应用数据或全量系统日志。可记录脱敏误差和覆盖率，不把ADB作为日常依赖或向正式 APK 提供 shell/root 权限；系统统计若缺失仍标 unknown。日常使用依赖公开、用户授权的 UsageStats，ADB 只是独立对照/取证。
- 验证真实场景：用户确认允许的独立测试期间，先记录已开启统计且成功采集；手机自然锁屏/应用切换/出现执行间断后，再打开 LifeOS 回补；对照系统记录与人工计时。另做可控的停止测试（由用户明确操作，重新打开后回补，不自动绕过强停），证明停止期间的系统元数据能否取回。记录回补覆盖率、重复次数、误差、缺失原因；无需为测试修改真实计划、配额或启用新上传开关。

## D. P1 主线程性能与运行证据
- 目前250ms主循环含 PlanRuntime、UsageStats、SharedPreferences、PackageManager、覆盖层、小组件。先分阶段测量 p50/p95/p99 与最长耗时；主线程仅必要视图/覆盖层与轻量策略应用。网络/磁盘/PackageManager/UsageStats/计划解析转后台串行任务或版本化不可变快照，事件驱动，缓存失效由安装变更、权限、计划/分类版本等触发；避免跨线程旧结果覆盖新策略，避免无界队列。UI/小组件低频独立刷新；不靠增加轮询解决全进程暂停。用真实测量比较，不承诺重构解决厂商停顿。
- RuntimeJournal 已有48h/2048条脱敏日志；保留不含包名/内容的关键运行状态，补启动代际、双时钟锚点、计划/策略有效区间、状态转移及间断归属；记录历史真实策略版本（本地最小必要元数据）而非用今天的白名单倒推历史。定期聚合后按保留规则清理。间断内无证据标 unknown，不能用前后两个健康采样填满空白。锁屏或自由/暂停不自动记为故障。

## E. P1 回传与复盘
- GoogleSheetsAdapter.uploadSummary() 六个 focus_summary 指标仍固定 null；根据实际观测实现 planned_ms、enforced_ms、restricted_foreground_ms、block_attempts、early_exits、bypass_ms。明确计划/运行健康/实际拦截/屏幕交互各自口径。可在现有允许可选 JSON 字段中增加 degraded_ms、unknown_ms、awake_gap_count、max_awake_gap_ms、confirmed_block_count、coverage 等聚合；不改变工作表表头。计划版本、暂停/解除、策略历史未知时不能据当前规则计算违规；未知值仍 null。按时间区间不重叠汇总，跨日切分，分开运行健康与拦截成功证据。
- Sync State 保留现有协议，网络失败记录本地固定错误码，恢复后回传；陈旧状态在手机/复盘中清楚标识，active 不等于持续监管。
- 实现 Google Usage Timeline 的幂等批量上传（现为 GOOGLE_TIMELINE_NOT_READY），按协议 A:O、event_id 去重、稳定 ID、处理回补修正/旧记录/分批失败与重试。只在已有或用户明确开启详细同步且采集授权有效时上传；不擅自打开开关。日汇总上传独立成功，不被详细失败覆盖；更新各自时间和状态，读回核对。真实上传目的地仅现有私有 Focus Exchange；不得在 GitHub 记录真实包名、日程、表ID、账号或设备标识。无需新增云端接口或修改已有表头；若需要破坏性协议变化先协调。
- 复盘输出能够区分计划时间、可观测使用时间、管控健康覆盖、异常/未知、已确认受限使用和执行停顿；无手机活动不代表完成学习。不要将软件故障归咎用户。

## F. 验收及交付
- A/B 为两条独立 P0：完整2小时自然后台测试（建议追加夜间待机及连续多天观察）与至少20次有效普通应用进入、锁屏/解锁、音量条/电话、设置首页/控制页对照。目标无可解释之外的清醒间断/漏拦，必要系统操作无误拦，到期正确；量化延迟和最大间断。无设备、未复现或未完成长测明确 NOT RUN/OPEN。10秒短测不得关闭 P0。
- C/E 独立验证：在应用未运行/执行间断时系统记录回补、跨日去重、屏幕时长与小时分布、授权撤销、系统留存不足、云端真实字段读回（先模拟数据或经用户确认的专用测试数据）。准确区分日汇总/详细/健康证据，禁止伪造零值和成功。
- 每小版本按现有流程编译、单测、Lint、Manifest/隐私/flavor/release/签名审计、APK及SHA256、实际设备版本、脱敏回归结果。更新 ACTIVE.md、handoff.md 及 tests/SYSTEM_CONTINUITY_AND_USAGE.md；保持既有失败记录，标注证据级别和剩余风险。不强推、不合并main、不擅自修改用户真实日程、晚间自动化、白名单、配额、授权或同步开关。
- 动态壁纸仅作为后续用户自愿且有实际用途的可控对照实验；不以保活为由自动设置。保持 Lab 离线、online最小权限、系统最终控制及故障放行。
 
参考官方文档：
https://developer.android.com/reference/android/app/usage/UsageStatsManager
https://developer.android.com/topic/performance/tracing
https://developer.android.com/topic/performance/memory/guide/reclaim
https://developer.android.com/reference/android/app/ApplicationExitInfo
