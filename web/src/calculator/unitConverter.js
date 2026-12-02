/**
 * Multi-category Unit & Currency Converter inspired by sadellie/unitto.
 * 100% offline-ready with custom currency rate override support.
 */

export const UNIT_CATEGORIES = [
  {
    id: "length",
    name: "Length",
    base: "m",
    units: [
      { id: "nm", name: "Nanometer", symbol: "nm", factor: 1e-9 },
      { id: "um", name: "Micrometer", symbol: "µm", factor: 1e-6 },
      { id: "mm", name: "Millimeter", symbol: "mm", factor: 0.001 },
      { id: "cm", name: "Centimeter", symbol: "cm", factor: 0.01 },
      { id: "m", name: "Meter", symbol: "m", factor: 1 },
      { id: "km", name: "Kilometer", symbol: "km", factor: 1000 },
      { id: "in", name: "Inch", symbol: "in", factor: 0.0254 },
      { id: "ft", name: "Foot", symbol: "ft", factor: 0.3048 },
      { id: "yd", name: "Yard", symbol: "yd", factor: 0.9144 },
      { id: "mi", name: "Mile", symbol: "mi", factor: 1609.344 },
      { id: "nmi", name: "Nautical Mile", symbol: "nmi", factor: 1852 },
      { id: "ly", name: "Light Year", symbol: "ly", factor: 9.4607304725808e15 }
    ]
  },
  {
    id: "mass",
    name: "Mass",
    base: "kg",
    units: [
      { id: "ug", name: "Microgram", symbol: "µg", factor: 1e-9 },
      { id: "mg", name: "Milligram", symbol: "mg", factor: 1e-6 },
      { id: "g", name: "Gram", symbol: "g", factor: 0.001 },
      { id: "kg", name: "Kilogram", symbol: "kg", factor: 1 },
      { id: "t", name: "Metric Tonne", symbol: "t", factor: 1000 },
      { id: "oz", name: "Ounce", symbol: "oz", factor: 0.028349523125 },
      { id: "lb", name: "Pound", symbol: "lb", factor: 0.45359237 },
      { id: "st", name: "Stone", symbol: "st", factor: 6.35029318 },
      { id: "ct", name: "Carat", symbol: "ct", factor: 0.0002 }
    ]
  },
  {
    id: "temperature",
    name: "Temperature",
    base: "C",
    affine: true,
    units: [
      { id: "C", name: "Celsius", symbol: "°C", toBase: (v) => v, fromBase: (c) => c },
      { id: "F", name: "Fahrenheit", symbol: "°F", toBase: (v) => ((v - 32) * 5) / 9, fromBase: (c) => (c * 9) / 5 + 32 },
      { id: "K", name: "Kelvin", symbol: "K", toBase: (v) => v - 273.15, fromBase: (c) => c + 273.15 },
      { id: "R", name: "Rankine", symbol: "°R", toBase: (v) => ((v - 491.67) * 5) / 9, fromBase: (c) => ((c + 273.15) * 9) / 5 }
    ]
  },
  {
    id: "area",
    name: "Area",
    base: "m2",
    units: [
      { id: "mm2", name: "Square Millimeter", symbol: "mm²", factor: 1e-6 },
      { id: "cm2", name: "Square Centimeter", symbol: "cm²", factor: 1e-4 },
      { id: "m2", name: "Square Meter", symbol: "m²", factor: 1 },
      { id: "a", name: "Are", symbol: "a", factor: 100 },
      { id: "ha", name: "Hectare", symbol: "ha", factor: 10000 },
      { id: "km2", name: "Square Kilometer", symbol: "km²", factor: 1e6 },
      { id: "in2", name: "Square Inch", symbol: "in²", factor: 0.00064516 },
      { id: "ft2", name: "Square Foot", symbol: "ft²", factor: 0.09290304 },
      { id: "yd2", name: "Square Yard", symbol: "yd²", factor: 0.83612736 },
      { id: "ac", name: "Acre", symbol: "ac", factor: 4046.8564224 },
      { id: "mi2", name: "Square Mile", symbol: "mi²", factor: 2589988.110336 }
    ]
  },
  {
    id: "volume",
    name: "Volume",
    base: "l",
    units: [
      { id: "ml", name: "Milliliter", symbol: "mL", factor: 0.001 },
      { id: "l", name: "Liter", symbol: "L", factor: 1 },
      { id: "m3", name: "Cubic Meter", symbol: "m³", factor: 1000 },
      { id: "cm3", name: "Cubic Centimeter", symbol: "cm³", factor: 0.001 },
      { id: "tsp", name: "US Teaspoon", symbol: "tsp", factor: 0.00492892159375 },
      { id: "tbsp", name: "US Tablespoon", symbol: "tbsp", factor: 0.01478676478125 },
      { id: "cup", name: "US Cup", symbol: "cup", factor: 0.2365882365 },
      { id: "pt", name: "US Pint", symbol: "pt", factor: 0.473176473 },
      { id: "qt", name: "US Quart", symbol: "qt", factor: 0.946352946 },
      { id: "gal", name: "US Gallon", symbol: "gal", factor: 3.785411784 },
      { id: "floz", name: "US Fluid Ounce", symbol: "fl oz", factor: 0.0295735295625 }
    ]
  },
  {
    id: "speed",
    name: "Speed",
    base: "mps",
    units: [
      { id: "mps", name: "Meters / second", symbol: "m/s", factor: 1 },
      { id: "kmh", name: "Kilometers / hour", symbol: "km/h", factor: 1 / 3.6 },
      { id: "mph", name: "Miles / hour", symbol: "mph", factor: 0.44704 },
      { id: "kn", name: "Knot", symbol: "kn", factor: 0.5144444444444445 },
      { id: "fps", name: "Feet / second", symbol: "ft/s", factor: 0.3048 },
      { id: "mach", name: "Mach (STP)", symbol: "Ma", factor: 340.29 },
      { id: "c", name: "Speed of Light", symbol: "c", factor: 299792458 }
    ]
  },
  {
    id: "data",
    name: "Data Storage",
    base: "B",
    units: [
      { id: "bit", name: "Bit", symbol: "b", factor: 0.125 },
      { id: "B", name: "Byte", symbol: "B", factor: 1 },
      { id: "KB", name: "Kilobyte (SI)", symbol: "KB", factor: 1e3 },
      { id: "KiB", name: "Kibibyte (IEC)", symbol: "KiB", factor: 1024 },
      { id: "MB", name: "Megabyte (SI)", symbol: "MB", factor: 1e6 },
      { id: "MiB", name: "Mebibyte (IEC)", symbol: "MiB", factor: 1024 ** 2 },
      { id: "GB", name: "Gigabyte (SI)", symbol: "GB", factor: 1e9 },
      { id: "GiB", name: "Gibibyte (IEC)", symbol: "GiB", factor: 1024 ** 3 },
      { id: "TB", name: "Terabyte (SI)", symbol: "TB", factor: 1e12 },
      { id: "TiB", name: "Tebibyte (IEC)", symbol: "TiB", factor: 1024 ** 4 },
      { id: "PB", name: "Petabyte (SI)", symbol: "PB", factor: 1e15 }
    ]
  },
  {
    id: "time",
    name: "Time",
    base: "s",
    units: [
      { id: "ns", name: "Nanosecond", symbol: "ns", factor: 1e-9 },
      { id: "us", name: "Microsecond", symbol: "µs", factor: 1e-6 },
      { id: "ms", name: "Millisecond", symbol: "ms", factor: 0.001 },
      { id: "s", name: "Second", symbol: "s", factor: 1 },
      { id: "min", name: "Minute", symbol: "min", factor: 60 },
      { id: "h", name: "Hour", symbol: "h", factor: 3600 },
      { id: "d", name: "Day", symbol: "d", factor: 86400 },
      { id: "wk", name: "Week", symbol: "wk", factor: 604800 },
      { id: "mo", name: "Month (30.44d)", symbol: "mo", factor: 2629746 },
      { id: "yr", name: "Julian Year", symbol: "yr", factor: 31557600 }
    ]
  },
  {
    id: "pressure",
    name: "Pressure",
    base: "Pa",
    units: [
      { id: "Pa", name: "Pascal", symbol: "Pa", factor: 1 },
      { id: "kPa", name: "Kilopascal", symbol: "kPa", factor: 1000 },
      { id: "MPa", name: "Megapascal", symbol: "MPa", factor: 1e6 },
      { id: "bar", name: "Bar", symbol: "bar", factor: 1e5 },
      { id: "mbar", name: "Millibar / hPa", symbol: "mbar", factor: 100 },
      { id: "atm", name: "Standard Atmosphere", symbol: "atm", factor: 101325 },
      { id: "psi", name: "Pound / sq inch", symbol: "psi", factor: 6894.757293168361 },
      { id: "mmHg", name: "Torr / mmHg", symbol: "mmHg", factor: 133.322387415 }
    ]
  },
  {
    id: "energy",
    name: "Energy",
    base: "J",
    units: [
      { id: "J", name: "Joule", symbol: "J", factor: 1 },
      { id: "kJ", name: "Kilojoule", symbol: "kJ", factor: 1000 },
      { id: "cal", name: "Calorie (th)", symbol: "cal", factor: 4.184 },
      { id: "kcal", name: "Kilocalorie", symbol: "kcal", factor: 4184 },
      { id: "Wh", name: "Watt-hour", symbol: "Wh", factor: 3600 },
      { id: "kWh", name: "Kilowatt-hour", symbol: "kWh", factor: 3.6e6 },
      { id: "eV", name: "Electronvolt", symbol: "eV", factor: 1.602176634e-19 },
      { id: "BTU", name: "British Thermal Unit", symbol: "BTU", factor: 1055.05585262 }
    ]
  },
  {
    id: "power",
    name: "Power",
    base: "W",
    units: [
      { id: "mW", name: "Milliwatt", symbol: "mW", factor: 0.001 },
      { id: "W", name: "Watt", symbol: "W", factor: 1 },
      { id: "kW", name: "Kilowatt", symbol: "kW", factor: 1000 },
      { id: "MW", name: "Megawatt", symbol: "MW", factor: 1e6 },
      { id: "hp", name: "Mechanical Horsepower", symbol: "hp", factor: 745.6998715822702 }
    ]
  },
  {
    id: "angle",
    name: "Angle",
    base: "deg",
    units: [
      { id: "deg", name: "Degree", symbol: "°", factor: 1 },
      { id: "rad", name: "Radian", symbol: "rad", factor: 180 / Math.PI },
      { id: "grad", name: "Gradian", symbol: "grad", factor: 0.9 },
      { id: "arcmin", name: "Arcminute", symbol: "′", factor: 1 / 60 },
      { id: "arcsec", name: "Arcsecond", symbol: "″", factor: 1 / 3600 },
      { id: "turn", name: "Revolution / Turn", symbol: "rev", factor: 360 }
    ]
  },
  {
    id: "frequency",
    name: "Frequency",
    base: "Hz",
    units: [
      { id: "Hz", name: "Hertz", symbol: "Hz", factor: 1 },
      { id: "kHz", name: "Kilohertz", symbol: "kHz", factor: 1e3 },
      { id: "MHz", name: "Megahertz", symbol: "MHz", factor: 1e6 },
      { id: "GHz", name: "Gigahertz", symbol: "GHz", factor: 1e9 },
      { id: "rpm", name: "Revolutions / min", symbol: "RPM", factor: 1 / 60 }
    ]
  },
  {
    id: "fuel",
    name: "Fuel Economy",
    base: "kmpl",
    affine: true,
    units: [
      { id: "kmpl", name: "Kilometers / Liter", symbol: "km/L", toBase: (v) => v, fromBase: (b) => b },
      { id: "mpg_us", name: "Miles / Gallon (US)", symbol: "mpg (US)", toBase: (v) => v * 0.425143707, fromBase: (b) => b / 0.425143707 },
      { id: "mpg_uk", name: "Miles / Gallon (UK)", symbol: "mpg (UK)", toBase: (v) => v * 0.35400619, fromBase: (b) => b / 0.35400619 },
      { id: "l100km", name: "Liters / 100 km", symbol: "L/100km", toBase: (v) => (v === 0 ? 0 : 100 / v), fromBase: (b) => (b === 0 ? 0 : 100 / b) }
    ]
  },
  {
    id: "currency",
    name: "Currency (Offline Rates)",
    base: "USD",
    units: [
      // Value = units per 1 USD; factor converts unit -> USD = 1 / ratePerUsd
      { id: "USD", name: "US Dollar", symbol: "$", ratePerUsd: 1 },
      { id: "EUR", name: "Euro", symbol: "€", ratePerUsd: 0.92 },
      { id: "GBP", name: "British Pound", symbol: "£", ratePerUsd: 0.79 },
      { id: "INR", name: "Indian Rupee", symbol: "₹", ratePerUsd: 84.5 },
      { id: "JPY", name: "Japanese Yen", symbol: "¥", ratePerUsd: 152.0 },
      { id: "CNY", name: "Chinese Yuan", symbol: "¥", ratePerUsd: 7.24 },
      { id: "CAD", name: "Canadian Dollar", symbol: "C$", ratePerUsd: 1.40 },
      { id: "AUD", name: "Australian Dollar", symbol: "A$", ratePerUsd: 1.53 },
      { id: "CHF", name: "Swiss Franc", symbol: "CHF", ratePerUsd: 0.88 },
      { id: "SGD", name: "Singapore Dollar", symbol: "S$", ratePerUsd: 1.34 },
      { id: "AED", name: "UAE Dirham", symbol: "AED", ratePerUsd: 3.6725 },
      { id: "KRW", name: "South Korean Won", symbol: "₩", ratePerUsd: 1395 },
      { id: "BRL", name: "Brazilian Real", symbol: "R$", ratePerUsd: 5.78 },
      { id: "MXN", name: "Mexican Peso", symbol: "MX$", ratePerUsd: 20.1 },
      { id: "ZAR", name: "South African Rand", symbol: "R", ratePerUsd: 18.0 }
    ].map((u) => ({ ...u, factor: 1 / u.ratePerUsd }))
  }
];

export function convertUnitValue(categoryId, fromUnitId, toUnitId, numericValue, customRates = {}) {
  const category = UNIT_CATEGORIES.find((c) => c.id === categoryId);
  if (!category || !Number.isFinite(numericValue)) return NaN;

  const fromUnit = category.units.find((u) => u.id === fromUnitId);
  const toUnit = category.units.find((u) => u.id === toUnitId);
  if (!fromUnit || !toUnit) return NaN;

  if (category.affine) {
    const baseVal = fromUnit.toBase(numericValue);
    return toUnit.fromBase(baseVal);
  }

  const fromFactor =
    categoryId === "currency" && customRates[fromUnitId]
      ? 1 / Number(customRates[fromUnitId])
      : fromUnit.factor;
  const toFactor =
    categoryId === "currency" && customRates[toUnitId]
      ? 1 / Number(customRates[toUnitId])
      : toUnit.factor;

  const baseVal = numericValue * fromFactor;
  return baseVal / toFactor;
}

export function searchAllUnits(query) {
  const q = String(query || "").trim().toLowerCase();
  if (!q) return [];
  const hits = [];
  for (const cat of UNIT_CATEGORIES) {
    for (const unit of cat.units) {
      if (
        unit.name.toLowerCase().includes(q) ||
        unit.symbol.toLowerCase().includes(q) ||
        unit.id.toLowerCase().includes(q) ||
        cat.name.toLowerCase().includes(q)
      ) {
        hits.push({ categoryId: cat.id, categoryName: cat.name, unit });
      }
    }
  }
  return hits;
}
