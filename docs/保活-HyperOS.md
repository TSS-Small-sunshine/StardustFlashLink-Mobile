# 保活与 HyperOS 适配清单

> 小米 MIUI / HyperOS 在 dontkillmyapp 的后台清理评分是 **5/5（最高）**。
> 主要机制：自启动管理 + MIUI 优化 + PowerKeeper（HyperOS 3/4 还有夜间 `NIGHT_FREEZE` → `nightDoze`）。

## 1. 必须做的清单

- [ ] `AndroidManifest` 声明 `foregroundServiceType="dataSync"`（Android 14+ 强制）
- [ ] 前台服务常驻通知（`IMPORTANCE_LOW`，不打扰但有存在感）
- [ ] `START_STICKY` + `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 自启
- [ ] 申请 `POST_NOTIFICATIONS`（Android 13+）
- [ ] 引导用户三项设置：
  - 自启动（应用信息 → 自启动）
  - 省电策略 → **无限制**
  - 通知权限
- [ ] 申请电池优化豁免（`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`）
- [ ] `AlarmManager.setExactAndAllowWhileIdle` 兜底定时（Doze 下仍可唤醒一次）

## 2. HyperOS 的两个不同概念（别混淆）

| 设置 | 作用 | 不等于 |
| --- | --- | --- |
| **自启动** | 允许系统在合适时机启动 App | ≠ 后台不冻结 |
| **省电策略：无限制** | 允许后台运行 | ≠ 自启动 |

两个都要开。实机研究显示 HyperOS 4 上即便两者都开，夜间 deep-idle 仍可能冻结（连白名单内进程也会）。

## 3. 因此代码必须容错

1. **不要假设心跳连续**：醒来先查 `chkstatus`，离线才重登
2. **登录失败不能直接判定"密码错"**：可能只是被冻结时网络不通，要区分网络异常与业务错误
3. **退避要短**：5s → 10s → 30s → 60s → 300s 封顶（`:core` 的 `Backoff` 已实现）
4. **换网立即重试**：监听 `ConnectivityManager.NetworkCallback`，SSID 变化时复位退避

## 4. 验证方法

```bash
# 看进程是否被冻结
adb shell dumpsys deviceidle
adb shell dumpsys activity service top.tssplus.stardustflashlink/.service.KeepAliveService

# 模拟 Doze
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle unforce
```
