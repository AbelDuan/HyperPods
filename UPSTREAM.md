# 上游更新后的合并与修复手册

上游 `Mo-SeTian/HyperPods` 的 `os4-dev` 更新后，照这个顺序走一遍即可。
所有命令都在仓库根目录执行。

---

## 0. 现状快照

| 项 | 值 |
|---|---|
| 本仓库 | `AbelDuan/HyperPods`，分支 `custom`（默认） |
| 上游 | `Mo-SeTian/HyperPods`，跟踪 `os4-dev` |
| 构建 | 独立仓库 `AbelDuan/hyperpods-ci`，手动 dispatch |
| 产物 | `/sdcard/Download/DSH-Go/builds/hyperpods-bridge/<版本>/HyperPods-bridge.apk` |
| 文档 | `/sdcard/Download/DSH-Go/artifacts/hyperpods-bridge/` |

分支关系：`custom` = 上游 `os4-dev` + 本仓库三条改动。
`os4-dev` / `aap` / `main` 只做镜像，不直接改。

---

## 1. 同步上游

```bash
./tools/sync-upstream.sh          # 默认合并 os4-dev
./tools/sync-upstream.sh aap      # 指定其它分支
```

脚本做四件事：fetch 上游 → 报新增提交数 → 合并 → 跑自检。
合并成功且自检通过才算完；有冲突会停在冲突那一步并打印热点文件。

**没有冲突时**：直接跳到第 3 步。

---

## 2. 解冲突

**原则**：fork 侧的文件一律保留本仓库版本，只在确认上游改了同一处逻辑时才吸收。

上游**没有**这些文件，出现冲突说明是误操作，直接保留本仓库：

```
app/src/main/java/moe/dsh/hpb/            桥接主体
tools/sync-upstream.sh
tools/verify-fork.sh
FORK.md
```

上游**有**这些文件、且 fork 加过东西——冲突时逐处比对，别整文件取一边：

| 文件 | fork 加了什么 |
|---|---|
| `hook/HookEntry.kt` | 三个包都调 `BridgeEntry.install` |
| `res/values/arrays.xml` | `xposedscope` 里的 `com.android.settings` |
| `pods/L2CAPController.kt` | ANC 编码转换、`pushStateToSystem`、佩戴检测落盘、settings 广播放行 |
| `hook/MiBluetoothToastHook.kt` | `islandShownFor`、电量顺序、`PendingIntent.getActivity` |
| `utils/PodsIslandData.kt` | 电量顺序 |
| `utils/AppPreferences.kt` | `publish` 同时发蓝牙进程和本应用 |
| `ui/MainUI.kt` | 注册 `ACTION_APP_SETTINGS_CHANGED` 并刷新开关 |
| `AndroidManifest.xml` | `SYSTEM_ALERT_WINDOW` 权限 |

解完：

```bash
git add -A && git commit
bash tools/verify-fork.sh
```

---

## 3. 自检必须全绿

`./tools/verify-fork.sh` 检查 18 个关键改动点是否还在。任何一项 ✗ 都说明合并时丢代码了，
按提示的文件和模式补回，别跳过。

这项存在的意义：这些改动都藏在别人的方法体里，`git merge` 不冲突也可能被上游重构冲掉，
不检查就只能等装到手机上才发现功能没了。

---

## 4. 推送并构建

```bash
git push fork custom
```

然后触发 CI：

```bash
python3 - <<'PY'
import json, urllib.request
pat = open('/root/.dsh/ACCOUNT.md').read().split('github_pat_')[1].split()[0]
pat = 'github_pat_' + pat
H = {'Authorization': f'token {pat}', 'Accept': 'application/vnd.github+json', 'User-Agent': 'dsh'}
def call(m, u, d=None):
    r = urllib.request.Request(u, headers=H, method=m,
        data=json.dumps(d).encode() if d else None)
    with urllib.request.urlopen(r, timeout=60) as x:
        b = x.read(); return x.status, (json.loads(b) if b else None)
_, w = call('GET', 'https://api.github.com/repos/AbelDuan/hyperpods-ci/actions/workflows')
wid = w['workflows'][0]['id']
print(call('POST', f'https://api.github.com/repos/AbelDuan/hyperpods-ci/actions/workflows/{wid}/dispatches',
           {'ref': 'main'}))
PY
```

构建约 4~5 分钟。**失败的 log 里 `e:` 开头的行才是 Kotlin 错误**，`What went wrong` 只是外壳。

签名已固定：`hpb.jks` / `123456` / `hpb` / `123456`，以 secrets 形式存在 CI 仓库里。

---

## 5. 装包——这一步最容易翻车

```bash
# 1) 先拷到 /data/local/tmp 再装（从 /sdcard 装会被 SELinux 的 system_server 域拒绝）
rsh 'cp /sdcard/Download/DSH-Go/builds/hyperpods-bridge/4.0.0-bridgeNN/HyperPods-bridge.apk /data/local/tmp/h.apk'
rsh 'pm install -r /data/local/tmp/h.apk; rm -f /data/local/tmp/h.apk'
rsh 'pm path io.github.mo_setian.hyperpods'
```

**`pm install -r` 会换 APK 路径**，而 LSPosed 的 `modules_config.db` 里存的是绝对路径。
路径失效时模块**静默不注入**——没有任何报错，只在 logcat 里表现为一条桥接日志都没有。

```bash
# 2) 拉库、改 apk_path、推回（root-relay 的 rsh 不转发 stdin，必须走 /sdcard 中转）
rsh 'cp /data/adb/lspd/config/modules_config.db /sdcard/Download/DSH-Go/tmp/c.db; chmod 644 /sdcard/Download/DSH-Go/tmp/c.db'
cp /sdcard/Download/DSH-Go/tmp/c.db /tmp/c.db
NEW=$(rsh 'pm path io.github.mo_setian.hyperpods' | sed 's/package://')
python3 /tmp/sync_lspd_path.py /tmp/c.db io.github.mo_setian.hyperpods "$NEW"
cp /tmp/c.db /sdcard/Download/DSH-Go/tmp/cf.db && chmod 644 /sdcard/Download/DSH-Go/tmp/cf.db
rsh 'cp /sdcard/Download/DSH-Go/tmp/cf.db /data/adb/lspd/config/modules_config.db'
rsh 'chown root:root /data/adb/lspd/config/modules_config.db; chmod 600 /data/adb/lspd/config/modules_config.db'
rsh 'rm -f /data/adb/lspd/config/modules_config.db-wal /data/adb/lspd/config/modules_config.db-shm'
```

```bash
# 3) 软重启（lspd 不能手动重启，会报 system service is not ready，所有模块都不注入）
rsh '/data/adb/ksu/bin/ksud soft-reboot'
```

等约 100 秒，`getprop sys.boot_completed` 返回 1。

---

## 6. 装机验证清单

```bash
rsh 'logcat -d | grep "HyperPodsBridge:" | tail -20'
```

必须能看到这几类：

| 日志 | 说明 |
|---|---|
| `hook settings AncController ok (2)` | 设置页两个 `setAncForUser` 重载挂上 |
| `hook WearDetectionController.setWearDetectionState ok` | 佩戴检测开关挂上 |
| `block official aacp` | 官方通道被拦住，控制权给 HyperPods |
| `sync state anc=N ...` | 电量状态回写官方 SP |

然后手测四项：

1. 系统设置页点**降噪/关闭/通透**，看是否与点击一致（编码对照见 FORK.md）
2. 系统设置拨**佩戴检测**，HyperPods 的「自动入耳检测」跟着变；反向也试
3. 断开再连耳机，超级岛弹**一次**就收；之后电量变化不再重弹
4. 下拉通知栏，电量为 `左：xx%  右：xx%  盒：xx%` 单行

---

## 7. AAC-ELD（移植自 wasdwasd0105/xiaomi-airpods-aac-eld）

源码已并进 `app/src/main/cpp/`，`third_party/shadowhook` 静态链接，只在 arm64 编译。
入口在 `BridgeEntry` 的 `com.android.bluetooth` 分支调 `AacEldBridge.start()`。

**当前 ROM 上装不上 hook**，原因是鸡生蛋：

| 事实 | 后果 |
|---|---|
| `Codec location: ADSP` | AAC 走 DSP 硬件编码 |
| `libFraunhoferAAC.so` 从不加载 | `aacEncOpen` 等 5 个符号拿不到 |
| 没 hook 就不触发 AAC-ELD | 软件路径永远不会被请求 |

原模块靠「AAC 编码器初始化 → 把 FDK-AAC 拉进进程」来解析符号，
这条路在 DSP 全程接管 AAC 的 ROM 上走不通。

已处理的坑（换 ROM 或拿到源码改动时有用）：

- `libFraunhoferAAC.so` 是按需 dlopen，默认 `xdl_open` 的 `xdl_find` 只查已加载库，
  必须配合重试；`XDL_ALWAYS_FORCE_LOAD` 也过不了 LSPosed 的 `clns-11` namespace（只放行 /data）
- `marker_begin` 用 `persist.bluetooth.aaceld.probe` 做崩溃保护，成功后要清空；
  但 `__system_property_set(.., "")` 在 Android 10+ 无效，已改成写 `"ok"`
- 其它必需符号缺失才判「不适配」，只有 AAC 缺失要留着重试

**已解决**：改为自带 FDK-AAC（`third_party/fdk-aac`，静态编进 `libaaceld.so`），
不再依赖 ROM 的 `libFraunhoferAAC.so`。实测稳定出包：

```
stats: 33.3 pkt/s, 178 kbps, encode 153 us/frame (1.53% of a core)
       queue max 0, skipped frames 0, encode errors 0, oversize 0
       l2cap ok/congested/failed 6999/0/0
```

走通的三个前提，缺一不可：

1. `persist.aaceld.priority=8001` —— HyperOS 4 给这个 slot 的默认值是 1501，
   低于 AAC 的 2001，AirPods 会一直选 AAC
2. hook 必须在 codec 对象创建前装上 —— 所以主库符号一解析完就装，
   不等任何外部库（`OpusSourceCtor` 随栈启动就走）
3. `persist.bluetooth.opus.enabled=true`

**LSPosed 同 UID 只注入一个进程**：`com.android.bluetooth` 和
`com.xiaomi.bluetooth` 共享 `android.uid.bluetooth`(1002)，scope 里两个都勾着时，
只有先启动的那个拿到注入。必须**只勾 `com.android.bluetooth`**，
否则栈进程永远拿不到 hook（表现为 aaceld 日志一条都没有）。

### 7.1 切换开关后自动重连

`persist.bluetooth.aaceld.enabled` 只在 `setCodecConfig`（A2DP 协商）时读一次，
改完属性不重新协商，耳机就一直在用旧编码，以前要手动断开重连才生效。
现在 App 写完属性会发 `io.github.mo_setian.hyperpods.action.pod_reconnect`：

```
App（写属性） → 广播 → com.android.bluetooth 的 L2CAPController
  → A2dpService.disconnect(device) → 等 STATE_DISCONNECTED
  → A2dpService.connect(device)    → 等 STATE_CONNECTED
```

断开走原有的 `disconnectedPod`、连回来走 `connectPod`，控制通道不用另外处理。
这条广播触发的断开带 `reconnect=true`，界面收到后留在详情页等耳机回来，
不会闪回等待页；12 秒等不到只摘掉标记，真断开仍由普通 DISCONNECTED 收场。

诊断时间线会记一条 `connection: reconnecting`。实测时间线：
12.4s 断开 → 14.4s 连回来（`setCodecConfig accepted AAC-ELD 48 kHz stereo
256 kbps VBR`）→ 15.3s 控制通道 ready。

## 8. 已知边界

**控制面板压不过安全中心浮窗**。这是框架限制，不是 bug：

| 方案 | mBaseLayer |
|---|---|
| Activity | 21000 |
| Activity + `setType(APPLICATION_OVERLAY)` | 21000（**被忽略**） |
| Service + `addView(APPLICATION_OVERLAY)` | 111000（应用层封顶） |
| 安全中心 `SYSTEM_ALERT` | 121000（需系统签名） |

再往上只有无障碍服务的 `ACCESSIBILITY_OVERLAY`。已确认不接受这个代价，别再重试。

**AACP 本身不稳定**时（`noise_mode sent → timeout`、`retries=6`），降噪点了没反应不是桥接的问题。
`settings put global hpb_block_official_aacp 0` 可以把控制权还给官方支持。

---

## 8. 三个运行期开关

```bash
rsh 'settings put global hpb_block_official_aacp 1'   # 拦住官方 AACP 建连
rsh 'settings put global hpb_anc_bridge 1'            # 系统页面按钮转发
rsh 'settings put global hpb_battery_bridge 1'        # 电量写入
```

任一项排查时可以先关掉对应功能，确认问题是否出在桥接层。


## 9. AAC-ELD 最终架构（2026-11-29）

编码器不在本模块里，独立成一个 KSU 模块 `aaceld_a2dp`（源码 `aaceld/`，
CI workflow `aaceld.yml`）。本模块只保留耳机详情页的三个开关，
通过系统属性控制它。

### 为什么不在 LSPosed 里做

`com.android.bluetooth` 和 `com.xiaomi.bluetooth` 共享
`android.uid.bluetooth`(1002)。LSPosed 按 UID 匹配，注入目标由进程启动时序
决定，实测同一个 scope 配置在不同时刻分别注入到栈和设置界面，无法保证。
而 AAC-ELD 必须注入到栈进程。改成 Zygisk 模块就绕开了这个问题。

### 两个必须避开的坑

**1. targetSdk 必须是 37**

本机 Android 17(API 37) + LSPosed 2.2.2 的硬门槛：模块 APK 必须
`minSdk 35` + `targetSdk 37`。写成 36 时模块被**静默跳过** —— 管理器里
开关是开的、作用域也勾了，但进程里连模块自己的 install 日志都打不出来。
这一条是"注入时有时无"的真正原因。

**2. 两边不能同时加载 libaaceld.so**

本模块如果也编一份 AAC-ELD 的 native 代码，会和 KSU 模块各装一遍 hook：

```
using the FDK-AAC built into this module   ← 两次
installed 16 hooks, some failed
installed 4 hooks, some failed
```

所以 `cpp/` 下的 target/hooks/eld_encoder/fdk-aac/shadowhook 已全部移除，
CMake 只保留 `hyperpods_hook`（L2CAP 那部分）。

### 属性

全部挂在 `persist.bluetooth.` 下（`bluetooth_prop`，蓝牙进程可写）。
旧的 `persist.aaceld.*` 是 `default_prop`，只有 root 能写，已废弃。

| 属性 | 作用 |
|---|---|
| `persist.bluetooth.aaceld.enabled` | 总开关 |
| `persist.bluetooth.aaceld.priority` | codec 槽位优先级，HyperOS 4 默认 1501，必须 > AAC 的 2001（用 8001） |
| `persist.bluetooth.opus.enabled` | 占住 Opus 槽位 |
| `persist.bluetooth.aaceld.vbr` | 可变码率 |
| `persist.bluetooth.aaceld.bitrate` | 码率上限 |
