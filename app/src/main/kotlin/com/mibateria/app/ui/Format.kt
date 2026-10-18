package com.mibateria.app.ui

/** "4H 42m" / "42m"; very long estimates (a nearly idle battery) are capped. */
fun formatDuration(hours: Double): String {
    if (hours.isNaN() || hours.isInfinite() || hours > 99) return ">99H"
    val totalMinutes = Math.round(hours * 60).toInt()
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return if (h > 0) "${h}H ${m}m" else "${m}m"
}

fun formatEnergy(wh: Double): String =
    if (wh >= 1000) "%.2f kWh".format(wh / 1000) else "%.0f Wh".format(wh)
