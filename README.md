<div align="center">

# 📦 云游四海 · 整合包文件启动引导器

### PlainCraft Pack Bootstrap

在 Fabric `preLaunch` 最早阶段自动补全 MineMenu 菜单与托管升级 Iris Photon 光影预设的客户端引导模组。

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=flat-square)
![Fabric Loader](https://img.shields.io/badge/Fabric_Loader-%3E%3D0.16.9-DBD0B4?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square)
![Mod ID](https://img.shields.io/badge/Mod_ID-plaincraft__pack__bootstrap-4A90E2?style=flat-square)
![Version](https://img.shields.io/badge/Version-0.4.0--photon--profile--v4-7B68EE?style=flat-square)
![Environment](https://img.shields.io/badge/Environment-Client_Only-F5A623?style=flat-square)
![License](https://img.shields.io/badge/License-%E6%9C%AA%E5%A3%B0%E6%98%8E-lightgrey?style=flat-square)
[![GitHub Stars](https://img.shields.io/github/stars/My-World-Traveling-the-World/PlainCraft-Pack-Bootstrap?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Pack-Bootstrap/stargazers)
[![GitHub Issues](https://img.shields.io/github/issues/My-World-Traveling-the-World/PlainCraft-Pack-Bootstrap?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Pack-Bootstrap/issues)

[文档中心](docs/README.md) · [托管文件与策略说明](docs/guide/configuration.md) · [已知问题与维护](docs/maintenance/known-issues.md)

</div>

---

## 核心功能与状态

### ✅ 已实现

- **`preLaunch` 抢先释放**：在所有 `ClientModInitializer` 执行前运行，确保 `minemenu/menu.json` 在 MineMenu 初始化之前就绪，防止 MineMenu 因文件缺失而生成默认空菜单。
- **双模式覆盖策略（「缺失才补」+「指纹托管升级」）**：
  - **非托管资源（`minemenu/menu.json`）**：仅当目标不存在或大小为 `0` 时释放；已有文件一律不动，完全保留玩家自定义菜单。
  - **托管资源（`shaderpacks/photon_v1.3b.zip.txt`）**：通过游戏目录 `.plaincraft-pack-bootstrap.sha256` 比对磁盘 SHA-256 与上一版基线指纹。玩家未改动过时随新版自动升级；若玩家修改过，则保留玩家设置并更新基线指纹。
- **原子写入与非阻塞容错**：先写临时文件再执行 `ATOMIC_MOVE`，任何 IO 异常仅记录 WARN 日志而不阻断游戏启动。

### ⚠️ 已知限制

- 无游戏内命令、快捷键或图形配置界面；所有随包文件均打包在 JAR 内部 `payload/` 目录。
- 仅面向客户端（`environment: client`），无需且不应在无图形端配置中依赖；对不支持原子移动的文件系统会记录警告并跳过写入。

---

## 环境与依赖

| 项目 | 要求 / 说明 |
| --- | --- |
| 运行端 | **仅客户端**（`environment: client`） |
| Minecraft / Loader | Minecraft `1.21.1` / Fabric Loader `>=0.16.9`（构建目标 `0.19.3`）/ Java `21` |
| 必需依赖（`depends`） | `fabricloader >=0.16.9`、`minecraft 1.21.1`、`java >=21` |
| 关联模组 | MineMenu（消费 `minemenu/menu.json`）、Iris Shaders + Photon v1.3b（消费 `shaderpacks/photon_v1.3b.zip.txt`） |

---

## 构建说明

本模组无需 Mixin 或外部运行件 JAR，可直接离线构建：

```powershell
.\gradlew.bat build --offline --console=plain
```

---

## 许可证

遵循 `src/main/resources/fabric.mod.json` 声明：**`未声明`**。
---

## 🧩 云游四海生态

本项目属于 **[云游四海（PlainCraft）](https://github.com/My-World-Traveling-the-World)** Minecraft 1.21.1 Fabric 开源模组生态：

- 🌏 **[云游四海组织主页](https://github.com/My-World-Traveling-the-World)** — 全生态 44 个公开模组/组件索引与世界生成架构总览
- 🔌 **[PlainCraft-Worldgen-API](https://github.com/My-World-Traveling-the-World/PlainCraft-Worldgen-API)** — 公共世界生成与负载协同前置契约（`roadweaver_api`）
- 🌊 **[Streams-Reflowing](https://github.com/My-World-Traveling-the-World/Streams-Reflowing)** → 🏯 **[PlainCraft-Great-Wall](https://github.com/My-World-Traveling-the-World/PlainCraft-Great-Wall)** → 🛤️ **[Roadweaver-Remastered](https://github.com/My-World-Traveling-the-World/Roadweaver-Remastered)** — 主世界严格串行生成核心三部曲
