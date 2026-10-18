package com.mibateria.app.data

enum class TemperatureUnit {
    Celsius, Fahrenheit;

    val symbol: String get() = if (this == Celsius) "°C" else "°F"

    fun convert(celsius: Double): Double = if (this == Celsius) celsius else celsius * 9 / 5 + 32

    fun fromDisplay(value: Double): Double = if (this == Celsius) value else (value - 32) * 5 / 9

    fun format(celsius: Double): String = "%.1f%s".format(convert(celsius), symbol)
}

enum class ThemeMode { System, Light, Dark }
