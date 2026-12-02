package com.secura.unitcalc.calculator

/**
 * Multi-category unit & currency converter modeled on sadellie/unitto.
 */
object UnitConverter {

    data class UnitDef(
        val id: String,
        val name: String,
        val symbol: String,
        val factor: Double = 1.0,
        val toBase: ((Double) -> Double)? = null,
        val fromBase: ((Double) -> Double)? = null
    )

    data class UnitCategory(
        val id: String,
        val name: String,
        val affine: Boolean = false,
        val units: List<UnitDef>
    )

    val categories: List<UnitCategory> = listOf(
        UnitCategory(
            id = "length", name = "Length",
            units = listOf(
                UnitDef("mm", "Millimeter", "mm", 0.001),
                UnitDef("cm", "Centimeter", "cm", 0.01),
                UnitDef("m", "Meter", "m", 1.0),
                UnitDef("km", "Kilometer", "km", 1000.0),
                UnitDef("in", "Inch", "in", 0.0254),
                UnitDef("ft", "Foot", "ft", 0.3048),
                UnitDef("yd", "Yard", "yd", 0.9144),
                UnitDef("mi", "Mile", "mi", 1609.344),
                UnitDef("nmi", "Nautical Mile", "nmi", 1852.0)
            )
        ),
        UnitCategory(
            id = "mass", name = "Mass",
            units = listOf(
                UnitDef("mg", "Milligram", "mg", 1e-6),
                UnitDef("g", "Gram", "g", 0.001),
                UnitDef("kg", "Kilogram", "kg", 1.0),
                UnitDef("t", "Metric Tonne", "t", 1000.0),
                UnitDef("oz", "Ounce", "oz", 0.028349523125),
                UnitDef("lb", "Pound", "lb", 0.45359237),
                UnitDef("st", "Stone", "st", 6.35029318)
            )
        ),
        UnitCategory(
            id = "temperature", name = "Temperature", affine = true,
            units = listOf(
                UnitDef("C", "Celsius", "°C", toBase = { it }, fromBase = { it }),
                UnitDef("F", "Fahrenheit", "°F", toBase = { (it - 32) * 5 / 9 }, fromBase = { it * 9 / 5 + 32 }),
                UnitDef("K", "Kelvin", "K", toBase = { it - 273.15 }, fromBase = { it + 273.15 })
            )
        ),
        UnitCategory(
            id = "area", name = "Area",
            units = listOf(
                UnitDef("cm2", "Square Centimeter", "cm²", 1e-4),
                UnitDef("m2", "Square Meter", "m²", 1.0),
                UnitDef("ha", "Hectare", "ha", 10_000.0),
                UnitDef("km2", "Square Kilometer", "km²", 1_000_000.0),
                UnitDef("ft2", "Square Foot", "ft²", 0.09290304),
                UnitDef("ac", "Acre", "ac", 4046.8564224),
                UnitDef("mi2", "Square Mile", "mi²", 2_589_988.110336)
            )
        ),
        UnitCategory(
            id = "volume", name = "Volume",
            units = listOf(
                UnitDef("ml", "Milliliter", "mL", 0.001),
                UnitDef("l", "Liter", "L", 1.0),
                UnitDef("m3", "Cubic Meter", "m³", 1000.0),
                UnitDef("cup", "US Cup", "cup", 0.2365882365),
                UnitDef("gal", "US Gallon", "gal", 3.785411784)
            )
        ),
        UnitCategory(
            id = "speed", name = "Speed",
            units = listOf(
                UnitDef("mps", "Meters / second", "m/s", 1.0),
                UnitDef("kmh", "Kilometers / hour", "km/h", 1.0 / 3.6),
                UnitDef("mph", "Miles / hour", "mph", 0.44704),
                UnitDef("kn", "Knot", "kn", 0.5144444444444445)
            )
        ),
        UnitCategory(
            id = "data", name = "Data Storage",
            units = listOf(
                UnitDef("bit", "Bit", "b", 0.125),
                UnitDef("B", "Byte", "B", 1.0),
                UnitDef("KB", "Kilobyte (SI)", "KB", 1e3),
                UnitDef("KiB", "Kibibyte (IEC)", "KiB", 1024.0),
                UnitDef("MB", "Megabyte (SI)", "MB", 1e6),
                UnitDef("MiB", "Mebibyte (IEC)", "MiB", 1024.0 * 1024.0),
                UnitDef("GB", "Gigabyte (SI)", "GB", 1e9),
                UnitDef("GiB", "Gibibyte (IEC)", "GiB", 1024.0 * 1024.0 * 1024.0),
                UnitDef("TB", "Terabyte (SI)", "TB", 1e12)
            )
        ),
        UnitCategory(
            id = "time", name = "Time",
            units = listOf(
                UnitDef("ms", "Millisecond", "ms", 0.001),
                UnitDef("s", "Second", "s", 1.0),
                UnitDef("min", "Minute", "min", 60.0),
                UnitDef("h", "Hour", "h", 3600.0),
                UnitDef("d", "Day", "d", 86400.0),
                UnitDef("wk", "Week", "wk", 604800.0),
                UnitDef("yr", "Julian Year", "yr", 31557600.0)
            )
        ),
        UnitCategory(
            id = "pressure", name = "Pressure",
            units = listOf(
                UnitDef("Pa", "Pascal", "Pa", 1.0),
                UnitDef("kPa", "Kilopascal", "kPa", 1000.0),
                UnitDef("bar", "Bar", "bar", 100_000.0),
                UnitDef("atm", "Atmosphere", "atm", 101_325.0),
                UnitDef("psi", "PSI", "psi", 6894.757293168361)
            )
        ),
        UnitCategory(
            id = "energy", name = "Energy",
            units = listOf(
                UnitDef("J", "Joule", "J", 1.0),
                UnitDef("kJ", "Kilojoule", "kJ", 1000.0),
                UnitDef("kcal", "Kilocalorie", "kcal", 4184.0),
                UnitDef("Wh", "Watt-hour", "Wh", 3600.0),
                UnitDef("kWh", "Kilowatt-hour", "kWh", 3.6e6)
            )
        ),
        UnitCategory(
            id = "fuel", name = "Fuel Economy", affine = true,
            units = listOf(
                UnitDef("kmpl", "Kilometers / Liter", "km/L", toBase = { it }, fromBase = { it }),
                UnitDef("mpg", "Miles / Gallon (US)", "mpg", toBase = { it * 0.425143707 }, fromBase = { it / 0.425143707 }),
                UnitDef("l100km", "Liters / 100 km", "L/100km", toBase = { if (it == 0.0) 0.0 else 100.0 / it }, fromBase = { if (it == 0.0) 0.0 else 100.0 / it })
            )
        ),
        UnitCategory(
            id = "currency", name = "Currency (Offline)",
            units = listOf(
                UnitDef("USD", "US Dollar", "$", 1.0),
                UnitDef("EUR", "Euro", "€", 1.0 / 0.92),
                UnitDef("GBP", "British Pound", "£", 1.0 / 0.79),
                UnitDef("INR", "Indian Rupee", "₹", 1.0 / 84.5),
                UnitDef("JPY", "Japanese Yen", "¥", 1.0 / 152.0),
                UnitDef("AED", "UAE Dirham", "AED", 1.0 / 3.6725),
                UnitDef("SGD", "Singapore Dollar", "S$", 1.0 / 1.34),
                UnitDef("CAD", "Canadian Dollar", "C$", 1.0 / 1.40),
                UnitDef("AUD", "Australian Dollar", "A$", 1.0 / 1.53)
            )
        )
    )

    fun convert(categoryId: String, fromId: String, toId: String, value: Double, customRates: Map<String, Double> = emptyMap()): Double {
        val cat = categories.firstOrNull { it.id == categoryId } ?: return Double.NaN
        val from = cat.units.firstOrNull { it.id == fromId } ?: return Double.NaN
        val to = cat.units.firstOrNull { it.id == toId } ?: return Double.NaN
        if (!value.isFinite()) return Double.NaN
        if (cat.affine) {
            val base = from.toBase?.invoke(value) ?: return Double.NaN
            return to.fromBase?.invoke(base) ?: Double.NaN
        }
        val fFactor = if (categoryId == "currency" && customRates[fromId] != null) 1.0 / customRates.getValue(fromId) else from.factor
        val tFactor = if (categoryId == "currency" && customRates[toId] != null) 1.0 / customRates.getValue(toId) else to.factor
        return (value * fFactor) / tFactor
    }
}
