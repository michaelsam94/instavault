package app.instavault.model

/**
 * Egyptian pounds stored as piasters. 1 EGP = 100 piasters.
 * Never convert this value through floating point.
 */
@JvmInline
value class Piasters(val value: Long) : Comparable<Piasters> {
    operator fun plus(other: Piasters): Piasters = Piasters(value + other.value)

    operator fun minus(other: Piasters): Piasters = Piasters(value - other.value)

    operator fun unaryMinus(): Piasters = Piasters(-value)

    override fun compareTo(other: Piasters): Int = value.compareTo(other.value)

    fun coerceAtLeast(minimum: Piasters): Piasters = if (this < minimum) minimum else this

    companion object {
        val ZERO = Piasters(0L)
        const val PIASTERS_PER_EGP = 100L

        fun ofEgp(wholePounds: Long, extraPiasters: Int = 0): Piasters {
            require(extraPiasters in 0 until PIASTERS_PER_EGP.toInt()) {
                "extraPiasters must be 0..99"
            }
            return Piasters(wholePounds * PIASTERS_PER_EGP + extraPiasters)
        }
    }
}
