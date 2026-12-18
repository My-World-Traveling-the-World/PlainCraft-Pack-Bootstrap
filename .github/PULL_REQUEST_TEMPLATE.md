## 变更说明

请简述本次 PR 更新了哪些随包资源或释放逻辑。

## 影响范围

- [ ] `PackBootstrap` 释放与指纹校验逻辑
- [ ] `src/main/resources/payload/` 内置资源
- [ ] 文档 / 构建配置

## 自检清单

- [ ] 若更新了托管 payload（如 `photon_v1.3b.zip.txt`），已同步递增 `PAYLOAD_VERSION` 与 `mod_version`
- [ ] 已确认 `.\gradlew.bat build --offline` 编译通过
- [ ] 未将 `*.bak-*` 临时备份或 `build/` 产物带入提交
