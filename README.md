# Refine - Minecraft 1.8.9 淬炼装备插件

熔炉淬炼玩法插件：把**可淬炼装备**放在熔炉上格、把**淬炼石**放在下格，等待若干秒即可淬炼，成功升星并随机获得属性，失败掉星。

- 服务端：PaperSpigot / Spigot 1.8.8（1.8.9 客户端）
- Java 8
- 指令：`/cl`（别名 `/cuilian`、`/refine`），默认仅 OP 可用

## 功能

- 可自定义**可淬炼物品**（`config.yml` 的 `refinable-items`，支持 Material 名称或数字 ID）
- 可自定义**淬炼石种类**（`stones.yml`）：材质、名字、Lore、成功率、每级属性成长区间
- 三种内置淬炼石：普通 / 中等 / 高等（材质为煤炭，靠隐藏 Lore 区分）
- 淬炼属性（`items.yml`）：攻击力、暴击几率、暴击伤害、冰伤几率、护甲值、防御力、生命上限、移动速度
- 星级系统：成功 +1 星，失败 -N 星（可配置），最高星数可配置
- 指令获取淬炼石：`/cl give <玩家> <淬炼石> [数量]`

## 指令

| 指令 | 说明 |
| --- | --- |
| `/cl give <玩家> <normal\|medium\|high> [数量]` | 给予淬炼石 |
| `/cl list` | 列出已配置的淬炼石 |
| `/cl reload` | 重载配置 |

权限：`refine.admin`（默认 OP 拥有）。

## 配置

- `config.yml` —— 淬炼耗时、最高星数、失败掉星、可淬炼物品列表
- `stones.yml` —— 淬炼石定义（材质、名字、Lore、成功率、属性成长）
- `items.yml` —— 属性定义（英文 key + 中文显示名 + Lore 格式）
- `messages.yml` —— 所有提示文本

## 编译

需要 Bukkit/Spigot 1.8.8 API 的 jar（可以用 Paper 1.8.8 服务端 jar 中的 `patched_1.8.8.jar`）：

```bat
javac --release 8 -encoding UTF-8 -cp "lib\patched_1.8.8.jar" -d out (src 下所有 .java)
```

或直接运行仓库里的 `build.bat`（把 API jar 放到 `lib\` 目录）。

## 原理说明

Paper 1.8 的控制台无法直接用 `/fill` 放置方块；本插件通过 Bukkit API 修改熔炉物品。

淬炼流程：
1. 玩家打开熔炉，把装备放上格、淬炼石放下格
2. 插件监听点击事件并登记该熔炉
3. 每秒推进一次进度，达到 `refine-seconds` 后结算
4. 成功：星数 +1、按淬炼石成长表随机加属性；失败：掉星
5. 消耗 1 颗淬炼石，播放音效与粒子

属性数据保存在物品 Lore 末尾的一行隐藏文本中（黑色，背包不可见），格式：

```
§0#cl:<星数>|<属性key:值,key:值>|<base64(原始名字)>
```
