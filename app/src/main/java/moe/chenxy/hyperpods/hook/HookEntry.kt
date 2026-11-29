package moe.chenxy.hyperpods.hook

import com.highcapable.yukihookapi.YukiHookAPI
import com.highcapable.yukihookapi.YukiHookAPI.configs
import com.highcapable.yukihookapi.annotation.xposed.InjectYukiHookWithXposed
import com.highcapable.yukihookapi.hook.xposed.proxy.IYukiHookXposedInit
import moe.chenxy.hyperpods.BuildConfig

@InjectYukiHookWithXposed(modulePackageName = BuildConfig.APPLICATION_ID)
object HookEntry : IYukiHookXposedInit {
    override fun onHook()  = YukiHookAPI.encase {
        loadApp("com.android.systemui") {
            loadHooker(ModuleStatusHook("com.android.systemui"))
            loadHooker(SystemUIPluginHook)
        }
        loadApp("com.android.bluetooth") {
            // BridgeEntry 必须排在最前面：它装的是广播信任放行、通知监听、
            // ANC 写入、状态同步这些基础设施。如果先装的 hooker 因为找不到
            // 目标类抛异常，后面的就整个被跳过，BridgeEntry 一条日志都打不出来。
            // 系统蓝牙进程：放行 HyperPods 的广播信任校验
            moe.dsh.hpb.BridgeEntry.install(packageName, appClassLoader, appContext)
            loadHooker(ModuleStatusHook("com.android.bluetooth"))
            loadHooker(HeadsetStateDispatcher)
            // 超级岛通知也挂这里：LSPosed 按 UID 注入，蓝牙栈和设置界面共享
            // android.uid.bluetooth(1002)，只会注入先启动的那个，也就是栈。
            // 目标类在 com.android.bluetooth.* 下，两个进程加载的是同一套代码。
            // 放在最后：目标类在栈进程里不一定齐全，失败也不能影响上面那些。
            runCatching { loadHooker(MiBluetoothToastHook) }
                .onFailure { android.util.Log.w("HyperPodsBridge",
                    "超级岛通知 hook 未装上（目标类在栈进程可能不存在）: ${'$'}{it.message}") }
        }
        loadApp("com.xiaomi.bluetooth") {
            loadHooker(ModuleStatusHook("com.xiaomi.bluetooth"))
            loadHooker(MiBluetoothToastHook)
            // 官方 AirPods 支持：拦 AACP 建连、写电量、转发 ANC
            moe.dsh.hpb.BridgeEntry.install(packageName, appClassLoader, appContext)
        }
        // 系统设置：官方详情页的降噪按钮转发给 HyperPods
        loadApp("com.android.settings") {
            loadHooker(ModuleStatusHook("com.android.settings"))
            moe.dsh.hpb.BridgeEntry.install(packageName, appClassLoader, appContext)
        }
    }

    override fun onInit() = configs {
        isDebug = BuildConfig.DEBUG
    }
}
