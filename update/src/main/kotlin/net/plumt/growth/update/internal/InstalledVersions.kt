package net.plumt.growth.update.internal

import android.content.Context
import android.os.Build
import net.plumt.growth.update.InstalledVersion
import net.plumt.growth.update.UpdateException

/**
 * 이 앱의 패키지 정보에서 설치 버전을 읽는다.
 *
 * @throws UpdateException 패키지 정보를 얻지 못하거나 `versionName` 이 없을 때
 */
internal fun readInstalledVersion(context: Context): InstalledVersion = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val name = info.versionName ?: throw UpdateException("설치된 패키지에 versionName 이 없습니다.")
    InstalledVersion(name, longVersionCode(info))
} catch (e: UpdateException) {
    throw e
} catch (e: Exception) {
    throw UpdateException("설치된 앱의 버전을 읽지 못했습니다.", e)
}

private fun longVersionCode(info: android.content.pm.PackageInfo): Long =
    if (Build.VERSION.SDK_INT >= 28) longVersionCodeApi28(info) else legacyVersionCode(info)

@androidx.annotation.RequiresApi(28)
private fun longVersionCodeApi28(info: android.content.pm.PackageInfo): Long = info.longVersionCode

@Suppress("DEPRECATION")
private fun legacyVersionCode(info: android.content.pm.PackageInfo): Long = info.versionCode.toLong()
