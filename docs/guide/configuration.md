# 托管文件与策略说明

## 1. 内置 Payload 清单（`PAYLOAD_VERSION = "4"`）

| JAR 内路径 | 游戏目录释放路径 | 模式 | 行为说明 |
| --- | --- | --- | --- |
| `payload/minemenu/menu.json` | `<gameDir>/minemenu/menu.json` | **非托管**（`managed = false`） | 仅在目标文件缺失或空文件时写入；已存在则完全跳过。 |
| `payload/shaderpacks/photon_v1.3b.zip.txt` | `<gameDir>/shaderpacks/photon_v1.3b.zip.txt` | **托管**（`managed = true`） | 缺失时写入；已存在时核对 SHA-256 指纹，未改动则自动升级，改过则保留。 |

---

## 2. 释放与升级决策流程

```mermaid
flowchart TD
    Start["preLaunch 遍历 ENTRIES"] --> Exists{"目标文件存在且非空?"}
    Exists -->|"否"| AtomicWrite["原子写入 Payload + 记录 SHA-256"]
    Exists -->|"是"| Managed{"managed == true?"}
    Managed -->|"否 (menu.json)"| Skip["保持原样，不覆盖"]
    Managed -->|"是 (photon_v1.3b)"| HasFP{"存在历史指纹?"}
    HasFP -->|"否"| Adopt["保守不覆盖，写入当前文件 SHA-256 为基线"]
    HasFP -->|"是"| Match{"当前 SHA-256 == 上版指纹?"}
    Match -->|"是 (玩家未改)"| AtomicWrite
    Match -->|"否 (玩家已改)"| KeepUser["保留玩家配置，更新基线为当前 SHA-256"]
```

---

## 3. 运行期状态文件

文件均位于游戏根目录（`FabricLoader.getInstance().getGameDir()`）：

| 文件名 | 内容示例 | 作用 |
| --- | --- | --- |
| `.plaincraft-pack-bootstrap` | `payloadVersion=4` | 诊断标记，记录最近一次释放的 Payload 版本号 |
| `.plaincraft-pack-bootstrap.sha256` | `shaderpacks/photon_v1.3b.zip.txt=<sha256>` | 记录上次发出或采纳的文件 SHA-256，用于区分「玩家未改」与「玩家已改」 |
