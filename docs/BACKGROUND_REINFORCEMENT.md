# 后台与管控加强措施调研

2026-11-29，按用户要求参考番茄ToDo并核对Android官方能力。只使用公开官方资料，没有读取手机中番茄ToDo的数据或反编译其私有实现。番茄官方可访问的隐私政策标注2023-10-13更新，能证实公开功能说明，不能据此声称已验证2026版本全部实现或荣耀表现。

## 逐项结论

|措施|官方证据及局限|LifeOS处理|
|---|---|---|
|前台应用识别/白名单|番茄公开说明使用情况访问与应用清单用于判断白名单。权限本身不能保证后台进程永不停止。|已有无障碍包名事件+独立授权UsageStats；不取窗口正文，未知或安全窗口放行。|
|悬浮拦截画面|番茄说明悬浮窗增强锁机。具体窗口类型未公开。|已有本应用无障碍覆盖层；不推断其内部实现，不在系统安全窗口上覆盖。|
|自启动、锁屏后台、忽略电池优化|番茄列出对应能力；Android省电豁免也有范围限制。荣耀启动管理并无通用可靠查询。|已有公开状态检测/手动指引，厂商选项仍需人工确认；不伪造已开启，不替用户修改。|
|前台通知/前台服务|番茄说明用于计时通知。Android14+前台服务必须匹配真实用途/类型，通知并非绝对不可划除。|已有ongoing专注通知与自动计划状态通知，Lab独立短测服务保留；本轮不靠空服务、无声音乐或频繁唤醒来保活。|
|桌面小组件|Android将有active widgets的应用列为restricted bucket豁免；这不等于所有待机/厂商清理豁免。|v0.4.7原生RemoteViews：当前时段、进度圆环、下段提示、白名单入口；用户从系统确认添加。无新权限/依赖，不为保活做空组件。|
|壁纸加固|番茄明确说明是默认关闭、用户主动选用动态壁纸以加快锁机启动。未公开具体保活算法。|已完成调研，尚未接入或替换用户壁纸。可选后续路线是有实际专注时段展示的WallpaperService；不能只把静态换图称为加固。Android要求不可见时停止耗CPU的绘制，不能承诺永不被杀。|
|设备管理器“提高强制性”|番茄说明只在少数机型由用户开启，未给通用禁止多任务实现。Android真正锁定任务需DPC白名单；普通屏幕固定可被用户退出。|主力手机不配置Device Owner，不隐藏撤权/强停/卸载。仅隐藏LifeOS自身任务卡片；系统多任务仍可操作。|
|到点自动展示|Android限制后台拉起Activity，只有满足条件的系统绑定服务/其他例外可请求，厂商仍可能限制。|v0.4.7由已授权且在线的识别服务，在安全已知普通前台（含白名单）或桌面时每任务请求一次主页；系统拒绝后保留通知/原拦截，不不断重拉。|
|锁屏到点与解锁补算|绝对时段决定执行，而不是页面生命周期/倒计时重启。|已有到点逻辑调度与USER_PRESENT/SCREEN_ON/重连补判定；v0.4.7展示请求锁屏时延后，解锁后确认安全前台再请求。过期放行，不亮屏/绕过认证。|

以上LifeOS处理是本项目的实现或设计判断，并非声称番茄采用相同内部机制。暂不承诺“无论系统状态都弹出”或“永久后台”。系统强停/撤权后不能绕过控制自动复活。P0长期待机、20次绕行与完整故障恢复继续保留待验收记录。

## 来源

- [番茄ToDo官方功能与权限说明](https://www.fqtodo.cn/privacy_single_new.html)
- [Android待机桶及active widgets豁免](https://developer.android.com/topic/performance/appstandby)
- [Doze与部分豁免的范围](https://developer.android.com/training/monitoring-device-state/doze-standby)
- [后台Activity启动限制](https://developer.android.com/guide/components/activities/secure-bal)
- [系统锁定任务与屏幕固定区别](https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode)
- [前台服务类型](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [原生桌面小组件](https://developer.android.com/develop/ui/views/appwidgets)
- [WallpaperService.Engine可见性生命周期](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine#onVisibilityChanged(boolean))

## 2026-12-15 强停与锁机显示

安卓系统会区分两种停止方式。通过[前台服务任务管理器停止应用](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping)会结束进程，已安排的任务和闹钟仍可执行。设置内的[强行停止](https://developer.android.com/about/versions/15/behavior-changes-all)会使应用保持停止状态，Android 15 起还会取消待执行操作。须由本人重新启动或通过系统允许的明确操作解除。此时应用自身不能保证发出通知、显示窗口或自动重启。开机广播只在系统允许投递时生效。

[番茄 ToDo 官方权限说明](https://www.fqtodo.cn/privacy_single_new.html)注明读取使用情况判断白名单，悬浮窗参与锁机，还提到开机广播和可选壁纸。公开资料无法确认其代码调用顺序或每个版本的窗口类型。[使用情况访问](https://developer.android.com/reference/android/app/usage/UsageStatsManager)和[普通悬浮窗](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY)可分别提供前台判断线索及普通应用上层显示。它们不代替无障碍的全部能力，不能让已强停的应用运行。

本项目仅在测试页使用普通悬浮窗。正式版继续依靠已授权的无障碍服务。普通悬浮窗独立模式尚未部署。若后续单独试验，应先验证已知普通前台、锁屏、来电、系统授权窗口和使用事件延迟，未知前台放行。禁止用覆盖层遮挡系统控制。
