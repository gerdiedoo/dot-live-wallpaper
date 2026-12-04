package com.dot.wallpaper

/** Layout in the renderer's 420 x 900 design coordinate space. */
internal object DashboardLayout {
    enum class Module(val height: Float, val sourceTop: Float) {
        HEADER(48f, 42f),
        CLOCK(194f, 90f),
        SMALL_CLOCK(28f, 85f),
        QUICK_SOUND(76f, 113f),
        QUICK_NETWORK(76f, 189f),
        ALARM(37f, 284f),
        BATTERY(69f, 321f),
        SYSTEM(100f, 390f),
        CONNECTION(65f, 490f),
        WEATHER(44f, 555f),
        STEPS(60f, 599f),
        DATE(26f, 659f),
        MUSIC(68f, 685f)
    }

    data class Block(val module: Module, val top: Float, val height: Float)

    fun plan(secondary: Boolean, shown: (String) -> Boolean): List<Block> {
        var next = 42f
        val result = mutableListOf<Block>()
        fun add(module: Module, height: Float = module.height) {
            result.add(Block(module, next, height))
            next += height
        }

        add(Module.HEADER, if (shown("date")) 48f else 31f)
        if (shown("clock")) {
            if (secondary) {
                add(Module.SMALL_CLOCK)
                if (shown("system")) add(Module.QUICK_SOUND)
                if (shown("connection")) add(Module.QUICK_NETWORK)
            } else {
                add(Module.CLOCK)
            }
        }
        if (shown("alarm")) add(Module.ALARM)
        if (shown("battery")) add(Module.BATTERY)
        if (shown("system")) add(Module.SYSTEM)
        if (shown("connection")) add(Module.CONNECTION)
        if (shown("weather")) add(Module.WEATHER)
        if (shown("steps")) add(Module.STEPS)
        if (shown("date")) add(Module.DATE)
        if (shown("music")) add(Module.MUSIC)
        return result
    }

    fun height(blocks: List<Block>): Float = blocks.sumOf { it.height.toDouble() }.toFloat()

    fun removedHeight(secondary: Boolean, shown: (String) -> Boolean): Float =
        (height(plan(secondary) { true }) - height(plan(secondary, shown))).coerceAtLeast(0f)
}
