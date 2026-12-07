package com.zhijian.schedule.core.ui.skin

/**
 * 卡片材质档位：与旧金属主题的 CardTone 同一套语义，换皮肤后仍然成立。
 *
 * 单独成文件是因为 detekt 的 `MatchingDeclarationName` 要求「文件里唯一的类声明」与文件同名；
 * `Skin.kt` 里还有一堆 Modifier 扩展与 @Composable 工厂，不适合为它改名。
 */
enum class CardTone {
    /** 普通内容卡 */
    SURFACE,

    /** 浮起的焦点卡：墨线更粗、投影更远 */
    RAISED,

    /** 内嵌块（输入框底、标签底）：不投影，只描边 */
    INSET,

    /**
     * 可点击的动作面（按钮、入口大卡、图标底座）。
     *
     * 与 [SURFACE] 的差别只在 MANGA 上显现：动作面**恒定**带墨线与硬投影，
     * 不因为「底色是强调色浅底」就被当成一块平涂色块——主人看到的「按钮风格不够强烈」
     * 正是这个缺口：强调色面只有浅底，没有漫画的印刷感。
     * CLASSIC 下与 [SURFACE] 同画法（动作靠色阶分层，不靠线与影子）。
     */
    ACTION,
}
