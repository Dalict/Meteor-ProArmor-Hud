# Pro Armor HUD — Meteor Client 独立附加模组

一个独立的 Meteor Client addon：在饱食度条上方显示一排专业化的盔甲耐久 HUD，并为 Meteor 内置的 **Armor** HUD 元素补充两个选项。

- 模块：固定 4 个槽位：头盔、胸甲、护腿、靴子
- 模块：图标保持 16px 原比例
- 模块：图标上方显示百分比耐久
- 模块：图标下方显示原版耐久条
- 模块：随原版 HUD 栈自动上下移动
- 内置 Armor 元素：可自由拖动，新增额外耐久百分比和固定在饱食度上方两个选项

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
| `locator-bar` | 额外预留经验/定位/跳跃条槽位：`Auto` 兼容旧行为（有其他在线玩家时额外预留）；`Always` 总是额外预留；`Never` 不额外预留（默认 `Auto`）。实际绘制出来的原版 HUD 行始终会被自动测量并避让 |

### 内置 Armor HUD 元素

addon 会用扩展版替换 Meteor 内置的 **Armor** HUD 元素。原有设置项、默认值和已保存的位置保持不变。在 HUD 编辑器里右击空白处 → **Add Hud element** → **Meteor** → **Armor** 添加，之后可以自由拖动。

新增设置：

| 设置 | 说明 |
|---|---|
| `extra-durability-percentage` | 额外耐久百分比。字体缩放 0.5、与图标间距 1px，与模块一致；颜色跟随该物品的耐久条。水平排列时显示在每个图标上方；垂直排列时显示在图标侧面：元素在屏幕左半屏时在右侧，移到右半屏时在左侧 |
| `anchor-above-hunger` | 固定在饱食度上方。与模块共用同一套运行时 HUD 边界测量锚点，随原版 HUD 实际显示内容自动垂直上下移。开启后不能拖动或编辑位置；关闭后回到开启前的位置 |

- 两个选项默认关闭。
- `scale` 同时缩放图标和百分比（百分比缩放 = 0.5 × 元素缩放）。想要与模块完全一致的 16px 图标，把 `custom-scale` 开启并设为 1。
- 想要模块同款外观：`durability` 设为 `Bar`，并开启 `extra-durability-percentage`。
- `anchor-above-hunger` 与模块一样使用运行时实际 HUD 边界测量，不需要单独的 Locator Bar 设置也能正确避让实际出现的定位条。
- 移除本 addon 后，Armor 元素自动回落为 Meteor 内置版本，这两个新增设置会被忽略。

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
- 垂直锚点不再枚举玩家状态或监听事件，而是每帧记录原版 `extractHotbarAndDecorations` 实际绘制的区域，取与自身水平范围重叠的最高区域上边缘：
  - 生存/创造模式的饱食度、护甲、快捷栏等自动适配
  - 骑乘有血量坐骑时，坐骑多排血条会自动把整排 HUD 继续上移
  - 水面气泡条（包括坐骑血条把气泡推高的情况）自动避让
  - 经验条、Locator Bar、跳跃条，以及它们实际绘制的图标/箭头自动避让
  - 旁观模式无常规快捷栏时自然回落到屏幕底部；打开旁观者菜单时则避让菜单
- 动作栏文本不做隐藏或避让；如果动作栏文本与这排重叠，属于当前已知限制

[MIT License](LICENSE)
