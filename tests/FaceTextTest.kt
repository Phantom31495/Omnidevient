import com.zachery.omnidevient.face.FaceText

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    val short = FaceText.split("Battery is at 27 percent.")
    check("short message untouched, no toggle",
        short.headline == "Battery is at 27 percent." && !short.hasDetail)

    val wall = FaceText.split(
        "My heart is live and two beats have reached the hub. " +
        "The bones are standing; the organs are fitted day by day, " +
        "each one tested as it lands, and the full technical detail " +
        "runs on well past anything a face should shout at once.")
    check("long answer splits at first sentence",
        wall.headline == "My heart is live and two beats have reached the hub." &&
            wall.hasDetail && wall.detail.startsWith("The bones"))

    val noSentence = FaceText.split(
        "word ".repeat(60).trim())
    check("no sentence break still caps headline with detail behind tap",
        noSentence.headline.length <= FaceText.HEADLINE_MAX + 1 && noSentence.hasDetail)

    val newline = FaceText.split(
        "Headline state here\n" + "detail ".repeat(40))
    check("newline headline splits", newline.headline == "Headline state here" && newline.hasDetail)

    val blank = FaceText.split("   ")
    check("blank stays blank", blank.headline.isEmpty() && !blank.hasDetail)

    println("FaceTextTest: all passed")
}
