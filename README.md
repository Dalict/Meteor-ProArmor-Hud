# Pro Armor HUD — Meteor Client 独立附加模组

一个独立的 Meteor Client addon：在饱食度条上方显示一排专业化的盔甲耐久 HUD。

- 固定 4 个槽位：头盔、胸甲、护腿、靴子
- 图标保持 16px 原比例
- 图标上方显示百分比耐久
- 图标下方显示原版耐久条
- 随原版 HUD 栈自动上下移动

## 兼容性

- 当前构建面向 **26.3**，使用 Meteor Client 的 26.x 构建。
- 请使用与你的 Minecraft 版本对应的 Meteor Client、Fabric Loader 和 Java 运行环境；具体支持版本以 Meteor Client 官方发布为准。
- 构建和版本适配通过 `gradle.properties` 管理，不需要修改本 README。README 只描述功能与使用方式，只有新增功能或设置项时才需要更新。

## 版本保留策略

- 每个版本使用独立 tag / Release；旧 tag、旧 Release 和旧附件不会被删除或覆盖。
- 每次发布新版本时，旧版本的 jar、校验文件和 Release 继续保留。

## 构建

```bash
./gradlew build
```

产物：`build/libs/meteor-pro-armor-hud-<模组版本>-fabric-<MC版本>.jar`

> 本工程与 Meteor 源码一致，使用 Loom 的非混淆模式（Mojang 命名，无 remap 步骤）。
> Gradle wrapper 默认指向华为云镜像；如网络可直连 Gradle 官网，可自行调整 wrapper 配置。

## 安装

把 `meteor-pro-armor-hud-<模组版本>-fabric-<MC版本>.jar` 放进 `mods/` 目录，与 `meteor-client` 的 jar 并存即可。

## 使用

1. 进入游戏，打开 Meteor 的模块列表。
2. 在 **Render** 分类下找到 **Pro Armor HUD**。
3. 开启模块。

模块默认关闭。

### 设置项

| 设置 | 说明 |
|---|---|
| `locator-bar` | `Auto`：有其他在线玩家时预留 Locator Bar 槽位（默认）；`Always`：总是预留；`Never`：不预留 |

## 行为说明

- 固定 4 个槽位：头盔、胸甲、护腿、靴子，从左到右水平排列，图标之间 2px 间距
- 图标保持原比例 16px，不缩放；少于 4 件装备时不做居中收紧，空槽保持原位
- 图标上方显示百分比耐久，例如 `100%`
- 图标下方保留原版耐久条
- 百分比字体缩放为 0.5，并以图标 16px 宽度为居中区域；与图标上边缘保留约 1px 间距
- 百分比向下取整，避免 99.x% 被显示成 100%
- 百分比颜色直接跟随该物品耐久条颜色
- 无耐久度的物品只显示图标，不显示百分比
- 水平位置固定在饱食度条中心线，只做垂直移动；与下方 HUD 元素保留约 1px 间距
- 垂直锚点会跟随原版 HUD 栈自动调整：
  - 水面气泡条出现时，整排上移到气泡条上方
  - 生存模式在饱食度条上方
  - 创造模式因经验条/饱食度消失而下移，贴在快捷栏上方
  - 1.21.6+ 的 Locator Bar 可通过 `locator-bar` 设置处理
  - 旁观模式因快捷栏消失而移动到屏幕最下方
- 动作栏文本不做隐藏或避让；如果动作栏文本与这排重叠，属于当前已知限制

[MIT License](LICENSE)
