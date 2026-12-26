<p align="center">
  <img src="docs/logo.png" width="128" height="128" alt="Starlamp Cards" />
</p>

<h1 align="center">Starlamp Cards · 星灯纸牌</h1>

<p align="center">
  <b>围坐冬驿星灯牌桌，来一局轻松热闹的多人社交纸牌</b><br/>
  3×3 实景牌桌 · 2–4 人联机与 AI 同桌 · 冬日驿站冰霜毛玻璃 UI · 拖拽出牌与专属桌游音效
</p>

<p align="center">
  <strong>简体中文</strong> ·
  <a href="README.en.md">English</a> ·
  <a href="https://github.com/PixelMC-Projects/StarlampCards/issues">反馈问题</a> ·
  <a href="THIRD_PARTY.md">第三方致谢</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

---

## 这是什么？

在多人联机生存服里，除了造房子和跑图，大家偶尔也想找一张温暖的小桌子坐下来，和好友顺手打两局轻松又带点节目效果的纸牌。

**Starlamp Cards（星灯纸牌）** 是一款面向 Minecraft `1.20.1` Forge 的**完全独立**桌面社交纸牌模组：在屋里或广场摆下一张 3×3 实景星灯牌桌，招呼三两好友落座（凑不齐人也可以随时拉冬驿 AI 牌友补位），用跟手的拖拽手势出牌、叠加 `+2`、摇大转盘、躲星潮，在冬日驿站的柔和灯火与专属纸牌音效里来一场纯粹的桌边小聚。

## 界面预览

<table align="center">
  <tr>
    <td align="center">
      <img src="docs/images/ingame-hud.png" width="380" alt="对局内第一人称视角与冬日驿站毛玻璃 HUD" /><br/>
      <sub>对局视角保持 100% 明亮通透，搭配冰霜毛玻璃罗盘、气泡与悬浮确认条</sub>
    </td>
    <td align="center">
      <img src="docs/images/lobby.png" width="380" alt="桌边组局弹窗" /><br/>
      <sub>冬日驿站组局界面：自由组合 2–4 位真人玩家与 AI 牌友</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/images/dials.png" width="380" alt="三类黑色特殊牌转盘与焕色桌牌" /><br/>
      <sub>焕色盘、大转盘（+0/+2/+4/+8）与星潮 50/50 判定盘</sub>
    </td>
    <td align="center">
      <img src="docs/images/result.png" width="380" alt="终盘战报与结算页面" /><br/>
      <sub>终盘战报结算：冠军展示、席位余牌明细与一键再来一局</sub>
    </td>
  </tr>
</table>

## 核心特性

| 特性 | 说明 |
| --- | --- |
| **3×3 实景星灯牌桌与立体演出** | 八角橡木与钻石镶边蓝绒牌桌，内置逐格精准碰撞箱（四角清障不卡人）；桌心实时渲染落桌牌堆、玩家/AI 扇形手牌与抛物线飞牌动画。 |
| **2–4 人联机 & 冬驿 AI 牌友** | 支持任意真人玩家同桌联机，也可随时添加/移除雪鸮、灰狐、松鼠、银鹿四位原生 16x 像素风 AI 牌友补齐开局。 |
| **完整规则与黑牌节目效果** | 起手 7 张、逆时针轮转、无牌自动摸牌跳过；支持 `+2` 叠加、禁手、反转（二人局反转轮到对手出牌），以及 **焕色 / 大转盘 / 星潮** 三大黑牌机制与节奏读秒缓冲。 |
| **冬日驿站 GPU 冰霜毛玻璃 UI** | 独立共享 OpenGL 上下文 + Skija GPU 实时背景采样毛玻璃与柔和双层投影；组局与结算轻度柔焦，对局中牌桌全程零压暗、零模糊。 |
| **回合提示与出牌** | 开局发牌后，轮到你时桌心亮灯，可出的手牌依次抬起。向上拖到「松手出牌」再松开，拖回手牌区即可取消。牌多时把鼠标移到手牌上，用滚轮逐张翻看。 |
| **入座保护** | 从落座到离座，服务器会清除敌对生物的攻击目标、拦截伤害和地面拾取。管理指令仍然生效。 |

## 玩法速览

桌心会显示可出的张数。连续行动会提示「又到你了」，需要续叠时会显示「接招」和待摸张数。若 6 秒内还没拿起牌，会轻响一次。10 秒后提示会停在桌面等你，期间仍可正常操作。把游戏的「屏幕扭曲效果」调为零或开启「隐藏天空闪烁效果」，可减少牌桌动效。

入座保护覆盖等人、对局和结算。服务器会阻止拾取地面物品、可回收的箭和经验球，暂停随身精妙背包的磁铁和 Shada 的自动拾取，其他玩家仍能正常拾取。治疗、直接发放的奖励以及 `/give`、`/damage`、`/kill` 等指令照常执行。站起、传送离座或牌桌被移除后，保护即刻结束。

- **起手与出牌**：每人起手 **7 张**。每局（含再来一局）从所有已入座的真人和 AI 中等概率抽取先手，默认逆时针轮转；同色、同数字/符号或黑牌可打出；手牌固定按 `红 → 蓝 → 黄 → 绿 → 黑（焕色 / 转盘 / 星潮）` 自动整理。
- **摸牌与 `+2` 叠加**：无牌可出或面对 `+2` 叠加且无 `+2` 可续叠时，会在手牌上方弹出带读秒环的悬浮确认按钮（点击即执行，读秒结束自动摸牌并跳过本回合）。
- **三类黑色特殊牌**：
  - **焕色**：任选红 / 蓝 / 黄 / 绿并切换桌牌底色，下家按新颜色跟牌。
  - **大转盘**：下家转动转盘随机抽取 `+0 / +2 / +4 / +8`，每档概率 25%。抽到 +0 免补牌，四档均跳过回合，下一人不限花色。
  - **星潮**：打出者免疫，其余玩家回合前依次进行 50% 安全 / 50% 被砸（`+4` 补牌）判定，未砸中则顺延至下一人直至触发。遇到待结算的 +2 时先处理叠加或补牌，星潮留到下一位符合条件的玩家回合。

## 合成配方

在工作台按如下 3×3 配方合成 **星灯纸牌桌（`starlampcards:starlamp_card_table`）**：

```text
[钻石]   [灯笼]     [钻石]
[橡木板] [淡蓝羊毛] [橡木板]
[云杉板] [橡木板]   [云杉板]
```

## 支持版本与构建

- **运行环境**：Minecraft `1.20.1` + Forge `47.3.0+`（客户端与服务端均需安装）
- **发行版本选择**（见 [Releases](https://github.com/PixelMC-Projects/StarlampCards/releases)）：
  - **独立完整版（`-standalone.jar`，约 `10.8 MB`）**：内置 Skija `0.143.18` 渲染运行时（Jar-in-Jar），**无需安装 PixelMC-Hub 或任何前置模组**，单装即可运行。
  - **精简共享版（`-slim.jar`，约 `450 KiB`）**：不含 Skija 运行时，直接复用 **PixelMC-Hub** 提供的 Skija `0.143.18` 渲染环境，适合已安装 PixelMC-Hub 的服务器整合包，避免重复同步体积。
- **本地构建**：需要 **JDK 17**

```bash
./gradlew clean logicChecks nativeStarlampUiChecks build
```

构建后会在 `build/libs/` 同时产出 `starlamp-cards-forge-1.20.1-<version>-standalone.jar` 与 `starlamp-cards-forge-1.20.1-<version>-slim.jar`。

## 进阶说明

- [第三方开源与音频致谢](THIRD_PARTY.md) · [开源协议（Apache-2.0）](LICENSE)

---

<p align="center">
  原作者：<a href="https://github.com/PixelMC-Projects">zcpu · PixelMC</a> · 基于 <a href="LICENSE">Apache-2.0</a> 协议开源
</p>
