package studio.halohome.halokids.core

import kotlin.random.Random

/** Stable asset keys. Bank order for an active generation stays fixed. */
enum class Picture(val id: String, val word: String, val glyph: String, val family: String) {
    CAT("cat", "小猫", "🐱", "pet"),
    DOG("dog", "小狗", "🐶", "pet"),
    RABBIT("rabbit", "小兔", "🐰", "pet"),
    MOUSE("mouse", "小老鼠", "🐭", "pet"),
    HAMSTER("hamster", "仓鼠", "🐹", "pet"),
    PIG("pig", "小猪", "🐷", "farm"),
    COW("cow", "奶牛", "🐮", "farm"),
    DUCK("duck", "小鸭", "🦆", "farm"),
    HORSE("horse", "小马", "🐴", "farm"),
    SHEEP("sheep", "绵羊", "🐑", "farm"),
    PANDA("panda", "熊猫", "🐼", "wild"),
    TIGER("tiger", "老虎", "🐯", "wild"),
    MONKEY("monkey", "猴子", "🐵", "wild"),
    FROG("frog", "青蛙", "🐸", "wild"),
    ELEPHANT("elephant", "大象", "🐘", "wild"),
    APPLE("apple", "苹果", "🍎", "fruit"),
    BANANA("banana", "香蕉", "🍌", "fruit"),
    GRAPES("grapes", "葡萄", "🍇", "fruit"),
    WATERMELON("watermelon", "西瓜", "🍉", "fruit"),
    PEAR("pear", "梨子", "🍐", "fruit"),
    STRAWBERRY("strawberry", "草莓", "🍓", "fruit"),
    PEACH("peach", "桃子", "🍑", "fruit"),
    CAR("car", "小汽车", "🚗", "travel"),
    BUS("bus", "公共汽车", "🚌", "travel"),
    BOAT("boat", "小船", "⛵", "travel"),
    TRAIN("train", "火车", "🚂", "travel"),
    PLANE("plane", "飞机", "✈️", "travel"),
    BIKE("bike", "自行车", "🚲", "travel"),
    BOOK("book", "书", "📕", "objects"),
    BALL("ball", "球", "⚽", "objects"),
    BAG("bag", "书包", "🎒", "objects"),
    UMBRELLA("umbrella", "雨伞", "☂️", "objects"),
    CUP("cup", "杯子", "☕", "objects"),
    KEY("key", "钥匙", "🔑", "objects"),
    CAKE("cake", "蛋糕", "🎂", "objects"),
    SUN("sun", "太阳", "☀️", "sky"),
    MOON("moon", "月亮", "🌙", "sky"),
    CLOUD("cloud", "云朵", "☁️", "sky"),
    RAINBOW("rainbow", "彩虹", "🌈", "sky"),
    STAR("star", "星星", "⭐", "shapes"),
    CIRCLE("circle", "圆形", "●", "shapes"),
    SQUARE("square", "正方形", "■", "shapes"),
    TRIANGLE("triangle", "三角形", "▲", "shapes"),
    HEART("heart", "爱心", "♥", "shapes"),
    RED("red", "红色", "●", "colors"),
    YELLOW("yellow", "黄色", "●", "colors"),
    BLUE("blue", "蓝色", "●", "colors"),
    GREEN("green", "绿色", "●", "colors"),
    PURPLE("purple", "紫色", "●", "colors"),
}

data class PictureQuestion(
    val sayPrompt: String,
    val pictures: List<Picture> = emptyList(),
    val stars: Int = 0,
    val scene: List<Picture> = emptyList(),
) {
    fun answerVoice(index: Int, value: Int) =
        pictures.getOrNull(index)?.let { "pick-" + it.id } ?: if (stars > 0) "pick-number-$value" else "number-$value"
}

/** Picture labels, spatial shapes, colors and counting questions for accompanied play. */
internal object PictureBank {
    private val byFamily = Picture.entries.groupBy { it.family }

    fun at(q: Challenge): Question {
        val targets =
            when (q.settings.subject) {
                Subject.PATTERN ->
                    Picture.entries.filter { it.family == "shapes" || it.family == "colors" }
                Subject.MIXED -> Picture.entries
                else ->
                    Picture.entries.filter {
                        it.family != "colors" || q.settings.band == Band.TODDLER
                    }
            }
        // Walk a seed-specific permutation to avoid repeating an illustration within one round.
        val rng = Random(q.seed + q.index * 0x12a7053L)
        val cards = targets.shuffled(Random(q.seed))
        val counting =
            q.settings.subject == Subject.NUMBER ||
                (q.settings.subject == Subject.MIXED && q.index % 4 == 3)
        if (counting) {
            val stars =
                if (q.settings.subject == Subject.NUMBER)
                    (q.index + Random(q.seed).nextInt(5)) % 5 + 1
                else rng.nextInt(1, 6)
            val choices =
                (1..5).filterNot { it == stars }.shuffled(rng).take(2).plus(stars).shuffled(rng)
            return Question(
                "有几颗星星？",
                choices,
                choices.indexOf(stars),
                "一共有 $stars 颗星星。",
                PictureQuestion("find-stars", stars = stars),
            )
        }
        val target = cards[q.index % cards.size]
        val choices =
            byFamily
                .getValue(target.family)
                .filterNot { it == target }
                .shuffled(rng)
                .take(2)
                .plus(target)
                .shuffled(rng)
        val prompt = if (target.family == "colors") "哪个是${target.word}？" else "找一找${target.word}。"
        return Question(
            prompt,
            choices.map { it.ordinal },
            choices.indexOf(target),
            "这就是${target.word}。",
            PictureQuestion("find-" + target.id, choices),
        )
    }
}
