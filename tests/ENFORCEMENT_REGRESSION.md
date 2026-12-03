# P0管控失效：首轮排查与修复（2026-11-29）

状态：进行中，尚未复现用户具体目标，不能认定根因或声称整项修复完成。用户尚未指定本轮失败应用及确认自由时段的独立1分钟短测；手机保留versionCode33，未重装/重启/改真实日程或恢复配置。

## 现场（只读、脱敏）
已保存本应用脱敏现场于本地work（不入仓）。实际安装v0.4.2/33；当次采样无会话、自动执行已启用、当前自由时段、计划缓存未过期，最近成功同步为分钟级。系统无障碍开关和服务均正常，精确闹钟/通知/电池优化豁免可查询为已启用；厂商启动管理未知。不能把当前自由时段或一份正常状态当成故障时段证据。

最多100条旧窗口日志中有受限目标事件，但无足够动作结果与停止关联；窗口可能在锁屏状态产生，仅凭事件角色不能证明当时应拦截或已附着。历史缺失明确保留，不恢复真实包名/任务名，不读取UI、节点或完整logcat。

## 已核实与本轮变更

1. **排除一个候选假设**：applyPlannedTask经reschedule调用enableForFocus，旧代码不是完全没有初始化自动会话辅助。没有添加重复调用冒充修复。仍需验证窗口干扰下实际期限与判断。
2. **可管理集合刷新缺口（静态确认）**：原SyncWorker只有计划改变或初次准备才扫描，同版本同步及进行中会话继续使用旧集合。现在每次成功同步刷新、收到安装/卸载/更新事件或重新进入本应用时串行重扫；PlanRuntime将新集合更新到当前会话而不重置时段和截止。人工规则保留、全部系统保护不变，不扩大包查询权限。新装/卸载事件设备回归尚未执行。
3. **健康误报（静态确认）**：原Google Sync State只看ACTIVE与服务存在。现在还要求Usage Access、2秒内采样、解锁且使用事件与窗口候选一致；受限目标还需覆盖层附着证据。过期证据/锁屏为unknown，矛盾或缺权为degraded，主动解除仍为free。表示可观测运行健康，不等于每次成功阻断，也不是学习时间；不添加协议字段或修改私有工作簿。远端实际读回待实测。
4. **诊断缺口**：补固定放行原因（白名单/系统保护/未管理/临时通行/锁屏/未知/无会话）、BLOCK_ATTEMPT与OVERLAY_ATTACHED分开；停止原因单独持久保留，不受窗口日志轮换影响。新debug只读enforcement_snapshot返回数量、权限、健康和既有测试目标的布尔集合关系，异常不停止会话；不返回包名和私人内容，release不包含该receiver。

## 未完成及后续

- 必须先得到本轮具体目标并在有效专注或已确认短测中复现，再定位窗口冲突/保护/未管理/动作失败。未做20次进入、静止前台到点、解锁、通知/链接、最近任务等有效测试。
- 未改变窗口冲突处理或循环保护以掩盖未知问题；可恢复故障的有限退避与严重故障分类仍待实现和回归。既有主动结束、缺权重连和安全放行保留。
- 全天六项focus_summary历史指标仍null：旧历史没有真实策略版本、健康覆盖和动作结果，不能事后用当前白名单推算。新采集区间/跨日聚合、权限/删除/保留衔接及云端读回仍未完成；没有开启任何新采集/同步开关。
- WorkManager明细、厂商启动管理、后台清理/长锁屏/重启及断网缓存实测待后续。没有把源码和单元测试写成真机通过。

## 构建与交付

最终结果由本轮审计后追加。v0.4.3/34为首轮修复与诊断候选包，未覆盖安装；保持现场供复现。代码在ui-redesign，PR #5继续草稿，不合并main。

本轮最终本地验证：两变体各35项逻辑测试通过，构建/Lint通过；Lab警告49、online警告91，均0错误。源码/Manifest/APK权限审计、两变体release无debug receiver、APK v2签名通过，无新增系统权限。新增测试覆盖新集合更新后普通目标限制/白名单/保护优先级，以及健康证据过期、矛盾、锁屏与权限缺失。它们不是Android广播或真机拦截的通过结论。

lifeos-lab-v0.4.3.apk SHA256 8390cd179f49231c2f026f63b2d980679a512d1b3f5ed932e1a7ac915bd473b1
lifeos-online-v0.4.3.apk SHA256 241e697d3c8aa339696f381fc0005ebd0cbea24f8dc2d021c83647455156accd

## 中午再次失效：已取得直接证据
本轮仍为手机33号包。保留现场后发现：缓存有效、当前为focus、armed开启、系统无障碍开关开启且进程存在，但无会话，执行状态“本段已解除”。旧固定日志最后明确出现EVENT_FAULT→STATE_INACTIVE；此前存在UNRESOLVED窗口角色。确认“窗口异常使整段计划被抑制”这一停止链；旧包未记录具体异常类型，不能断言是哪一窗口或异常类触发，通知划除不是已证明原因。真实计划/应用/设备标识未写入仓库。

新v0.4.4/35：未知包NameNotFound/Security作为受保护未知窗口放行，不抛到全会话停止；其他窗口异常记录固定类别。EVENT_FAULT/RETRY_FAULT进入持久、按任务计数的最多两次恢复，每次至少15秒单调钟等待，且需真实权限/连接与新鲜已知前台证据；跨启动周期不自动重试。超过预算、严重故障和用户主动结束维持放行及人工恢复，绝不自动覆盖应急退出。

专注通知添加ongoing/onlyAlertOnce，不自动点击清除；自动执行开启但不在专注时显示独立状态通知，关闭自动执行则取消。Android14起允许用户单独划掉ongoing通知，普通通知也不使AccessibilityService成为前台服务；不伪造通话/DPC通知、不申请设备管理、不绕过系统停止或撤权。不承诺永驻，官方依据https://developer.android.com/about/versions/14/behavior-changes-all#non-dismissable-notifications 。

35号最终本地验证：两变体各37项单测通过、构建/Lint0错误（Lab49/online92警告），源码/Manifest/APK权限与release隔离、v2签名审计通过。未知窗口自检和实机恢复/通知检查待安装后记录，真实反复故障的两次自动重试及长期后台仍未验收。
lifeos-lab-v0.4.4.apk SHA256 87be89578bd79448a63dfb8fd30393f56b6190e89d8364f454e8b0e91273ca11
lifeos-online-v0.4.4.apk SHA256 4734a1021b4144f1b11f08b1ee2ea18b026c15c2f5c2bcd6d26a12baf04b490f

35号实机：首次USB安装被系统取消，用户明确同意重试后Success，核对versionCode35。检查旧日志确认EVENT_FAULT之后无用户主动结束记录，仅显式恢复故障暂停的现有任务，CURRENT_TASK_RESUMED；计划ACTIVE、服务/使用访问/精确闹钟正常，未改变日程或截止时间。未知包元数据自检UNKNOWN_WINDOW_RELEASE_PASSED。

使用此前已选择的TEST_APP_1（普通、managed=true、allowed=false、protected=false）显式启动后，诊断OVERLAY_ATTACHED，用户观察约10秒确认“专注画面保持住了”。这是一次真实目标短观察，不是20次成功率、长待机或自动故障恢复的全过程验收。系统通知持续标记已实现；Android14+仍可单独划除，通知划除本身无停止会话回调。

## v0.4.5展示范围
本轮实现专注期间本应用AppTask.setExcludeFromRecents，使用保留的自有AppTask句柄在结束时恢复；API26与API29任务ID字段分别兼容。使用setShowWhenLocked（API26旧flag回退）配合精简LockedFocus页面，仅在本应用可见/恢复时显示于系统锁屏上。没有调起全局锁屏、绕过验证、锁住桌面/设置或申请新权限；showWhenLocked不会保证从其他前台应用自动出现。Android官方参考：https://developer.android.com/reference/android/app/ActivityManager.AppTask#setExcludeFromRecents(boolean) 和 https://developer.android.com/reference/android/app/Activity#setShowWhenLocked(boolean) 。

最终构建/手机展示结果随后追加；不能以flag/API成功代替MagicOS视觉验收，不在报告保存截图或其他App信息。

36号构建/单测两变体各37项通过，最终Lint0错误，Lab49/online92警告；最小API兼容、源码/Manifest/APK权限、release无debugreceiver及v2签名审计通过，无新增系统权限。
lifeos-lab-v0.4.5.apk SHA256 79f5c097a7061ca80cd76ecaa7e53659b00caf1d71b9ca56e5463742529ec032
lifeos-online-v0.4.5.apk SHA256 45c8078524b34defead09dae81c73005cda64200ea68af4d93f690ce5201b7f5
