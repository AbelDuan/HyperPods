#!/usr/bin/env bash
# 合并上游后自检：确认本仓库的桥接改动没有被冲突解决冲掉。
# 用法: ./tools/verify-fork.sh
set -uo pipefail
cd "$(dirname "$0")/.."

fail=0
check() {
    local desc="$1" file="$2" pattern="$3"
    if [ ! -f "$file" ]; then
        echo "  ✗ $desc —— 文件不存在: $file"
        fail=$((fail + 1))
        return
    fi
    if grep -q "$pattern" "$file"; then
        echo "  ✓ $desc"
    else
        echo "  ✗ $desc —— 在 $file 里找不到 /$pattern/"
        fail=$((fail + 1))
    fi
}

echo "== 桥接主体"
check "BridgeEntry 存在" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "install(String pkg"
check "命令码直传（01=关闭 02=降噪）" app/src/main/java/moe/dsh/hpb/BridgeEntry.java 'return 1; // 命令码 01 = 关闭'
check "按钮码转命令码" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "buttonToCommandCode"
check "佩戴检测 hook" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "hookWearDetection"
check "air_wear_state 四位码" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "air_wear_state"
check "融合设备中心 ANC 走 provider handleCall" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "AirRepository.handleCall"
check "通知 headsetdata.provider/airpodsRepository" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "headsetdata.provider"
check "通知 /airpodsstate" app/src/main/java/moe/dsh/hpb/BridgeEntry.java "notifyAirpodsState"

echo "== Hook 接入"
check "HookEntry 调用 BridgeEntry" app/src/main/java/moe/chenxy/hyperpods/hook/HookEntry.kt "BridgeEntry.install"
check "xposedscope 含 settings" app/src/main/res/values/arrays.xml "com.android.settings"
check "manifest 声明悬浮窗权限" app/src/main/AndroidManifest.xml "SYSTEM_ALERT_WINDOW"

echo "== 佩戴检测同步"
check "放行 settings 广播" app/src/main/java/moe/chenxy/hyperpods/pods/L2CAPController.kt "ACTION_EAR_DETECTION_SWITCH_CHANGED"
check "系统佩戴检测请求 App provider 落盘" app/src/main/java/moe/chenxy/hyperpods/pods/L2CAPController.kt "requestEarDetection"
check "provider 校验蓝牙 UID" app/src/main/java/moe/chenxy/hyperpods/utils/AppPreferencesProvider.kt "SET_EAR_DETECTION"
check "publish 同时发蓝牙与本应用" app/src/main/java/moe/chenxy/hyperpods/utils/AppPreferences.kt "BuildConfig.APPLICATION_ID)"
check "MainUI 注册设置广播" app/src/main/java/moe/chenxy/hyperpods/ui/MainUI.kt "ACTION_APP_SETTINGS_CHANGED"
check "MainUI 刷新耳检测开关" app/src/main/java/moe/chenxy/hyperpods/ui/MainUI.kt "earDetectionEnable.value = it.earDetection"

echo "== 超级岛与通知"
check "岛屿只弹一次" app/src/main/java/moe/chenxy/hyperpods/hook/MiBluetoothToastHook.kt "islandShownFor"
check "断开清标记" app/src/main/java/moe/chenxy/hyperpods/hook/MiBluetoothToastHook.kt "islandShownFor.remove"
check "通知电量单行（caseTail 拼接）" app/src/main/java/moe/chenxy/hyperpods/hook/MiBluetoothToastHook.kt "val caseTail ="
check "通知顺序 左右盒" app/src/main/java/moe/chenxy/hyperpods/hook/MiBluetoothToastHook.kt "leftEar + rightEar + caseTail"
check "岛屿顺序 左右盒" app/src/main/java/moe/chenxy/hyperpods/utils/PodsIslandData.kt "盒放最后"

echo "== AAC-ELD 架构（2026-11-29 定稿）"
# 编码器在独立的 KSU 模块里，本模块只留开关，不能自带 native
if [ -f app/src/main/cpp/target.cpp ] || [ -f app/src/main/cpp/eld_encoder.cpp ]; then
    echo "  ✗ AAC-ELD native 代码又回到本模块了 —— 会和 KSU 模块各装一遍 hook 互相踩"
    fail=$((fail + 1))
else
    echo "  ✓ AAC-ELD native 代码不在本模块"
fi
if [ -f app/src/main/java/moe/dsh/hpb/AacEldBridge.kt ]; then
    echo "  ✗ AacEldBridge 又出现了 —— 加载 libaaceld.so 会和 KSU 模块冲突"
    fail=$((fail + 1))
else
    echo "  ✓ 没有 AacEldBridge"
fi
check "AAC-ELD 开关在耳机详情页" app/src/main/java/moe/chenxy/hyperpods/ui/PodDetailPage.kt "AAC-ELD"
check "开关写属性" app/src/main/java/moe/chenxy/hyperpods/utils/AacEldPrefs.kt "persist.bluetooth.aaceld.enabled"
# 属性只在 A2DP 协商时读，切换开关后必须重新协商一次
check "切换后自动重连（广播）" app/src/main/java/moe/chenxy/hyperpods/utils/data/HyperPodsAction.kt "ACTION_PODS_RECONNECT"
check "蓝牙栈断开重连 A2DP" app/src/main/java/moe/chenxy/hyperpods/pods/L2CAPController.kt "reconnectHeadset"
check "重连时界面不跳" app/src/main/java/moe/chenxy/hyperpods/ui/MainUI.kt 'getBooleanExtra("reconnect"' 
# Android 17 上 LSPosed 的硬门槛，写成 36 会静默跳过整个模块
check "targetSdk 37" app/build.gradle.kts "targetSdk = 37"
check "minSdk 35" app/build.gradle.kts "minSdk = 35"
check "BridgeEntry 在可选 hook 之前" app/src/main/java/moe/chenxy/hyperpods/hook/HookEntry.kt "BridgeEntry.install"

echo "== 构建脚本"
check "CI 构建工作流在独立仓库" FORK.md "hyperpods-ci"

echo
if [ "$fail" -eq 0 ]; then
    echo "全部通过（$fail 项失败）"
    exit 0
fi
echo "$fail 项缺失，合并时丢代码了，按上面行号补回"
exit 1
