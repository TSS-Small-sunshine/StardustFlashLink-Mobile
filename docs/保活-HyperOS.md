# 保活与 HyperOS 适配清单

> 小米 MIUI / HyperOS 在 dontkillmyapp 的后台清理评分是 **5/5（最高）**。
> 主要机制：自启动管理 + MIUI 优化 + PowerKeeper（HyperOS 3/4 还有夜间 `NIGHT_FREEZE` → `nightDoze`）。

## 1. 清单与落地情况（2.0.1.0）

- [x] `AndroidManifest` 声明 `foregroundServiceType="dataSync"`（Android 14+ 强制）
- [x] 前台服务常驻通知（`IMPORTANCE_LOW`，不打扰但有存在感；通知带「立即重试」）
- [x] `START_STICKY` + `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 自启
- [x] 申请 `POST_NOTIFICATIONS`（Android 13+，引导页里申请）
- [x] 引导用户三项设置：自启动 / 省电策略无限制 / 通知权限（`ui/HyperOsGuideScreen.kt`）
- [x] 申请电池优化豁免（`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，引导页入口）
- [x] 定时兜底唤醒：`AlarmManager.setAndAllowWhileIdle` 每 15 分钟（`service/KeepAliveAlarm.kt`）
  - 刻意没用 `setExactAndAllowWhileIdle`：精确闹钟要 `SCHEDULE_EXACT_ALARM` 特殊权限，
    对「兜底重试」不值得让用户多开一个开关；inexact 版本在 Doze 里同样会被放行一次。
  - 已知局限：Android 12+ 限制「后台启动前台服务」，服务被杀后闹钟未必能把 FGS 拉起来；
    这时依赖用户打开 App（`MainActivity` 会兜底 `ensureRunning`）或系统重启。

## 2. HyperOS 的两个不同概念（别混淆）

| 设置 | 作用 | 不等于 |
| --- | --- | --- |
| **自启动** | 允许系统在合适时机启动 App | ≠ 后台不冻结 |
| **省电策略：无限制** | 允许后台运行 | ≠ 自启动 |

两个都要开。实机研究显示 HyperOS 4 上即便两者都开，夜间 deep-idle 仍可能冻结（连白名单内进程也会）。

## 3. 因此代码必须容错（已实现）

1. **不要假设心跳连续**：每轮先 `chkstatus` 探测，离线才重登（`KeepAliveService` 的循环）
2. **登录失败不能直接判定"密码错"**：`ProbeResult.reachable=false` 表示网络不可达，走退避，不判凭据
3. **退避要短**：5s → 10s → 30s → 60s → 300s 封顶（`core/Backoff` + `core/LinkPolicy`）
4. **换网立即重试**：`ConnectivityManager.NetworkCallback` → `NetworkMonitor` → 唤醒等待中的循环并复位退避
5. **被冻结后醒来不追责**：状态机每轮从探测重新开始，不依赖上一轮的内存状态

## 4. 验证方法

```bash
# 看进程是否被冻结
adb shell dumpsys deviceidle
adb shell dumpsys activity service top.tssplus.stardustflashlink/.service.KeepAliveService

# 模拟 Doze
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle unforce

# 看状态机在干什么（日志页或 logcat）
adb logcat -s StardustFlashLink
```

## 5. 仍需真机确认（2.0.1.0 未做）

- HyperOS 4 上 `com.miui.powerkeeper` / `com.miui.securitycenter` 引导页 Intent 的真实可用性
  （代码已做「逐个试 + 退回应用详情页」兜底，最坏情况是多点一次系统设置）
- 24 小时挂机记录掉线次数与恢复耗时（HANDOVER 里的第 8 项）