# HyperVPN Tether v0.2

HyperVPN Tether 是基于 Tears Burn（nikakvo）的 [VPN Hotspot Arm64 v1.0-r19](https://github.com/nikakvo/vpn-hotspot-arm64/releases/tag/v1.0-r19) 做的第三方整合。HyperVPN Tether 提供 LSPosed 前端和澎湃 OS 热点子网适配补丁。热点客户端的 VPN 转发由单独安装的上游后端负责。

**已适配 K100pm（澎湃 OS 4.0.9.0）。其他机型和系统版本需要自行测试。**

## 环境要求

- ARM64 手机，已通过 KernelSU 获取 Root，并且 LSPosed 已正常运行。
- 系统设置应用（`com.android.settings`）可在 LSPosed 中设为模块作用域。
- 安装并启用 [VPN Hotspot Arm64 v1.0-r19](https://github.com/nikakvo/vpn-hotspot-arm64/releases/tag/v1.0-r19)。澎湃 OS 4 的测试环境还使用了 r19 热点子网修复。
- 手机已配置一个能正常连接的 VPN。

## 安装与验证

1. 在 KernelSU 中安装或保留 r19 后端。对于已应用热点子网修复的设备，重刷原版 r19 可能覆盖修复。
2. 安装从 v0.2 源码构建并验证过的 HyperVPN Tether APK。在 LSPosed 中启用 HyperVPN Tether，并勾选「系统设置」作为作用域。
3. 打开 HyperVPN Tether，点击「授权并检测 Root / 后端」。在 KernelSU 中将 Root 权限授予 HyperVPN Tether 应用本身，然后重启手机。
4. 连接手机 VPN，进入「设置 → 个人热点」，打开热点和「共享 VPN 连接」。用另一台设备连接热点并确认能联网，再检查该设备的出口是否符合预期。

如果覆盖安装时提示签名不匹配，使用自己原来构建时的签名继续构建，或先卸载旧版再安装。卸载应用会清除本应用设置，安装后需重新启用 LSPosed 作用域并授予 Root 权限。关闭「共享 VPN 连接」可恢复普通热点。启用了后端断网保护时，VPN 掉线可能让热点客户端暂时无法联网。

## 构建

使用 JDK 17、Gradle 8.9、Android SDK Platform 35 和 Android SDK Build-Tools 34.0.0。源码的 LSPosed/Xposed API 依赖为 `compileOnly`。

```sh
gradle :app:assembleDebug --no-daemon
```

APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。在 ARM64 Termux 中使用原生 AAPT2 时，给同一条命令追加 `-Pandroid.aapt2FromMavenOverride="$(command -v aapt2)"`。

## 澎湃 OS 4 兼容性

K100pm（澎湃 OS 4.0.9.0）为项目作者报告的适配环境。开发记录显示，应用子网修复并重启后，热点客户端可以联网。原生热点开关也进行过单独测试。

测试环境把热点网段放在接口对应的路由表中，例如 `wlan2` 和 `wlan2_local`。原版 r19 仅从 `local_network` 查询时可能找不到该网段。修复方向是动态查询接口对应的路由表，并让转发规则使用实际检测到的表和子网。其他机型、系统构建号和 OTA 更新后的行为尚无验证记录。系统设置页面或 Android 路由行为变化后，可能需要重新适配。

### 准备修复后的 r19 后端

在上游仓库的 `v1.0-r19` 标签检出目录中用 `git -c core.autocrlf=false apply --check <补丁路径>` 检查补丁，去掉 `--check` 即可应用。补丁文件为本仓库的 `patches/hyperos4-r19-subnet.patch`。在本地解压官方 r19 安装包，将补丁生成的 `sh/common.sh` 和 `sh/rules.sh` 替换到同一目录位置，再压缩目录内容并通过 KernelSU 安装。确保 `module.prop` 位于 ZIP 根目录。保留官方安装包，用于需要时恢复原版。

## 上游项目

VPN Hotspot Arm64 由 Tears Burn（nikakvo）维护。v1.0-r19 对应提交 `6ca479baef7fa62e567fb08bf06f5bd1f5382ddf`，该提交的许可证为 MIT。后端通过上游 Release 单独获取。补丁所涉及上游代码的版权与许可证见 `patches/LICENSE`。

- [VPN Hotspot Arm64 v1.0-r19](https://github.com/nikakvo/vpn-hotspot-arm64/releases/tag/v1.0-r19)
- [r19 的 MIT 许可证](https://github.com/nikakvo/vpn-hotspot-arm64/blob/6ca479baef7fa62e567fb08bf06f5bd1f5382ddf/LICENSE)
