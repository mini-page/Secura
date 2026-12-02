package com.secura.unitcalc.security

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.secura.unitcalc.R

object AppIconManager {

    private const val BOOT_PREFS = "secura_boot_ui"

    data class DisguiseOption(
        val aliasSimpleName: String,
        val displayName: String,
        val subtitle: String,
        val fgResId: Int,
        val bgHex: Long,
        val isOriginalSecura: Boolean = false
    )

    data class BootUiHint(
        val themeMode: String = "system",
        val accentHex: Long = 0xFF575992L,
        val fontChoice: String = "classic",
        val disguiseAsCalculator: Boolean = true,
        val activeAlias: String = "AliasUnitCalc"
    )

    val options = listOf(
        DisguiseOption(
            aliasSimpleName = "AliasSecura",
            displayName = "Secura",
            subtitle = "Original dynamic Secura shield & locker icon",
            fgResId = R.drawable.ic_launcher_secura_fg,
            bgHex = 0xFFDCE8FFL,
            isOriginalSecura = true
        ),
        DisguiseOption(
            aliasSimpleName = "AliasUnitCalc",
            displayName = "UnitCalc",
            subtitle = "Unit Converter launcher icon & opens directly to Converter",
            fgResId = R.drawable.ic_launcher_converter_fg,
            bgHex = 0xFF0D9488L
        ),
        DisguiseOption(
            aliasSimpleName = "AliasCalcLite",
            displayName = "CalcLite",
            subtitle = "Calculator launcher icon & opens directly to Calculator",
            fgResId = R.drawable.ic_launcher_foreground,
            bgHex = 0xFF575992L
        )
    )

    fun normalizeAlias(aliasSimpleName: String?): String = when (aliasSimpleName) {
        "AliasUnitTools", null, "" -> "AliasUnitCalc"
        else -> aliasSimpleName
    }

    fun findOption(aliasSimpleName: String?): DisguiseOption {
        val norm = normalizeAlias(aliasSimpleName)
        return options.find { it.aliasSimpleName == norm }
            ?: options.first { it.aliasSimpleName == "AliasUnitCalc" }
    }

    fun resolveActiveOption(context: Context, componentClassName: String? = null): DisguiseOption {
        val simpleFromComponent = componentClassName?.substringAfterLast('.')?.takeIf { it.isNotEmpty() }
        if (simpleFromComponent != null) {
            val normalized = normalizeAlias(simpleFromComponent)
            options.find { it.aliasSimpleName == normalized }?.let { return it }
        }

        val pm = context.packageManager
        val pkg = context.packageName
        for (opt in options) {
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, "$pkg.${opt.aliasSimpleName}"))
            }.getOrNull()
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return opt
            }
        }
        return findOption(readBootHint(context)?.activeAlias)
    }

    fun readBootHint(context: Context): BootUiHint? = runCatching {
        val prefs = context.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains("activeAlias") && !prefs.contains("disguiseAsCalculator")) return@runCatching null
        BootUiHint(
            themeMode = prefs.getString("themeMode", "system") ?: "system",
            accentHex = prefs.getLong("accentHex", 0xFF575992L),
            fontChoice = prefs.getString("fontChoice", "classic") ?: "classic",
            disguiseAsCalculator = prefs.getBoolean("disguiseAsCalculator", true),
            activeAlias = normalizeAlias(prefs.getString("activeAlias", "AliasUnitCalc"))
        )
    }.getOrNull()

    fun saveBootHint(
        context: Context,
        themeMode: String,
        accentHex: Long,
        fontChoice: String,
        disguiseAsCalculator: Boolean,
        activeAlias: String
    ) {
        runCatching {
            context.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("themeMode", themeMode)
                .putLong("accentHex", accentHex)
                .putString("fontChoice", fontChoice)
                .putBoolean("disguiseAsCalculator", disguiseAsCalculator)
                .putString("activeAlias", normalizeAlias(activeAlias))
                .apply()
        }
    }

    fun clearBootHint(context: Context) {
        runCatching {
            context.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }

    fun switchAlias(context: Context, targetSimpleName: String) {
        val pm = context.packageManager
        val pkg = context.packageName
        val normalizedTarget = normalizeAlias(targetSimpleName)
        runCatching {
            context.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("activeAlias", normalizedTarget)
                .apply()
        }
        val allManagedAliases = options.map { it.aliasSimpleName } + listOf("AliasUnitTools")
        for (alias in allManagedAliases) {
            val component = ComponentName(pkg, "$pkg.$alias")
            val desired = if (alias == normalizedTarget) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                if (pm.getComponentEnabledSetting(component) != desired) {
                    pm.setComponentEnabledSetting(
                        component,
                        desired,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }
}
