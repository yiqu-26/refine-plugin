# Refine - Minecraft 1.8.9 淬炼装备插件

熔炉淬炼玩法插件：把**可淬炼装备**放在熔炉上格、把**淬炼石**放在下格，熔炉会用原版的火焰 + 箭头进度条烧 10 秒，烧完产物出现在右侧结果格——成功升 1 星，失败掉 1 星。

- 服务端：PaperSpigot / Spigot 1.8.8（1.8.9 客户端）
- Java 8
- 指令：`/cl`（别名 `/cuilian`、`/refine`），默认仅 OP 可用

## 玩法与规则

- 物品本身的 **ID / 材质 / 名字完全不变**，只在 Lore 下方追加「淬炼属性」明细
- 星数**固定对应一套属性**（`stars.yml` 里每一星写死，不随机）；不同物品可以有各自的星数属性表
- **最高 18 星**，18 星之后再烧不会被点燃/不会出产物
- 淬炼成功：星数 +1，属性变成"下一星"对应的那套（不是累加）
- 淬炼失败：星数 -1，属性回到"上一星"对应那套；掉到 0 星时物品**还原成完全没淬炼过的状态**（Lore/名字清空，附魔耐久保留）
- 只有**淬炼石**能当燃料，普通煤炭/木头不会点燃（防止白嫖）
- 一颗淬炼石刚好烧一次（把燃烧时间设成 200 tick = 一次烧炼）

## 指令

| 指令 | 说明 |
| --- | --- |
| `/cl help` | 显示全部指令（所有人可用，其余指令仅 OP） |
| `/cl give <玩家> <normal\|medium\|high> [数量]` | 给予淬炼石 |
| `/cl setstar [玩家] <星数>` | 把手持物品设为指定星数（自动按物品类型套用属性表，0 星=还原） |
| `/cl stats` | 查看自己当前装备的属性合计、移速、生命上限 |
| `/cl info` | 查看星数表/配方等诊断信息 |
| `/cl list` | 列出已配置的淬炼石（含成功率） |
| `/cl reload` | 重载所有配置 |

权限：`refine.admin`（默认 OP 拥有）。

## 配置

- `config.yml` —— 可淬炼物品列表、失败掉星等基础设置
- `stones.yml` —— 淬炼石定义（材质、名字、Lore、成功率）
- `stars.yml` —— **星数属性表**：`default` 是 1~18 星的默认属性，`items` 里可以按物品单独覆盖某一星的属性
- `items.yml` —— 属性定义（英文 key + 中文显示名 + Lore 格式）
- `messages.yml` —— 所有提示文本

`stars.yml` 示例：

```yaml
max-stars: 18
default:
  1: {attack-damage: 15, crit-chance: 1, crit-damage: 5, armor: 4, defense: 2, max-health: 3}
items:
  DIAMOND_SWORD:
    1: {attack-damage: 20, crit-chance: 1, crit-damage: 6}
    2: {attack-damage: 40, crit-chance: 2, crit-damage: 12}
```

没写到的星数会自动回落到 `default` 里同星数的数值。

### 护甲按部位自定义（头盔 / 胸甲 / 护腿 / 鞋子）

`stars.yml` 的 `armor-stars` 下四个部位各自一套 1~18 星属性，互不影响：

```yaml
armor-stars:
  helmet:
    1: {max-health: 3, armor: 2, defense: 1}
    18: {max-health: 54, armor: 36, defense: 18}
  chestplate:
    1: {max-health: 6, armor: 5, defense: 2}
  leggings:
    1: {max-health: 4, armor: 3, defense: 1}
  boots:
    1: {max-health: 2, armor: 2, defense: 1}
```

护甲 Lore 已按部位写好：`lore.helmet` / `lore.chestplate` / `lore.leggings` / `lore.boots` 各 1~18 星，
没写某个部位的星会回落到 `lore.armor`。数值占位符（`%max-health%`、`%armor%`、`%defense%` 等）自动按该部位取值。

### 属性限制（武器 / 护甲）

`config.yml`：

```yaml
attribute-limits:
  weapon: [attack-damage, crit-chance, crit-damage]
  armor:  [max-health, armor, defense]
```

- 物品名以 `_HELMET / _CHESTPLATE / _LEGGINGS / _BOOTS` 结尾的算护甲，其余（剑、弓、斧等）算武器
- 武器仍然只保留攻击力、暴击几率、暴击伤害
- **护甲属性不限制 key**：`armor-stars` 里写什么 key 就生效什么（生命/护甲/防御/移速都可以自己加）
- 护甲属性只取自己部位的表，不会混入武器 default 表
- **只有配置里列出的护甲材质生成属性**：默认 钻石 / 铁 / 金 / 锁链，`config.yml` 的 `armor-tiers` 可以自由增删
- 鞋子自带移动速度：每 2 星 +1%（1 星 1%，18 星 9%）

### 1~18 星 Lore（按武器 / 护甲分类）

Lore 不再按物品写，而是**按类别**写，1~18 星每星一套：

```yaml
lore:
  weapon:
    1:
      - "&6[淬炼属性]"
      - "&7攻击力: &c+%attack-damage%"
      - "&7暴击几率: &c+%crit-chance%%"
      - "&7暴击伤害: &c+%crit-damage%%"
      - "&8淬炼等级: &7%star%/18"
      - "&d★ %star% 星淬炼"
  armor:
    1:
      - "&6[淬炼属性]"
      - "&7生命上限: &c+%max-health%"
      - "&7护甲值: &c+%armor%"
      - "&7防御力: &c+%defense%%"
      - "&8淬炼等级: &7%star%/18"
      - "&d★ %star% 星淬炼"
```

可用占位符：`%attack-damage%`、`%crit-chance%`、`%crit-damage%`、`%max-health%`、`%armor%`、`%defense%`、`%star%`。
写了哪个星就用哪套文本，完全按你写的显示；没写的星会回落到自动生成。

### 血条 / 头顶信息

- 客户端血条**固定 10 颗心**（服务端把客户端 maxHealth 伪造成 20，生命上限加成不再堆心）
- 物品栏上方居中显示一行：`❤ 当前血量 / 生命上限`
- 玩家名牌后缀显示 `当前/上限`
- 头顶透明 ArmorStand 气泡显示 `Ping:xx | CPS:xx`（CPS 按左键挥动统计，Ping 读服务端延迟）
- 气泡实体是**玩家的乘客**，位置零延迟跟随；名牌后缀所有人可见
- 显示样式在 `overhead.yml` 里改：`action-bar` / `nametag-suffix` / `hologram` / `update-ticks`，
  占位符 `%health% %max-health% %ping% %cps% %player%`，改完 `/cl reload`

### 侧边计分板（scoreboard.yml）

```yaml
title: "&e监狱风云"
lines:
  - ""
  - "&f等级: &a%level%"
  - ""
  - "&f金币: &6%money%"
  - "&f点券: &e%points%"
  - "&f称号: &b%title%"
  - ""
  - "&f在线: &a%online%"
  - "&f菜单: &b/cd"
  - ""
  - "&e国服版: 欧迈噶-虎牙宇宙"
```

占位符：`%player%` `%online%` `%money%` `%points%` `%level%` `%title%`。
金币来自 Vault 经济（Essentials），在线人数每秒刷新；等级/称号默认留空，改 `%level%`/`%title%` 的替换逻辑即可接插件。

### 淬炼石成功率

`stones.yml` 里每颗石头：

- `success-rate`: 基础成功率（0~1）
- `success-per-star`: 可选，按当前星数单独覆盖，例如

```yaml
normal:
  success-rate: 0.30
  success-per-star:
    1: 0.6
    5: 0.4
    10: 0.25
```

## 实现原理

给所有可淬炼物品注册一条「自己烧自己」的原版熔炉配方，这样熔炉会像烧矿石一样：
点燃 → 走 200 tick 进度 → 右侧产出。

- `FurnaceBurnEvent`：拦截燃料，只允许淬炼石，并把燃烧时间设为 200 tick
- `FurnaceSmeltEvent`：拿到产物后按星数表重写成升星/降星后的装备
- 星数记录在 Lore 末尾一行黑色隐藏文本 `§0#cl:<星数>`

## 编译

需要 Bukkit/Spigot 1.8.8 API 的 jar（可以用 Paper 1.8.8 服务端 jar 中的 `patched_1.8.8.jar`）：

```bat
javac --release 8 -encoding UTF-8 -cp "lib\patched_1.8.8.jar" -d out (src 下所有 .java)
```
