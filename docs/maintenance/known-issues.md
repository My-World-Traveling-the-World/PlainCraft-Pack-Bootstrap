# 已知问题与维护说明

## 1. 维护 Payload 时的版本同步要求

- 更新 `src/main/resources/payload/` 下任何托管资源（如 `photon_v1.3b.zip.txt`）时，应同步检查 `PackBootstrap.PAYLOAD_VERSION` 与 `gradle.properties` 中的 `mod_version`，方便通过 `.plaincraft-pack-bootstrap` 诊断释放状态。
- 本地工作区内可能存在 `*.bak-*` 光影配置备份文件（例如 `photon_v1.3b.zip.txt.bak-*`），`.gitignore` 已将其排除，**请勿手动移除排除规则或将备份打入正式发布包**。

## 2. 文件系统原子移动依赖

- `PackBootstrap.release()` 使用 `Files.move(temp, dest, REPLACE_EXISTING, ATOMIC_MOVE)` 进行原子替换。若游戏目录所在文件系统或挂载点不支持 `ATOMIC_MOVE`，该次写入会失败并记录 WARN 日志，不会影响游戏继续启动。

## 3. 首次引入托管指纹前的旧版本升级

- 若玩家从早期未生成 `.plaincraft-pack-bootstrap.sha256` 的版本升级而来，首次启动时本模组会采取保守策略（`adopted ... as managed baseline`）：不直接覆盖磁盘上的 `photon_v1.3b.zip.txt`，先将其记录为基线指纹；若希望强制恢复官方光影参数，删除该 `.txt` 文件重启即可。
