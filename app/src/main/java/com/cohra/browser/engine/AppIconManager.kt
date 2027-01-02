package com.cohra.browser.engine

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.DrawableRes
import com.cohra.browser.R
import kotlin.system.exitProcess

enum class AppIconStyle(
    val id: String,
    val label: String,
    val aliasClassName: String,
    @DrawableRes val bgRes: Int,
    @DrawableRes val fgRes: Int,
) {
    CLASSIC(
        id = "classic",
        label = "Cohra",
        aliasClassName = "com.cohra.browser.LauncherDefault",
        bgRes = R.drawable.cohra_ic_launcher_bg,
        fgRes = R.drawable.cohra_ic_launcher_fg,
    ),
    MINIMAL(
        id = "minimal",
        label = "Obsidian",
        aliasClassName = "com.cohra.browser.LauncherMinimal",
        bgRes = R.drawable.cohra_ic_bg_minimal,
        fgRes = R.drawable.cohra_ic_fg_white,
    ),
    ALABASTER(
        id = "alabaster",
        label = "Alabaster",
        aliasClassName = "com.cohra.browser.LauncherAlabaster",
        bgRes = R.drawable.cohra_ic_bg_alabaster,
        fgRes = R.drawable.cohra_ic_fg_carbon,
    ),
    ADAPTIVE(
        id = "adaptive",
        label = "Adaptive",
        aliasClassName = "com.cohra.browser.LauncherAdaptive",
        bgRes = R.drawable.cohra_ic_bg_adaptive,
        fgRes = R.drawable.cohra_ic_fg_adaptive,
    ),
    DOT_MATRIX(
        id = "dot_matrix",
        label = "Dot Matrix",
        aliasClassName = "com.cohra.browser.LauncherDotMatrix",
        bgRes = R.drawable.cohra_ic_bg_dot_matrix,
        fgRes = R.drawable.cohra_ic_fg_dot_matrix,
    ),
    BLOCKS(
        id = "blocks",
        label = "Blocks",
        aliasClassName = "com.cohra.browser.LauncherBlocks",
        bgRes = R.drawable.cohra_ic_bg_blocks,
        fgRes = R.drawable.cohra_ic_fg_blocks,
    ),
    EMBER(
        id = "ember",
        label = "Eclipse",
        aliasClassName = "com.cohra.browser.LauncherEmber",
        bgRes = R.drawable.cohra_ic_bg_ember,
        fgRes = R.drawable.cohra_ic_fg_white,
    ),
    BLUEPRINT(
        id = "blueprint",
        label = "Blueprint",
        aliasClassName = "com.cohra.browser.LauncherBlueprint",
        bgRes = R.drawable.cohra_ic_bg_blueprint,
        fgRes = R.drawable.cohra_ic_fg_blueprint,
    ),
    CYBER(
        id = "cyber",
        label = "Cyber",
        aliasClassName = "com.cohra.browser.LauncherCyber",
        bgRes = R.drawable.cohra_ic_bg_cyber,
        fgRes = R.drawable.cohra_ic_fg_cyber,
    ),
    MASCOT_DARK(
        id = "mascot_dark",
        label = "Mascot Dark",
        aliasClassName = "com.cohra.browser.LauncherMascotDark",
        bgRes = R.drawable.cohra_ic_bg_mascot_dark,
        fgRes = R.drawable.cohra_ic_fg_mascot_dark,
    ),
    MASCOT_BRAND(
        id = "mascot_brand",
        label = "Mascot Brand",
        aliasClassName = "com.cohra.browser.LauncherMascotBrand",
        bgRes = R.drawable.cohra_ic_bg_mascot_brand,
        fgRes = R.drawable.cohra_ic_fg_mascot_brand,
    ),
    MASCOT_LIGHT(
        id = "mascot_light",
        label = "Mascot Light",
        aliasClassName = "com.cohra.browser.LauncherMascotLight",
        bgRes = R.drawable.cohra_ic_bg_mascot_light,
        fgRes = R.drawable.cohra_ic_fg_mascot_light,
    ),
}

object AppIconManager {

    fun getActiveIcon(context: Context): AppIconStyle {
        val pm = context.packageManager
        val pkg = context.packageName
        for (style in AppIconStyle.entries) {
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, style.aliasClassName))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return style
            }
        }
        return AppIconStyle.CLASSIC
    }

    /**
     * Switches the active launcher `<activity-alias>` safely (enabling the new alias before
     * disabling previous ones so the launcher never sees zero launcher entries) and cleanly
     * restarts Cohra so the home screen icon updates right away.
     */
    fun applyIconAndRestart(context: Context, style: AppIconStyle) {
        if (getActiveIcon(context) == style) return
        val pm = context.packageManager
        val pkg = context.packageName
        val targetComponent = ComponentName(pkg, style.aliasClassName)

        // 1. Enable target first so launchers never drop the home-screen shortcut.
        runCatching {
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        // 2. Disable all other aliases.
        for (other in AppIconStyle.entries) {
            if (other == style) continue
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, other.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }

        // 3. Relaunch through the newly enabled alias after PackageManager settles briefly.
        Handler(Looper.getMainLooper()).postDelayed({
            val relaunch = Intent.makeRestartActivityTask(targetComponent).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            runCatching { context.startActivity(relaunch) }
            (context as? Activity)?.finishAffinity()
            exitProcess(0)
        }, 160L)
    }
}
