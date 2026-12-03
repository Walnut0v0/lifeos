# v0.4.8 执行间断与事件积压修复

## 现场与结论边界
2026-11-30用户反馈傍晚专注时可自由使用非白名单应用。先保存本应用唤起前的脱敏私有现场，未重装/重启/恢复或更改真实计划。手机原为v0.4.7/38；进程存在，缓存提前取得且对应时段为focus。采样时当前会话、自动执行、权限均正常，系统电池优化豁免已开且widget登记1个。不能把当前正常状态当作此前正常。

旧窗口记录仅保留100条，已被后续事件覆盖，无法证明指定历史时段具体是主线程阻塞、厂商暂停、前台冲突或其他原因。后续已保存窗口记录明确出现18秒至约4分钟的eventTime→处理延迟；这些是直接延迟证据，但不是历史失效的唯一根因证明。原通知ongoing但识别服务并非真实前台执行服务。

按用户补充核对已授权数据：本机usage_details开启、有必要的应用前台区间；日汇总上传开启且成功，Google详细区间上传未接通/开关false。只读交换表确认有汇总、详细页没有记录。本机记录帮助定位原测试目标的时间范围，不把前台统计直接当作覆盖层失效证据，不用当前白名单事后断言历史违规。真实日程/应用清单/时段/表ID/原始数据仅在本机私有环境，不进入仓库。

## 改动
- 窗口事件使用uptime校验，超过2秒、时间非法或早于已接收的新事件均不能建立当前前台；清除覆盖层并等待新鲜证据，保留系统安全窗口放行。未扩大UsageStats查询范围，没有读节点/正文或截图。
- online的现有FocusAccessibilityService在有效白名单专注期间执行真实foreground服务工作，使用已有通知1及specialUse用途声明。到期、用户结束、撤权/解绑或进入自由时段停止foreground；暂停仍保持有限会话。失败最多每任务/本进程两次、至少60秒退避，失败不停止有效缓存或强行操作授权。没有空服务/无声音乐/常驻wakelock/设备管理器。
- online增加Android要求的FOREGROUND_SERVICE_SPECIAL_USE普通声明；Lab没有此权限/类型，无INTERNET。审计明确检查flavor隔离及既有识别服务用途属性。
- 独立runtime-health-v1.json保留固定原因、健康转移与5分钟心跳；上限2048条/48小时，后台批量原子写。不记录窗口包名或前台轨迹，普通窗口洪水不挤掉此记录。可随诊断清除。
- 主循环记录清醒uptime间断，独立观察本进程主线程；仅保存固定的阻塞类别与阶段，不保存栈文本、异常内容、页面或其他进程数据。无法从一次间断区分所有厂商策略，保持证据等级。
- 本进程缓存不会跨重启存活的BOOT_COUNT，避免热路径重复Binder读取；异常编号仍不授权恢复手动计时。
- 上传状态区分本地详细、日汇总、实际已传详细分块及空数据，避免“统计已上传”误导；不自动开启详细上传或写入真实测试计划。

## 验证计划与结果
新增6项执行连续性纯逻辑测试与3项上传提示测试，覆盖过时/逆序/未来事件、权限/到期边界、前台失败预算、uptime间断、诊断防窗口洪水、汇总与详细/空数据状态。最终两变体结果待追加。

真机重点：核对真实foreground标志；既有非关键目标附着并保持；权限和用户退出控制保留；诊断写入/读取正常。没有做全场景20次视觉验收、长待机、厂商冻结复现、精确历史主线程根因或跨重启全面验收，不据此声称永久后台或整项P0结束。

## 官方依据
- [前台服务类型与specialUse用途声明](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use)
- [后台启动限制及电池优化豁免等例外](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [ServiceInfo的specialUse类型](https://developer.android.com/reference/android/content/pm/ServiceInfo#FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

## 最终构建
两变体各58项单测通过（0失败/错误），Lint均0错误，Lab68/online117警告。源码/两变体合并Manifest/APK权限、specialUse声明隔离、release无调试receiver及v2签名均通过。首次审计新检查未兼容合并清单的完整服务类名，已修正识别后重新完整审计通过；未放宽权限白名单。
Lab SHA256：667b38cfee2f35d3cecfc9c12cd337927ed3702241e46e0fb70143083fb539f5
online SHA256：1147ab0ed8e2334a8f946180df2cdb884682d7144aca5bf0f6c6469659122176

## 39号短测失败后的直接复现与40号补丁
39号安装成功，系统证实识别服务isForeground=true、specialUse类型；采样约10秒覆盖层attached=true，但用户随后明确反馈未操作手机且目标已可用。故此不把附着采样当作视觉通过。保存事件后证实：TARGET→OVERLAY_ATTACHED→PROTECTED_PARTIAL→OVERLAY_REMOVED，计划/权限/前台服务仍有效。
通过只读调试本debug应用的两个当前包名元数据字段（不暂停VM、不读heap/节点/屏幕/内容），确认最后无障碍包名为Android SystemUI，而Usage内存候选仍为原非白名单测试目标。这证明系统过渡窗口留下的前台冲突可使覆盖层撤下后长期无法恢复，当前漏拦已复现；不能回填为傍晚旧事件的唯一根因。调试转发已移除，原始当前元数据仅本机私有work。
40号加入SystemUiRecoveryPolicy：仅Android SystemUI的非全屏事件、原先已知普通受限目标相同、专注/权限/解锁有效时，且收到该系统事件之后的新鲜目标恢复/系统报告的交互证据，才允许再次确认。证据在200–2000ms内、查询仍为原最近5秒范围；旧候选或单纯等几秒不能恢复。设置/电话/全屏系统窗口/未知窗口/暂停/锁屏继续放行。User interaction只来自已授权UsageStats的包名与时间，不读取触摸坐标或输入。
新增3项恢复门槛/交互隔离测试；版本推进v0.4.9/40，后续真机结论单独追加，不将39号失败写为通过。

40号最终本地验证：Lab/online各61项单测通过；Lint0错误（68/117警告）；两变体源码/Manifest/APK/foreground类型隔离/release无debugreceiver和v2签名通过。
Lab SHA256：1277bf49e290aac6452d02eade6d3e1c00aadda9563f15654cc0f59c54245cdb
online SHA256：f80c657b75351b917e6f8cd15349b610711ab39eeaf5d6233bbc09d2b8cc1935

## 40号安装与真实复测
用户确认后安装Success，核对v0.4.9-alpha/versionCode40。无障碍/Usage/精确闹钟及当前有效计划恢复，独立诊断正常落盘，真实foreground执行继续。用户按一次音量键、等系统音量条消失并测试目标后，明确确认“恢复了，并保持拦截”；关键诊断记录FOREGROUND_RECONFIRMED_AFTER_SYSTEM_UI，证明本轮恢复分支实际执行。之后用户回桌面时仍正常放行。
这是一次针对已复现冲突的实机通过，不是全20次/长期后台通过，且不把旧傍晚失效唯一归因为该分支。暂停额度与本月理由次数未扣，真实日程与上传许可未改。Google详细上传仍未接通，已修正状态与界面说明，未写入详细轨迹或修改协议。
